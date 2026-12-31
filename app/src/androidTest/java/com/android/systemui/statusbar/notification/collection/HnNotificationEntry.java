package com.android.systemui.statusbar.notification.collection;

// Signature fixture only. No OEM code or services.
import android.service.notification.StatusBarNotification;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;

public final class HnNotificationEntry {
    public HnExpandableNotificationRow row;
    public StatusBarNotification mSbn;
    public boolean mRemoteEditImeVisible, cancelled, mIsDynamicCard, mIsCustomViewNotif, mIsForceReinflate;
    public enum Dismiss { NOT_DISMISSED, DISMISSED }
    public Dismiss mDismissState=Dismiss.NOT_DISMISSED;
    public boolean isCanceled() { return cancelled; }
    public HnNotificationEntry(HnExpandableNotificationRow row) { this.row=row; }
}
