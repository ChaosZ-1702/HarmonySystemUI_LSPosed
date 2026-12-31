package com.hihonor.systemui.dynamicserver.view.dynamiccapsule;

public final class HnCapsuleClockLayout extends android.widget.FrameLayout {
    public boolean mIsMmssFormat=true;
    public android.widget.Chronometer mClockMmss,mClockHhmmss;
    public HnCapsuleClockLayout(android.content.Context c) {
        super(c);
        addView(mClockMmss=new android.widget.Chronometer(c),-1,-1);
    }
}
