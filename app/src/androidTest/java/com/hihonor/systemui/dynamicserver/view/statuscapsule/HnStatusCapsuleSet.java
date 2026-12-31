package com.hihonor.systemui.dynamicserver.view.statuscapsule;

import android.animation.Animator;
public final class HnStatusCapsuleSet extends android.widget.FrameLayout {
    public Animator mWidthChangeAnimator,mExpandCapsuleAnimatorSet,mCollapseCapsuleAnimatorSet,mCapsuleAndStackScaleAnimator;
    public boolean mIsCapsuleHidedByUser;
    public HnStatusCapsule mCurrentShowCapsule;
    public HnStatusCapsuleSet(android.content.Context c) {
        super(c);
        addView(mCurrentShowCapsule=new HnStatusCapsule(c),-1,-1);
    }
}
