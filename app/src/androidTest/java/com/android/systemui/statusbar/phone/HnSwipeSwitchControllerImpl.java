package com.android.systemui.statusbar.phone;

// Signature fixture only. No OEM code or services.
import android.view.MotionEvent;

public class HnSwipeSwitchControllerImpl {
    boolean onInterceptTouchEvent(MotionEvent event) { return false; }
    boolean onTouch(android.view.View v, MotionEvent event) { return false; }
    void cancelSwipe(float velocity) {}
    void tracking(com.android.systemui.utils.WeakHashSet group,float position,float alpha,boolean leaving) {}
    float getParams(String name) { return .3f; }
}
