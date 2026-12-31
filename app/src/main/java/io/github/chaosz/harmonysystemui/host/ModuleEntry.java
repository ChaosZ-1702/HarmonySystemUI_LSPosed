package io.github.chaosz.harmonysystemui.host;

import android.app.Application;
import android.os.Build;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import io.github.chaosz.harmonysystemui.core.Compatibility;
import io.github.chaosz.harmonysystemui.core.Settings.Part;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/** Modern libxposed entry. No framework or application process other than SystemUI is hooked. */
public final class ModuleEntry extends XposedModule {
    private String process;
    private final AtomicBoolean installed = new AtomicBoolean();

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        if (!param.isSystemServer()) process = param.getProcessName();
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        try {
            if (!Compatibility.target(param.getPackageName(), process, param.isFirstPackage(),
                    Build.VERSION.SDK_INT, Build.MODEL)) return;
            String stamp = Target.currentBuild();
            if (stamp.isEmpty() || !installed.compareAndSet(false, true)) return;
            install(param.getClassLoader(), new HostRuntime(this, stamp));
        } catch (Throwable error) { diagnostic("startup", error); }
    }

    void install(ClassLoader loader, HostRuntime runtime) {
        try {
            Method create = declared(loader, "com.android.systemui.HwSystemUIApplication",
                    "onCreate", Application.class);
            after(create, chain -> runtime.start((Application) chain.getThisObject()));
        } catch (Throwable missing) {
            diagnostic("application-signature", missing);
            return;
        }

        for (Surface surface : Surface.values()) {
            try {
                // This specific variant has no attachment override. attach() deduplicates relayouts.
                Method attach = surface==Surface.DYNAMIC_CAPSULE
                        ? declared(loader,surface.host,"onLayout",View.class,boolean.class,
                                int.class,int.class,int.class,int.class)
                        : declared(loader, surface.host, "onAttachedToWindow", View.class);
                after(attach, chain -> runtime.attach(surface, (View) chain.getThisObject()));
            } catch (Throwable error) {
                runtime.unavailable(surface.part, error);
            }
        }
        observeMobile(loader);
        try {
            Class<?> phone = Class.forName(ClockMode.PHONE, false, loader);
            Method touch = signature(phone, "onTouchEvent", boolean.class, MotionEvent.class);
            hook(touch).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    runtime.statusTouch((View) chain.getThisObject(), (MotionEvent) chain.getArg(0),
                            Boolean.TRUE.equals(result));
                } catch (Throwable e) { runtime.failed(Part.STATUS, e); }
                return result;
            });
        } catch (Throwable missing) { diagnostic("clock-native", missing); }
        try {
            Class<?> icons = Class.forName(BarBudget.HOST, false, loader);
            Class<?> base = Class.forName("com.android.systemui.statusbar.phone.NotificationIconContainer",
                    false, loader);
            Method measure = signature(icons, "onMeasure", void.class, int.class, int.class);
            Method dot = signature(icons, "getDotIconWidth", int.class);
            Method translate = signature(base, "calculateIconXTranslations", void.class);
            Before limit = chain -> BarBudget.enter((ViewGroup) chain.getThisObject());
            during(measure, runtime, Part.STATUS, limit);
            during(dot, runtime, Part.STATUS, limit);
            during(translate, runtime, Part.STATUS, limit);
        } catch (Throwable error) { runtime.unavailable(Part.STATUS, error); }
        try {
            installGroups(loader,runtime);
            installNoticeSwipe(loader,runtime);
            installNoticeOrder(loader,runtime);
            installBanner(loader,runtime);
        } catch (Throwable error) {
            runtime.unavailable(Part.NOTICE, error);
        }
        try {
            Class<?> grid = Class.forName(Surface.GRID.host,false,loader);
            installGrid(loader,grid,runtime);
            for (String name : new String[]{"onInterceptTouchEvent","onTouchEvent"}) {
                after(signature(grid,name,boolean.class,MotionEvent.class), c -> {
                    // mIsActionDownInCard is the target of the LAST down, not current pointer state.
                    if (!runtime.allows(Part.CONTROL)) return;
                    int a = ((MotionEvent) c.getArg(0)).getActionMasked();
                    if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL)
                        runtime.pointer((View)c.getThisObject(), a == MotionEvent.ACTION_DOWN);
                });
            }
        } catch (Throwable error) { runtime.unavailable(Part.CONTROL, error); }
        try {
            after(declared(loader, ControlMotion.HOST, "buildAnimator", Object.class), chain -> {
                long generation = runtime.token();
                if (!runtime.allows(Part.CONTROL)) return;
                try { runtime.controlMotion.built(chain.getThisObject(),generation); }
                catch (Throwable e) { diagnostic("control-motion-native", e); }
            });
        } catch (Throwable error) { diagnostic("control-motion-unavailable", error); }
        try {
            // The only callers of setTouchArea(FFF) are both in initDownStates. Observe the
            // enclosing method so that the device, pointer stream and doze flag are available.
            declared(loader, "com.android.systemui.statusbar.phone.HnPanelViewControllerImpl",
                    "setTouchArea", Object.class, float.class, float.class, float.class);
            installGestures(loader, runtime);
        } catch (Throwable error) {
            runtime.unavailable(Part.PULL, error);
        }
    }

    private void installGestures(ClassLoader loader, HostRuntime runtime) throws ReflectiveOperationException {
        String prefix = "com.android.systemui.statusbar.phone.";
        Class<?> swipe = Class.forName(prefix + "HnSwipeSwitchControllerImpl", false, loader);
        Class<?> panel = Class.forName(prefix + "PanelView", false, loader);
        Class<?> notification = Class.forName(prefix + "NotificationPanelView", false, loader);
        Method intercept = signature(swipe, "onInterceptTouchEvent", boolean.class, MotionEvent.class);
        Method touch = signature(swipe, "onTouch", boolean.class, View.class, MotionEvent.class);
        Method parameter = signature(swipe, "getParams", float.class, String.class);
        Method cancel = signature(swipe,"cancelSwipe",void.class,float.class);
        Method down = signature(notification,"initDownStates",void.class,MotionEvent.class);
        Method speed = signature(panel,"isVelocityToExpand",boolean.class);
        Method end = signature(panel, "endMotionEvent", void.class,
                MotionEvent.class, float.class, float.class, boolean.class);
        Method fling = signature(notification, "flingExpands", boolean.class,
                float.class, float.class, float.class, float.class);
        GestureWindow gestures = new GestureWindow(runtime::token);
        for (String callback : new String[]{"DesktopDropDownGestureService$1$$ExternalSyntheticLambda3",
                "DesktopDropDownGestureService$$ExternalSyntheticLambda0"}) {
            Class<?> delivery=Class.forName(prefix+callback,false,loader);
            during(signature(delivery,"run",void.class),runtime,c -> gestures.launcher());
        }
        after(down,c -> {
            if (!runtime.allows(Part.PULL)) return;
            try { gestures.down((View)c.getThisObject(),(MotionEvent)c.getArg(0)); }
            catch (Throwable error) { runtime.failed(Part.PULL,error); }
        });
        after(intercept, c -> {
            if (runtime.allows(Part.PULL)) gestures.observe(c.getThisObject(), (MotionEvent) c.getArg(0));
        });
        hook(parameter).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(c -> {
            Object result = c.proceed();
            return gestures.parameter(c.getThisObject(), c.getArg(0), (float) result);
        });
        hook(fling).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(c -> {
            boolean result = (boolean) c.proceed();
            return gestures.expands(c.getThisObject(), (float) c.getArg(0), (float) c.getArg(1), result);
        });
        hook(speed).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(c -> {
            boolean result = (boolean)c.proceed();
            return gestures.switchPanel(c.getThisObject(),result);
        });
        during(cancel,runtime,c -> gestures.rebound(c.getThisObject()));
        during(touch, runtime, c -> gestures.motion(c.getThisObject(), (MotionEvent) c.getArg(1)));
        try {
            Method tracking=signature(swipe,"tracking",void.class,Class.forName(PanelTrack.SET,false,loader),
                    float.class,float.class,boolean.class);
            hook(tracking).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(c -> {
                Object[] args=null;
                if (runtime.allows(Part.PULL)) {
                    try {
                        args=gestures.tracking(c.getThisObject(),c.getArg(0),(float)c.getArg(1),
                                (float)c.getArg(2),(boolean)c.getArg(3));
                    } catch (Throwable e) { runtime.failed(Part.PULL,e); }
                }
                return args==null ? c.proceed() : c.proceed(args);
            });
        } catch (Throwable unavailable) { diagnostic("tracking-native",unavailable); }
        during(end, runtime, c -> notification.isInstance(c.getThisObject())
                ? gestures.vertical((View) c.getThisObject(), (MotionEvent) c.getArg(0),
                (float) c.getArg(2), (boolean) c.getArg(3)) : null);
    }

    private void installBanner(ClassLoader loader, HostRuntime runtime) throws ReflectiveOperationException {
        Class<?> panel=Class.forName("com.android.systemui.statusbar.phone.PanelView",false,loader);
        Class<?> scene=Class.forName(BannerWindow.TOUCH,false,loader);
        Class<?> helper=Class.forName(BannerWindow.HELPER,false,loader);
        Method panelTouch=signature(panel,"onTouchEvent",boolean.class,MotionEvent.class);
        Method sceneTouch=signature(scene,"onTouchEvent",boolean.class,MotionEvent.class);
        Method up=signature(helper,"setHandleFling",void.class,MotionEvent.class,float.class);
        Method hide=signature(helper,"isCollapseGesture",boolean.class);
        var window=new BannerWindow();
        Before touch=c -> window.dispatch(c.getThisObject(),(MotionEvent)c.getArg(0));
        during(panelTouch,runtime,Part.NOTICE,touch);
        during(sceneTouch,runtime,Part.NOTICE,touch);
        notice(up,runtime,(c,result) -> {
            window.release(c.getThisObject(),(MotionEvent)c.getArg(0),(float)c.getArg(1));
            return result;
        });
        notice(hide,runtime,(c,result) -> window.collapse(c.getThisObject(),(boolean)result));
    }

    private void installNoticeOrder(ClassLoader loader, HostRuntime runtime) throws ReflectiveOperationException {
        Method build=signature(Class.forName(NoticeOrder.BUILD,false,loader),"run",void.class);
        Method compare=signature(Class.forName(NoticeOrder.SORT,false,loader),"compare",int.class,Object.class,Object.class);
        NoticeOrder order = new NoticeOrder(e -> runtime.failed(Part.NOTICE,e));
        during(build,runtime,Part.NOTICE,c -> order.begin(c.getThisObject(),runtime.context()));
        hook(compare).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(c -> {
            int original = (int)c.proceed();
            return order.compare(c.getThisObject(),c.getArg(0),c.getArg(1),original);
        });
    }

    private void installNoticeSwipe(ClassLoader loader, HostRuntime runtime) throws ReflectiveOperationException {
        Class<?> row = Class.forName(NoticeRow.ROW,false,loader);
        Class<?> widget = Class.forName(NoticeRow.SWIPE,false,loader);
        Method dispatch = signature(row,"dispatchTouchEvent",boolean.class,MotionEvent.class);
        Method update = signature(row,"onNotificationUpdated",void.class);
        Method release = signature(widget,"processHandRelease",void.class,float.class,float.class,boolean.class);
        Method slide = signature(widget,"expandEmptyBottomViewSurface",void.class);
        NoticeSwipe swipe = new NoticeSwipe(() -> runtime.allows(Part.NOTICE),runtime::token,
                e -> runtime.failed(Part.NOTICE,e));
        runtime.noticeSwipe = swipe;
        during(dispatch,runtime,Part.NOTICE,c -> swipe.event((View)c.getThisObject(),(MotionEvent)c.getArg(0)));
        during(release,runtime,Part.NOTICE,c -> swipe.menu((View)c.getThisObject()));
        notice(update,runtime,(c,result) -> { swipe.updated((View)c.getThisObject()); return result; });
        hook(slide).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(c -> {
            if (swipe.intercept((View)c.getThisObject())) return null;
            return c.proceed();
        });
    }

    private void installGroups(ClassLoader loader, HostRuntime runtime) throws ReflectiveOperationException {
        Class<?> coord = Class.forName(GroupBridge.COORD,false,loader);
        Class<?> item = Class.forName(GroupBridge.ENTRY,false,loader);
        Class<?> pipe = Class.forName(GroupBridge.PIPELINE,false,loader);
        Class<?> row = Class.forName(Surface.ROW.host,false,loader);
        Class<?> base = Class.forName(GroupBridge.BASE,false,loader);
        Class<?> box = Class.forName(NoticeRow.CHILDREN,false,loader);
        Method attach = signature(coord,"attach",void.class,pipe);
        Method prepare = signature(coord,"inflateRequiredGroupViews",void.class,item);
        Method expand = signature(row,"setChildrenExpanded",void.class,boolean.class);
        Method allowed = signature(base,"getMaxAllowedVisibleChildren",int.class,boolean.class);
        Method count = signature(base,"getMaxAllowedVisibleChildren",int.class);
        Method max = signature(base,"getMaxContentHeight",int.class);
        Method measure = signature(box,"onMeasure",void.class,int.class,int.class);
        Method layout = signature(box,"onLayout",void.class,boolean.class,int.class,int.class,int.class,int.class);
        GroupBridge groups = new GroupBridge(e -> runtime.failed(Part.NOTICE,e));
        runtime.groups = groups;
        after(attach, c -> groups.capture(c.getThisObject()));
        during(prepare,runtime,Part.NOTICE,c -> groups.prepare(c.getThisObject(),c.getArg(0)));
        notice(expand, runtime, (c,result) -> { groups.expansion((View)c.getThisObject()); return result; });
        notice(allowed,runtime,(c,result) -> groups.visible((ViewGroup)c.getThisObject(),
                (boolean)c.getArg(0),(int)result));
        notice(count,runtime,(c,result) -> groups.visible((ViewGroup)c.getThisObject(),false,(int)result));
        notice(max,runtime,(c,result) -> groups.maxHeight((ViewGroup)c.getThisObject(), (int)result));
        notice(measure,runtime,(c,result) -> {
            groups.measure((ViewGroup)c.getThisObject(),(int)c.getArg(0),(int)c.getArg(1));
            return result;
        });
        notice(layout,runtime,(c,result) -> { groups.layout((ViewGroup)c.getThisObject()); return result; });
        try {
            Class<?> node=Class.forName(GroupPages.NODE,false,loader);
            Class<?> builder=Class.forName(GroupPages.BUILDER,false,loader);
            Class<?> source=Class.forName(GroupPages.ITEM,false,loader);
            Method render=signature(builder,"buildNotifNode",node,node,source,java.util.Set.class);
            Method margin=signature(base,"getTopPaddingByState",int.class);
            notice(render,runtime,(c,result) -> { groups.render(c.getArg(1),result); return result; });
            notice(margin,runtime,(c,result) -> groups.topPadding((ViewGroup)c.getThisObject(),(int)result));
            groups.enablePages();
        } catch (Throwable missing) { diagnostic("group-pages-native",missing); }
    }

    private void installGrid(ClassLoader loader,Class<?> grid,HostRuntime runtime)
            throws ReflectiveOperationException {
        Class<?> page = Class.forName(PanelTiles.VIEWS+"GridTilesResult",false,loader);
        Class<?> fragment = Class.forName(PanelTiles.FRAGMENT,false,loader);
        Class<?> listener = Class.forName("com.android.systemui.controllercenter.HnControlCenterContainer$editStateListener$1",false,loader);
        Class<?> state = Class.forName("com.android.systemui.controllercenter.repository.EditState",false,loader);
        for (String name : new String[]{"clearAllChildViews","resetGridTilesResult","onDetachedFromWindow"})
            beforeGrid(signature(grid,name,void.class),runtime,null,false);
        for (String name : new String[]{"addChildViews","removeChildViews"})
            beforeGrid(signature(grid,name,void.class,java.util.List.class),runtime,null,false);
        beforeGrid(signature(grid,"onConfigurationChanged",void.class,android.content.res.Configuration.class),
                runtime,null,false);
        beforeGrid(signature(grid,"updateGridResult",void.class,page),runtime,null,true);
        beforeGrid(signature(listener,"onStateChanged",void.class,state),runtime,"this$0",false);
        beforeGrid(signature(fragment,"onDestroyView",void.class),runtime,"controlCenterContainer",false);
        beforeGrid(signature(fragment,"setListening",void.class,boolean.class),runtime,"controlCenterContainer",false);
    }

    private void beforeGrid(Method method,HostRuntime runtime,String field,boolean publishes) {
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(c -> {
            Object[] replacement=null;
            try {
                Object receiver=c.getThisObject();
                Object root=field==null ? receiver : Names.get(receiver,field);
                Object argument=publishes ? c.getArg(0) : null;
                Object value=runtime.releaseGrid(root,argument);
                // The label observer can republish container.gridTilesResult itself.
                if (publishes && value!=argument) replacement=new Object[]{value};
            } catch (Throwable failure) { runtime.failed(Part.CONTROL,failure); }
            return replacement==null ? c.proceed() : c.proceed(replacement);
        });
    }

    private interface Result { Object apply(Chain chain,Object result) throws Throwable; }

    private void notice(Method method, HostRuntime runtime, Result refine) {
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(c -> {
            Object result = c.proceed();
            if (!runtime.allows(Part.NOTICE)) return result;
            try { return refine.apply(c,result); }
            catch (Throwable error) { runtime.failed(Part.NOTICE,error); return result; }
        });
    }

    private interface Before { AutoCloseable begin(Chain chain) throws Throwable; }

    private void during(Method method, HostRuntime runtime, Before before) {
        during(method,runtime,Part.PULL,before);
    }

    private void during(Method method, HostRuntime runtime, Part part, Before before) {
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            AutoCloseable window = null;
            if (runtime.allows(part)) {
                try { window = before.begin(chain); }
                catch (Throwable error) { runtime.failed(part, error); }
            }
            try { return chain.proceed(); }
            finally {
                if (window != null) {
                    try { window.close(); }
                    catch (Throwable error) { runtime.failed(part, error); }
                }
            }
        });
    }

    static Method signature(Class<?> owner, String name, Class<?> result, Class<?>... args)
            throws NoSuchMethodException {
        Method method = owner.getDeclaredMethod(name, args);
        if (method.getReturnType() != result || java.lang.reflect.Modifier.isStatic(method.getModifiers()))
            throw new NoSuchMethodException(name);
        return method;
    }

    /** Store weak links only. No subscriber identity or state is read until the bar is allowed. */
    private void observeMobile(ClassLoader loader) {
        try {
            String base = RadioModels.MOBILE;
            Class<?> type = Class.forName(RadioModels.STACK, false, loader);
            Method bind = type.getDeclaredMethod("bind",
                    Class.forName(base + "HnSingleBindableStatusBarComposeIconView", false, loader),
                    Class.forName(base + "viewmodel.HnMobileIconsViewModel", false, loader),
                    Class.forName(base + "viewmodel.HnStackedMobileIconViewModelImpl", false, loader));
            if (!java.lang.reflect.Modifier.isStatic(bind.getModifiers())
                    || !bind.getReturnType().getName().equals(base +
                    "HnSingleBindableStatusBarComposeIconView$Companion$withDefaultBinding$2"))
                throw new NoSuchMethodException("bind");
            after(bind, c -> RadioModels.remember((View) c.getArg(0), c.getArg(2)));
        } catch (Throwable unavailable) { diagnostic("stack-native", unavailable); }
    }

    private static Method declared(ClassLoader loader, String type, String name, Class<?> base,
                                   Class<?>... args) throws ReflectiveOperationException {
        Class<?> owner = Class.forName(type, false, loader);
        Method m = owner.getDeclaredMethod(name, args);
        if (!base.isAssignableFrom(owner) || m.getReturnType() != void.class
                || java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
            throw new NoSuchMethodException(name);
        }
        return m;
    }

    private interface Observer { void completed(Chain chain); }

    private void after(Method method, Observer observer) {
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            // The original is always called exactly once. Preserve its return value and exceptions.
            Object result = chain.proceed();
            try { observer.completed(chain); }
            catch (Throwable error) { diagnostic("observer", error); }
            return result;
        });
    }

    void diagnostic(String phase, Throwable error) {
        // Never interpolate a framework exception message, notification, view dump or intent.
        try {
            String kind = error == null ? "" : " " + error.getClass().getSimpleName();
            log(error == null ? Log.INFO : Log.WARN, "HarmonyUI", phase + kind);
        } catch (Throwable ignored) { /* logging must not affect SystemUI */ }
    }
}
