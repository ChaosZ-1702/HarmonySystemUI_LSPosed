package io.github.chaosz.harmonysystemui.host;

import android.view.MotionEvent;
import android.view.InputDevice;
import android.view.View;
import io.github.chaosz.harmonysystemui.core.PanelRules;
import java.lang.reflect.Field;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;

/**
 * Only time, origin, generation, displacement and multi-touch flags cross events, keyed weakly.
 * Thresholds are scoped to the original call stack. Never retain, synthesize or dispatch host events.
 */
final class GestureWindow {
    private final WeakHashMap<Object, Long> mixed = new WeakHashMap<>();
    private record Start(long down,long generation,float x) {}
    private final WeakHashMap<Object, Start> starts = new WeakHashMap<>();
    private final ThreadLocal<PanelTrack> drag = new ThreadLocal<>();
    private final AutoCloseable leaveDrag = drag::remove;
    private final java.util.Map<View,Pull> pulls = java.util.Collections.synchronizedMap(new WeakHashMap<>());
    private final ThreadLocal<Swipe> horizontal = new ThreadLocal<>();
    private final ThreadLocal<Finish> vertical = new ThreadLocal<>();
    private final ThreadLocal<Boolean> fromHome = new ThreadLocal<>();
    private final AutoCloseable leaveHome = fromHome::remove;
    private final LongSupplier generation;

    GestureWindow() { this(() -> 0); }
    GestureWindow(LongSupplier generation) { this.generation=generation; }

    /** Scope only to the host's two main-thread launcher delivery callbacks. */
    AutoCloseable launcher() {
        if (fromHome.get()!=null) return null;
        fromHome.set(true);
        return leaveHome;
    }

    private static final class Pull {
        final long started;
        final long generation;
        final int from;
        final boolean desktop;
        boolean mixed;
        float peak, last;
        Pull(long started, int from, boolean desktop, long generation) {
            this.started=started;
            this.from=from;
            this.desktop=desktop;
            this.generation=generation;
        }
        void sample(float displacement) {
            peak=Math.max(peak,displacement);
            last=displacement;
        }
    }

