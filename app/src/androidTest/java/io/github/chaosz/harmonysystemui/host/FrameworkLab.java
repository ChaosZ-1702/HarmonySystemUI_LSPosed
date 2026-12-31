package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import com.android.systemui.statusbar.notification.HwHeadsUpTouchHelperImpl;
import com.android.systemui.statusbar.notification.headsup.HeadsUpTouchHelper;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import io.github.chaosz.harmonysystemui.core.Compatibility;
import io.github.chaosz.harmonysystemui.core.Settings;
import io.github.chaosz.harmonysystemui.core.Settings.Part;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.*;
import io.github.libxposed.api.XposedModuleInterface.*;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/**
 * A test-only libxposed endpoint and declared host signatures. No real process interception.
 * Exercises the actual entry point, after/during wrappers and asynchronous preference listeners.
 */
final class FrameworkLab {
    private static final String STAMP = Compatibility.stamp(Compatibility.RELEASE,
            Compatibility.BUILD_CODE, "synthetic", "test");
    private final ModuleEntry entry = new ModuleEntry();
    private final Map<Method,Hooker> hooks = new HashMap<>();
    private final CopyOnWriteArrayList<String> log = new CopyOnWriteArrayList<>();
    private volatile SharedPreferences channel;
    private volatile boolean offline;
    private final Activity activity;
    private final LabRunner lab;
    private final Application app;
    private final HostRuntime runtime = new HostRuntime(entry, STAMP);
    private StatusLab.Bar bar;
    private GestureLab.Panel panel;
    private volatile int reads;

