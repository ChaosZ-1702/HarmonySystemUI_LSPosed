package io.github.chaosz.harmonysystemui;

import android.view.View;
import android.widget.Switch;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Settings;
import io.github.chaosz.harmonysystemui.core.Settings.Part;
import io.github.libxposed.service.LocalSettingsHarness;
import io.github.libxposed.service.XposedService;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Actual settings controls and pinned service library, synthetic preferences and binder peer. */
public final class CompanionLab {
    private static final String STAMP="3".repeat(64);
    private final java.util.concurrent.ExecutorService io = Executors.newSingleThreadExecutor();
    private final Companion client = new Companion(STAMP,io);
    private final Consumer<Runnable> ui;
    private final BiConsumer<Boolean,String> test;
    private final SettingsActivity activity;
    private final LocalSettingsHarness peer = new LocalSettingsHarness();

    public CompanionLab(SettingsActivity activity,Consumer<Runnable> ui,BiConsumer<Boolean,String> test) {
        this.activity=activity;
        this.ui=ui;
        this.test=test;
    }

    private void drain() throws Exception {
        ui.accept(() -> {});
        io.submit(() -> {}).get(5,TimeUnit.SECONDS);
        ui.accept(() -> {});
    }

    private void check(boolean ok,String label) { test.accept(ok,"settings / "+label); }

