package com.android.systemui.animation.rollup;

// Signature fixture only. No OEM code or services.
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import com.hihonor.dynamicanimation.interpolator.SpringInterpolator;

public final class RollingField {
    public int mIndex;
    public long mAlphaStartTime=-1, mTranslateStartTime=-1, mScaleStartTime=-1;
    public long delayScaleX, delayScaleY, delayAlpha, delayTranslateY;
    public long mAlphaDuration=480, ScaleXDuration=600, ScaleYDuration=600, translateYDuration=500;
    public float mStartAlphaValue, mEndAlphaValue, mStartScaleValue, mEndScaleValue;
    public Interpolator mAlphaInterpolator, mScaleInterpolator, mTranslateInterpolator;

    RollingField(boolean opening, int row) {
        mIndex=row;
        mStartAlphaValue=opening ? 0 : 1;
        mEndAlphaValue=1-mStartAlphaValue;
        mStartScaleValue=opening ? .9f : 1;
        mEndScaleValue=opening ? 1 : .9f;
        if (opening) {
            delayScaleX=delayScaleY=40L*row;
            delayAlpha=20L*row;
            delayTranslateY=5L*row;
        }
        mAlphaInterpolator=mScaleInterpolator=mTranslateInterpolator=opening ?
                new SpringInterpolator() : new PathInterpolator(.16f,.31f,.29f,1);
    }
}
