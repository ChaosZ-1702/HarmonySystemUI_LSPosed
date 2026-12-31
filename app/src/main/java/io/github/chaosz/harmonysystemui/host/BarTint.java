package io.github.chaosz.harmonysystemui.host;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

/** A split screen can have dark and light icons in the same status bar. Prefer the
 * color the system applied to each leaf, including stateful lists and transitions. */
final class BarTint {
    private final int[] xy = new int[2];
    private final Rect region = new Rect();
    private int base;
    private boolean started;
    private int merged;

    void update(View root) {
        base = Names.number(root, "mIconTint");
        region.set((Rect) Names.get(root, "mTintArea"));
    }

    int base() { return base; }
    boolean uniform(View bar) {
        if (region.isEmpty()) return true;
        bar.getLocationOnScreen(xy);
        return region.top<=0 && region.left<=xy[0] && region.right>=xy[0]+bar.getWidth();
    }

    static boolean inside(Rect area, int x, int width) {
        if (area.isEmpty()) return true;
        if (area.top > 0) return false;
        if (width == 0) return x >= area.left && x <= area.right;
        int overlap = Math.min(x + width, area.right) - Math.max(x, area.left);
        return overlap * 2 > width;
    }

    int image(View target) {
        if (target instanceof ImageView image) {
            ColorStateList state = image.getImageTintList();
            if (state != null) return state.getColorForState(image.getDrawableState(), state.getDefaultColor());
        }
        if (region.isEmpty()) return base;
        target.getLocationOnScreen(xy);
        // Outside the region the host uses a mutable default. Do not guess the wallpaper color.
        return inside(region, xy[0], target.getWidth()) ? base : Color.TRANSPARENT;
    }

    void beginCells() {
        started = false;
        merged = Color.TRANSPARENT;
    }

    boolean include(View view) {
        int value = image(view);
        if (Color.alpha(value) == 0 || started && value != merged) return false;
        started = true;
        merged = value;
        return true;
    }

    int cells() { return merged; }

    int stack(ViewGroup group) {
        View primary = Names.find(group, "iv_primary_signal");
        View secondary = Names.find(group, "iv_secondary_signal");
        if (primary != null || secondary != null) {
            if (!OverlaySlot.visible(primary) || !OverlaySlot.visible(secondary)) return Color.TRANSPARENT;
            int first = image(primary);
            return first == image(secondary) ? first : Color.TRANSPARENT;
        }
        // AndroidView can be in a separate view namespace. Use the same flow as LocalContentColor.
        Object binding = Names.get(group.getChildAt(0), "binding");
        Object flow = binding == null ? null : Names.get(binding, "$iconTint");
        Object value = flow == null ? null : Names.call(flow, "getValue");
        return value instanceof Integer ink ? ink : Color.TRANSPARENT;
    }
}
