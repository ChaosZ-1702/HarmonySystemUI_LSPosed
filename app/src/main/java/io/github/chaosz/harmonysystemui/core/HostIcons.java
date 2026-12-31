package io.github.chaosz.harmonysystemui.core;

import static io.github.chaosz.harmonysystemui.core.StatusRules.*;

/** Explicit allowlist of visible SystemUI drawable entries from the verified release. */
public final class HostIcons {
    private HostIcons() {}

    /** Do not infer a technology from the number of bars, carrier name or a marketing label. */
    public static Radio radio(String id) {
        return switch (id) {
            case "stat_sys_data_fully_connected_1x" -> Radio.X;
            case "stat_sys_data_connected_h", "stat_sys_data_connected_c_h", "stat_sys_data_fully_connected_h",
                    "ic_h_mobiledata_updated", "stat_sys_signal_roam_type_h" -> Radio.H;
            case "stat_sys_data_connected_hplus", "stat_sys_data_connected_c_hplus",
                    "stat_sys_data_fully_connected_hplus", "ic_h_plus_mobiledata_updated" -> Radio.HP;
            case "stat_sys_data_connected_2g", "stat_sys_data_fully_connected_2g", "stat_sys_signal_type_2g",
                    "stat_sys_signal_roam_type_2g",
                    "stat_sys_data_connected_c1_2g", "stat_sys_data_connected_c2_2g",
                    "stat_sys_data_connected_c_2g" -> Radio.G2;
            case "stat_sys_data_connected_3g", "stat_sys_data_connected_c_3g",
                    "stat_sys_data_fully_connected_3g", "ic_3g_mobiledata_updated" -> Radio.G3;
            case "stat_sys_data_connected_4g", "stat_sys_data_fully_connected_4g", "stat_sys_signal_roam_type_4g",
                    "stat_sys_data_connected_4glte", "ic_4g_mobiledata_updated", "ic_4g_lte_mobiledata_updated" -> Radio.G4;
            case "stat_sys_data_fully_connected_4gplus", "stat_sys_data_connected_c_4gplus",
                    "stat_sys_data_fully_connected_4glte_plus",
                    "ic_4g_plus_mobiledata_updated", "ic_4g_lte_plus_mobiledata_updated" -> Radio.G4P;
            case "stat_sys_data_connected_5g",
                    "stat_sys_data_connected_5g_cust", "ic_5g_mobiledata_updated" -> Radio.G5;
            case "stat_sys_data_connected_5ga" -> Radio.G5A;
            default -> Radio.UNKNOWN;
        };
    }

    /**
     * UCT and Telecom can publish independent master, data, and roaming layers. In the UCT
     * master slot, the resource named roam_type_4g also means ordinary LTE. Only the explicit
     * R in that same slot enables the roaming interpretation of the companion layer.
     */
    public static Sim carrier(int bars, String master, String extra, String data, Flow flow) {
        if ("stat_sys_signal_type_roam".equals(master)) {
            if (!data.isEmpty() || extra.isEmpty()) return null;
            Radio network = radio(extra);
            if (network == Radio.UNKNOWN && !extra.equals("stat_sys_signal_type_roam")) return null;
            return new Sim(bars, network, true, flow, false);
        }
        if (!extra.isEmpty() || !master.isEmpty() && !data.isEmpty()) return null;
        String name = master.isEmpty() ? data : master;
        Radio network = radio(name);
        if (network == Radio.UNKNOWN && !name.isEmpty()) return null;
        return new Sim(bars, network, false, flow, false);
    }

    public static int bars(String id) {
        // A crossed-out "null" icon carries a separate service warning. Keep it native.
        boolean five = id.startsWith("stat_sys_signal_five_");
        String prefix = five ? "stat_sys_signal_five_" : "stat_sys_signal_";
        int start = prefix.length();
        if (!id.startsWith(prefix) || id.length() <= start) return -1;
        int v = id.charAt(start) - '0';
        if (v < 0 || v > (five ? 5 : 4) || id.length() != start + 1
                && !id.substring(start + 1).equals("_fully") && !id.substring(start + 1).equals("_small"))
            return -1;
        // The four-bin artwork has no separate fifth step.
        return five ? v : Math.round(v * 5f / 4);
    }

    public static Wifi wifi(String name) {
        int n = name.endsWith("_fully") ? name.length() - 6 : name.length();
        if (n < 2) return null;
        int level = name.charAt(n - 1) - '0';
        if (level < 0 || level > 4) return null;
        return switch (name.substring(0, n - 1)) {
            case "stat_sys_wifi_signal_" -> new Wifi(level, 0, false, Flow.NONE, false, false);
            case "stat_sys_wifi6_signal_" -> new Wifi(level, 6, false, Flow.NONE, false, false);
            case "stat_sys_wifi7_signal_" -> new Wifi(level, 7, false, Flow.NONE, false, false);
            case "stat_sys_wifi7_plus_signal_" -> new Wifi(level, 7, true, Flow.NONE, false, false);
            case "stat_sys_charged_wifi_signal_" -> new Wifi(level, 0, false, Flow.NONE, false, true);
            // Dual-WLAN has a second badge that must not disappear.
            default -> null;
        };
    }

    public static Accessory accessory(String name) {
        String bluetooth = "ic_hnstatusbar_bluetooth_battery";
        String earphone = "ic_hnstatusbar_earphone_battery";
        boolean headset = name.startsWith(earphone);
        if (!headset && !name.startsWith(bluetooth)) return null;
        String suffix = name.substring(headset ? earphone.length() : bluetooth.length());
        if (suffix.equals("100")) return new Accessory(headset, 100);
        if (suffix.length() != 2 || suffix.charAt(1) != '0') return null;
        int decile = suffix.charAt(0) - '0';
        return decile > 0 && decile < 10 ? new Accessory(headset, decile * 10) : null;
    }

    public static Mark mark(String drawable) {
        return switch (drawable) {
            case "stat_sys_alarm" -> Mark.ALARM;
            case "stat_sys_data_bluetooth" -> Mark.BLUETOOTH;
            case "stat_sys_data_bluetooth_connected" -> Mark.PAIRED;
            case "stat_sys_nfc" -> Mark.NFC;
            case "stat_sys_ringer_silent" -> Mark.MUTE;
            case "stat_sys_ringer_vibrate" -> Mark.VIBRATE;
            case "stat_sys_vpn_ic" -> Mark.VPN;
            case "stat_sys_hotspot" -> Mark.HOTSPOT;
            case "ic_statusbar_hd" -> Mark.HD;
            case "stat_sys_hd_plus", "ic_statusbar_hd_plus" -> Mark.VOLTE_PLUS;
            case "ic_headset" -> Mark.HEADSET;
            case "stat_sys_cast" -> Mark.SCREEN;
            case "stat_sys_location" -> Mark.LOCATION;
            default -> null;
        };
    }

    public static Flow flow(String name) {
        return switch (name) {
            case "stat_sys_signal_in", "stat_sys_wifi_in" -> Flow.IN;
            case "stat_sys_signal_out", "stat_sys_wifi_out" -> Flow.OUT;
            case "stat_sys_signal_inout", "stat_sys_wifi_inout" -> Flow.BOTH;
            case "single_stat_sys_signal_connected", "stat_sys_wifi_none" -> Flow.IDLE;
            default -> Flow.NONE;
        };
    }
}
