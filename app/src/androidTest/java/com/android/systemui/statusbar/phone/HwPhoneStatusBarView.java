package com.android.systemui.statusbar.phone;

// Signature fixture only. No OEM code or services.
public final class HwPhoneStatusBarView extends android.widget.FrameLayout {
    public com.android.systemui.statusbar.HwStatusbarContents mBarView;
    public NotificationPanelView mPanel;
    public boolean mIsConsumeOnlyTouchHelper, mIsTouchInCapsuleSet, mBlockWindowedPanelPullDown;
    public boolean mIsTriggerVerticalSwipe, mIsTriggerHorizontalSwipe;
    public HwPhoneStatusBarView(android.content.Context c) { super(c); }
    @Override public boolean onTouchEvent(android.view.MotionEvent event) { return true; }
}
