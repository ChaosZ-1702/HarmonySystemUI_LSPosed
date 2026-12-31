package io.github.chaosz.harmonysystemui.core;

/**
 * Phone NotificationContentView, separate from the compact banner and live templates.
 * Android uses the current typography scale for fp. Never truncate platform text to match
 * the three-line preview, or shrink an enlarged system label.
 */
public final class NoticeMetrics {
    private NoticeMetrics() {}
    public static final int TEXT = 14, LINE = 20, TIME = 12, MAX_LINES = 3;
    public static final int APP = 32, THUMB = 28, RADIUS = 8, PADDING = 12;
    public static final int TITLE_WEIGHT = 500, BODY_WEIGHT = 400;
    // PTP framework's magic_text_size_caption1 and notification_right_icon_size.
    public static final int HOST_TEXT = 13, HOST_THUMB = 40;

    /** Only the single step from a known caption size is eligible. */
    public static boolean canGrow(float old, float source, float target, float fontScale) {
        return fontScale >= .5f && fontScale <= 1.15f && source > .5f && target > old
                && Float.isFinite(target) && Math.abs(old - source) <= .51f;
    }

    /** Avoid a likely line break before changing any view. Reject all non-finite widths. */
    public static boolean space(float used, int width, float old, float target) {
        return used > 0 && width > 0 && old > 0 && target >= old && Float.isFinite(used)
                && Float.isFinite(target) && used * (target / old) + 1 <= width;
    }
}
