package io.github.chaosz.harmonysystemui.core;

/**
 * Phone slider coordinates. Input is in the inner track's coordinate system. The visual axis
 * may be reversed. Keep the unbounded end point between pan samples, then bound the drawn fill.
 */
public record SliderRules(boolean brightness, int min, int max, double extent,
                          boolean horizontal, boolean rtl, double minimumFill) {
    public static final int RADIUS = 32;
    public static final int INSET = 8;
    public static final int ICON = 24;

    public SliderRules {
        if (min < 0 || max <= min || !Double.isFinite(extent) || extent <= 0 ||
                !Double.isFinite(minimumFill) || minimumFill < 0 || minimumFill > extent)
            throw new IllegalArgumentException("Invalid slider range");
    }

    public double fill(int value) {
        double offset = Math.max(min,Math.min(max,value)) - min;
        return brightness ? extent * Math.pow(offset/(max-min),1/1.8) : extent*offset/(max-min);
    }

    public int value(double length) {
        double ui = Math.min(extent, Math.max(length, 0));
        double range = max-min;
        if (brightness) return (int)Math.round(range * Math.pow(ui/extent,1.8) + min);
        return (int)Math.min(max,Math.max(min,Math.ceil(range*ui/extent) + min));
    }

    public double tap(double x, double y) {
        double point = horizontal ? (rtl ? extent-x : x) : extent-y;
        return Math.max(minimumFill,Math.min(extent,point));
    }

    public double advance(double end, double dx, double dy) {
        double delta = horizontal ? (rtl ? -dx : dx) : -dy;
        return Math.abs(delta) < Math.ulp(1d) ? end : end + delta;
    }

    public double pan(double end) { return Math.max(minimumFill,Math.min(extent,end)); }

    /** The companion uses an integer percentage, while the reference API has physical steps. */
    public int percent(double length) { return (int)Math.round(100 * fill(value(length)) / extent); }
}
