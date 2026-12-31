package com.android.systemui.animation.rollup;

// Signature fixture only. No OEM code or services.
import java.util.ArrayList;
import java.util.List;
public final class RollingAnimator {
    public boolean mIsExpand;
    public final List<RollingField> mFiledList = new ArrayList<>();

    public RollingAnimator(boolean opening, int count) {
        mIsExpand=opening;
        for (int i=0; i<count; i++) mFiledList.add(new RollingField(opening,i));
    }
}
