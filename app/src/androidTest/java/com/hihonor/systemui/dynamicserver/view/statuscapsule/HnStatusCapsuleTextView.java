package com.hihonor.systemui.dynamicserver.view.statuscapsule;

public final class HnStatusCapsuleTextView extends android.widget.FrameLayout {
    public android.widget.TextView mCurrentTextView;
    public HnStatusCapsuleTextView(android.content.Context c) {
        super(c);
        addView(mCurrentTextView=new android.widget.TextView(c),-1,-1);
    }
}
