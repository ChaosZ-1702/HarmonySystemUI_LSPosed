package com.android.systemui.statusbar.phone;

// Signature fixture only. No OEM code or services.
public final class HwNotificationIconContainer extends NotificationIconContainer {
    public int mIconWidth;
    public HwNotificationIconContainer(android.content.Context c) { super(c); }
    @Override protected void onMeasure(int widthSpec, int heightSpec) { super.onMeasure(widthSpec, heightSpec); }
    public int getDotIconWidth() { return mIconWidth; }
}
