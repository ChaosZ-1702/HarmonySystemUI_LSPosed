package io.github.chaosz.harmonysystemui.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import io.github.chaosz.harmonysystemui.core.Effects;
import android.graphics.Canvas;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.view.View;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Companion illustrations, in a 24-unit square. No dependencies on the SystemUI resource table. */
public final class TileGlyph extends View {
    public enum Action { EDIT, CLOSE, DOWN, UP, PREV, PLAY, PAUSE, NEXT, ROUTE, MORE, CLEAR, REPLY, LOCK, CHECK, PLUS, UNDO, RESET }

    private final TileShape shape;
    private final int size;
    private int tint;
    private boolean on;
    private ValueAnimator feedback;
    private ToggleSymbols.Player player;
    private float scale = 1;

    public TileGlyph(Context c, Key key, int sizeDp, int color) {
        this(c, new TileShape(key), sizeDp, color);
    }

    public TileGlyph(Context c, Action action, int sizeDp, int color) {
        this(c, new TileShape(action), sizeDp, color);
    }

    private TileGlyph(Context c, TileShape shape, int sizeDp, int color) {
        super(c);
        this.shape = shape;
        size = dp(c, sizeDp);
        tint = color;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void tint(int color) {
        if (tint != color) { tint = color; invalidate(); }
    }

    public void set(Key key) {
        stopMotion();
        shape.set(key);
        invalidate();
    }

    void state(boolean enabled) {
        if (enabled == on) return;
        stopMotion();
        on = enabled;
        invalidate();
    }

    public static String label(Context c, Key key) {
        return switch (key) {
            case WIFI -> "Wi-Fi";
            case BLUETOOTH -> tr(c, "蓝牙", "Bluetooth");
            case MEDIA -> tr(c, "媒体", "Media");
            case DEVICE -> tr(c, "设备协同", "Devices");
            case BRIGHTNESS -> tr(c, "亮度", "Brightness");
            case VOLUME -> tr(c, "音量", "Volume");
            case FLASH -> tr(c, "手电筒", "Flashlight");
            case RING -> tr(c, "响铃", "Sound");
            case ROTATE -> tr(c, "自动旋转", "Auto-rotate");
            case SCAN -> tr(c, "扫一扫", "Scan");
            case SHARE -> tr(c, "分享", "Share");
            case AIRPLANE -> tr(c, "飞行模式", "Airplane mode");
            case DATA -> tr(c, "移动数据", "Mobile data");
            case HOTSPOT -> tr(c, "个人热点", "Hotspot");
            case SCREENSHOT -> tr(c, "截屏", "Screenshot");
            case RECORD -> tr(c, "屏幕录制", "Screen recorder");
            case CAST -> tr(c, "投屏", "Cast");
            case LOCATION -> tr(c, "位置信息", "Location");
            case NFC -> "NFC";
            case EYE -> tr(c, "护眼模式", "Eye comfort");
            case DARK -> tr(c, "深色模式", "Dark mode");
            case SAVE -> tr(c, "省电模式", "Power saving");
            case DND -> tr(c, "免打扰", "Do not disturb");
            case READING -> tr(c, "电子书", "Reading mode");
            case TIMER -> tr(c, "计时器", "Timer");
            case CALCULATOR -> tr(c, "计算器", "Calculator");
            case MEMO -> tr(c, "录音机", "Recorder");
        };
    }

    /** Only a confirmed state change starts this animation. */
    void acknowledge(Key key, boolean enabled) {
        float start = scale;
        stopMotion();
        state(enabled);
        if (!isShown() || !ValueAnimator.areAnimatorsEnabled()) return;
        boolean night = dark(getContext());
        ToggleSymbols.Clip clip = ToggleSymbols.clip(key,on,night);
        if (clip != null) player = new ToggleSymbols.Player(clip);
        feedback = ValueAnimator.ofFloat(0,1);
        feedback.setDuration(Effects.feedbackMs(key,on,night));
        feedback.setInterpolator(null);
        feedback.addUpdateListener(a -> {
            float t = a.getAnimatedFraction();
            if (player != null) player.seek(t);
            else scale = t < .12f ? start + (.78f - start) * (t / .12f)
                    : .78f + .22f * Effects.toggle((t - .12f) / .88f);
            invalidate();
        });
        feedback.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (a == feedback) release();
            }
        });
        feedback.start();
    }

    void stopMotion() {
        if (feedback != null) feedback.cancel();
        release();
    }

    private void release() {
        feedback = null;
        if (player != null) { player.close(); player = null; invalidate(); }
        if (scale != 1) { scale = 1; invalidate(); }
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (!visible) stopMotion();
    }

    @Override protected void onDetachedFromWindow() {
        stopMotion();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        float side = Math.min(size, Math.min(getWidth(), getHeight()));
        canvas.translate((getWidth() - side) / 2, (getHeight() - side) / 2);
        canvas.scale(side / 24, side / 24);
        if (scale != 1) canvas.scale(scale,scale,12,12);
        shape.paint(canvas,tint,on,dark(getContext()),player);
    }
}
