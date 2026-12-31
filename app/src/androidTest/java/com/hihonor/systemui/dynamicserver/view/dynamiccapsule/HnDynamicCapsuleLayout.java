package com.hihonor.systemui.dynamicserver.view.dynamiccapsule;

import android.animation.Animator;
import android.content.Context;
import android.widget.FrameLayout;
import android.widget.TextView;

public final class HnDynamicCapsuleLayout extends FrameLayout {
    public enum Pattern { LEFT_IMAGE_RIGHT_TEXT, UNDEFINED }
    public Pattern mCapsuleType=Pattern.LEFT_IMAGE_RIGHT_TEXT;
    public boolean mIsControlCapsule,mIsFull=true,mIsEmpty,mIsChargeCapsule,mIsChargeNewCapsule;
    public int mUserId;
    public TextView mLeftTextView,mRightTextView;
    public HnCapsuleClockLayout mRightClock;
    public Animator mLeftTextChangeAnimator,mRightTextChangeAnimator;
    public HnDynamicCapsuleLayout(Context c) {
        super(c);
        addView(mRightTextView=new TextView(c),-1,-1);
        addView(mRightClock=new HnCapsuleClockLayout(c),-1,-1);
        mRightClock.setVisibility(GONE);
    }
    @Override protected void onLayout(boolean change,int l,int t,int r,int b) { super.onLayout(change,l,t,r,b); }
}
