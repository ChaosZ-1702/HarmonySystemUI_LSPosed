package io.github.chaosz.harmonysystemui.host;

import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewOutlineProvider;
import io.github.chaosz.harmonysystemui.ui.Ui;

/**
 * A surface treatment for a system-owned decoration. Does not replace its drawable, alpha, touch
 * handler, ripple or blur sampler. Can also be used as a border with zero fill on a content view.
 */
final class Material implements AutoCloseable, View.OnLayoutChangeListener {
    private final View view;
    private final ViewOutlineProvider oldOutline;
    private final boolean oldClip;
    private final float radius;
    private final int stroke;
    private GradientDrawable glass;
    private final ViewOutlineProvider shaped = new ViewOutlineProvider() {
        @Override public void getOutline(View v, Outline out) {
            int w = v.getWidth(), h = v.getHeight();
            out.setRoundRect(0, 0, w, h, Math.min(radius, Math.min(w, h) * .5f));
        }
    };
    private final boolean clip;
    private int color, border;
    private boolean attached, painted;

    private Material(View view, float vp, boolean clip) {
        this.view = view;
        this.clip = clip;
        radius = Ui.dp(view.getContext(), vp);
        stroke = Math.max(1, Math.round(view.getResources().getDisplayMetrics().density * .6f));
        oldOutline = view.getOutlineProvider();
        oldClip = view.getClipToOutline();
    }

    static Material add(Style lease, View view, float radius, boolean clip, int color, int border) {
        if (view == null) return null;
        Material skin = new Material(view, radius, clip);
        lease.restore(skin::close);
        skin.attach(color, border);
        return skin;
    }

    private void attach(int fill, int line) {
        attached = true;
        if (clip) {
            view.setOutlineProvider(shaped);
            view.setClipToOutline(true);
        }
        tint(fill, line);
    }

    void tint(int fill, int line) {
        if (!attached) return;
        if ((fill >>> 24) == 0 && (line >>> 24) == 0) {
            hide();
            return;
        }
        // Clipping by itself requires neither a drawable nor an extra layout listener.
        if (glass == null) {
            glass = new GradientDrawable();
            glass.setColor(0);
        }
        if (color != fill) { color = fill; glass.setColor(fill); }
        if (border != line) { border = line; glass.setStroke((line >>> 24) == 0 ? 0 : stroke, line); }
        if (!painted) {
            painted = true;
            view.addOnLayoutChangeListener(this);
            size();
            view.getOverlay().add(glass);
        }
    }

    private void hide() {
        if (!painted) return;
        painted = false;
        view.removeOnLayoutChangeListener(this);
        view.getOverlay().remove(glass);
    }

    private void size() {
        if (!painted) return;
        glass.setBounds(0, 0, view.getWidth(), view.getHeight());
        glass.setCornerRadius(Math.min(radius, Math.min(view.getWidth(), view.getHeight()) * .5f));
    }

    @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
        if (r - l != or - ol || b - t != ob - ot) size();
    }

    @Override public void close() {
        if (!attached) return;
        attached = false;
        try { hide(); }
        finally {
            glass = null;
            if (clip && view.getOutlineProvider() == shaped) {
                view.setOutlineProvider(oldOutline);
                if (view.getClipToOutline() && !oldClip) view.setClipToOutline(false);
            }
        }
    }
}
