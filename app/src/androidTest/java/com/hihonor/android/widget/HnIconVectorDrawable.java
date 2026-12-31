package com.hihonor.android.widget;

// Signature fixture only. No OEM code or services.
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.content.res.Resources;

/** Deliberately synthetic, distinct alpha masks. Tests exercise the public clone contract. */
public final class HnIconVectorDrawable extends Drawable {
    private final BitmapDrawable pixels;
    private final int shape;
    public int clones;

    public HnIconVectorDrawable(Resources r, int shape) {
        this.shape = shape;
        var b = Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);
        var paint = new Paint();
        paint.setColor(0xffe852ff);
        new Canvas(b).drawRect(4,5,10 + shape * 5,41,paint);
        pixels = new BitmapDrawable(r,b);
    }

    public ConstantState getHnConstantState() {
        clones++;
        return shape == 6 ? null : pixels.getConstantState();
    }

    @Override public void draw(Canvas c) { pixels.setBounds(getBounds()); pixels.draw(c); }
    @Override public void setAutoMirrored(boolean rtl) { pixels.setAutoMirrored(rtl); }
    @Override public boolean isAutoMirrored() { return pixels.isAutoMirrored(); }
    @Override public void setAlpha(int value) { pixels.setAlpha(value); }
    @Override public int getAlpha() { return pixels.getAlpha(); }
    @Override public void setColorFilter(ColorFilter f) { pixels.setColorFilter(f); }
    @Override @SuppressWarnings("deprecation") public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
