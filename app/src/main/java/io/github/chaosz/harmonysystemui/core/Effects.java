package io.github.chaosz.harmonysystemui.core;

/** Phone constants from the verified packages. tools/effects_replay.py checks the evidence. */
public final class Effects {
    private Effects() {}

    // SceneBoard BackgroundBlurView -> launcherbasic StyleConstants.STYLE_BG_LARGE_LIGHT.
    public static final float SCENE_RADIUS = 45f;
    public static final int HEAD_RADIUS = 40;
    public static final int HEAD_MS = 300;
    public static final int GROUP_MS = 333;
    public static final int INSERT_MS = 200, DELETE_MS = 100;
    public static final float SCALE = .7f;
    public static final int ICON_LAYOUT_MS = 100, ICON_DELAYED_LAYOUT_MS = 333;
    public static final int SYSTEM_ICON_OFFSET_MS = 33;
    public static final float ICON_RESPONSE = .513f, ICON_DAMPING = .792f;

    public static int iconLayoutMs(int delay, boolean immediate) {
        return immediate ? 0 : delay==0 ? ICON_LAYOUT_MS : ICON_DELAYED_LAYOUT_MS;
    }
    public static final int APPEAR_MS = 250, DISAPPEAR_MS = 250;
    // DISAPPEAR_DELAY_INTERVAL is declared, but hideControlCenterAnim actually resets all rows together.
    public static final int STAGGER_IN = 32, STAGGER_OUT = 16;
    public static final int ROW_OFFSET_PX = 150;
    public static final float ROW_SCALE = .9f;

    public static int rowDelay(boolean entering, int row) {
        if (row < 0 || row > 64) throw new IllegalArgumentException("row");
        return entering ? STAGGER_IN * row : 0;
    }

    public static int rowDuration(boolean entering) { return entering ? APPEAR_MS : DISAPPEAR_MS; }

    public static int span(boolean entering, int count) {
        return count == 0 ? 0 : rowDuration(entering) + rowDelay(entering, count - 1);
    }

    public static final int TOGGLE_ON = 0xff0a59f7, TOGGLE_ON_NIGHT = 0xff317af7;
    public static final int TILE_DAY = 0x99ffffff, TILE_NIGHT = 0xd8202224;
    public static final int NOTICE_DAY = 0x99fafafa, NOTICE_NIGHT = 0x00050505;
    public static final int NOTICE_EDGE = 0x33ffffff, NOTICE_EDGE_NIGHT = 0x30ffffff;
    public static final int MAX_BLUR_STEPS = 8;
    public static final int MAX_BLUR_SIDE_PX = 512;

    public static float clamp(float value) {
        return Float.isFinite(value) ? Math.min(1f, Math.max(0f, value)) : 0f;
    }
    public static float radius(float progress) { return SCENE_RADIUS * clamp(progress); }
    public static float saturation(float progress) { return 1f + .2f * clamp(progress); }

    public static int step(float progress, boolean hardware, boolean restricted) {
        return hardware && !restricted ? Math.round(clamp(progress) * MAX_BLUR_STEPS) : 0;
    }

    /** Analytic mass-one damped spring with zero initial velocity. Does not drive a timer. */
    private static float spring(float seconds, float damping) {
        if (!Float.isFinite(seconds) || seconds <= 0) return 0;
        if (seconds >= 1) return 1;
        double half = damping * .5;
        double frequency = Math.sqrt(228 - half * half);
        double phase = seconds * frequency;
        return (float)(1 - Math.exp(-half * seconds) *
                (Math.cos(phase) + half / frequency * Math.sin(phase)));
    }

    public static float swipe(float progress) {
        float t = clamp(progress);
        return t == 1 ? 1 : spring(t * .50f, 23);
    }
    public static float toggle(float progress) {
        float t = clamp(progress);
        return t == 1 ? 1 : spring(t * .60f, 30);
    }

    /** Duration in both builds. The optional companion uses pre-rendered masks, without a Lottie runtime. */
    public static int feedbackMs(Controls.Key key, boolean turningOn, boolean dark) {
        int frames = switch (key) {
            case WIFI, AIRPLANE, NFC -> 41;
            case BLUETOOTH, LOCATION -> 51;
            case ROTATE -> !dark ? 45 : turningOn ? 48 : 36;
            case DATA -> 36;
            case HOTSPOT -> 47;
            case FLASH -> 48;
            case READING -> 39;
            case EYE -> 43;
            case MEDIA -> 30;
            default -> 0;
        };
        return frames == 0 ? APPEAR_MS : Math.round(frames * (1000f / 60));
    }
}
