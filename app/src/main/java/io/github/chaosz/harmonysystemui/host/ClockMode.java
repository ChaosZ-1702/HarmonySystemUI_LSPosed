package io.github.chaosz.harmonysystemui.host;

import android.app.KeyguardManager;
import android.graphics.Rect;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.ui.ClockPress;
import java.lang.reflect.Field;

/** Temporarily opt only this visible clock into the host's locale-aware HMS formatter.
 * Do not write clock_seconds, replace text listeners or start the process-wide seconds ticker. */
final class ClockMode extends ClockPress {
    static final String PHONE = "com.android.systemui.statusbar.phone.HwPhoneStatusBarView";
    static final String CLOCK = "com.android.systemui.time.HwStatusBarClock";
    private final Anchor owner;
    private final View phone, bar;
    private final TextView clock;
    private final Rect visible = new Rect();
    private final int[] origin = new int[2];
    private Field seconds;
    private Object manager;

    ClockMode(Anchor owner, View phone, View bar, TextView clock) {
        super(clock);
        this.owner = owner;
        this.phone = phone;
        this.bar = bar;
        this.clock = clock;
    }

    boolean uses(View parent, View child) { return phone == parent && clock == child; }

    @Override protected boolean hit(float x, float y) {
        // A single-line RTL TextView can have a large internal scroll offset. View-local
        // visible rectangles include that scroll, while raw touch coordinates do not.
        if (!clock.getGlobalVisibleRect(visible)) return false;
        clock.getRootView().getLocationOnScreen(origin);
        float dx = x - origin[0], dy = y - origin[1];
        return dx >= visible.left && dx < visible.right && dy >= visible.top && dy < visible.bottom;
    }

    private boolean available() {
        if (!owner.current() || !OverlaySlot.visible(bar) || !OverlaySlot.visible(clock)
                || clock.getWindowVisibility() != View.VISIBLE || !clock.isEnabled()
                || clock.getDisplay() == null || clock.getDisplay().getDisplayId() != 0
                || clock.getTransitionAlpha() != 1 || clock.isLongClickable() || clock.isClickable()
                || clock.getAnimation() != null || !Names.flag(clock, "mAggregatedVisible")
                || Names.get(phone,"mBarView") != bar || Names.get(bar,"mClockArea") != clock
                || Names.flag(bar,"mIsKeyGuard") || Names.flag(bar,"mHasCapsuleShown")
                || Names.flag(bar,"mIsLargeCapsule") || Names.flag(bar,"mHasColoredCapsuleShown")) return false;
        Object shade = Names.get(phone,"mPanel");
        if (shade == null || Names.flag(shade,"mKeyguardShowing") || Names.flag(shade,"mDozingOnDown")
                || Names.flag(shade,"mTouchDisabled") || Names.flag(shade,"mIsDownWhenHeadUpPined")
                || !Names.flag(shade,"mQsExpansionEnabled") || !Boolean.TRUE.equals(Names.call(shade,"isFullyCollapsed")))
            return false;
        Object state = Names.get(shade,"mPanelViewControllerEx");
        return state != null && Names.number(state,"mBarState") == 0 && !Names.flag(state,"mIsGoingToSleep");
    }

    @Override protected boolean eligible() {
        if (!available() || Names.flag(phone,"mBlockWindowedPanelPullDown")
                || Names.flag(phone,"mIsTouchInCapsuleSet") || Names.flag(phone,"mIsConsumeOnlyTouchHelper")
                || Names.flag(phone,"mIsTriggerHorizontalSwipe") || Names.flag(phone,"mIsTriggerVerticalSwipe"))
            return false;
        if (active()) return ours();
        if (Names.flag(clock,"mShowSeconds") || clock.getTextScaleX() != 1f) return false;
        KeyguardManager lock = clock.getContext().getSystemService(KeyguardManager.class);
        AccessibilityManager access = clock.getContext().getSystemService(AccessibilityManager.class);
        if (lock == null || lock.isKeyguardLocked() || access != null && access.isTouchExplorationEnabled()) return false;
        Object provider = Names.get(clock, "mTimeManager");
        manager = provider == null ? null : Names.call(provider,"get");
        if (!RadioModels.is(manager, "com.android.systemui.time.TimeManagerImpl")
                || Names.number(manager,"mTimeDisplayPrecision") == 1) return false;
        // Retain at least one full notification slot and all native padding.
        Object zone = Names.get(bar,"mSystemIconUnstableArea");
        return zone instanceof View middle && middle.getWidth() - middle.getPaddingLeft() - middle.getPaddingRight()
                >= clock.getPaint().measureText(":00") + 18 * clock.getResources().getDisplayMetrics().density;
    }

    private boolean ours() {
        return manager != null && Names.number(manager,"mTimeDisplayPrecision") != 1
                && Names.flag(clock,"mShowSeconds");
    }

    void reconcile() {
        if (!active()) return;
        var layout = clock.getLayout();
        if (!ours() || !available() || layout != null && layout.getLineCount() > 0
                && layout.getEllipsisCount(0) != 0) close();
    }

    private void set(boolean value) {
        try { seconds.setBoolean(clock, value); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    @Override protected void show(long elapsed, boolean initial) {
        if (initial) {
            seconds = Names.field(clock.getClass(), "mShowSeconds");
            set(true);
        }
        Names.call(clock, "updateCurrentTime");
    }

    @Override protected void restore() {
        try {
            // A user change to permanent seconds is authoritative, even when the pixels match.
            if (seconds != null && ours()) {
                set(false);
                if (clock.isAttachedToWindow()) Names.call(clock, "updateCurrentTime");
            }
        } finally { seconds = null; manager = null; }
    }

    @Override protected void failed(Throwable error) { owner.fault(error); }
}
