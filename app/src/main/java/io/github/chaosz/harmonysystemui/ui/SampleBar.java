package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.chaosz.harmonysystemui.core.ClockRules;
import io.github.chaosz.harmonysystemui.core.Samples;
import io.github.chaosz.harmonysystemui.core.Effects;
import io.github.chaosz.harmonysystemui.core.StatusRules;
import io.github.chaosz.harmonysystemui.core.StatusRules.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Artificial phone frames for testing layout independently of any permission or carrier. */
public final class SampleBar extends View {
    private final TextPaint type = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shape = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Mark[] MARKS=Mark.values();
    private final IconMotion icons = new IconMotion();
    private final StatusPainter painter = new StatusPainter();
    private final float density, font;
    private final String carrier;
    private String clockText = "10:08";
    private SampleClock clock;
    private Content content;
    private Plan plan;
    private boolean rtl;
    private Samples sample;
    private int color;
    private boolean hole;
    private int left, right;

    public SampleBar(Context c, Samples sample, int color, boolean hole) {
        super(c);
        this.color = color;
        this.hole = hole;
        this.sample = sample;
        carrier = tr(c, "远行通信 · 国际漫游", "Wayfarer Mobile · Roaming");
        density = getResources().getDisplayMetrics().density;
        font = Math.max(.85f, Math.min(1.17f, getResources().getConfiguration().fontScale));
        type.setTypeface(Typeface.create(Typeface.SANS_SERIF, ClockRules.WEIGHT, false));
        type.setFontFeatureSettings("'tnum'");
        setContentDescription(label(c, sample));
    }

    public static String label(Context c, Samples sample) {
        return switch (sample) {
            case NORMAL -> tr(c, "双卡与无线网络", "Dual SIM and Wi-Fi");
            case SWAP -> tr(c, "切换主卡，无线网络断开", "Switch SIM, Wi-Fi lost");
            case ROAM -> tr(c, "漫游与长运营商名", "Roaming and a long carrier name");
            case LOW -> tr(c, "无服务，剩余 9%", "No service, 9% remaining");
            case SAVE -> tr(c, "省电模式，剩余 10%", "Battery saver at 10%");
            case CHARGING -> tr(c, "超级快充，电量已满", "Fast charging, full battery");
            case NO_SIM -> tr(c, "无 SIM 卡，剩余 20%", "No SIM, 20% remaining");
            case PLANE -> tr(c, "飞行模式下使用无线网络", "Wi-Fi in airplane mode");
            case CAPSULE -> tr(c, "实况与隐私指示", "Live activity and privacy");
            case LOCKED -> tr(c, "锁屏状态栏", "Lock screen");
            case IMMERSIVE -> tr(c, "全屏保留隐私提示", "Privacy in fullscreen");
        };
    }

    public void tint(int value) { if (color != value) { color = value; invalidate(); } }

    public void setSample(Samples next) {
        if (sample == next) return;
        Plan old = plan;
        Samples before = sample;
        sample = next;
        setContentDescription(label(getContext(), next));
        plan=null;
        if (old!=null && getWidth()>0 && getHeight()>0) arrange();
        icons.start(this,before,old,next,plan);
        invalidate();
    }

    public void setCutout(int left, int right) {
        if (this.left == left && this.right == right) return;
        this.left = left;
        this.right = right;
        reset();
    }