    private Field field(String name) throws Exception {
        Field f=SettingsActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    @SuppressWarnings("unchecked")
    public void run() throws Exception {
        Field app = field("app");
        Companion original = (Companion)app.get(activity);
        Switch master = (Switch)field("master").get(activity);
        var toggles = (Map<Part,Switch>)field("parts").get(activity);
        var reset = (View)field("reset").get(activity);
        Runnable update = (Runnable)field("render").get(activity);
        ui.accept(() -> {
            original.unlisten(update);
            try { app.set(activity,client); } catch (Exception e) { throw new AssertionError(e); }
            client.listen(update);
            client.checked = true;
            client.recognized = true;
        });
        try {
            XposedService first = peer.service();
            client.onServiceBind(first);
            drain();
            check(client.writable() && client.load==Companion.Load.CURRENT && peer.reads==1 && peer.writes==0,
                    "current framework target");
            ui.accept(() -> {
                check(master.isEnabled() && !master.isChecked() && !toggles.get(Part.STATUS).isEnabled(),"default off");
                master.performClick();
                check(!master.isChecked() && client.busy,"optimistic tick suppressed");
            });
            drain();
            check(client.settings.master && !client.settings.active() && peer.writes==1,"observer first");
            for (Part part:Part.values()) {
                ui.accept(() -> {
                    Switch toggle=toggles.get(part);
                    check(toggle.isEnabled() && !toggle.isChecked(),"initial switch");
                    // A dragged thumb sets checked without calling performClick.
                    if (part==Part.NOTICE) toggle.setChecked(true);
                    else toggle.performClick();
                    check(!toggle.isChecked() && client.busy,"pending write");
                });
                drain();
                check(client.settings.enabled(part) && Settings.forBuild(peer.values,STAMP).enabled(part),
                        "confirmed "+part);
                ui.accept(() -> check(toggles.get(part).isChecked(),"accepted switch"));
            }
            check(peer.writes==5 && peer.values.size()==7,"one commit per action");
            for (int n=3;n>=-2;--n) {
                peer.state=n;
                ui.accept(client::refresh);
                drain();
                check(client.load==switch(n) {
                    case 0 -> Companion.Load.CURRENT;
                    case 1 -> Companion.Load.STALE;
                    case 2 -> Companion.Load.RELOADING;
                    case 3 -> Companion.Load.FAILED;
                    case -1 -> Companion.Load.NOT_LISTED;
                    default -> Companion.Load.UNKNOWN;
                },"loading information "+n);
                boolean ready = n == 0 || n == -1;
                check(client.writable() == ready && master.isEnabled() && reset.isEnabled()
                        && toggles.get(Part.PULL).isEnabled() == ready,"load gate "+n);
                if (!ready) {
                    ui.accept(() -> {
                        client.change(Part.STATUS,false);
                        client.saveOrder(Controls.DEFAULT,ok -> check(!ok,"order paused"));
                    });
                    drain();
                    check(!client.busy && peer.writes==5,"blocked state is read-only");
                }
            }
            peer.state=0;
            var order=Controls.DEFAULT.system(!Controls.DEFAULT.nativeOrder());
            AtomicReference<Boolean> saved=new AtomicReference<>();
            ui.accept(client::refresh);
            drain();
            peer.state=1;
            ui.accept(() -> client.change(Part.PULL,false));
            drain();
            check(!client.busy && !client.writable() && client.load==Companion.Load.STALE
                    && peer.writes==5 && client.connected(),"stale after render");
            peer.state=0;
            ui.accept(client::refresh);
            drain();
            peer.state=3;
            ui.accept(() -> client.saveOrder(order,saved::set));
            drain();
            check(Boolean.FALSE.equals(saved.get()) && client.load==Companion.Load.FAILED
                    && peer.writes==5 && client.connected(),"failed while editing");
            saved.set(null);
            peer.state=0;
            ui.accept(client::refresh);
            drain();
            ui.accept(() -> client.saveOrder(order,saved::set));
            drain();
            check(Boolean.TRUE.equals(saved.get()) && order.equals(Controls.Order.read(peer.values.get(Controls.PREF))),
                    "versioned control order");
            peer.scoped=false;
            ui.accept(() -> client.change(Part.NOTICE,false));
            drain();
            check(!client.writable() && client.connected() && peer.writes==6,"scope lost, rollback available");
            ui.accept(reset::performClick);
            drain();
            check(!client.settings.master && !peer.values.containsKey(Settings.BUILD)
                    && peer.values.containsKey(Controls.PREF) && peer.writes==7,"rollback preserves order");
            peer.scoped=true;
            peer.api=101;
            peer.values.put(Settings.MASTER,true);
            peer.values.put(Settings.REVISION,11L);
            peer.values.put(Settings.BUILD,"4".repeat(64));
            int initial=peer.queries;
            XposedService second=peer.service();
            client.onServiceBind(second);
            client.onServiceDied(first);
            drain();
            check(!client.writable() && client.previousBuild && client.connected() && initial==peer.queries,
                    "API 101 old version, stale death ignored");
            ui.accept(reset::performClick);
            drain();
            check(client.writable() && !client.previousBuild && peer.writes==8,"fresh activation needed");
            peer.failWrite=true;
            ui.accept(master::performClick);
            drain();
            check(client.error!=null && !client.connected() && !client.settings.master && peer.writes==9
                    && !Settings.read(peer.values).master,"commit rejection");
            ui.accept(client::refresh);
            drain();
            check(client.error!=null && !client.writable() && peer.writes==9,"reject failed editor cache");
            peer.failWrite=false;
            peer.features=1;
            int reads=peer.reads;
            client.onServiceBind(peer.service());
            drain();
            check(!client.writable() && !client.connected() && !client.capabilities && peer.reads==reads,"remote absent");
            peer.features=2;
            client.onServiceBind(peer.service());
            drain();
            check(!client.writable() && client.connected() && !client.capabilities,"system support absent");
            peer.features=3;
            peer.failedRead=true;
            XposedService third=peer.service();
            client.onServiceBind(third);
            drain();
            check(client.error!=null && !client.writable(),"read failure");
            peer.failedRead=false;
            ui.accept(client::refresh);
            drain();
            check(client.writable() && !client.settings.master && client.order.equals(order),"reconnect");
            peer.failWrite=true;
            saved.set(null);
            ui.accept(() -> client.saveOrder(Controls.DEFAULT,saved::set));
            drain();
            check(Boolean.FALSE.equals(saved.get()) && !client.connected() && client.order.equals(order)
                    && peer.writes==10,"order failed");
            client.onServiceDied(third);
            drain();
            check(!client.writable() && client.order.equals(Controls.DEFAULT),"disconnect clears order");
            peer.failWrite=false;
            peer.api=102;
            peer.state=2;
            peer.values.put(Settings.MASTER,true);
            peer.values.put(Settings.REVISION,12L);
            peer.values.put(Settings.BUILD,STAMP);
            client.onServiceBind(peer.service());
            drain();
            check(!client.writable() && client.settings.master && master.isEnabled(),"rollback during reload");
            ui.accept(master::performClick);
            drain();
            check(peer.writes==11 && !client.settings.master && !master.isEnabled()
                    && !Settings.read(peer.values).master,"reload cannot reactivate");
        } finally {
            ui.accept(() -> {
                client.unlisten(update);
                try { app.set(activity,original); } catch (Exception e) { throw new AssertionError(e); }
                original.listen(update);
                update.run();
            });
            io.shutdownNow();
        }
    }
}
