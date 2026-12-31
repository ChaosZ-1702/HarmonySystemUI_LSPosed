package com.android.systemui.statusbar.notification.row;

// Signature fixture only. No OEM code or services.
import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

public final class NotificationContentView extends FrameLayout {
    public int mAnimationStartVisibleType=-1, mVisibleType;
    public boolean mUserExpanding;
    public Object mContainingNotification, mNotificationEntry, mExpandedRemoteInput, mHeadsUpRemoteInput;
    public Object mShownWrapper, current;
    public View mContractedChild, mExpandedChild, mHeadsUpChild;

    public NotificationContentView(Context c) { super(c); }
    public Object getVisibleWrapper() { return current; }
}
