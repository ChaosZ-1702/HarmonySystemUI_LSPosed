package io.github.chaosz.harmonysystemui;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import io.github.chaosz.harmonysystemui.core.Compatibility;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Settings;
import io.github.chaosz.harmonysystemui.host.Target;
import io.github.chaosz.harmonysystemui.ui.Glyphs;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;
import java.util.EnumSet;
import java.util.concurrent.ExecutorService;

/** Companion process only. All UI state belongs to the main looper, all binder calls to the worker. */
final class Companion implements XposedServiceHelper.OnServiceListener {
    enum Load { UNKNOWN, NOT_LISTED, CURRENT, STALE, RELOADING, FAILED }

    private final String build;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io;
    Companion(String build, ExecutorService executor) {
        this.build = build;
        this.io = executor;
    }

    Load load = Load.UNKNOWN;
    int api;
    boolean capabilities;
    private volatile XposedService service;
    private volatile SharedPreferences remote;
    private Runnable listener;
    Settings settings = Settings.OFF;
    Controls.Order order = Controls.DEFAULT;
    private long revision;
    boolean previousBuild;
    private boolean uncertain;
    boolean recognized;
    boolean checked;
    boolean inScope;
    boolean busy;
    String error;

    void start(Context app) {
        XposedServiceHelper.registerListener(this);
        io.execute(() -> {
            Glyphs.load(app.getApplicationInfo().sourceDir);
            boolean matches = Target.matches(app);
            main.post(() -> { recognized = matches; checked = true; refresh(); });
        });
    }

    void listen(Runnable onChange) { listener = onChange; }
    void unlisten(Runnable callback) { if (listener == callback) listener = null; }
    private void notifyUi() { if (listener != null) listener.run(); }

    @Override public void onServiceBind(XposedService incoming) {
        main.post(() -> {
            revision++;
            service = incoming;
            order = Controls.DEFAULT;
            api = 0;
            capabilities = false;
            load = Load.UNKNOWN;
            remote = null;
            settings = Settings.OFF;
            inScope = previousBuild = uncertain = false;
            error = null;
            busy = false;
            refresh();
        });
    }

    @Override public void onServiceDied(XposedService dead) {
        main.post(() -> {
            if (dead != service) return;
            revision++;
            service = null;
            api = 0;
            capabilities = false;
            load = Load.UNKNOWN;
            remote = null;
            settings = Settings.OFF;
            order = Controls.DEFAULT;
            busy = false;
            inScope = previousBuild = false;
            notifyUi();
        });
    }

    boolean connected() { return remote != null; }
    private static boolean blocked(int api, Load state) {
        // A missing API 101 feature is expected. A broken API 102 snapshot cannot clear a stop.
        return switch (state) {
            case STALE, RELOADING, FAILED -> true;
            case UNKNOWN -> api >= XposedService.API_102;
            default -> false;
        };
    }
    boolean waitingForLoad() { return blocked(api, load); }
    boolean writable() { return checked && recognized && capabilities && inScope
            && connected() && !busy && !previousBuild && !uncertain && !waitingForLoad(); }

    /** Recheck the framework on the worker, as the settings screen may have been open for hours. */
    private boolean beforeWrite(XposedService selected, SharedPreferences prefs, long token,
                                java.util.function.Consumer<Boolean> onFailure) {
        boolean scope = false;
        Load state = Load.UNKNOWN;
        try {
            if (service == selected && remote == prefs) {
                scope = selected.getScope().contains(Compatibility.PACKAGE);
                state = scope ? status(selected) : Load.UNKNOWN;
                if (scope && !blocked(selected.getApiVersion(), state) && service == selected && remote == prefs) {
                    Load latest = state;
                    main.post(() -> { if (remote == prefs && revision == token) load = latest; });
                    return true;
                }
            }
        } catch (RuntimeException unavailable) { scope = false; }
        boolean inScopeNow = scope;
        Load latest = state;
        main.post(() -> {
            if (remote == prefs && revision == token) {
                busy = false;
                inScope = inScopeNow;
                load = latest;
                notifyUi();
            }
            if (onFailure != null) onFailure.accept(false);
        });
        return false;
    }

    /** API 102 supplies a process snapshot, never a confirmation that any individual view was changed. */
    private static Load status(XposedService selected) {
        try {
            if (selected.getApiVersion() < XposedService.API_102) return Load.UNKNOWN;
            Load found = Load.NOT_LISTED;
            for (var target : selected.getRunningTargets()) {
                if (!Compatibility.PACKAGE.equals(target.getProcessName())) continue;
                if (found != Load.NOT_LISTED) return Load.UNKNOWN;
                found = switch (target.getState()) {
                    case UP_TO_DATE -> Load.CURRENT;
                    case STALE -> Load.STALE;
                    case RELOADING -> Load.RELOADING;
                    case FAILED -> Load.FAILED;
                };
            }
            return found;
        } catch (RuntimeException unavailable) { return Load.UNKNOWN; }
    }