    private static boolean touch(MotionEvent event) {
        return event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN);
    }

    /** After NotificationPanelView.initDownStates. Two invocations can observe the same DOWN. */
    void down(View panel, MotionEvent e) throws IllegalAccessException {
        if (e == null) return;
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            Pull previous = pulls.get(panel);
            if (previous != null && previous.started == e.getDownTime()
                    && previous.generation==generation.getAsLong()) return;
            pulls.remove(panel);
            if (!touch(e) || e.getPointerCount() != 1 || e.getX() != e.getRawX()) return;
            Object owner = Names.get(panel,"mPanelViewControllerEx");
            if (owner != null && PanelAdapter.route(owner,e.getRawX(),e.getY())) {
                int initial=Names.number(owner,"mInitialStatus");
                boolean desktop=fromHome.get()!=null && initial==0 && e.getY()==0f;
                pulls.put(panel,new Pull(e.getDownTime(),initial,desktop,generation.getAsLong()));
            }
        } else if (a == MotionEvent.ACTION_POINTER_DOWN || e.getPointerCount()>1) {
            Pull pull = pulls.get(panel);
            if (pull != null && pull.started == e.getDownTime()) pull.mixed = true;
        } else if (a==MotionEvent.ACTION_MOVE && fromHome.get()!=null) {
            Pull pull=pulls.get(panel);
            if (pull==null || !pull.desktop || pull.started!=e.getDownTime()) return;
            float d=panel.getResources().getDisplayMetrics().density;
            for(int i=0;i<e.getHistorySize();i++) pull.sample(e.getHistoricalY(i)/d);
            pull.sample(e.getY()/d);
        }
    }

    void observe(Object controller, MotionEvent event) {
        if (event == null) return;
        int a = event.getActionMasked();
        synchronized (mixed) {
            if (a == MotionEvent.ACTION_DOWN) {
                mixed.remove(controller);
                starts.remove(controller);
                if (event.getPointerCount()==1 && touch(event))
                    starts.put(controller,new Start(event.getDownTime(),generation.getAsLong(),event.getX()));
            }
            else if (event.getPointerCount() > 1 || a == MotionEvent.ACTION_POINTER_DOWN)
                mixed.put(controller, event.getDownTime());
        }
    }

    AutoCloseable motion(Object host, MotionEvent event) throws IllegalAccessException {
        if (event==null || event.getActionMasked()!=MotionEvent.ACTION_MOVE) return horizontal(host,event);
        observe(host,event);
        if (drag.get()!=null || !touch(event) || event.getPointerCount()!=1) return null;
        synchronized (mixed) {
            Start start=starts.get(host);
            if (start==null || start.down!=event.getDownTime() || start.generation!=generation.getAsLong()
                    || mixed.containsKey(host)) return null;
            drag.set(new PanelTrack(host,start.generation,start.x,event.getX()));
        }
        return leaveDrag;
    }

    Object[] tracking(Object host,Object group,float position,float alpha,boolean leaving) {
        PanelTrack track=drag.get();
        return track==null ? null : track.arguments(host,generation.getAsLong(),group,position,alpha,leaving);
    }

    private boolean multi(Object controller, MotionEvent event) {
        synchronized (mixed) {
            Long down = mixed.remove(controller);
            Start start = starts.remove(controller);
            return event.getPointerCount() != 1 || down != null && down == event.getDownTime()
                    || start != null && start.down == event.getDownTime() && start.generation!=generation.getAsLong();
        }
    }

    static boolean eligible(View panel) {
        return panel != null && panel.isAttachedToWindow() && panel.getDisplay() != null
                && panel.getDisplay().getDisplayId() == 0 && panel.getWidth() > 0
                && panel.getWidth() == panel.getRootView().getWidth()
                && !Names.flag(panel, "mKeyguardShowing") && Names.flag(panel, "mQsExpansionEnabled")
                && !Names.flag(panel, "mTouchDisabled") && !Names.flag(panel, "mIsDownWhenHeadUpPined")
                && !Names.flag(panel,"mDozingOnDown");
    }

    private static boolean terminal(MotionEvent e) {
        return e != null && (e.getActionMasked() == MotionEvent.ACTION_UP
                || e.getActionMasked() == MotionEvent.ACTION_CANCEL);
    }

    /** Only affect the host's already-owned horizontal switch. The child and scroll paths stay native. */
    Swipe horizontal(Object host, MotionEvent event) throws IllegalAccessException {
        if (!terminal(event)) { observe(host, event); return null; }
        if (!touch(event) || horizontal.get() != null || !Names.flag(host, "mIsTracking")) return null;
        View panel = (View) Names.get(host, "mPanelView");
        if (!eligible(panel) || Names.flag(host, "mIsMoveInKeyguard") || Names.flag(host, "mIsLastMoveInKeyguard")
                || Names.flag(host, "mIsVerticalSlide") || Names.flag(host, "mIsLongPressForEditTriggered")
                || Names.flag(host, "mIsBottomSheetShowingOnDown") || Names.flag(host, "mIsAnimationPlaying"))
            return null;
        Object status = Names.get(host, "mStatusBar");
        int from = Names.number(host, "mStartShowType");
        if (status == null || Names.number(status, "mState") != 0 || from != 1 && from != 2
                || from != Names.number(host, "mShowType")) return null;
        Field initial = Names.field(host.getClass(), "mInitTouchPosX");
        float previous = initial.getFloat(host), end = event.getX();
        if (!Float.isFinite(previous + end)) return null;
        float dx = (end - previous) / panel.getResources().getDisplayMetrics().density;
        long duration = event.getEventTime() - event.getDownTime();
        boolean accept = !multi(host, event) && event.getActionMasked() == MotionEvent.ACTION_UP
                && duration >= 0 && (from == 1 ? dx < 0 : dx > 0) && PanelRules.switchPage(dx, duration);
        Swipe state = new Swipe(host, initial, previous, end, accept);
        // H 0x485a22 and 0x485a2c share a release branch. Its second condition is a fast-swipe
        // shortcut. Zero travel prevents that shortcut on cancel, without touching the MotionEvent.
        if (!accept) initial.setFloat(host, end);
        horizontal.set(state);
        return state;
    }

    float parameter(Object host, Object name, float original) {
        Swipe swipe = horizontal.get();
        if (swipe == null || swipe.host != host) return original;
        if ("widthProportionThreshold".equals(name)) {
            if (swipe.rebound) {
                if (swipe.reboundCompared) return original;
                swipe.reboundCompared = true;
                return 1.01f;
            }
            if (swipe.compared) return original;
            swipe.compared = true;
            return swipe.accept ? 0f : 1.01f;
        }
        // The two H animator factories both use a mass-one spring. Leave timing, alpha exceptions,
        // RenderNode targeting, completion callbacks and the no-motion path in SystemUI.
        if (!swipe.rebound && swipe.compared && swipe.accept && original > 0) {
            if ("minStiff".equals(name) || "maxStiff".equals(name)) return PanelRules.STIFFNESS;
            if ("damping".equals(name)) return PanelRules.DAMPING;
        }
        return original;
    }

    AutoCloseable rebound(Object host) {
        Swipe swipe = horizontal.get();
        if (swipe == null || swipe.host != host || swipe.rebound) return null;
        // cancelSwipe also runs after an accepted distance followed by opposite final velocity.
        // Only its first threshold lookup selects a side. Later lookups are duration divisors.
        swipe.rebound = true;
        swipe.reboundCompared = false;
        return () -> swipe.rebound = false;
    }

    final class Swipe implements AutoCloseable {
        private final Object host;
        private final Field initial;
        private final float old, end;
        private final boolean accept;
        private boolean compared, rebound, reboundCompared;

        private Swipe(Object host, Field initial, float old, float end, boolean accept) {
            this.host = host;
            this.initial = initial;
            this.old = old;
            this.end = end;
            this.accept = accept;
        }

        @Override public void close() throws IllegalAccessException {
            if (horizontal.get() != this) return;
            horizontal.remove();
            if (!accept && initial.getFloat(host) == end) initial.setFloat(host, old);
        }
    }

    Finish vertical(View panel, MotionEvent event, float y, boolean interrupted) {
        if (vertical.get() != null || !terminal(event)) return null;
        Pull pull = pulls.remove(panel);
        if (pull == null || interrupted || !touch(event) || pull.started != event.getDownTime()
                || pull.generation!=generation.getAsLong() || pull.desktop && fromHome.get()==null || !eligible(panel)
                || !Names.flag(panel, "mTracking") || !Float.isFinite(y)
                || Names.get(panel, "mQsExpansionAnimator") != null) return null;
        Object controller = Names.get(panel, "mPanelViewControllerEx");
        if (controller == null || Names.number(controller, "mBarState") != 0
                || Names.number(controller, "mInitialStatus") != pull.from || Names.flag(controller, "mIsGoingToSleep")
                || Boolean.TRUE.equals(Names.call(controller, "shouldBlockControlCenterCollapseByUpGesture")))
            return null;
        boolean open = pull.from != 0;
        if (open == Names.flag(panel, "mPanelClosedOnDown")) return null;
        if (open && (Names.number(controller,"mShowingType") != pull.from
                || !Boolean.TRUE.equals(Names.call(controller,"isNeedToSwitchPanelByPull")))) return null;
        float d = panel.getResources().getDisplayMetrics().density;
        float move = (y - Names.decimal(controller, "mInitialY")) / d;
        Finish state = new Finish(panel,move,d,open,pull.desktop,pull.mixed || event.getPointerCount()!=1
                || pull.desktop && !PanelRules.desktop(true,pull.peak,pull.last)
                || event.getActionMasked()==MotionEvent.ACTION_CANCEL);
        vertical.set(state);
        return state;
    }

    /** A host rejection always wins. Never expand a disabled or rejected panel. */
    boolean expands(Object panel, float velocity, float speed, boolean original) {
        Finish state = vertical.get();
        if (state == null || state.panel != panel) return original;
        float vy = velocity / state.density;
        if (state.open) {
            state.approved = original;
            state.switching = original && !state.cancelled && PanelRules.topSwitch(state.travel,vy);
            return original;
        }
        return original && !state.cancelled
                && (state.desktop || PanelRules.expand(state.travel, vy, speed / state.density));
    }

    boolean switchPanel(Object panel, boolean original) {
        Finish state = vertical.get();
        // Both consumers are inside HnPanelViewControllerImpl.flingToState, after flingExpands.
        return state != null && state.panel == panel && state.open && state.approved ? state.switching : original;
    }

    final class Finish implements AutoCloseable {
        private final View panel;
        private final float travel, density;
        private final boolean open, desktop, cancelled;
        private boolean switching, approved;
        private Finish(View panel, float travel, float density, boolean open, boolean desktop, boolean cancelled) {
            this.panel = panel;
            this.travel = travel;
            this.density = density;
            this.open = open;
            this.desktop = desktop;
            this.cancelled = cancelled;
        }
        @Override public void close() { if (vertical.get() == this) vertical.remove(); }
    }
}