    FrameworkLab(Activity activity, LabRunner lab) {
        this.activity = activity;
        this.lab = lab;
        app = activity.getApplication();
        entry.attachFramework(proxy(XposedInterface.class,(p,m,args) -> switch (m.getName()) {
            case "getModuleApplicationInfo" -> app.getApplicationInfo();
            case "getRemotePreferences" -> {
                if (offline) throw new IllegalStateException("synthetic outage");
                if (!Settings.GROUP.equals(args[0])) throw new AssertionError("foreign preferences");
                reads++;
                yield channel;
            }
            case "hook" -> builder((Method)args[0]);
            case "log" -> { log.add((String)args[2]); yield null; }
            default -> throw new AssertionError(m);
        }), () -> {});
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler));
    }

    private HookBuilder builder(Method method) {
        return proxy(HookBuilder.class, new InvocationHandler() {
            boolean protectedMode;
            @Override public Object invoke(Object p,Method m,Object[] args) {
                return switch (m.getName()) {
                    case "setExceptionMode" -> {
                        protectedMode = args[0] == ExceptionMode.PROTECTIVE;
                        yield p;
                    }
                    case "intercept" -> {
                        if (!protectedMode || hooks.put(method,(Hooker)args[0]) != null)
                            throw new AssertionError(method);
                        yield null;
                    }
                    default -> throw new AssertionError(m);
                };
            }
        });
    }

    private Object invoke(Object owner,String name,java.util.function.Supplier<Object> next,Object ...args) {
        return invokeWith(owner,name,passed -> next.get(),args);
    }

    Object invokeWith(Object owner,String name,java.util.function.Function<Object[],Object> next,Object ...args) {
        var original = new int[1];
        for (var pair : hooks.entrySet()) {
            Method target = pair.getKey();
            if (!target.getName().equals(name) || target.getParameterCount()!=args.length
                    || !target.getDeclaringClass().isInstance(owner)) continue;
            Chain chain = proxy(Chain.class,(p,m,values) -> switch (m.getName()) {
                case "getThisObject" -> owner;
                case "getExecutable" -> target;
                case "getArg" -> args[(int)values[0]];
                case "proceed" -> {
                    if (++original[0] != 1) throw new AssertionError("double proceed");
                    yield next.apply(values==null || values.length==0 ? args : (Object[])values[0]);
                }
                default -> throw new AssertionError(m);
            });
            try { return pair.getValue().intercept(chain); }
            catch (RuntimeException e) { throw e; }
            catch (Throwable e) { throw new AssertionError(e); }
            finally { lab.check(original[0]==1,"expected one call to "+name); }
        }
        throw new AssertionError("missing: "+name);
    }

    private void await(BooleanSupplier done,String reason) {
        long end = SystemClock.uptimeMillis()+3500;
        do {
            lab.frames();
            if (done.getAsBoolean()) return;
        } while (SystemClock.uptimeMillis() < end);
        throw new AssertionError(reason+" "+log);
    }

    private com.android.systemui.statusbar.phone.HwPhoneStatusBarView phone;
    private com.android.systemui.time.HwStatusBarClock time;

    private void inactivePath() {
        entry.onModuleLoaded(proxy(ModuleLoadedParam.class, (p,m,args) -> switch (m.getName()) {
            case "getProcessName" -> Compatibility.PACKAGE;
            case "isSystemServer" -> false;
            default -> throw new AssertionError(m);
        }));
        entry.onPackageReady(proxy(PackageReadyParam.class, (p,m,args) -> switch (m.getName()) {
            case "getPackageName" -> Compatibility.PACKAGE;
            case "isFirstPackage" -> true;
            default -> throw new AssertionError("unsupported device reached "+m);
        }));
        lab.check(hooks.isEmpty(),"wrong build rejected before installing");
        var unsupported = new HostRuntime(entry, STAMP);
        entry.install(getClass().getClassLoader(),unsupported);
        lab.check(hooks.size()==60 && log.isEmpty(),"complete test contract "+hooks.size()+" "+log);
        lab.ui(() -> {
            var root = phone = new com.android.systemui.statusbar.phone.HwPhoneStatusBarView(activity);
            time = new com.android.systemui.time.HwStatusBarClock(activity);
            time.setSingleLine(true);
            time.setTextSize(10);
            bar = new StatusLab.Bar(activity,time);
            panel = new GestureLab.Panel(activity);
            phone.mBarView=bar;
            phone.mPanel=panel;
            root.addView(panel,MATCH,MATCH);
            root.addView(bar,MATCH,WRAP);
            activity.setContentView(root);
            invoke(bar,"onAttachedToWindow",() -> null);
            invoke(new com.android.systemui.HwSystemUIApplication(),"onCreate",() -> null);
        });
        await(() -> log.contains("unsupported-systemui"), "identity check did not finish");
        lab.frames();
        lab.check(reads==0 && !unsupported.allows(Part.STATUS)
                && ((Map<?,?>)Names.get(unsupported,"roots")).isEmpty(),
                "failed identity releases early attachments without reading settings");
        hooks.clear();
        log.clear();
    }

    private void load() {
        entry.install(getClass().getClassLoader(),runtime);
        lab.check(hooks.size()==60 && log.isEmpty(),"all signatures installed");
        // Direct unit exercise of the post-verification stage on our own process. The public entry
        // and SystemUI APK verification are deliberately still false on this guest.
        lab.ui(() -> {
            try {
                Names.field(HostRuntime.class,"app").set(runtime,app);
                Names.field(HostRuntime.class,"guard").set(runtime,new BootGuard(app));
                var method=HostRuntime.class.getDeclaredMethod("watch");
                method.setAccessible(true);
                method.invoke(runtime);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            for(int i=0;i<3;i++) invoke(bar,"onAttachedToWindow",() -> null);
        });
        await(() -> reads!=0, "observer failed to start");
        lab.check(!runtime.allows(Part.STATUS) && ((Map<?,?>)Names.get(runtime,"roots")).size()==1
                && bar.battery().getTransitionAlpha()==1,"observation only and idempotent attach");
    }

    private void configure(SharedPreferences prefs, String stamp, long activation, Part ...parts) {
        var edit=prefs.edit().clear().putLong(Settings.REVISION,activation)
                .putString(Settings.BUILD,stamp).putBoolean(Settings.MASTER,activation!=0);
        for(Part part:parts) edit.putBoolean(part.key,true);
        lab.check(edit.commit(),"test change persisted");
    }

    private void announce(String action) {
        lab.ui(() -> ((BroadcastReceiver) Names.get(runtime,"receiver")).onReceive(app,new Intent(action)));
        lab.frames();
    }

    private Object watch() { return Names.get(runtime,"accessibility"); }

    // Only matrix.py drives the secure setting on its disposable AVD. No setting API in the app.
    void contrast() {
        inactivePath();
        channel=app.getSharedPreferences("lab_access",Context.MODE_PRIVATE);
        lab.check(channel.edit().clear().commit() && !highContrast(activity),"start at normal contrast");
        HnExpandableNotificationRow[] rows=new HnExpandableNotificationRow[1];
        android.widget.TextView[] bodies=new android.widget.TextView[1];
        try {
            load();
            lab.check(watch()==null,"no display listeners in observation mode");
            lab.ui(() -> {
                rows[0]=new HnExpandableNotificationRow(activity);
                bodies[0]=TemplateLab.compact(activity,lab,rows[0],0);
                phone.addView(rows[0],MATCH,WRAP);
                invoke(rows[0],"onAttachedToWindow",() -> null);
            });
            lab.frames();
            float base=bodies[0].getTextSize();
            configure(channel,STAMP,SystemClock.elapsedRealtimeNanos(),Part.NOTICE,Part.STATUS);
            await(() -> runtime.allows(Part.NOTICE) && watch()!=null && bodies[0].getTextSize()>base,
                    "visible template before display change");
            Object watcher=watch();
            for (boolean high:new boolean[]{true,false}) {
                long token=runtime.token();
                var state=new android.os.Bundle();
                state.putString("harmony_contrast",high?"1":"0");
                lab.sendStatus(1,state);
                await(() -> runtime.token()!=token && highContrast(activity)==high && Names.flag(watcher,"high")==high
                        && (bodies[0].getTextSize()==base)==high,"live display switch "+high);
                lab.frames();
                lab.check(watcher==watch() && bar.battery().getTransitionAlpha()==0
                        && (bodies[0].getTextSize()==base)==high && !activity.isDestroyed(),
                        "refresh in place with a single listener");
            }
            announce(Intent.ACTION_SCREEN_OFF);
            lab.check(watch()==null && !Names.flag(watcher,"active") && bodies[0].getTextSize()==base,
                    "suspend display listeners");
            announce(Intent.ACTION_SCREEN_ON);
            await(() -> watch()!=null && watch()!=watcher && bodies[0].getTextSize()>base,"fresh listener on wake");
        } finally {
            runtime.retire();
            lab.frames();
        }
        lab.check(watch()==null,"release display listeners on shutdown");
    }

    private com.android.systemui.statusbar.phone.HwNotificationIconContainer icons;

    private void clock() {
        for (boolean handled : new boolean[]{false,true,true}) {
            lab.ui(()->{
                int[] xy=new int[2];
                time.getLocationOnScreen(xy);
                long now=android.os.SystemClock.uptimeMillis();
                MotionEvent e=MotionEvent.obtain(now-760,now,MotionEvent.ACTION_DOWN,
                        xy[0]+time.getWidth()/2f,xy[1]+time.getHeight()/2f,0);
                e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                try {
                    lab.check(invoke(phone,"onTouchEvent",()->handled,e).equals(handled),
                            "preserve phone touch result");
                } finally { e.recycle(); }
            });
            lab.frames();
            lab.ui(()->{
                android.graphics.Rect bounds=new android.graphics.Rect();
                boolean visible=time.getGlobalVisibleRect(bounds);
                lab.check(time.feedback==(handled ? time.mShowSeconds ? 1 : 2 : 0),
                        "clock hook handled="+handled+" seconds="+time.mShowSeconds+" feedback="+time.feedback
                        +" scale="+time.getTextScaleX()+" visible="+visible+" bounds="+bounds+" scroll="+time.getScrollX()
                        +" width="+time.getWidth()+" strip="+bar.mSystemIconUnstableArea.getWidth()
                        +" calls="+time.updates+" token="+runtime.token()+" log="+log);
            });
        }
        lab.check(!time.mShowSeconds && time.feedback==2,"clock toggled without persistent setting");
    }

    private void budget() {
        lab.ui(() -> {
            lab.check(icons.mMaxIcons==Integer.MAX_VALUE,"no permanent notification override");
            invoke(icons,"onMeasure",() -> {
                lab.check(icons.mMaxIcons==4,"space for the fifth cell as dot");
                Object dot=invoke(icons,"getDotIconWidth",() -> icons.mMaxIcons);
                lab.check(dot.equals(4) && icons.mMaxIcons==4,"nested measurement");
                return null;
            },0,0);
            lab.check(icons.mMaxIcons==Integer.MAX_VALUE,"restore original ceiling");
            icons.mMaxIcons=2;
            invoke(icons,"calculateIconXTranslations",() -> {
                lab.check(icons.mMaxIcons==2,"lower user ceiling wins");
                return null;
            });
            icons.mMaxIcons=8;
            try {
                invoke(icons,"getDotIconWidth",() -> {
                    lab.check(icons.mMaxIcons==4,"refresh after binder change");
                    throw new IllegalArgumentException();
                });
                throw new AssertionError("missing synthetic exception");
            } catch(IllegalArgumentException ok) {
                lab.check(icons.mMaxIcons==8,"restore after host exception");
            }
            View band=bar.mSystemIconUnstableArea;
            band.getLayoutParams().width=io.github.chaosz.harmonysystemui.ui.Ui.dp(activity,36);
            band.requestLayout();
        });
        lab.frames();
        lab.ui(() -> {
            invoke(icons,"calculateIconXTranslations",() -> {
                lab.check(icons.mMaxIcons==1,"occupied width reduces capacity");
                icons.mMaxIcons=7;
                return null;
            });
            lab.check(icons.mMaxIcons==7,"respect concurrent host change");
            View band=bar.mSystemIconUnstableArea;
            band.getLayoutParams().width=io.github.chaosz.harmonysystemui.ui.Ui.dp(activity,90);
            band.requestLayout();
        });
        lab.frames();
        lab.ui(() -> invoke(icons,"calculateIconXTranslations",() -> {
            lab.check(icons.mMaxIcons==4,"reclaim the space");
            return null;
        }));
    }

    private void nested() {
        panel.mPanelViewControllerEx.mInitialX=30;
        panel.mPanelViewControllerEx.mTouchArea=1;
        MotionEvent down=MotionEvent.obtain(1000,1000,MotionEvent.ACTION_DOWN,30,0,0);
        down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        try {
            invoke(panel,"initDownStates",() -> null,down);
            lab.check(panel.mPanelViewControllerEx.mTouchArea==0,"down hook at x=30 "+log+" panel="+panel.getWidth());
        }
        finally { down.recycle(); }
        panel.mTracking=true;
        MotionEvent e=MotionEvent.obtain(1000,1200,MotionEvent.ACTION_CANCEL,30,420,0);
        e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        try {
            var rejected = new IllegalArgumentException("synthetic rejection");
            try {
                invoke(panel,"endMotionEvent",() -> {
                    Object result=invoke(panel,"flingExpands",() -> true,1300f,0f,30f,420f);
                    lab.check(Boolean.FALSE.equals(result),"cancel has a single owner");
                    throw rejected;
                },e,30f,420f,false);
                throw new AssertionError("host exception swallowed");
            } catch (IllegalArgumentException problem) {
                lab.check(problem==rejected,"original exception identity");
            }
            lab.check(Boolean.TRUE.equals(invoke(panel,"flingExpands",() -> true,1300f,0f,30f,420f)),
                    "release scope closed on exception");
            var swipe=new GestureLab.Swipe(panel);
            swipe.mInitTouchPosX=300;
            invoke(swipe,"onTouch",() -> {
                lab.check(swipe.mInitTouchPosX==30,"temporary cancel position");
                float result=(float)invoke(swipe,"getParams",() -> .3f,"widthProportionThreshold");
                lab.check(result>1,"scoped horizontal cancellation");
                invoke(swipe,"cancelSwipe",() -> {
                    lab.check((float)invoke(swipe,"getParams",() -> .3f,"widthProportionThreshold")>1,"one rebound threshold");
                    lab.check((float)invoke(swipe,"getParams",() -> .3f,"widthProportionThreshold")==.3f,"keep rebound time");
                    return null;
                },0f);
                return false;
            },panel,e);
            lab.check(swipe.mInitTouchPosX==300,"position restored after original call");
        } finally { e.recycle(); }
    }

    private void attempt(Object host, HwHeadsUpTouchHelperImpl helper, float dy, int action,
                         boolean nativeDecision, boolean expected) {
        float end=640+dy*activity.getResources().getDisplayMetrics().density;
        var event=MotionEvent.obtain(10,150,action,50,end,0);
        event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        try {
            boolean original=(boolean)invoke(host,"onTouchEvent",() -> {
                invoke(helper,"setHandleFling",() -> { helper.setHandleFling(event,640); return null; },event,640f);
                for(int i=0;i<2;i++) {
                    Object result=invoke(helper,"isCollapseGesture",() -> nativeDecision);
                    lab.check(Boolean.valueOf(expected).equals(result),
                            "release distance=" + dy + " action=" + action + " result="+result);
                }
                lab.check(Boolean.TRUE.equals(invoke(new HwHeadsUpTouchHelperImpl(),"isCollapseGesture",() -> true)),
                        "other banner ignored");
                return true;
            },event);
            lab.check(original && helper.mEvent==event,"dispatch result and motion untouched");
            lab.check(Boolean.TRUE.equals(invoke(helper,"isCollapseGesture",() -> true)),"no lingering veto");
        } finally { helper.mEvent=null; event.recycle(); }
    }

    private void banners(SharedPreferences settings, long revision) {
        var helper=new HwHeadsUpTouchHelperImpl();
        lab.ui(() -> {
            var row=helper.mPickedChild=new HnExpandableNotificationRow(activity);
            row.mIsHeadsUp=true;
            activity.addContentView(row,new FrameLayout.LayoutParams(660,250));
        });
        lab.frames();
        lab.ui(() -> attempt(new HeadsUpTouchHelper(),helper,-5,MotionEvent.ACTION_UP,true,true));
        configure(settings,STAMP,revision,Part.PULL,Part.STATUS,Part.NOTICE);
        await(() -> runtime.allows(Part.NOTICE),"banner test enabled");
        new LiveLab(activity,lab).framework(this);
        lab.ui(() -> {
            var row=helper.mPickedChild;
            boolean immersive=!row.getRootWindowInsets().isVisible(android.view.WindowInsets.Type.statusBars());
            for(Object host:new Object[]{new HeadsUpTouchHelper(),new GestureLab.Panel(activity)}) {
                int up=MotionEvent.ACTION_UP;
                attempt(host,helper,-5,up,true,false);
                attempt(host,helper,immersive?-10:-40,up,true,false);
                attempt(host,helper,-45,up,true,true);
                attempt(host,helper,-45,up,false,false);
                attempt(host,helper,-55,MotionEvent.ACTION_CANCEL,true,false);
                row.appLock=true;
                attempt(host,helper,-5,up,true,true);
                row.appLock=false;
                row.mEntry.mIsDynamicCard=true;
                attempt(host,helper,-5,up,true,true);
                row.mEntry.mIsDynamicCard=false;
                row.mEntry.mSbn.getNotification().category=android.app.Notification.CATEGORY_CALL;
                attempt(host,helper,-5,up,true,true);
                row.mEntry.mSbn.getNotification().category=null;
                helper.mWasTriggerTransition=true;
                attempt(host,helper,-5,up,true,true);
                helper.mWasTriggerTransition=false;
            }
            ((android.view.ViewGroup)row.getParent()).removeView(row);
        });
        configure(settings,STAMP,revision,Part.PULL,Part.STATUS);
        await(() -> !runtime.allows(Part.NOTICE),"banner test disabled");
    }

    void run() {
        inactivePath();
        SharedPreferences a=app.getSharedPreferences("lab_settings_a",Context.MODE_PRIVATE);
        SharedPreferences b=app.getSharedPreferences("lab_settings_b",Context.MODE_PRIVATE);
        channel=a;
        long revision=SystemClock.elapsedRealtimeNanos();
        lab.check(a.edit().clear().commit() && b.edit().clear().commit(),"empty test sources");
        try {
            load();
            lab.ui(() -> icons=RadioLab.strip(bar));
            configure(a,STAMP,revision,Part.STATUS,Part.PULL);
            await(() -> runtime.allows(Part.STATUS) && bar.battery().getTransitionAlpha()==0,"activate");
            Object watcher=watch();
            lab.check(watcher!=null && Names.flag(watcher,"active"),"watch display during activation");
            lab.check(!runtime.allows(Part.NOTICE) && !runtime.allows(Part.CONTROL),"independent parts");
            clock();
            lab.ui(this::nested);
            lab.ui(() -> new TrackLab(lab,this,panel).run());
            budget();
            configure(a,STAMP,revision,Part.STATUS,Part.PULL,Part.CONTROL);
            await(() -> runtime.allows(Part.CONTROL),"roll animation enabled");
            new ProjectionLab(activity,lab).framework(this);
            var running = new com.android.systemui.animation.HnQSRollUpAnimController[1];
            lab.ui(() -> running[0]=new RollLab(lab,this,panel).run(runtime.controlMotion));
            long current = runtime.token();
            announce(Intent.ACTION_CONFIGURATION_CHANGED);
            await(() -> runtime.token()!=current && runtime.allows(Part.CONTROL)
                    && running[0].mRollMaxTime==680,"new generation restores current movement");
            lab.ui(() -> {
                var active = new com.android.systemui.animation.HnQSRollUpAnimController(panel,true,3);
                invokeWith(active,"buildAnimator",args -> null);
                lab.check(active.mRollMaxTime==("adapted".equals(lab.roll)?314:680),"repeat after configuration");
                running[0]=active;
            });
            configure(a,STAMP,revision,Part.STATUS,Part.PULL);
            await(() -> !runtime.allows(Part.CONTROL) && running[0].mRollMaxTime==680,"disable restores rolling motion");
            banners(a,revision);
            long before=runtime.token();
            a.edit().putInt("ignored",1).apply();
            lab.frames();
            lab.check(runtime.token()==before,"no relayout for duplicate preferences");
            lab.check(watch()==watcher,"single listener across preference writes");
            announce(Intent.ACTION_SCREEN_OFF);
            lab.check(watch()==null && !Names.flag(watcher,"active"),"screen off releases display listeners");
            lab.check(bar.battery().getTransitionAlpha()==1 && !runtime.allows(Part.PULL),"screen off");
            announce(Intent.ACTION_SCREEN_ON);
            lab.check(bar.battery().getTransitionAlpha()==0,"wake and reacquire");
            offline=true;
            a.edit().putInt("ignored",2).apply();
            await(() -> !runtime.allows(Part.STATUS) && bar.battery().getTransitionAlpha()==1,"offline restore");
            lab.check(watch()==null,"suspend listeners after service loss");
            configure(b,STAMP,revision,Part.PULL);
            channel=b;
            offline=false;
            a.edit().putInt("ignored",3).apply();
            await(() -> runtime.allows(Part.PULL) && !runtime.allows(Part.STATUS),"reconnect");
            int count=reads;
            configure(a,STAMP,revision,Part.CONTROL);
            lab.frames();
            lab.check(count==reads && !runtime.allows(Part.CONTROL),"old service unregistered");
            configure(b,"other build",revision,Part.STATUS);
            await(() -> !runtime.allows(Part.PULL) && log.contains("build-changed"),"upgrade");
            configure(b,STAMP,revision,Part.STATUS,Part.PULL);
            await(() -> bar.battery().getTransitionAlpha()==0,"reactivate");
            lab.ui(() -> runtime.failed(Part.STATUS,new IllegalStateException("test detail")));
            await(() -> bar.battery().getTransitionAlpha()==1,"isolated part rollback");
            lab.check(runtime.allows(Part.PULL) && !runtime.allows(Part.STATUS)
                    && log.stream().noneMatch(s -> s.contains("test detail")),"fault identity only");
            for(int i=0;i<10;i++) configure(b,STAMP,revision+1,i%2==0?Part.PULL:Part.STATUS);
            await(() -> runtime.allows(Part.STATUS) && !runtime.allows(Part.PULL)
                    && bar.battery().getTransitionAlpha()==0,"latest activation wins");
            configure(b,STAMP,0);
            await(() -> !runtime.allows(Part.STATUS) && bar.battery().getTransitionAlpha()==1,"master off");
            lab.check(watch()==null,"master off releases display listeners");

            long crash=revision+2;
            var first=new BootGuard(app);
            lab.check(first.enter(crash) && first.enter(crash) && new BootGuard(app).enter(crash)
                    && !new BootGuard(app).enter(crash),"third restart blocked");
            configure(b,STAMP,crash,Part.STATUS);
            await(() -> log.contains("crash-guard"),"boot brake");
            lab.check(!runtime.allows(Part.STATUS),"guard persists across objects");
            configure(b,STAMP,crash+1,Part.STATUS);
            await(() -> runtime.allows(Part.STATUS) && bar.battery().getTransitionAlpha()==0,
                    "explicit new activation");
        } finally {
            runtime.retire();
            lab.frames();
        }
        lab.check(bar.battery().getTransitionAlpha()==1 && Names.get(runtime,"receiver")==null && watch()==null,
                "terminal shutdown leaves host reachable");
        var missing=new HostRuntime(entry,STAMP);
        try {
            hooks.clear();
            entry.install(new ClassLoader(getClass().getClassLoader()) {
                @Override protected Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
                    if (Surface.SLIDER.host.equals(name)) throw new ClassNotFoundException(name);
                    return super.loadClass(name,resolve);
                }
            },missing);
            lab.check(hooks.size()==59 && log.contains("signature-CONTROL ClassNotFoundException"),
                    "missing one signature fences one component");
        } finally { missing.retire(); }
    }
}
