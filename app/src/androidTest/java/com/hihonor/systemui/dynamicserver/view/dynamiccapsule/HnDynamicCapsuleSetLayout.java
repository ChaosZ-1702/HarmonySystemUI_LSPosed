package com.hihonor.systemui.dynamicserver.view.dynamiccapsule;

public final class HnDynamicCapsuleSetLayout extends android.widget.FrameLayout {
    public boolean mIsCapsuleHidedByUser, mIsCapsuleInHidingStateByUser, mIsCapsuleStretchAnim, mIsAppToCapsule;
    public HnDynamicCapsuleLayout current;
    public HnDynamicCapsuleSetLayout(android.content.Context c) {
        super(c);
        addView(current=new HnDynamicCapsuleLayout(c),-1,-1);
    }
    public HnDynamicCapsuleLayout getCurrentShowCapsule() { return current; }
}