    public void stopIcons() { if (icons.stop()) invalidate(); }
    private void reset() { icons.stop(); plan = null; invalidate(); }
    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) { reset(); }
    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (!visible) stopIcons();
    }
    @Override public void onRtlPropertiesChanged(int direction) { super.onRtlPropertiesChanged(direction); reset(); }

    private void arrange() {
        float width = getWidth() / density, height = getHeight() / density;
        float radius = hole ? Math.min(10, width / 8) : 0;
        float a = left < right && right <= getWidth() ? left / density : width / 2 - radius;
        float b = left < right && right <= getWidth() ? right / density : width / 2 + radius;
        rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        type.setTextSize(ClockRules.SIZE * font);
        float clock = type.measureText(clockText);
        type.setTextSize(ClockRules.CARRIER_SIZE * font);
        content = sample.status(clock, type.measureText(carrier));
        Frame frame = new Frame(width, height, density, 0, 0, a, b, rtl,
                sample == Samples.LOCKED, sample == Samples.IMMERSIVE);
        plan = StatusRules.layout(frame, content);
    }

    public android.graphics.RectF capsuleBounds() {
        if (getWidth()<=0 || getHeight()<=0) return null;
        if (plan==null) arrange();
        float w=getWidth()/density, h=getHeight()/density;
        float radius=hole?Math.min(10,w/8):0;
        boolean measured=left<right && right<=getWidth();
        Frame frame=new Frame(w,h,density,0,0,measured?left/density:w/2-radius,
                measured?right/density:w/2+radius,rtl,false,false);
        type.setTextSize(ClockRules.SIZE*font);
        Plan live=StatusRules.layout(frame,Samples.CAPSULE.status(type.measureText(clockText),0));
        for (Box b:live.boxes()) if (b.slot()==Slot.CAPSULE && b.visible()) {
            return new android.graphics.RectF(density*b.x(),density*b.y(),
                    density*(b.x()+b.w()),density*(b.y()+b.h()));
        }
        return null;
    }

    public ClockPress enableClock(java.util.function.BooleanSupplier enabled,
                                  java.util.function.Consumer<String> minute) {
        if (clock != null) clock.close();
        clock = new SampleClock(enabled, minute);
        return clock;
    }

    private final class SampleClock extends ClockPress {
        private final java.util.function.BooleanSupplier enabled;
        private final int[] screen = new int[2];
        private final java.util.function.Consumer<String> minute;
        private long first;

        SampleClock(java.util.function.BooleanSupplier enabled, java.util.function.Consumer<String> minute) {
            super(SampleBar.this);
            this.enabled = enabled;
            this.minute = minute;
        }

        private Box clockBox() {
            if (getWidth() <= 0 || getHeight() <= 0) return null;
            if (plan == null) arrange();
            for (Box b : plan.boxes()) if (b.visible() && b.slot() == Slot.CLOCK) return b;
            return null;
        }

        @Override protected boolean hit(float x, float y) {
            Box box = clockBox();
            if (box == null) return false;
            getLocationOnScreen(screen);
            float at = (x - screen[0]) / density;
            return at >= box.x() && at <= box.x() + box.w() && y >= screen[1] && y < screen[1] + getHeight();
        }

        @Override protected boolean eligible() {
            return isShown() && hasWindowFocus() && sample != Samples.CAPSULE && sample != Samples.LOCKED
                    && sample != Samples.IMMERSIVE && enabled.getAsBoolean() && clockBox() != null;
        }

        @Override protected void show(long elapsed, boolean initial) {
            long now = System.currentTimeMillis()/1000;
            if (initial) first = now;
            // Deliberately synthetic, just like the rest of the preview.
            long seconds = Math.max(0, now-first) % 3600 + 480;
            String next = String.format(java.util.Locale.ROOT, "10:%02d:%02d", (seconds / 60) % 60, seconds % 60);
            if (!clockText.equals(next)) {
                if (!clockText.regionMatches(0, next, 0, 5)) minute.accept(next.substring(0,5));
                clockText = next;
                reset();
            }
            if (initial) {
                setStateDescription(tr(getContext(),"显示秒数，最长 15 分钟","Seconds on for up to 15 minutes"));
            }
        }

        @Override protected void restore() {
            clockText = "10:08";
            minute.accept(clockText);
            setStateDescription(null);
            reset();
        }
        @Override protected void failed(Throwable error) {
            android.util.Log.w("HarmonyUI", "sample clock " + error.getClass().getSimpleName());
        }
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
        super.onInitializeAccessibilityNodeInfo(node);
        if (clock != null && clock.eligible()) {
            node.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK,
                    clock.active() ? tr(getContext(), "隐藏秒数", "Hide seconds")
                            : tr(getContext(), "暂时显示秒数", "Show seconds temporarily")));
        }
    }

    @Override public boolean performAccessibilityAction(int action, android.os.Bundle arguments) {
        if (clock != null && action == AccessibilityNodeInfo.ACTION_LONG_CLICK && clock.accessible()) return true;
        return super.performAccessibilityAction(action, arguments);
    }

    @Override protected void onDetachedFromWindow() {
        icons.stop();
        if (clock != null) clock.close();
        super.onDetachedFromWindow();
    }

    // Filter capsule bounds, then delegate ACTION_UP and accessible clicks to the platform.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(android.view.MotionEvent event) {
        if (sample!=Samples.CAPSULE) return false;
        if (event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN) {
            var bounds=capsuleBounds();
            if (bounds==null || event.getX()<bounds.left || event.getX()>bounds.right) return false;
        }
        return super.onTouchEvent(event);
    }

    @Override public boolean performClick() { return super.performClick(); }

    @Override protected void onDraw(Canvas c) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        if (plan == null) arrange();
        int canvas = c.save();
        c.scale(density, density);
        float mid = getHeight() / (2 * density);
        if (hole && left == right) {
            shape.setColor(0xff080a0e);
            c.drawCircle(getWidth() / (2 * density), mid, 6.8f, shape);
        }
        for (Box b : plan.boxes()) if (b.visible()) drawSlot(c,b,icons.progress(b));
        for (int i=0;i<icons.count();i++) drawSlot(c,icons.outgoing(i),icons.remaining());
        c.restoreToCount(canvas);
    }

    private void drawSlot(Canvas c, Box b, float fraction) {
        if (fraction<=0) return;
        int color = this.color;
        int save = c.save();
        c.translate(b.x(), b.y());
        c.clipRect(0, 0, b.w(), b.h());
        if (fraction<1) {
            float scale=Effects.SCALE+(1-Effects.SCALE)*fraction;
            c.scale(scale,scale,b.w()/2,b.h()/2);
            color=(color & 0xffffff) | (Math.round((color >>> 24)*fraction) << 24);
        }
        switch (b.slot()) {
            case CLOCK -> {
                float scale = b.reason() == Why.COMPRESSED ? StatusRules.CLOCK_SQUEEZE : 1;
                caption(c, clockText, ClockRules.SIZE * font * scale, b.w(), b.h(), color);
            }
            case OPERATOR -> caption(c, carrier, ClockRules.CARRIER_SIZE * font, b.w(), b.h(), color);
            case CAPSULE -> {
                shape.setColor(0xff090b13);
                c.drawRoundRect(0, 0, b.w(), b.h(), Capsule.RADIUS, Capsule.RADIUS, shape);
                type.setTextSize(Capsule.TEXT);
                float size = Math.max(Capsule.MIN_TEXT, Math.min(Capsule.TEXT,
                        Capsule.TEXT * (b.w() - 12) / type.measureText("04:26")));
                type.setTextSize(size);
                if (type.measureText("04:26") + 8 <= b.w()) {
                    caption(c, "04:26", size, b.w(), b.h(), 0xff75ed9c);
                } else {
                    // An abbreviated time can convey a different duration. Use a clock.
                    shape.setStyle(Paint.Style.STROKE);
                    shape.setColor(0xff75ed9c);
                    shape.setStrokeWidth(1.6f);
                    c.translate(b.w()/2, b.h()/2);
                    c.drawCircle(0,0,7,shape);
                    c.drawLine(0,-4,0,0,shape);
                    c.drawLine(0,0,3,2,shape);
                    shape.setStyle(Paint.Style.FILL);
                }
            }
            case APP -> small(c, b.index(), color);
            case MORE -> painter.mark(c, Mark.OVERFLOW, color, rtl);
            case PRIVACY -> painter.mark(c, Mark.PRIVACY, color, rtl);
            case MARK -> painter.mark(c, MARKS[b.index()], color, rtl);
            case SIGNAL -> painter.network(c, content.cellular(), plan.mobile(), color, rtl);
            case WIFI -> painter.wifi(c, content.wifi(), color);
            case BATTERY -> painter.battery(c, content.battery(), color, rtl);
        }
        c.restoreToCount(save);
    }

    private void caption(Canvas c, String s, float sp, float w, float h, int color) {
        type.setTextSize(sp);
        type.setColor(color);
        type.setTextAlign(Paint.Align.CENTER);
        CharSequence trimmed = type.measureText(s) < w + .01f ? s
                : TextUtils.ellipsize(s, type, w, TextUtils.TruncateAt.END);
        c.drawText(trimmed, 0, trimmed.length(), w / 2, (h - type.ascent() - type.descent()) / 2, type);
    }

    private void small(Canvas c, int i, int color) {
        shape.setColor(color);
        shape.setStyle(Paint.Style.STROKE);
        shape.setStrokeCap(Paint.Cap.ROUND);
        shape.setStrokeWidth(1.5f);
        if (i % 2 == 0) {
            c.drawRoundRect(1, 3.3f, 13, 12.7f, 2.5f, 2.5f, shape);
            c.drawLine(1.7f, 4.9f, 7, 8.4f, shape);
            c.drawLine(12.3f, 4.9f, 7, 8.4f, shape);
        } else {
            c.drawCircle(7, 8, 5.8f, shape);
            c.drawLine(4.5f, 8, 6.6f, 10, shape);
            c.drawLine(6.6f, 10, 10, 6, shape);
        }
        shape.setStyle(Paint.Style.FILL);
    }
}
