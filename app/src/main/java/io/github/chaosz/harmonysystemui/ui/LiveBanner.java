package io.github.chaosz.harmonysystemui.ui;

import android.animation.ValueAnimator;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import io.github.chaosz.harmonysystemui.core.BannerRules;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;
import static io.github.chaosz.harmonysystemui.ui.PanelUi.*;

/** A local timeline. On the phone, the existing status-bar live host owns this handoff. */
public final class LiveBanner extends LinearLayout {
    private final SampleBar bar;
    private final Runnable finish;
    private final int slop;
    private final float density;
    private boolean closing, held, expired, dragging, cancelled;
    private float x, y, speed, baseY;
    private ValueAnimator transition;
    private final Runnable timeout=() -> {
        expired=true;
        if (!held) fold();
    };

    public LiveBanner(Context c, SampleBar bar, Runnable open, Runnable finish) {
        super(c);
        this.bar=bar;
        this.finish=finish;
        slop=ViewConfiguration.get(c).getScaledTouchSlop();
        density=c.getResources().getDisplayMetrics().density;
        setGravity(Gravity.CENTER_VERTICAL);
        setBackground(button(c,0xff121c30,24));
        pad(this,12,9);
        var watch=new TileGlyph(c,TileGlyph.Action.PAUSE,16,0xff133433);
        watch.setBackground(round(c,16,0xff84f1ba));
        addView(watch,dp(c,32),dp(c,32));
        LinearLayout text=linear(c,true);
        text.addView(text(c,tr(c,"实况示例 · 日落倒计时","Live sample · Sunset"),14,0xffd8e5ff,true));
        text.addView(text(c,"04:26",24,0xff84f1ba,true));
        addView(text,weight(c,10,WRAP));
        addView(iconAction(c,TileGlyph.Action.UP,tr(c,"收至状态栏","Move to status bar"),
                0xfff4f7ff,0,this::fold));
        setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        clickable(this,v -> { if (!closing) open.run(); });
        setElevation(dp(c,10));
    }

    public void showIn(FrameLayout frame) {
        var lp=new FrameLayout.LayoutParams(contentWidth(getContext(),frame.getWidth()-
                frame.getPaddingLeft()-frame.getPaddingRight(),360,15),WRAP,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        lp.topMargin=bar.getHeight()+dp(getContext(),8);
        frame.addView(this,lp);
        if (ValueAnimator.areAnimatorsEnabled()) {
            setTranslationY(-Math.min(dp(getContext(),420),frame.getHeight()));
            rebound();
        }
        var manager=getContext().getSystemService(AccessibilityManager.class);
        // A persistent sample. Instant reminders use a separate duration in LiveHeadsUpVm.
        int ms = manager==null?BannerRules.LIVE_MS:manager.getRecommendedTimeoutMillis(BannerRules.LIVE_MS,
                AccessibilityManager.FLAG_CONTENT_TEXT|AccessibilityManager.FLAG_CONTENT_CONTROLS);
        postDelayed(timeout,ms);
    }

    private void rebound() {
        if (!ValueAnimator.areAnimatorsEnabled()) { setTranslationY(0); return; }
        animate().translationY(0).setInterpolator(BannerRules::rebound)
                .setDuration(BannerRules.REBOUND_MS).start();
    }

    private void cancelPress(MotionEvent event) {
        MotionEvent cancel=MotionEvent.obtain(event);
        try {
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
        } finally { cancel.recycle(); }
    }

    /** Only this app's sample. Use screen coordinates so moving the banner cannot feed back
     * into the next sample. The close button and normal tap retain their accessibility actions. */
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (closing) return false;
        int action=event.getActionMasked();
        if (action==MotionEvent.ACTION_DOWN) {
            x=event.getRawX();
            y=event.getRawY();
            cancelled=dragging=false;
            held=super.dispatchTouchEvent(event);
            return held;
        }
        if (!held) return super.dispatchTouchEvent(event);
        float dy=event.getRawY()-y, dx=event.getRawX()-x;
        if (event.getPointerCount()>1 || action==MotionEvent.ACTION_CANCEL) {
            if (!cancelled && !dragging) cancelPress(event);
            cancelled=true;
        }
        if (!cancelled && !dragging && Math.max(Math.abs(dy),Math.abs(dx))>slop) {
            cancelPress(event);
            if (Math.abs(dy)>Math.abs(dx)) {
                dragging=true;
                animate().cancel();
                baseY=getTranslationY();
                speed=Math.abs(dy)/density * 1000/Math.max(1,event.getEventTime()-event.getDownTime());
            } else cancelled=true;
        }
        if (dragging && !cancelled && action==MotionEvent.ACTION_MOVE) {
            setTranslationY(baseY+density*BannerRules.dragLive(dy/density,speed));
        }
        boolean handled=dragging || cancelled || super.dispatchTouchEvent(event);
        if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) {
            held=false;
            if (expired || dragging && !cancelled && BannerRules.foldLive(dy/density)) fold();
            else if (dragging && !closing) rebound();
        }
        return handled;
    }

    private void fold() {
        if (closing) return;
        closing=true;
        removeCallbacks(timeout);
        animate().cancel();
        var end=bar.capsuleBounds();
        if (end==null || getWidth()==0 || getHeight()==0 || !ValueAnimator.areAnimatorsEnabled()) {
            finish.run();
            return;
        }
        float dx=bar.getX()+end.centerX()-(getLeft()+getWidth()*.5f);
        float dy=bar.getY()+end.centerY()-(getTop()+getHeight()*.5f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        float origin=getTranslationY(), width=end.width()/getWidth(), height=end.height()/getHeight();
        int length=BannerRules.MORPH_MS+BannerRules.Y_DELAY_MS;
        transition=ValueAnimator.ofFloat(0,1);
        transition.setInterpolator(new LinearInterpolator());
        transition.setDuration(length);
        transition.addUpdateListener(a -> {
            float ms=length*a.getAnimatedFraction();
            float sx=BannerRules.morph(ms/BannerRules.MORPH_MS);
            float sy=BannerRules.morph((ms-BannerRules.Y_DELAY_MS)/BannerRules.MORPH_MS);
            setTranslationX(dx*sx);
            setTranslationY(origin+(dy-origin)*sy);
            setScaleX(Math.max(.01f,1+(width-1)*sx));
            setScaleY(Math.max(.01f,1+(height-1)*sx));
            if (ms>=BannerRules.REPLACE_MS) {
                for (int i=0;i<getChildCount();i++) getChildAt(i).setAlpha(0);
            }
        });
        transition.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (transition!=animation) return;
                transition=null;
                finish.run();
            }
        });
        transition.start();
    }

    private void release() {
        closing=true;
        held=false;
        removeCallbacks(timeout);
        animate().cancel();
        var old=transition;
        transition=null;
        if (old!=null) old.cancel();
    }

    public void stop() {
        release();
        if(getParent() instanceof FrameLayout parent) parent.removeView(this);
    }

    @Override protected void onDetachedFromWindow() {
        release();
        super.onDetachedFromWindow();
    }
}
