package io.github.chaosz.harmonysystemui.host;

import android.graphics.Rect;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import io.github.chaosz.harmonysystemui.core.StatusRules;
import java.lang.reflect.Field;
import java.util.WeakHashMap;

/** Restrict just the physical status strip, never the notification shelf, AOD or the list itself. */
final class BarBudget implements AutoCloseable {
    static final String HOST = "com.android.systemui.statusbar.phone.HwNotificationIconContainer";
    private static final WeakHashMap<ViewGroup, Integer> capacity = new WeakHashMap<>();
    private ViewGroup bound;
    private int last = -1;
    private final int[] xy = new int[2];
    private DisplayCutout hole;
    private Rect top;

    void update(View root, View band, float density, boolean rtl) {
        if (band == null || root.getWidth() != root.getRootView().getWidth()
                || Names.flag(root, "mIsLeftCornerNotch") || !OverlaySlot.visible(band)) {
            close();
            return;
        }
        // This parent starts after the operator, clock and any migrated status icons. Its end
        // is independent of mMaxIcons. Never feed the constrained child's width back into layout.
        View area = Names.find(band, "notification_icon_area");
        View child = area == null ? null : Names.find(area, "notificationIcons");
        if (!(child instanceof ViewGroup icons) || !RadioModels.is(child, HOST) || child.getParent() != area
                || !OverlaySlot.visible(area) || !child.isShown() || child.getAlpha() != 1
                || area.getScaleX() != 1 || child.getScaleX() != 1 || child.getTranslationX() != 0) {
            close();
            return;
        }
        int step = Names.number(child, "mIconWidth");
        area.getLocationInWindow(xy);
        int left = xy[0] + area.getPaddingLeft();
        int right = xy[0] + area.getWidth() - area.getPaddingRight();
        WindowInsets insets = root.getRootWindowInsets();
        DisplayCutout current = insets == null ? null : insets.getDisplayCutout();
        if (current != hole) {
            hole = current;
            top = hole == null ? null : hole.getBoundingRectTop();
        }
        if (top != null && !top.isEmpty() && top.bottom > xy[1] && top.top < xy[1] + area.getHeight()
                && top.right > left && top.left < right) {
            int gap = (int) (2 * density);
            if (rtl) left = top.right + gap;
            else right = top.left - gap;
        }
        int pixels = right - left - child.getPaddingLeft() - child.getPaddingRight();
        int cells = StatusRules.capacity(pixels, density, step);
        // The host already checks individual notch collisions, including a partly visible dot.
        if (cells < 1) { close(); return; }
        if (icons != bound) close();
        if (last == cells) return;
        bound = icons;
        last = cells;
        synchronized (capacity) { capacity.put(icons, cells); }
        icons.requestLayout();
    }

    /** Called immediately around one original measure, dot measurement or translation pass.
     * The binder can change the user's ceiling between passes. No persistent write is made.
     */
    static AutoCloseable enter(ViewGroup icons) throws IllegalAccessException {
        Integer cells;
        synchronized (capacity) { cells = capacity.get(icons); }
        if (cells == null || !icons.isAttachedToWindow()) return null;
        Field limit = Names.field(icons.getClass(), "mMaxIcons");
        int nativeLimit = limit.getInt(icons);
        int allowed = StatusRules.nativeLimit(nativeLimit, icons.getChildCount(), cells);
        if (allowed == nativeLimit) return null;
        AutoCloseable restore = () -> {
            if (limit.getInt(icons) == allowed) limit.setInt(icons, nativeLimit);
        };
        limit.setInt(icons, allowed);
        return restore;
    }

    @Override public void close() {
        if (bound == null) return;
        ViewGroup old = bound;
        bound = null;
        last = -1;
        synchronized (capacity) { capacity.remove(old); }
        if (old.isAttachedToWindow()) old.requestLayout();
    }
}
