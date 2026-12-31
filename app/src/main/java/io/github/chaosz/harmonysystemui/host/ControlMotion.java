package io.github.chaosz.harmonysystemui.host;

import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.os.Looper;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import io.github.chaosz.harmonysystemui.core.Effects;
import io.github.chaosz.harmonysystemui.ui.Ui;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.List;
import static io.github.chaosz.harmonysystemui.host.Names.*;

/**
 * Adjust a fresh portrait QS rollout, never the notification animator or an interrupted animation.
 * No frame clock, node creation, input dispatch or panel completion callback is added. The platform
 * owns these per-run fields and replaces them on reversal. Its matrix pivots and travel stay native.
 */
final class ControlMotion {
    static final String HOST = "com.android.systemui.animation.HnQSRollUpAnimController";
    private static final String ENGINE = "com.android.systemui.animation.rollup.RollingAnimator";
    private static final String ROW = "com.android.systemui.animation.rollup.RollingField";
    private static final String SPRING = "com.hihonor.dynamicanimation.interpolator.SpringInterpolator";
    private static final String[] CURVES = {"mAlphaInterpolator", "mScaleInterpolator", "mTranslateInterpolator"};
    private static final String[] LENGTHS = {"mAlphaDuration", "ScaleXDuration", "ScaleYDuration", "translateYDuration"};
    private static final String[] DELAYS = {"delayAlpha", "delayScaleX", "delayScaleY"};
    private static final Interpolator FRICTION = new PathInterpolator(.2f, 0, .2f, 1);
    private static final Interpolator MOVE = Effects::toggle;

    // The host retains the interpolator until resetViewsLists. No process-lifetime View reference.
    private WeakReference<Run> active = new WeakReference<>(null);

    void refresh(long token) {
        Run previous=active.get();
        if (previous!=null && previous.token!=token) release();
    }

    void built(Object controller, long token) throws IllegalAccessException {
        if (Looper.myLooper() != Looper.getMainLooper() || !ValueAnimator.areAnimatorsEnabled()
                || ValueAnimator.getDurationScale() != 1 || !HOST.equals(controller.getClass().getName())
                || !flag(controller,"mIsAnimating") || flag(controller,"mIsLandScape")
                || number(controller,"mRollUPBreakState") != -1 || decimal(controller,"mRollCurrentTime") != 0
                || number(controller,"mScrollYOnExpandStart") != 0) return;
        boolean entering = flag(controller,"mIsIn");
        if (number(controller,"mRollUPAnimState") != (entering ? 0 : 1)
                || !(get(controller,"mHnControlCenterScrollView") instanceof View scroll)
                || !scroll.isAttachedToWindow() || scroll.getDisplay() == null || scroll.getDisplay().getDisplayId() != 0
                || scroll.getRootView().getHeight() <= scroll.getRootView().getWidth()) return;
        var context = scroll.getContext();
        var keyguard = context.getSystemService(KeyguardManager.class);
        var access = context.getSystemService(AccessibilityManager.class);
        if (keyguard == null || keyguard.isKeyguardLocked() || access == null
                || access.isTouchExplorationEnabled() || Ui.highContrast(context)) return;

        Object engine = get(controller,"mVerticalRollingAnimator");
        refresh(token);
        var pending = active.get();
        if (pending != null && pending.owned()) return;
        if (engine == null || !ENGINE.equals(engine.getClass().getName()) || flag(engine,"mIsExpand") != entering
                || !(get(engine,"mFiledList") instanceof List<?> rows) || rows.isEmpty() || rows.size() > 16
                || !(decimal(controller,"mRollMaxTime") > 0)) return;
        for (int i=0; i<rows.size(); i++) if (!fresh(rows.get(i), i, entering)) return;
        var run = new Run(controller,engine,entering,token);
        active = new WeakReference<>(run);
        boolean applied = false;
        try {
            run.apply(rows);
            applied = true;
        } finally {
            if (!applied) run.rollback.close();
        }
    }

    private static boolean fresh(Object row, int i, boolean entering) {
        if (row == null || !ROW.equals(row.getClass().getName()) || number(row,"mIndex") != i
                || longNumber(row,"mAlphaStartTime") != -1 || longNumber(row,"mTranslateStartTime") != -1
                || longNumber(row,"mScaleStartTime") != -1
                || decimal(row,"mStartAlphaValue") != (entering ? 0 : 1)
                || decimal(row,"mEndAlphaValue") != (entering ? 1 : 0)
                || decimal(row,"mStartScaleValue") != (entering ? Effects.ROW_SCALE : 1)
                || decimal(row,"mEndScaleValue") != (entering ? 1 : Effects.ROW_SCALE)
                || longNumber(row,"delayScaleX") != (entering ? 40L*i : 0)
                || longNumber(row,"delayScaleY") != (entering ? 40L*i : 0)
                || longNumber(row,"delayTranslateY") != (entering ? 5L*i : 0)
                || longNumber(row,"delayAlpha") != (entering ? 20L*i : 0)) return false;
        for (String name : CURVES) {
            Object original = get(row,name);
            if (!(original instanceof Interpolator)
                    || !(entering ? SPRING : PathInterpolator.class.getName()).equals(original.getClass().getName()))
                return false;
        }
        for (String name : LENGTHS) if (longNumber(row,name) <= 0) return false;
        return true;
    }

    void release() {
        var current = active.get();
        active.clear();
        if (current != null && current.owned()) current.rollback.close();
    }

    private static final class Run implements Interpolator {
        final Object controller, engine;
        final boolean entering;
        final long token;
        final Style rollback = new Style();

        Run(Object controller, Object engine, boolean entering, long token) {
            this.token = token;
            this.controller = controller;
            this.engine = engine;
            this.entering = entering;
        }

        boolean owned() {
            return get(controller,"mVerticalRollingAnimator") == engine
                    && number(controller,"mRollUPBreakState") == -1 && flag(controller,"mIsAnimating")
                    && flag(controller,"mIsIn") == entering && flag(engine,"mIsExpand") == entering;
        }

        @Override public float getInterpolation(float t) { return FRICTION.getInterpolation(t); }

        void apply(List<?> rows) throws IllegalAccessException {
            for (int i=0; i<rows.size(); i++) {
                Object row = rows.get(i);
                long delay = Effects.rowDelay(entering,i);
                for (String name : DELAYS) set(row,name,delay);
                set(row,"delayTranslateY",0L);
                for (String name : LENGTHS) set(row,name,(long)Effects.rowDuration(entering));
                set(row,"mScaleInterpolator",this);
                set(row,"mAlphaInterpolator",this);
                set(row,"mTranslateInterpolator",entering ? MOVE : this);
            }
            set(controller,"mRollMaxTime",(float)Effects.span(entering,rows.size()));
        }

        private void set(Object target, String name, Object next) throws IllegalAccessException {
            Field f = field(target.getClass(),name);
            Object previous = f.get(target);
            if (next.equals(previous)) return;
            rollback.restore(() -> {
                try {
                    if (next.equals(f.get(target))) f.set(target,previous);
                } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
            });
            f.set(target,next);
        }
    }
}
