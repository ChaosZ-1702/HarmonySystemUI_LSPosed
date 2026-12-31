package com.hihonor.uikit.phone.hnswipelayout.widget;

import android.content.Context;
import android.widget.FrameLayout;

public class HnSwipeLayout extends com.hihonor.uikit.hnswipelayout.widget.HnSwipeLayout {
    public int mVelocityThreshold = 300, mDragDistance=380;
    public float mWillOpenPercentAfterClose=.25f;
    public boolean mIsTouched, spring, springMenu, empty=true;
    public int closes, submitted;
    public Object edge = new Object();
    public HnSwipeLayout(Context c) { super(c); }
    public boolean isEmptyBottomView() { return empty; }
    public boolean isSwipeEnabled() { return true; }
    public boolean getIsEmptyBottomViewSpringBackEnabled() { return spring; }
    public boolean getIsBtnBottomViewSpringBackEnabled() { return springMenu; }
    public void setVelocityThreshold(int value) { mVelocityThreshold=value; }
    public Object getDragEdge() { return edge; }
    public void close() { closes++; }
    public void expandEmptyBottomViewSurface() { submitted++; }
}
