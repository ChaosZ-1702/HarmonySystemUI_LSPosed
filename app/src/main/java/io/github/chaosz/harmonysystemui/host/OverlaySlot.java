package io.github.chaosz.harmonysystemui.host;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import java.util.Objects;

/**
 * A non-interactive surface at the original icon. For a leaf keep the host's drawing order,
 * including sibling badges (no internet, metered WLAN, HD superscripts). Only hide the old pixels
 * after a successful raster pass. Native focus, visibility, description and hit testing stay intact.
 */
final class OverlaySlot implements AutoCloseable {
    interface Renderer { void paint(Canvas canvas); }
    private View source;
    private ViewGroup parent;
    private View layer;
    private BitmapDrawable surface;
    private Object state;
    private int x, y, width, height;
    private float scale;
    private final boolean allowFinished;
    boolean used;

    OverlaySlot() { this(false); }
    OverlaySlot(boolean allowFinished) { this.allowFinished = allowFinished; }

    boolean covers(View view) { return view == source && surface != null; }

    static boolean moving(Drawable drawable, int depth) {
        if (depth > 3 || drawable == null) return true;
        if (drawable instanceof Animatable anim && anim.isRunning()) return true;
        if (drawable instanceof LayerDrawable layers) {
            if (layers.getNumberOfLayers() > 12) return true;
            for (int i = 0; i < layers.getNumberOfLayers(); i++)
                if (moving(layers.getDrawable(i), depth + 1)) return true;
        }
        Drawable current = drawable.getCurrent();
        return current != drawable && moving(current, depth + 1);
    }

    static boolean visible(View v) {
        return v != null && v.isAttachedToWindow() && v.isShown()
                && v.getAlpha() == 1 && v.getWidth() > 0 && v.getHeight() > 0;
    }

    private boolean stable(View v, ViewGroup owner) {
        if (!visible(v) || !visible(owner) || v.getAnimation() != null || v.hasTransientState()
                || v.getRotation() != 0 || v.getRotationX() != 0 || v.getRotationY() != 0
                || v.getScaleX() != 1 || v.getScaleY() != 1 || v.getClipBounds() != null
                || owner.getScrollX() != 0 || owner.getScrollY() != 0) return false;
        float alpha = v.getTransitionAlpha();
        if (v instanceof ImageView image) {
            return alpha == 1 && image.getDrawable() != null
                    && (allowFinished ? !moving(image.getDrawable(),0) : !(image.getDrawable() instanceof Animatable))
                    && image.getImageAlpha() == (v == source ? 0 : 255);
        }
        return v == source ? alpha == 0 : alpha == 1;
    }

    void show(View target, Object key, float designWidth, float designHeight, Renderer renderer) {
        used = true;
        if (target != source || target != null && target.getParent() != parent) close();
        if (target == null || !(target.getParent() instanceof ViewGroup owner) || !stable(target, owner)
                || !(designWidth > 0 && designHeight > 0)) {
            close();
            return;
        }
        int w = target.getWidth(), h = target.getHeight();
        int left = Math.round(target.getX()), top = Math.round(target.getY());
        float density = target.getResources().getDisplayMetrics().density;
        float ratio = Math.min(density, Math.min(w / designWidth, h / designHeight));
        if (left < 0 || top < 0 || left + w > owner.getWidth() || top + h > owner.getHeight()
                || ratio < .65f * density || w > 1024 || h > 512 || w * h > 160000) {
            close();
            return;
        }
        if (target instanceof ImageView) { left = 0; top = 0; }
        if (surface == null || !Objects.equals(key, state) || w != width || h != height || scale != ratio) {
            Bitmap pixels = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas frame = new Canvas(pixels);
            frame.translate((w - designWidth * ratio) / 2, (h - designHeight * ratio) / 2);
            frame.scale(ratio, ratio);
            renderer.paint(frame);
            BitmapDrawable next = new BitmapDrawable(target.getResources(), pixels);
            next.setBounds(left, top, left + w, top + h);
            if (surface != null) layer.getOverlay().remove(surface);
            parent = owner;
            source = target;
            layer = target instanceof ImageView ? target : owner;
            surface = next;
            layer.getOverlay().add(surface);
            if (source instanceof ImageView image) image.setImageAlpha(0);
            else if (source.getTransitionAlpha() == 1) source.setTransitionAlpha(0);
            state = key;
            width = w;
            height = h;
            scale = ratio;
        } else if (x != left || y != top) {
            surface.setBounds(left, top, left + w, top + h);
            surface.invalidateSelf();
        }
        x = left;
        y = top;
    }

    @Override public void close() {
        try {
            if (source instanceof ImageView image) {
                if (image.getImageAlpha() == 0) image.setImageAlpha(255);
            } else if (source != null && source.getTransitionAlpha() == 0) source.setTransitionAlpha(1);
        } finally {
            if (surface != null && layer != null) layer.getOverlay().remove(surface);
            layer = null;
            source = null;
            parent = null;
            surface = null;
            state = null;
        }
    }
}
