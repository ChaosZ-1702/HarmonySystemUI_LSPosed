package com.hihonor.systemui.dynamicserver.record;

import android.service.notification.StatusBarNotification;
import com.hihonor.systemui.dynamicserver.view.DynamicCardView;
public final class NotificationDynamicCardRecord {
    public StatusBarNotification sbn;
    public int userId;
    public boolean is2x2Card, mCustomLockScreenInteraction;
    public DynamicCardView dynamicCardView;
}