    void refresh() {
        XposedService selected = service;
        if (selected == null || busy || uncertain) { notifyUi(); return; }
        long token = ++revision;
        io.execute(() -> {
            try {
                int version = selected.getApiVersion();
                long properties = selected.getFrameworkProperties();
                boolean hasRemote = version >= XposedService.API_101
                        && (properties & XposedService.PROP_CAP_REMOTE) != 0;
                boolean supported = hasRemote && (properties & XposedService.PROP_CAP_SYSTEM) != 0;
                if (!hasRemote) {
                    main.post(() -> {
                        if (selected != service || busy || token != revision) return;
                        load = Load.UNKNOWN;
                        api = version;
                        capabilities = false;
                        inScope = false;
                        settings = Settings.OFF;
                        order = Controls.DEFAULT;
                        remote = null;
                        error = null;
                        notifyUi();
                    });
                    return;
                }
                boolean scope = selected.getScope().contains(Compatibility.PACKAGE);
                Load target = scope ? status(selected) : Load.UNKNOWN;
                SharedPreferences prefs = selected.getRemotePreferences(Settings.GROUP);
                var values = prefs.getAll();
                Settings current = Settings.forBuild(values, build);
                boolean stale = !current.master && Settings.read(values).master;
                Controls.Order layout = Controls.Order.read(values.get(Controls.PREF));
                main.post(() -> {
                    if (selected != service || busy || token != revision) return;
                    api = version;
                    capabilities = supported;
                    load = target;
                    remote = prefs;
                    inScope = scope;
                    previousBuild = stale;
                    settings = current;
                    order = layout;
                    error = null;
                    notifyUi();
                });
            } catch (RuntimeException ex) {
                main.post(() -> {
                    if (selected != service || token != revision) return;
                    remote = null;
                    load = Load.UNKNOWN;
                    error = ex.getClass().getSimpleName();
                    notifyUi();
                });
            }
        });
    }

    void change(Settings.Part part, boolean enable) {
        SharedPreferences prefs = remote;
        XposedService selected = service;
        if (prefs == null || busy || uncertain || ((enable || part != null) && !writable())) return;
        if (part != null && !settings.master) return;
        boolean master = enable || (part != null && settings.master);
        long next = master ? (settings.master ? settings.revision : System.currentTimeMillis()) : 0L;
        EnumSet<Settings.Part> parts = EnumSet.noneOf(Settings.Part.class);
        for (var p : Settings.Part.values()) {
            if (master && (p == part ? enable : settings.enabled(p))) parts.add(p);
        }
        long token = ++revision;
        busy = true;
        notifyUi();
        io.execute(() -> {
            if (master && !beforeWrite(selected, prefs, token, null)) return;
            if (remote != prefs || service != selected) return;
            try {
                SharedPreferences.Editor editor = prefs.edit().putBoolean(Settings.MASTER, master)
                        .putLong(Settings.REVISION, next);
                if (master) editor.putString(Settings.BUILD, build);
                else editor.remove(Settings.BUILD);
                for (var p : Settings.Part.values()) editor.putBoolean(p.key, parts.contains(p));
                if (!editor.commit()) throw new IllegalStateException("write rejected");
                var snapshot = prefs.getAll();
                Settings confirmed = Settings.forBuild(snapshot, build);
                if (!master && (Settings.read(snapshot).master || snapshot.containsKey(Settings.BUILD)))
                    throw new IllegalStateException("still enabled");
                if (confirmed.master != master || confirmed.revision != next)
                    throw new IllegalStateException("not confirmed");
                for (var p : Settings.Part.values()) {
                    if (confirmed.enabled(p) != parts.contains(p)) throw new IllegalStateException("not confirmed");
                }
                main.post(() -> {
                    if (remote == prefs && revision == token) {
                        busy = false;
                        previousBuild = false;
                        settings = confirmed;
                        error = null;
                        notifyUi();
                    }
                });
            } catch (RuntimeException e) {
                main.post(() -> {
                    if (remote == prefs && revision == token) {
                        busy = false;
                        // The service editor updates its local cache before a failed binder commit.
                        // Do not present that cache as a confirmation on a later resume.
                        uncertain = true;
                        remote = null;
                        error = e.getClass().getSimpleName();
                        notifyUi();
                    }
                });
            }
        });
    }

    /** The companion edit page stores only an allowlisted priority list, never the host tile list. */
    void saveOrder(Controls.Order next, java.util.function.Consumer<Boolean> callback) {
        SharedPreferences prefs = remote;
        XposedService selected = service;
        if (prefs == null || !writable()) { callback.accept(false); return; }
        long token = ++revision;
        busy = true;
        notifyUi();
        io.execute(() -> {
            if (!beforeWrite(selected, prefs, token, callback)) return;
            boolean ok;
            try {
                String encoded = next.encode();
                ok = prefs.edit().putString(Controls.PREF, encoded).commit()
                        && encoded.equals(prefs.getString(Controls.PREF, null));
            } catch (RuntimeException failed) { ok = false; }
            boolean acknowledged = ok;
            main.post(() -> {
                if (remote != prefs || token != revision) { callback.accept(false); return; }
                if (acknowledged) order = next;
                else {
                    uncertain = true;
                    remote = null;
                    error = "order";
                }
                busy = false;
                notifyUi();
                callback.accept(acknowledged);
            });
        });
    }
}
