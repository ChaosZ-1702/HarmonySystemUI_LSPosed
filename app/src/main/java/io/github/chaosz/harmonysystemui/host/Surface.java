package io.github.chaosz.harmonysystemui.host;

import io.github.chaosz.harmonysystemui.core.Settings.Part;

/** Separate the host's always-present View roots from the optional presentation layer. */
enum Surface {
    BAR(Part.STATUS, "statusbar.HwStatusbarContents"),
    GRID(Part.CONTROL, "controllercenter.HnControlCenterContainer"),
    HEADER(Part.CONTROL, "controllercenter.HnControlCenterHeader"),
    MEDIA(Part.CONTROL, "media.HnControlCenterMediaView"),
    SLIDER(Part.CONTROL, "settings.brightness.HnCentralSliderView"),
    LIST(Part.NOTICE, "statusbar.notification.stack.NotificationStackScrollLayout"),
    ROW(Part.NOTICE, "statusbar.notification.row.ExpandableNotificationRow"),
    LIVE_CARD(Part.NOTICE, LiveCard.TYPE),
    STATUS_CAPSULE(Part.NOTICE, LiveCapsule.COLOR),
    DYNAMIC_CAPSULE(Part.NOTICE, LiveCapsule.LIVE);

    final Part part;
    final String host;

    Surface(Part part, String host) {
        this.part = part;
        this.host = host.startsWith("com.") ? host : "com.android.systemui." + host;
    }
}
