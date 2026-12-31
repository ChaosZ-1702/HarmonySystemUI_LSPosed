package com.android.systemui.statusbar.phone;

// Signature fixture only. No OEM code or services.
import android.view.MotionEvent;

class PanelView extends android.view.View {
    PanelView(android.content.Context c) { super(c); }
    @Override public boolean onTouchEvent(MotionEvent e) { return true; }
    public boolean isVelocityToExpand() { return false; }
    public boolean isFullyExpanded() { return true; }
    public boolean collapsed = true;
    public boolean isFullyCollapsed() { return collapsed; }
    void endMotionEvent(MotionEvent e, float x, float y, boolean interrupted) {}
}

public class NotificationPanelView extends PanelView {
    public NotificationPanelView(android.content.Context c) { super(c); }
    public void initDownStates(MotionEvent e) {}
    public boolean flingExpands(float v, float velocity, float x, float y) { return false; }
}
