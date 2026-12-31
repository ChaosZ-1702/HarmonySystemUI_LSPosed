package io.github.chaosz.harmonysystemui.host;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityManager;
import io.github.chaosz.harmonysystemui.core.PanelRules;
import java.util.Map;
import java.util.Set;
import static io.github.chaosz.harmonysystemui.host.Names.*;

/**
 * Only supplies alternative numeric animation arguments to an already active host drag.
 * The caller still makes exactly one tracking call per group and owns every View mutation.
 */
final class PanelTrack {
    static final String SET = "com.android.systemui.utils.WeakHashSet";
    // Exact PTP ids that ignoreAlphaAnim excludes from the fade. Keep their group moving
    // if one of these blur headers could otherwise remain opaque over the arriving panel.
    private static final int NOTICE_BLUR = 0x7f0a0b03, CONTROL_BLUR = 0x7f0a037f;

    private final Object owner;
    private final long generation;
    private final float down, x;
    private boolean sampled;
    private Object source, destination;
    private float nativeSource, nativeTarget, sourceX, sourceAlpha, targetX, targetAlpha;

    PanelTrack(Object owner, long generation, float down, float x) {
        this.owner=owner;
        this.generation=generation;
        this.down=down;
        this.x=x;
    }

    private static boolean opaque(Set<?> group) {
        for (Object item:group) {
            if (!(item instanceof View layer)) return true;
            // The host may unhide a previously GONE layer inside tracking().
            if (layer.getId()==NOTICE_BLUR || layer.getId()==CONTROL_BLUR) return true;
        }
        return false;
    }

    private void sample() {
        sampled=true;
        if (!ValueAnimator.areAnimatorsEnabled() || !flag(owner,"mIsTracking")
                || flag(owner,"mIsAnimationCancelled") || flag(owner,"mIsAnimationPlaying")
                || flag(owner,"mIsMoveInKeyguard") || flag(owner,"mIsLastMoveInKeyguard")
                || flag(owner,"mIsVerticalSlide") || flag(owner,"mIsLongPressForEditTriggered")
                || flag(owner,"mIsBottomSheetShowingOnDown") || down!=decimal(owner,"mInitTouchPosX")) return;
        if (!(get(owner,"mPanelView") instanceof View panel) || !GestureWindow.eligible(panel)
                || flag(panel,"mTracking") || !Boolean.TRUE.equals(call(panel,"isFullyExpanded"))
                || panel.getWindowVisibility()!=View.VISIBLE || panel.findFocus() instanceof android.widget.EditText)
            return;
        WindowInsets insets=panel.getRootWindowInsets();
        if (insets==null || insets.isVisible(WindowInsets.Type.ime())) return;
        var access=panel.getContext().getSystemService(AccessibilityManager.class);
        if (access==null || access.isTouchExplorationEnabled()) return;
        int from=number(owner,"mShowType");
        Object status=get(owner,"mStatusBar");
        if (status==null || number(status,"mState")!=0 || from!=number(owner,"mStartShowType")
                || from!=1 && from!=2) return;
        int width=panel.getWidth(), sign=from==1?1:-1;
        float density=panel.getResources().getDisplayMetrics().density;
        if (decimal(owner,"mNotificationCenterTrackingStartPosX")!=(from==1?0:-width)
                || decimal(owner,"mControlCenterTrackingStartPosX")!=(from==1?width:0)
                || !(get(owner,"mPhoneAnimParamsMap") instanceof Map<?,?> params)
                || !Float.valueOf(1).equals(params.get("widthProportion"))
                || !(params.get("reversedTrackingProportion") instanceof Float resistance)
                || !(resistance>=.05f && resistance<=1)) return;

        float dx=x-down, compensation=decimal(owner,"mCompensate");
        if (!Float.isFinite(dx) || Math.abs(dx)>width || !(density>0)
                || Math.abs(compensation)!=number(owner,"mTouchSlop")) return;
        nativeSource=dx+compensation;
        nativeTarget=sign*width+nativeSource;
        var page=from==1?PanelRules.Page.NOTICES:PanelRules.Page.CONTROLS;
        var slide=PanelRules.slide(page, dx/density, width/density);
        if (Math.signum(nativeSource)*sign!=(slide.forward()?-1:1)) return;
        if (!(get(owner,"mNotificationCenterViews") instanceof Set<?> notices)
                || !(get(owner,"mControlCenterViews") instanceof Set<?> controls)
                || notices==controls || notices.isEmpty() || controls.isEmpty()) return;
        Set<?> active=from==1?notices:controls;
        // H multiplies a reverse offset by its own resistance. Compensate exactly once.
        sourceX=slide.forward() ? (opaque(active)?nativeSource:0) : slide.sourceX()*density/resistance;
        sourceAlpha=slide.sourceOpacity();
        targetX=slide.incomingX()*density;
        targetAlpha=slide.incomingOpacity();
        source=active;
        destination=from==1?controls:notices;
    }

    Object[] arguments(Object host,long current,Object group,float position,float alpha,boolean leaving) {
        if (host!=owner || current!=generation || group==null || !Float.isFinite(alpha)) return null;
        if (!sampled) sample();
        if (group!=(leaving?source:destination) || position!=(leaving?nativeSource:nativeTarget)) return null;
        return new Object[]{group,leaving?sourceX:targetX,leaving?sourceAlpha:targetAlpha,leaving};
    }
}
