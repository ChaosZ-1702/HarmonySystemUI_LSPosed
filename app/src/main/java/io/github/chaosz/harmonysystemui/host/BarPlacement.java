package io.github.chaosz.harmonysystemui.host;

import android.view.View;
import android.view.ViewGroup;

/** Own only the displacement we actually made. The real text, scroll implementation,
 * accessibility and clock hit box travel with the view. Never rewrite any label. */
final class BarPlacement implements AutoCloseable {
    private View target;
    private float offset, scale = 1;
    private ViewGroup.LayoutParams params;
    private int original, assigned, natural;

    boolean available(View v) {
        if (target != v) close();
        return v == null || v.getTranslationX() == offset && v.getScaleX() == scale
                && (params == null || params == v.getLayoutParams() && params.width == assigned)
                && v.getTranslationY() == 0 && v.getScaleY() == 1 && v.getRotation() == 0
                && v.getAlpha() == 1 && v.getTransitionAlpha() == 1 && v.getAnimation() == null
                && !v.hasTransientState() && v.getClipBounds() == null;
    }

    int width(View v) {
        if (v == null) return 0;
        return params != null ? natural : v.getWidth();
    }

    /** A parent may also have a translation, e.g. an ongoing unlock animation.
     * Do not undo that translation or place a child outside an intermediate clip. */
    static int origin(View v, View root) {
        int x = v.getLeft();
        while (v != root) {
            if (!(v.getParent() instanceof View parent) || parent.getScaleX()!=1
                    || parent.getRotation()!=0 || parent.getScrollX()!=0) return Integer.MIN_VALUE;
            if (parent == root) return x;
            x += Math.round(parent.getX());
            v = parent;
        }
        return 0;
    }

    static boolean fits(View v, View root, int left, int right) {
        if (v == null) return true;
        if (!(v.getParent() instanceof View parent) || left<0 || right<=left || right>root.getWidth()) return false;
        while (parent != root) {
            int start = origin(parent,root)+Math.round(parent.getTranslationX());
            if (left<start || right>start+parent.getWidth() || !(parent.getParent() instanceof View next))
                return false;
            parent = next;
        }
        return origin(v,root)!=Integer.MIN_VALUE;
    }

    void position(View v, View root, int left, int width, boolean constrain) {
        if (v==null) { close(); return; }
        target = v;
        if (constrain && width < width(v)) {
            // HwOperatorNameParentView owns the single-line ellipsizing/scrolling children.
            // Let it remeasure at the allocated width, without changing its visibility flags.
            if (params == null) {
                params = v.getLayoutParams();
                original = params.width;
                natural = v.getWidth();
            }
            if (params.width!=width) {
                params.width = assigned = width;
                v.requestLayout();
            } else assigned=width;
        } else resetWidth();
        // Only the first pending measure needs the fit transform on a constrained operator.
        // The clock uses the source squeeze factor without changing the font size.
        float next = Math.min(1f,width/(float)Math.max(1,v.getWidth()));
        float dx = left-origin(v,root)-v.getPivotX()*(1-next);
        if (v.getScaleX()!=next) v.setScaleX(scale=next);
        if (v.getTranslationX()!=dx) v.setTranslationX(offset=dx);
    }

    private void resetWidth() {
        if (params == null) return;
        if (target.getLayoutParams()==params && params.width==assigned) {
            params.width = original;
            target.requestLayout();
        }
        params=null;
    }

    @Override public void close() {
        if (target==null) return;
        resetWidth();
        if (target.getScaleX()==scale && scale!=1) target.setScaleX(1);
        if (target.getTranslationX()==offset && offset!=0) target.setTranslationX(0);
        target=null;
        offset=0;
        scale=1;
    }
}
