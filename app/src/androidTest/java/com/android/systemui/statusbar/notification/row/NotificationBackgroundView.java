package com.android.systemui.statusbar.notification.row;

import android.content.Context;
import android.view.View;

public final class NotificationBackgroundView extends View {
    public boolean mIsFromNotificationCenter = true;
    public boolean mIsHeadsUpShowing, mBgIsColorized, mIsCustomColor, mExpandAnimationRunning;
    public boolean mIsInteractionDynamicCard, mIsShowCardFooter, mPressed;
    public int mDrawableAlpha = 255;
    public float mHwDrawableAlpha = 1f;
    public int mClipBottomAmount, mClipTopAmount, mTopOverlap, mBottomOverlap;
    public int mActualHeight = -1, mActualWidth = -1;
    public float mTopRadius = 23, mBottomRadius = 17;
    public NotificationBackgroundView(Context c) { super(c); }
}
