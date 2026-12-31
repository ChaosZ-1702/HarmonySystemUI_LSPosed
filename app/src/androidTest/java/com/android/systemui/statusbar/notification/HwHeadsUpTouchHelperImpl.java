package com.android.systemui.statusbar.notification;

// Signature fixture only. No OEM code or services.
import android.view.MotionEvent;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;

public final class HwHeadsUpTouchHelperImpl {
    public boolean mIsTouchOnHeadsUp=true, mWasTriggerTransition;
    public MotionEvent mEvent;
    public HnExpandableNotificationRow mPickedChild;
    public void setHandleFling(MotionEvent e, float y) { mEvent=e; }
    public boolean isCollapseGesture() { return true; }
}
