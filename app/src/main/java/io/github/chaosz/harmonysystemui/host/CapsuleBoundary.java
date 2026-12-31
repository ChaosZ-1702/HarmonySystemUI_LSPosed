package io.github.chaosz.harmonysystemui.host;

import android.graphics.Rect;
import android.view.View;
import io.github.chaosz.harmonysystemui.core.StatusRules.Capsule;

/** A read-only observation. Never open a card, inspect live content, or change what the
 * system considers visible. Only decorate slots left clear by the native avoidance pass. */
final class CapsuleBoundary {
    enum State { CLEAR, READY, YIELD }
    private final int[] xy = new int[2];
    private final Rect clipped = new Rect();
    private View container;
    private int left, right;

    State read(View root, Object system, boolean locked, float density) {
        container = null;
        if (Names.flag(root, "mHasColoredCapsuleShown") || Names.flag(root, "mIsLargeCapsule")
                || Names.flag(system, "mIsColoredCapsuleShown")) return State.YIELD;
        Object phone = Names.get(root, "mPhoneStatusBarAnimController");
        if (phone != null && Boolean.TRUE.equals(Names.call(phone, "isScaleOrBatteryAnimRunning")))
            return State.YIELD;
        Object avoid = Names.get(root, "mIconAvoidCapsuleAnimController");
        if (avoid != null && (Names.flag(avoid, "mIsInAlphaAnim") || Names.flag(avoid, "mIsInScaleAnim")
                || Names.flag(avoid, "mIsInWidthAnim") || Names.flag(avoid, "mIsInWidthAnimButNoScale")))
            return State.YIELD;

        // Three separate writes. The phone moves first, HwSystemIcons may settle last.
        boolean active = phone != null && Names.flag(phone, "mHasAndShowCapsule");
        if (active != Names.flag(root, "mHasCapsuleShown")
                || active != Names.flag(system, "mIsCapsuleShown")) return State.YIELD;
        if (!active) return State.CLEAR;
        if (locked || avoid == null || Names.flag(root, "mIsLeftCornerNotch")
                || Names.flag(root, "mIsCollapsed") || Names.flag(system, "mIsOverlay")
                || Names.flag(system, "mIsInAlphaAnim") || Names.flag(system, "mIsInScaleAnim")
                || Names.flag(system, "mIsInWidthAnim")) return State.YIELD;

        int a = Names.number(root, "mCapsuleLeft"), b = Names.number(root, "mCapsuleRight");
        int mid = Names.number(root, "mNotchMiddle"), gap = Names.number(root, "mCapsuleGap");
        int w = root.getWidth();
        if (a <= 0 || a >= mid || mid >= b || b >= w || gap < 0 || gap > w
                || a != Names.number(system, "mCapsuleLeft") || b != Names.number(system, "mCapsuleRight")
                || w != root.getRootView().getWidth() || root.isLayoutRequested()) return State.YIELD;
        root.getLocationOnScreen(xy);
        if (xy[0] != 0) return State.YIELD;
        int space = Math.max(gap, (int)Math.ceil(Capsule.gap(true, false) * density));
        left = Math.max(0, a - space);
        right = Math.min(w, b + space);
        container = root;
        return State.READY;
    }

    int start() { return container==null ? 0 : left; }
    int end() { return container==null ? 0 : right; }

    boolean permits(View target) {
        if (container == null) return true;
        for (View v = target; ; ) {
            if (v.isLayoutRequested() || v.getAlpha() != 1 || v.getAnimation() != null
                    || v.getRotation() != 0 || v.getRotationX() != 0 || v.getRotationY() != 0
                    || v.getScaleX() != 1 || v.getScaleY() != 1
                    || v != target && v.getTransitionAlpha() != 1) return false;
            if (v == container) break;
            if (!(v.getParent() instanceof View parent)) return false;
            v = parent;
        }
        target.getLocationOnScreen(xy);
        int w = target.getWidth();
        return Capsule.outside(xy[0], w, left, right) && xy[0] <= container.getWidth() - w
                && target.getGlobalVisibleRect(clipped) && clipped.width() >= w
                && clipped.height() >= target.getHeight();
    }
}
