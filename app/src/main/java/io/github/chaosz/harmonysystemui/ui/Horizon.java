package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.os.PowerManager;
import io.github.chaosz.harmonysystemui.core.Effects;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Original preview backdrop. Paths and shaders are rebuilt only on a bounds change. */
public final class Horizon extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path[] waves = { new Path(), new Path(), new Path(), new Path() };
    private final Shader[] glass = new Shader[waves.length];
    private Shader sky,light,edge;
    private RenderNode backdrop;
    private boolean restricted;
    private float sampleScale;
    private int step;
    private int veil;

    /** Blurs only this app's self-drawn background. Never read the display, wallpaper or another window. */
    public void progress(float progress) {
        if (progress <= 0) {
            release();
            restricted = false;
            return;
        }
        if (step == 0 && !restricted) {
            var power = getContext().getSystemService(PowerManager.class);
            restricted = !isHardwareAccelerated() || highContrast(getContext()) || power == null
                    || power.isPowerSaveMode() || power.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_MODERATE;
        }
        int next = Effects.step(progress,isHardwareAccelerated(),restricted);
        if (next != step) { step = next; invalidate(); }
    }

    private void release() {
        if (step == 0 && backdrop == null) return;
        step = 0;
        if (backdrop != null) {
            backdrop.discardDisplayList();
            backdrop = null;
        }
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        release();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) release();
    }

    public Horizon(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        if (backdrop != null) {
            backdrop.discardDisplayList();
            backdrop = null;
        }
        if (w==0 || h==0) return;
        boolean night=dark(getContext());
        veil = highContrast(getContext()) ? 0xb2071240 : 0x65041445;
        sky=new LinearGradient(0,0,w*.25f,h,night?
                new int[]{0xff0b1445,0xff232f87,0xff4b5bc9,0xff171b4d}:
                new int[]{0xff16286d,0xff284ec7,0xff7695fc,0xff243686},
                new float[]{0,.4f,.68f,1},Shader.TileMode.CLAMP);
        light=new RadialGradient(w*.82f,h*.56f,.37f*h,
                new int[]{0xb8c8faff,0x7d41dbe4,0x00194ec1},null,Shader.TileMode.CLAMP);
        edge=new LinearGradient(0,h*.68f,0,h,0x00152c68,0x9107164d, Shader.TileMode.CLAMP);
        float[][] shapes={
                { .43f, .32f,.60f, .49f,.69f, 1.16f,.39f },
                { .57f, .30f,.33f, .56f,.73f, 1.18f,.55f },
                { .74f, .18f,.65f, .62f,.30f, 1.12f,.58f },
                { .66f, .48f,.83f, .73f,.48f, 1.18f,.63f }};
        int[][] colors={
                {0x84e3f4ff,0x429185ff,0x004678fe},
                {0xc5beedff,0x927851fd,0x005269ce},
                {0xd4bcfdff,0x831173ed,0x22203ea9},
                {0xf197dcff,0xc82b7ef3,0x6b311681}};
        for(int i=0;i<waves.length;i++) {
            float[] p=shapes[i];
            Path curve=waves[i];
            curve.rewind();
            curve.moveTo(-.16f*w,p[0]*h);
            curve.cubicTo(p[1]*w,p[2]*h,p[3]*w,p[4]*h,p[5]*w,p[6]*h);
            curve.lineTo(1.25f*w,h);
            curve.lineTo(-.16f*w,h);
            curve.close();
            glass[i]=new LinearGradient(.2f*w,(p[0]-.12f)*h,.82f*w,(p[0]+.18f)*h,
                    colors[i],null,Shader.TileMode.CLAMP);
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (step > 0 && canvas.isHardwareAccelerated() && getWidth() > 0 && getHeight() > 0) {
            try {
                renderBlur(canvas);
                return;
            } catch (RuntimeException error) {
                restricted = true;
                release();
            }
        }
        artwork(canvas);
    }

    private void renderBlur(Canvas canvas) {
        if (backdrop == null || !backdrop.hasDisplayList()) {
            sampleScale = Math.min(1, (float)Effects.MAX_BLUR_SIDE_PX / Math.max(getWidth(), getHeight()));
            int width = Math.max(1,Math.round(getWidth() * sampleScale));
            int height = Math.max(1,Math.round(getHeight() * sampleScale));
            backdrop = new RenderNode("Harmony preview artwork");
            backdrop.setPosition(0,0,width,height);
            Canvas small = backdrop.beginRecording(width,height);
            try {
                small.scale((float)width / getWidth(),(float)height / getHeight());
                artwork(small);
            } finally { backdrop.endRecording(); }
            rendered = 0;
        }
        if (step != rendered) {
            float t = (float)step / Effects.MAX_BLUR_STEPS;
            float radius = Math.max(.1f,Effects.radius(t) * getResources().getDisplayMetrics().density * sampleScale);
            ColorMatrix saturation = new ColorMatrix();
            saturation.setSaturation(Effects.saturation(t));
            RenderEffect effect = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP);
            backdrop.setRenderEffect(RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturation), effect));
            rendered = step;
        }
        int save = canvas.save();
        try {
            canvas.scale((float)getWidth() / backdrop.getWidth(), (float)getHeight() / backdrop.getHeight());
            canvas.drawRenderNode(backdrop);
        } finally { canvas.restoreToCount(save); }
    }

    private int rendered;
    private void artwork(Canvas canvas) {
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(sky); canvas.drawPaint(fill);
        fill.setShader(light); canvas.drawPaint(fill);
        for (int i=0;i<waves.length;i++) {
            fill.setShader(glass[i]);
            canvas.drawPath(waves[i],fill);
        }
        fill.setShader(edge);
        canvas.drawPaint(fill);
        // White time and instructions must remain readable over the brightest sweep.
        canvas.drawColor(veil);
    }
}
