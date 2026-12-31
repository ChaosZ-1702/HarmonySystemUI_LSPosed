package com.android.systemui.controllercenter;
import android.content.Context;
import android.widget.FrameLayout;
public class HnControlCenterContainer extends FrameLayout {
    public boolean isEditMode;
    public HnControlCenterContainer(Context c) { super(c); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); }
    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) { return super.onInterceptTouchEvent(e); }
    @Override public boolean onTouchEvent(android.view.MotionEvent e) { return super.onTouchEvent(e); }
}
