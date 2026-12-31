package io.github.chaosz.harmonysystemui.host;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.UserManager;
import android.view.View;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Safety;
import io.github.chaosz.harmonysystemui.core.Settings;
import io.github.chaosz.harmonysystemui.core.Settings.Part;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** Process lifetime coordination. Attached views may be on different SystemUI loopers. */
final class HostRuntime implements Anchor.Owner {
    private final ModuleEntry module;
    private final String build;
    private final AtomicBoolean started = new AtomicBoolean();
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "HarmonyUI-Configuration");
        t.setDaemon(true);
        return t;
    });
    private final Safety.Session session = new Safety.Session();
    private final Set<Part> missing = ConcurrentHashMap.newKeySet();
    private final Set<Part> failed = ConcurrentHashMap.newKeySet();
    private final Set<Surface> observed = ConcurrentHashMap.newKeySet();
    private final WeakHashMap<View, WeakReference<Anchor>> roots = new WeakHashMap<>();
    private final AtomicLong requests = new AtomicLong();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = this::changed;
    private Application app;
    private BroadcastReceiver receiver;
    private AccessibilityWatch accessibility;
    private volatile boolean verified, retired;
    private volatile SharedPreferences remote;
    private volatile Controls.Order controlOrder = Controls.DEFAULT;
    private BootGuard guard;
    GroupBridge groups;
    NoticeSwipe noticeSwipe;
    private long lastActivation;
    final ControlMotion controlMotion = new ControlMotion();

    HostRuntime(ModuleEntry module, String build) {
        this.module = module;
        this.build = build;
    }

    Context context() { return app; }

    void start(Application application) {
        if (!started.compareAndSet(false, true)) return;
        app = application;
        worker.execute(() -> {
            try {
                if (!Target.matches(application) || !build.equals(Target.currentBuild())) {
                    module.diagnostic("unsupported-systemui", null);
                    retire();
                    return;
                }
                guard = new BootGuard(application);
                io.github.chaosz.harmonysystemui.ui.Glyphs.load(module.getModuleApplicationInfo().sourceDir);
                main.post(this::watch);
            } catch (Throwable e) { module.diagnostic("inactive", e); retire(); }
        });
    }

    private void watch() {
        if (retired || verified) return;
        try {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_UNLOCKED);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            filter.addAction("android.intent.action.USER_SWITCHED");
            filter.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
            receiver = new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) {
                    if (retired) return;
                    try {
                        String action = intent.getAction();
                        environment(Intent.ACTION_SCREEN_OFF.equals(action));
                        if (Intent.ACTION_USER_UNLOCKED.equals(action)
                                || Intent.ACTION_USER_PRESENT.equals(action)
                                || "android.intent.action.USER_SWITCHED".equals(action)) reload();
                    } catch (Throwable e) {
                        // Even an outstanding preference retry must not activate an unknown user.
                        session.environment(false, false);
                        revoke("environment", e);
                    }
                }
            };
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            environment(false);
            verified = true;
            module.diagnostic("verified-17.0.0.1", null);
            reload();
        } catch (Throwable e) { module.diagnostic("watch", e); retire(); }
    }

    private void environment(boolean forceOff) {
        UserManager user = app.getSystemService(UserManager.class);
        boolean owner = user != null && user.isSystemUser() && user.isUserForeground();
        PowerManager power = app.getSystemService(PowerManager.class);
        session.environment(!forceOff && power != null && power.isInteractive(), owner);
        dispatch();
    }

    private void reload() {
        if (!verified || retired) return;
        long ticket = requests.incrementAndGet();
        try { worker.execute(() -> configure(ticket, 0)); }
        catch (java.util.concurrent.RejectedExecutionException e) {
            if (!retired) revoke("scheduler",e);
        }
    }

    private void changed(SharedPreferences source, String key) {
        if (source == remote) reload();
    }

    private void configure(long ticket, int retry) {
        if (retired || ticket != requests.get()) return;
        try {
            SharedPreferences prefs = module.getRemotePreferences(Settings.GROUP);
            if (prefs != remote) {
                SharedPreferences prior = remote;
                remote = null;
                if (prior != null) {
                    try { prior.unregisterOnSharedPreferenceChangeListener(listener); }
                    catch (RuntimeException dead) { module.diagnostic("old-service",dead); }
                }
                remote = prefs;
                try { prefs.registerOnSharedPreferenceChangeListener(listener); }
                catch (Throwable e) { remote = null; throw e; }
            }
            var values = prefs.getAll();
            Settings next = Settings.forBuild(values, build);
            if (!next.master && Settings.read(values).master) module.diagnostic("build-changed", null);
            Controls.Order order = Controls.Order.read(values.get(Controls.PREF));
            if (ticket != requests.get()) return;
            if (next.active() && !guard.enter(next.revision)) {
                revoke("crash-guard", null);
                return;
            }
            if (ticket != requests.get()) return;
            if (next.revision != lastActivation) {
                failed.clear();
                lastActivation = next.revision;
            }
            if (order.equals(controlOrder) && session.same(next)) return;
            controlOrder = order;
            session.reset(next);
            dispatch();
            module.diagnostic(next.active() ? "active" : "observe-only", null);
        } catch (Throwable e) {
            if (ticket != requests.get()) return;
            revoke("preferences", e);
            if (retry < 2) worker.schedule(() -> configure(ticket, retry + 1), 2L << retry, TimeUnit.SECONDS);
        }
    }

    private void revoke(String code, Throwable e) {
        session.revoke();
        module.diagnostic(code, e);
        dispatch();
    }

    void attach(Surface surface, View view) {
        if (!view.isAttachedToWindow() || view.getDisplay() == null || view.getDisplay().getDisplayId() != 0) return;
        Anchor next;
        synchronized (roots) {
            if (retired || missing.contains(surface.part)) return;
            WeakReference<Anchor> previous = roots.get(view);
            if (previous != null && previous.get() != null) return;
            next = new Anchor(this, surface, view);
            roots.put(view, new WeakReference<>(next));
        }
        if (observed.add(surface)) {
            module.diagnostic("attached-" + surface, null);
            // One coarse geometry sample per system container, never a notification or its child.
            if (surface.part != Part.NOTICE || surface == Surface.LIST) {
                long attached = android.os.SystemClock.uptimeMillis();
                view.post(() -> {
                    try {
                        if (retired || !view.isAttachedToWindow()) return;
                        module.diagnostic("layout-" + surface + "-" + view.getWidth() + "x" + view.getHeight()
                                + "-t" + (android.os.SystemClock.uptimeMillis()-attached),null);
                    } catch (Throwable e) { module.diagnostic("layout-sample",e); }
                });
            }
        }
        next.open();
    }

    void statusTouch(View phone, android.view.MotionEvent event, boolean handled) {
        if (!allows(Part.STATUS)) return;
        Object root = Names.get(phone, "mBarView");
        if (root == null) return;
        Anchor owner;
        synchronized (roots) {
            WeakReference<Anchor> link = roots.get(root);
            owner = link == null ? null : link.get();
        }
        if (owner != null) owner.statusTouch(phone, event, handled);
    }

    // Even when a preference change is waiting for the UI thread, return borrowed views first.
    Object releaseGrid(Object root,Object argument) {
        Anchor owner;
        synchronized (roots) {
            WeakReference<Anchor> link = roots.get(root);
            owner = link == null ? null : link.get();
        }
        return owner == null ? argument : owner.releaseGrid(argument);
    }

    void pointer(View root, boolean down) {
        Anchor owner;
        synchronized (roots) {
            WeakReference<Anchor> link = roots.get(root);
            owner = link == null ? null : link.get();
        }
        if (owner != null) owner.pointer(down);
    }

    @Override public void forget(View view) { synchronized (roots) { roots.remove(view); } }

    @Override public Binding create(Surface surface, View root) { return Ports.create(surface, root, controlOrder); }

    private boolean anyActive() {
        for (Part part : Part.values()) if (allows(part)) return true;
        return false;
    }

    private void accessibilityChanged() {
        if (!anyActive()) return;
        try { controlMotion.release(); }
        catch (Throwable e) { module.diagnostic("control-motion-release", e); }
        session.refresh();
        dispatch();
    }

    private void syncAccessibility() {
        try {
            if (allows(Part.CONTROL)) controlMotion.refresh(token());
            else controlMotion.release();
        } catch (Throwable e) { module.diagnostic("control-motion-release", e); }
        if (!anyActive()) {
            if (accessibility != null) accessibility.close();
            accessibility = null;
            return;
        }
        if (accessibility != null) return;
        try {
            accessibility = new AccessibilityWatch(app, main, this::accessibilityChanged,
                    e -> revoke("display-settings", e));
            accessibility.open();
        } catch (Throwable error) { revoke("display-settings", error); }
    }

    private void dispatch() {
        main.post(this::syncAccessibility);
        if (!allows(Part.NOTICE)) {
            if (groups != null) groups.release();
            if (noticeSwipe != null) noticeSwipe.revoke();
        }
        ArrayList<Anchor> copy = new ArrayList<>();
        synchronized (roots) {
            for (WeakReference<Anchor> ref : roots.values()) {
                Anchor anchor = ref.get();
                if (anchor != null) copy.add(anchor);
            }
        }
        long token = session.generation();
        for (Anchor anchor : copy) anchor.post(token);
    }

    @Override public boolean allows(Part part) {
        return verified && !retired && session.allows(part) && !missing.contains(part) && !failed.contains(part);
    }

    @Override public long token() { return session.generation(); }

    /** A failed identity or startup check is terminal for this process. Drop early attachments too. */
    synchronized void retire() {
        if (retired) return;
        retired = true;
        verified = false;
        requests.incrementAndGet();
        session.revoke();
        main.post(() -> {
            syncAccessibility();
            if (receiver != null) {
                try { app.unregisterReceiver(receiver); } catch (RuntimeException ignored) { }
                receiver = null;
            }
            if (groups != null) groups.release();
            if (noticeSwipe != null) noticeSwipe.revoke();
        });
        synchronized (roots) {
            for (WeakReference<Anchor> ref : roots.values()) {
                Anchor anchor = ref.get();
                if (anchor != null) anchor.retire();
            }
            roots.clear();
        }
        worker.execute(() -> {
            SharedPreferences prefs = remote;
            remote = null;
            if (prefs != null) {
                try { prefs.unregisterOnSharedPreferenceChangeListener(listener); }
                catch (RuntimeException ignored) { }
            }
        });
        worker.shutdown();
    }

    void unavailable(Part part, Throwable failure) {
        missing.add(part);
        module.diagnostic("signature-" + part, failure);
    }

    @Override public void failed(Part part, Throwable failure) {
        if (failed.add(part)) {
            module.diagnostic("restore-" + part, failure);
            dispatch();
        }
    }
}
