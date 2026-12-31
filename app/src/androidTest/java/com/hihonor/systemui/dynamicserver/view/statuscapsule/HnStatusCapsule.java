package com.hihonor.systemui.dynamicserver.view.statuscapsule;

import android.animation.Animator;
import android.content.Context;
import android.widget.Chronometer;
import android.widget.FrameLayout;

public final class HnStatusCapsule extends FrameLayout {
    public int mUserId, mPatternId;
    public boolean mIsControlCapsule,mEndTextChangeAnimDoing;
    public Animator mAlphaAnimator,mTranslationAnimator,mShowAnimSet,mDisappearAnimSet,mDismissAnimSet;
    public Chronometer mChronometer;
    public HnStatusCapsuleTextView mStartCapsuleTextView,mEndCapsuleTextView;
    public HnStatusCapsule(Context c) {
        super(c);
        addView(mEndCapsuleTextView=new HnStatusCapsuleTextView(c),-1,-1);
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); }
}
