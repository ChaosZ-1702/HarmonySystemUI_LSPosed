package io.github.chaosz.harmonysystemui.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import io.github.chaosz.harmonysystemui.core.PanelRules;
import io.github.chaosz.harmonysystemui.core.PanelRules.*;
import static io.github.chaosz.harmonysystemui.core.PanelRules.Page.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/**
 * The companion's interactive sample, never installed in a SystemUI window. Motion is claimed only
 * after the first unambiguous direction. Android then delivers CANCEL to the previous child.
 */
public final class PanelDeck extends FrameLayout {
    public interface HorizontalOwner {}
    public abstract static class Pane extends FrameLayout {
        public Pane(Context c) { super(c); setClickable(true); }
        public boolean back() { return false; }
        public boolean inDetail() { return false; }
        public void dismiss() {}
        public void visible(boolean current) {}
        void rows(boolean enter) {}
        boolean stopRows() { return false; }
    }
    public interface Listener { void onPosition(float progress, Page page); }

    private final Drag drag = new Drag();
    private final float density;
    private final View home, scrim;
    private final Pane notices, controls;
    private final Listener listener;
    private Page landed = CLOSED, desired = CLOSED;
    private float open, side, touchX, touchY, startOpen, startSide, overshoot, lastY;
    private float centerHole;
    private boolean claimed, rejected, interrupted;
    private boolean changingPage, fromBar;
    private float speedX;
    private ValueAnimator motion;
    private VelocityTracker velocity;
    private int active = -1;

    public PanelDeck(Context c, View home, Pane notices, Pane controls, Listener listener) {
        super(c);
        density = getResources().getDisplayMetrics().density;
        this.home = home;
        this.notices = notices;
        this.controls = controls;
        this.listener = listener;
        scrim = new View(c);
        if (highContrast(c)) scrim.setBackgroundColor(page(c));
        else {
            // The host retains its native privacy scrim. These colors are only for the sample art.
            var orientation = android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM;
            int[] wash = dark(c) ? new int[]{0xeb101623,0xcd10131b,0xe5121623}
                    : new int[]{0xeef0f4ff,0xd5f4f7ff,0xe6e7efff};
            scrim.setBackground(new android.graphics.drawable.GradientDrawable(orientation,wash));
        }
        scrim.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(home, MATCH, MATCH);
        addView(scrim, MATCH, MATCH);
        addView(notices, MATCH, MATCH);
        addView(controls, MATCH, MATCH);
        setClickable(true);
        setClipChildren(true);
        rest(CLOSED);
    }

    public Page current() { return desired; }
    public void centerHole(float widthPx) { centerHole = Math.max(0, widthPx); }

    public void show(Page target, boolean animate) {
        cancelDrag();
        if (!animate) { stopAnimation(); controls.stopRows(); rest(target); }
        else settle(target, false);
    }

    public boolean back() {
        if (desired == CLOSED && landed == CLOSED && !claimed && open <= 0) return false;
        if (desired != CLOSED && pane(desired).back()) return true;
        show(CLOSED, true);
        return true;
    }

    public void interrupt() {
        cancelDrag();
        stopAnimation();
        controls.stopRows();
        rest(landed);
    }

