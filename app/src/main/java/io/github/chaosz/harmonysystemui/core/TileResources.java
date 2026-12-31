package io.github.chaosz.harmonysystemui.core;

import io.github.chaosz.harmonysystemui.core.Controls.Key;

/**
 * Static artwork actually used by the PTP tile mappers. A process/disabled/unknown
 * picture cannot confirm a change, even when the integer state already says active.
 */
public record TileResources(String still, String motion) {
    private static final TileResources[][] TABLE = new TileResources[Key.values().length][2];

    static {
        pair(Key.WIFI, "wifi_tile", "wlan");
        pair(Key.BLUETOOTH, "bluetooth_tile", "bluetooth");
        pair(Key.DATA, "dataswitch_tile", "mobiledataz");
        pair(Key.HOTSPOT, "hotspot_tile", "hotspot");
        pair(Key.FLASH, "flashlight_tile", "flashlight");
        pair(Key.AIRPLANE, "airplanemode_tile", "flightmode");
        pair(Key.LOCATION, "gps_tile", "location");
        pair(Key.ROTATE, "rotation_tile", "autorotate");
        pair(Key.NFC, "nfc_tile", "nfc");
        pair(Key.READING, "ebook", "ebook");
        pair(Key.EYE, "eyecomfort_tile", "eye");
        pair(Key.SHARE, "instantshare_tile", "honor_share");
        pair(Key.CAST, "wireless_projection", null);
        set(Key.DARK, false, "darkmode_tile_off", "ic_motion_darkmode_off");
        set(Key.DARK, true, "motion_darkmode_on_00022", "ic_motion_darkmode_on");
        // These two are actions. H publishes INACTIVE even though one name ends in "_on".
        set(Key.SCREENSHOT, false, "ic_screenshot_tile_on", null);
        set(Key.SCAN, false, "ic_qr_code_scanner", null);
    }

    private static void pair(Key key, String name, String action) {
        for (int i = 0; i < 2; i++) {
            String suffix = i == 0 ? "_off" : "_on";
            set(key, i != 0, "ic_" + name + suffix, action == null ? null : "ic_motion_" + action + suffix);
        }
    }

    private static void set(Key key, boolean on, String still, String motion) {
        TABLE[key.ordinal()][on ? 1 : 0] = new TileResources(still, motion);
    }

    public static TileResources forState(Key key, boolean on) {
        return key == null ? null : TABLE[key.ordinal()][on ? 1 : 0];
    }

    public boolean accepts(String resource, String animated) {
        return still.equals(resource) && (animated == null || animated.equals(motion));
    }
}
