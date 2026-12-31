package com.android.systemui.animation;

// Signature fixture only. No OEM code or services.
import android.view.View;
import com.android.systemui.animation.rollup.RollingAnimator;

public final class HnQSRollUpAnimController {
    public boolean mIsAnimating=true, mIsIn, mIsLandScape;
    public int mRollUPBreakState=-1, mRollUPAnimState, mScrollYOnExpandStart;
    public float mRollCurrentTime, mRollMaxTime;
    public View mHnControlCenterScrollView;
    public RollingAnimator mVerticalRollingAnimator;

    public HnQSRollUpAnimController(View scroll, boolean show, int count) {
        mHnControlCenterScrollView=scroll;
        mIsIn=show;
        mRollUPAnimState=show ? 0 : 1;
        mRollMaxTime=show ? 600+40*(count-1) : 240;
        mVerticalRollingAnimator=new RollingAnimator(show,count);
    }

    public void buildAnimator() {}
}
