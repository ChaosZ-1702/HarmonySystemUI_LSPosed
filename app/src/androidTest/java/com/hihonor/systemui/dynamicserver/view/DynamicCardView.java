package com.hihonor.systemui.dynamicserver.view;

import android.view.View;
import android.widget.FrameLayout;
import com.hihonor.systemui.dynamicserver.record.NotificationDynamicCardRecord;

public final class DynamicCardView extends FrameLayout {
    public enum State { NORMAL, REMOVING }
    public State mDynamicStatus=State.NORMAL;
    public NotificationDynamicCardRecord mDynamicCardRecord=new NotificationDynamicCardRecord();
    public View mRemoteView;
    public HnGoogleCardLayout mGoogleCardLayout;
    public boolean mIsAnimatingDismiss,mIsMenuContainerVisible,mIsTouchInContainer,mIsHeadsUp;
    public boolean keyguard;
    public float maxRadius=14;
    public DynamicCardView(android.content.Context c) {
        super(c);
        mDynamicCardRecord.dynamicCardView=this;
        addView(mGoogleCardLayout=new HnGoogleCardLayout(c),-1,-1);
        mGoogleCardLayout.addView(mRemoteView=new FrameLayout(c),-1,-1);
    }
    public boolean isKeyguardState$3() { return keyguard; }
    public View getCardContentView() { return mGoogleCardLayout; }
    public Object getRoundableState() { return this; }
    public void setMaxRadius(float radius) { maxRadius=radius; }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); }
}
