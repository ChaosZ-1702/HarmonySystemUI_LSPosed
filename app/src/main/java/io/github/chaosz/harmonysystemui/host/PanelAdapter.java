package io.github.chaosz.harmonysystemui.host;

import android.content.res.Configuration;
import android.graphics.Rect;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import io.github.chaosz.harmonysystemui.core.PanelRules;

/** Match the touch region of a fresh drag on either a closed or fully open shade. SystemUI receives the original event stream. */
final class PanelAdapter {
    private static final Class<?>[] PAIR = {float.class, float.class};

    static boolean route(Object controller, float x, float y) throws IllegalAccessException {
        if (!Float.isFinite(x) || !Float.isFinite(y) || x < 0 || y < 0) return false;
        if (!(Names.get(controller, "mPanelView") instanceof View panel) || !panel.isAttachedToWindow()
                || panel.getDisplay() == null || panel.getDisplay().getDisplayId() != 0) return false;
        if (Names.flag(panel, "mTracking") || Names.flag(panel, "mKeyguardShowing")
                || Names.flag(panel, "mIsDownWhenHeadUpPined") || Names.flag(panel, "mTouchDisabled")
                || Names.flag(controller, "mIsGoingToSleep")
                || !Names.flag(panel, "mQsExpansionEnabled") || Names.flag(panel,"mDozingOnDown")
                || Names.number(controller, "mBarState") != 0) return false;
        int shown = Names.number(controller,"mShowingType");
        if (shown != Names.number(controller,"mInitialStatus") || shown < 0 || shown > 2
                || shown != 0 && !Boolean.TRUE.equals(Names.call(panel,"isFullyExpanded"))) return false;
        // Native early returns (e.g. pinned banners) must never be converted into a panel open.
        if (Names.decimal(controller, "mInitialX") != x || Names.decimal(controller, "mInitialY") != y
                || !(y < Names.decimal(controller, "mHeightForTouchExpand"))
                || Boolean.TRUE.equals(Names.call(controller, "isTouchingHeadsUpNtf", PAIR, x, y))
                || Boolean.TRUE.equals(Names.call(controller, "shouldBlockWindowedPanelPullDown", PAIR, x, y)))
            return false;
        int width = panel.getRootView().getWidth();
        if (width <= 0 || x > width || panel.getWidth() != width) return false;
        int[] location = new int[2];
        panel.getRootView().getLocationOnScreen(location);
        if (location[0] != 0) return false;
        float hole = centerHole(panel.getRootWindowInsets(), width);
        boolean portrait = panel.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        float boundary = PanelRules.split(width, hole, portrait, false);
        byte target = (byte) (PanelRules.start(x, boundary, true) == PanelRules.Page.CONTROLS ? 1 : 0);
        byte before = Names.field(controller.getClass(), "mTouchArea").getByte(controller);
        if (before != 0 && before != 1) return false;
        if (before != target) {
            Names.field(controller.getClass(), "mTouchArea").setByte(controller, target);
        }
        return true;
    }

    private static int centerHole(WindowInsets insets, int width) {
        DisplayCutout cutout = insets == null ? null : insets.getDisplayCutout();
        if (cutout == null) return 0;
        Rect r = cutout.getBoundingRectTop();
        return !r.isEmpty() && r.left < width / 2 && r.right > width / 2 && r.width() < width
                ? r.width() : 0;
    }
}
