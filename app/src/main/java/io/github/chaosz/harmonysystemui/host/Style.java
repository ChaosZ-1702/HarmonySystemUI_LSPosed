package io.github.chaosz.harmonysystemui.host;

import android.graphics.Typeface;
import android.view.View;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Undo;

/** Remember the exact property, then relinquish it if the host writes a newer value. */
final class Style implements AutoCloseable {
    private Throwable failed;
    private final Undo undo = new Undo(e -> failed = e);

    void restore(Runnable action) { undo.add(action); }

    void font(TextView v, int weight, boolean tabular) {
        if (v == null) return;
        Typeface old = v.getTypeface();
        Typeface face = Typeface.create(old, weight, old != null && old.isItalic());
        if (face != old) {
            restore(() -> { if (v.getTypeface() == face) v.setTypeface(old); });
            v.setTypeface(face);
        }
        String features = v.getFontFeatureSettings();
        if (tabular && (features == null || !features.contains("pnum") && !features.contains("tnum"))) {
            String tnum = features == null || features.trim().isEmpty() ? "'tnum'" : features + ", 'tnum'";
            restore(() -> { if (tnum.equals(v.getFontFeatureSettings())) v.setFontFeatureSettings(features); });
            v.setFontFeatureSettings(tnum);
        }
    }

    void padding(View v, int start, int top, int end, int bottom) {
        boolean relative = v.isPaddingRelative();
        int a = relative ? v.getPaddingStart() : v.getPaddingLeft();
        int b = v.getPaddingTop();
        int c = relative ? v.getPaddingEnd() : v.getPaddingRight();
        int d = v.getPaddingBottom();
        if (v.getPaddingStart() == start && b == top && v.getPaddingEnd() == end && d == bottom) return;
        restore(() -> {
            if (v.getPaddingStart() != start || v.getPaddingEnd() != end
                    || v.getPaddingTop() != top || v.getPaddingBottom() != bottom) return;
            if (relative) v.setPaddingRelative(a, b, c, d);
            else v.setPadding(a, b, c, d);
        });
        v.setPaddingRelative(start, top, end, bottom);
    }

    @Override public void close() {
        undo.close();
        if (failed != null) throw new IllegalStateException(failed);
    }
}
