package io.github.chaosz.harmonysystemui.core;

/** Phone ClockStatusView 0x440f3a, StatusBarClockIconVm 0x443b0a and 0x443cda. */
public final class ClockRules {
    public static final int WEIGHT = 600;
    public static final int SIZE = 15;
    public static final int CARRIER_SIZE = 13;
    public static final int HOLD_MS = 750;
    public static final int MOVEMENT = 10;
    public static final int DURATION_MS = 15 * 60 * 1000;
    private long down = -1;
    private float x, y, limit;

    public boolean begin(long id, float x, float y, float density) {
        cancel();
        if (id < 0 || !Float.isFinite(x + y) || !Float.isFinite(density) || density <= 0) return false;
        down = id;
        this.x = x;
        this.y = y;
        limit = MOVEMENT * density;
        return true;
    }

    public boolean move(long id, float x, float y) {
        float dx = x - this.x, dy = y - this.y;
        if (down != id || !(dx * dx + dy * dy <= limit * limit)) cancel();
        return waiting();
    }

    public boolean waiting() { return down >= 0; }
    public long due() { return down + HOLD_MS; }
    public void cancel() { down = -1; }

    public boolean fire(long now) {
        if (!waiting() || now < due()) return false;
        cancel();
        return true;
    }

    /** Milliseconds to the next real second. Stop at the deadline, even between ticks. */
    public static long delay(long elapsed, long wallTime) {
        return elapsed < 0 || elapsed >= DURATION_MS ? 0
                : Math.min(DURATION_MS - elapsed, 1000 - Math.floorMod(wallTime, 1000L));
    }
}