    private Pane pane(Page p) { return p == NOTICES ? notices : controls; }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        if (oldW != 0 && oldH != 0) interrupt();
        else drawAt(open, side, 0);
    }

    @Override protected void onDetachedFromWindow() {
        cancelDrag();
        stopAnimation();
        rest(CLOSED);
        super.onDetachedFromWindow();
    }

    private void rest(Page page) {
        landed = desired = page;
        drawAt(page == CLOSED ? 0 : 1, page == CONTROLS ? 1 : 0, 0);
        if (page != NOTICES) notices.dismiss();
        if (page != CONTROLS) controls.dismiss();
        notices.visible(page == NOTICES);
        controls.visible(page == CONTROLS);
        access(home, page == CLOSED);
        access(notices, page == NOTICES);
        access(controls, page == CONTROLS);
    }

    private static void access(View view, boolean enabled) {
        view.setImportantForAccessibility(enabled ? IMPORTANT_FOR_ACCESSIBILITY_AUTO
                : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    private void drawAt(float fraction, float controlShare, float stretch) {
        if (changingPage) {
            changingPage = fromBar = false;
            for (Pane p : new Pane[]{notices, controls}) {
                p.setScaleX(1);
                p.setScaleY(1);
                p.setTranslationZ(0);
            }
        }
        open = clamp(fraction);
        side = clamp(controlShare);
        float down = (open - 1) * 64 * density + stretch * density;
        home.setAlpha(1 - open);
        home.setVisibility(open == 1 ? INVISIBLE : VISIBLE);
        scrim.setAlpha(open);
        scrim.setVisibility(open == 0 ? GONE : VISIBLE);
        translate(notices, -side, down);
        translate(controls, 1 - side, down);
        if (listener != null) listener.onPosition(open, desired);
    }

    private void translate(Pane view, float x, float y) {
        boolean visible = open > 0 && Math.abs(x) < 1;
        view.setVisibility(visible ? VISIBLE : INVISIBLE);
        view.setTranslationX(x * getWidth());
        view.setTranslationY(y);
        view.setAlpha(open);
    }

    private static float clamp(float x) { return Math.max(0, Math.min(1, x)); }

    private static void place(Pane p, float x, float y, float opacity, float scale) {
        p.setTranslationX(x);
        p.setTranslationY(y);
        p.setScaleX(scale);
        p.setScaleY(scale);
        p.setAlpha(clamp(opacity));
        p.setVisibility(opacity > 0 ? VISIBLE : INVISIBLE);
    }

    // The outgoing panel fades and shrinks in place. Only the incoming one travels all the
    // way across the window. Keep both subtrees in their original parent, including reply focus.
    private void change(float distance, boolean top) {
        Pane first = pane(landed), second = first == notices ? controls : notices;
        changingPage = true;
        fromBar = top;
        second.setTranslationZ(1);
        first.setTranslationZ(0);
        if (top) {
            float f = clamp(distance / PanelRules.TOP_SWITCH);
            place(first, 0, 0, 1 - f, 1 - f / 20);
            float extra = distance - PanelRules.TOP_SWITCH;
            place(second, 0, Math.max(0, Math.min(38, extra * .8f)) * density,
                    extra <= 0 ? 0 : 1, 1);
            return;
        }
        if (getWidth()<=0 || !Float.isFinite(distance)) return;
        PanelRules.Slide slide=PanelRules.slide(landed,distance,getWidth()/density);
        place(first,slide.sourceX()*density,0,slide.sourceOpacity(),slide.sourceScale());
        place(second,slide.incomingX()*density,0,slide.incomingOpacity(),1);
    }

    private record Pose(Pane p, float x, float y, float alpha, float scale) {
        Pose(Pane pane) {
            this(pane,pane.getTranslationX(),pane.getTranslationY(),pane.getAlpha(),pane.getScaleX());
        }
        void settle(float t, boolean show) {
            float exit = x == 0 ? 0 : Math.copySign(p.getWidth(),x);
            place(p,x + ((show ? 0 : exit) - x) * t, y * (1 - t),
                    alpha + ((show ? 1 : 0) - alpha) * t, scale + (1 - scale) * t);
        }
    }

    private void finishChange(Page target, boolean fast) {
        Pose left = new Pose(notices), right = new Pose(controls);
        boolean vertical = fromBar;
        final float initial = speedX;
        motion = ValueAnimator.ofFloat(0,1);
        motion.setDuration(vertical ? fast ? PanelRules.FAST_MS : PanelRules.SETTLE_MS : PanelRules.HORIZONTAL_MS);
        motion.setInterpolator(vertical ? new PathInterpolator(.2f,0,.2f,1) : t -> PanelRules.horizontal(t,initial));
        motion.addUpdateListener(a -> {
            float t = a.getAnimatedFraction();
            left.settle(t,target==NOTICES);
            right.settle(t,target==CONTROLS);
        });
        startMotion(target);
    }

    private void settle(Page target, boolean fast) {
        stopAnimation();
        float from = open, to = target == CLOSED ? 0 : 1;
        if (from == 0 && target != CLOSED) side = target == CONTROLS ? 1 : 0;
        float x = side, dest = target == CLOSED ? side : target == CONTROLS ? 1 : 0;
        float extra = overshoot;
        overshoot = 0;
        desired = target;
        if (!ValueAnimator.areAnimatorsEnabled() || !isAttachedToWindow()) { rest(target); return; }
        if (changingPage && target != CLOSED) { finishChange(target,fast); return; }
        if (from == to && x == dest && extra == 0) { rest(target); return; }
        if (target==CONTROLS && landed==CLOSED && from==0) controls.rows(true);
        if (target==CLOSED && side==1 && from>0) controls.rows(false);
        motion = ValueAnimator.ofFloat(0, 1);
        motion.setDuration(fast ? PanelRules.FAST_MS : PanelRules.SETTLE_MS);
        motion.setInterpolator(new PathInterpolator(.2f, 0, .2f, 1));
        motion.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            drawAt(from + (to - from) * t, x + (dest - x) * t, extra * (1 - t));
        });
        startMotion(target);
    }

    private void startMotion(Page target) {
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (animation == motion) { motion = null; rest(target); }
            }
        });
        motion.start();
    }

    private void stopAnimation() {
        ValueAnimator a = motion;
        motion = null;
        if (a != null) a.cancel();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancelDrag();
            interrupted = motion != null;
            if (controls.stopRows()) interrupted=true;
            if (interrupted) stopAnimation();
            touchX = event.getX(); touchY = event.getY(); startOpen = open; startSide = side;
            active = event.getPointerId(0);
            rejected = getWidth() == 0 || landed != CLOSED && pane(landed).inDetail();
            if (rejected) return false;
            float split = PanelRules.split(getWidth(), centerHole < getWidth() ? centerHole : 0,
                    getHeight() >= getWidth(), false);
            drag.down(landed, active, touchX / density, touchY / density, event.getEventTime(),
                    split / density, true, false, touchY < getPaddingTop());
            speedX = 0;
            velocity = VelocityTracker.obtain();
            velocity.addMovement(event);
            if (interrupted) claimed = true;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            rejected = true;
            cancelDrag();
        } else if (!rejected && action == MotionEvent.ACTION_MOVE && drag.tracking()) {
            int index = event.findPointerIndex(active);
            if (index < 0) { cancelDrag(); return false; }
            drag.move(active, event.getX(index) / density, event.getY(index) / density);
            if (drag.owner() == Owner.HORIZONTAL || drag.owner() == Owner.VERTICAL) {
                View content = landed == CLOSED ? home : pane(landed);
                if (claimedByChild(content, touchX - content.getX(), touchY - content.getY(), drag.owner())) {
                    rejected = true;
                    cancelDrag();
                } else claimed = true;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            cancelDrag();
        }
        return claimed;
    }

    private boolean claimedByChild(View view, float x, float y, Owner direction) {
        if (view.getVisibility() != VISIBLE || view.getAlpha() == 0 || x < 0 || y < 0
                || x >= view.getWidth() || y >= view.getHeight()) return false;
        if (view instanceof SeekBar || view instanceof EditText) return true;
        if (direction == Owner.HORIZONTAL && view instanceof HorizontalOwner) return true;
        if (direction == Owner.VERTICAL && view.canScrollVertically(drag.dy() > 0 ? -1 : 1)) return true;
        if (view instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; --i) {
                View child = group.getChildAt(i);
                if (claimedByChild(child, x + group.getScrollX() - child.getX(),
                        y + group.getScrollY() - child.getY(), direction)) return true;
            }
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) return true;
        if (!drag.tracking()) return true;
        int i = e.findPointerIndex(active);
        if (i < 0 || e.getPointerCount() > 1 || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_DOWN) {
            cancelDrag();
            settle(landed, false);
            return true;
        }
        velocity.addMovement(e);
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            drag.move(active, e.getX(i) / density, e.getY(i) / density);
            if (drag.owner() == Owner.VERTICAL) {
                float distance = drag.dy();
                if (landed == CLOSED) {
                    float fraction = clamp(startOpen + Math.max(0, distance - PanelRules.SLOP)
                            / PanelRules.SHOW_DISTANCE);
                    if (fraction == 1) {
                        float after = PanelRules.overscroll(distance);
                        overshoot = Math.max(0, Math.min(38, overshoot + PanelRules.stretch(after,
                                distance - lastY, getHeight() / density)));
                    } else overshoot = 0;
                    lastY = distance;
                    if (open==0 && fraction>0 && drag.page()==CONTROLS) controls.rows(true);
                    drawAt(fraction, drag.page() == CONTROLS ? 1 : 0, overshoot);
                } else if (drag.switchingFromTop()) change(distance,true);
                else drawAt(startOpen + distance / (PanelRules.SHOW_DISTANCE + PanelRules.SLOP), startSide, 0);
            } else if (drag.owner() == Owner.HORIZONTAL && getWidth() != 0) {
                change(drag.dx(),false);
                speedX = PanelRules.springSpeed(drag.dx(),drag.elapsed(e.getEventTime()));
            }
        }
        if (action == MotionEvent.ACTION_UP) {
            velocity.computeCurrentVelocity(1000);
            float v = velocity.getYVelocity(active) / density;
            Owner owner = drag.owner();
            Page result = drag.up(active,e.getEventTime(),v,
                    (float)Math.hypot(v, velocity.getXVelocity(active)/density));
            if (owner == Owner.TRACKING && !interrupted) performClick();
            if (interrupted && owner == Owner.TRACKING) result = desired;
            stopTracking();
            settle(result, owner == Owner.VERTICAL && Math.abs(v) > PanelRules.FLING_SPEED);
        }
        return true;
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    private void stopTracking() {
        if (velocity != null) velocity.recycle();
        velocity = null;
        claimed = false;
        active = -1;
        lastY = 0;
    }

    private void cancelDrag() { drag.cancel(); overshoot = 0; stopTracking(); }
}
