package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.SeekBar;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.SliderRules;
import java.util.function.IntConsumer;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Preview of the phone's 144x64 button with an inset 128x48 progress layer. */
final class PillSlider extends SeekBar {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final TileGlyph picture;
    private final Runnable details, commit;
    private final IntConsumer change;
    private final int edge, glyph, slop;
    private final boolean night, brightness;
    private int initial, pointer=-1;
    private SliderRules axis;
    private float x, y;
    private boolean moving, claimed;
    private final Runnable hold = () -> {
        if (pointer >= 0 && !moving && isEnabled() && isShown()) performLongClick();
    };

    PillSlider(Context c, Key key, int value, IntConsumer change, Runnable commit, Runnable details) {
        super(c);
        this.change=change;
        this.commit=commit;
        this.details=details;
        setMax(100);
        setProgress(value);
        setThumb(null);
        setBackground(button(c,PanelUi.fill(c),32));
        setContentDescription(TileGlyph.label(c,key));
        setMinimumHeight(dp(c,64));
        edge=dp(c,SliderRules.INSET);
        glyph=dp(c,48);
        night=dark(c);
        slop=ViewConfiguration.get(c).getScaledTouchSlop();
        brightness=key==Key.BRIGHTNESS;
        picture=new TileGlyph(c,key,SliderRules.ICON,0xff162036);
        picture.layout(0,0,glyph,glyph);
        setOnLongClickListener(v -> {
            if (moving) return false;
            claimed=true;
            setPressed(false);
            this.details.run();
            return true;
        });
        setOnSeekBarChangeListener(new OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar,int value,boolean user) {
                if (user) { change.accept(value); commit.run(); }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        super.onSizeChanged(w,h,oldW,oldH);
        clip.rewind();
        float r=(h-2*edge)*.5f;
        clip.addRoundRect(edge,edge,w-edge,h-edge,r,r, Path.Direction.CW);
    }

    @Override protected void onDraw(Canvas canvas) {
        int w=getWidth(),h=getHeight();
        boolean rtl=getLayoutDirection()==LAYOUT_DIRECTION_RTL;
        int filled=(w-2*edge)*getProgress()/100;
        int save=canvas.save();
        canvas.clipPath(clip);
        canvas.drawColor(night?0xff525e79:0xffc5d3f2);
        paint.setColor(0xffffffff);
        canvas.drawRect(rtl?w-edge-filled:edge,edge,rtl?w-edge:edge+filled,h-edge,paint);
        canvas.restoreToCount(save);
        drawIcon(canvas,rtl,night?0xffffffff:0xff162036);
        if (night) {
            save=canvas.save();
            canvas.clipRect(rtl?w-edge-filled:edge,0,rtl?w-edge:edge+filled,h);
            drawIcon(canvas,rtl,0xff162036);
            canvas.restoreToCount(save);
        }
    }

    private void drawIcon(Canvas canvas,boolean rtl,int tint) {
        int save=canvas.save();
        canvas.translate(rtl?getWidth()-edge-glyph:edge,(getHeight()-glyph)*.5f);
        picture.tint(tint);
        picture.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) {
            if (pointer>=0) cancel();
            return false;
        }
        int a=e.getActionMasked();
        if (a==MotionEvent.ACTION_DOWN) {
            pointer=e.getPointerId(0);
            initial=getProgress();
            axis=new SliderRules(brightness,0,brightness?255:100,Math.max(1,getWidth()-2*edge),
                    true,getLayoutDirection()==LAYOUT_DIRECTION_RTL,0);
            x=e.getX(); y=e.getY();
            moving=claimed=false;
            setPressed(true);
            postDelayed(hold,ViewConfiguration.getLongPressTimeout());
            if (getParent()!=null) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if (pointer<0) return true;
        if (a==MotionEvent.ACTION_CANCEL || e.getPointerCount()!=1 || e.getPointerId(0)!=pointer) {
            cancel();
            return true;
        }
        if (a==MotionEvent.ACTION_MOVE && !claimed) {
            if (Math.max(Math.abs(e.getX()-x),Math.abs(e.getY()-y))>slop) {
                removeCallbacks(hold);
                if (!moving && Math.abs(e.getY()-y)>Math.abs(e.getX()-x)) claimed=true;
                else moving=true;
            }
            if (moving) drag(e.getX());
        }
        if (a==MotionEvent.ACTION_UP) {
            if (!claimed) {
                if (moving) drag(e.getX());
                else {
                    change.accept(axis.percent(axis.tap(e.getX()-edge,e.getY()-edge)));
                    performClick();
                }
                commit.run();
            }
            finish();
        }
        return true;
    }

    private void drag(float at) {
        double end=axis.advance(initial*axis.extent()/100,at-x,0);
        change.accept(axis.percent(axis.pan(end)));
    }

    private void cancel() {
        if (moving) change.accept(initial);
        finish();
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    private void finish() {
        removeCallbacks(hold);
        pointer=-1;
        moving=claimed=false;
        setPressed(false);
        if (getParent()!=null) getParent().requestDisallowInterceptTouchEvent(false);
    }

    @Override protected void onDetachedFromWindow() {
        if (pointer>=0) cancel();
        super.onDetachedFromWindow();
    }
}
