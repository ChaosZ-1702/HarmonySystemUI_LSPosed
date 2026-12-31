package io.github.chaosz.harmonysystemui.ui;

import android.animation.ValueAnimator;
import android.view.animation.PathInterpolator;
import io.github.chaosz.harmonysystemui.core.Effects;
import android.content.Context;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import io.github.chaosz.harmonysystemui.core.Notices;
import io.github.chaosz.harmonysystemui.core.PanelRules;
import static io.github.chaosz.harmonysystemui.ui.PanelUi.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** A sample card owns the horizontal axis. Its parent still owns vertical scrolling. */
final class NoticeCard extends FrameLayout implements PanelDeck.HorizontalOwner {
    private final float density;
    private final View face;
    private final LinearLayout actions;
    private final Runnable remove;
    private float originX, originY, anchor;
    private boolean horizontal, rejected, open, leaving;
    private int pointer;
    private final Notices.DragFeedback feedback = new Notices.DragFeedback();
    private VelocityTracker speed;

    NoticeCard(Context c, View face, Runnable more, Runnable remove) {
        super(c);
        this.face = face;
        this.remove = remove;
        density = getResources().getDisplayMetrics().density;
        actions = linear(c,false);
        actions.addView(iconAction(c,TileGlyph.Action.MORE,tr(c,"更多选项","More options"),
                accent(c),card(c),more));
        if (remove != null) {
            var button = iconAction(c,TileGlyph.Action.CLEAR,tr(c,"清除通知","Clear notification"),
                    0xffffffff,0xffc03040,remove);
            ((LinearLayout.LayoutParams)button.getLayoutParams()).setMarginStart(dp(c,6));
            actions.addView(button);
        }
        pad(actions,4,0);
        addView(actions,new LayoutParams(WRAP,WRAP,Gravity.CENTER_VERTICAL|Gravity.END));
        addView(face,MATCH,WRAP);
        expose(false);
    }

    private int direction() { return getLayoutDirection()==LAYOUT_DIRECTION_RTL ? -1 : 1; }

    private void expose(boolean value) {
        open = value;
        actions.setImportantForAccessibility(value ? IMPORTANT_FOR_ACCESSIBILITY_AUTO
                : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        actions.setVisibility(value ? VISIBLE : INVISIBLE);
    }

    private void resetMotion() {
        if (speed != null) speed.recycle();
        speed = null;
        pointer = -1;
        feedback.reset();
        horizontal = false;
        rejected = false;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        int a=e.getActionMasked();
        if (leaving) return true;
        if (a == MotionEvent.ACTION_DOWN) {
            resetMotion();
            face.animate().cancel();
            anchor = face.getTranslationX()*direction();
            if (!open && anchor!=0) {
                anchor=0;
                face.setTranslationX(0);
            }
            originX=e.getX();
            originY=e.getY();
            pointer=e.getPointerId(0);
            speed=VelocityTracker.obtain();
            speed.addMovement(e);
        } else if (a==MotionEvent.ACTION_POINTER_DOWN) {
            rejected=true;
        } else if (a==MotionEvent.ACTION_MOVE && !rejected && e.getPointerCount()==1) {
            float dx=Math.abs(e.getX()-originX), dy=Math.abs(e.getY()-originY);
            if (Math.max(dx,dy)<PanelRules.SLOP*density || dx==dy) return false;
            if (dx>dy && speed!=null) {
                getParent().requestDisallowInterceptTouchEvent(true);
                horizontal=true;
                return true;
            }
            rejected=true;
        } else if (a==MotionEvent.ACTION_CANCEL || a==MotionEvent.ACTION_UP) {
            resetMotion();
        }
        return false;
    }

    private void animateTo(float x,int duration,Runnable end) {
        face.animate().cancel();
        if (duration<=0 || !ValueAnimator.areAnimatorsEnabled()) {
            face.setTranslationX(x);
            if (end!=null) end.run();
        } else face.animate().translationX(x).setDuration(duration)
                .setInterpolator(leaving ? new PathInterpolator(.2f,0,.2f,1) : Effects::swipe)
                .withEndAction(end).start();
    }

    private void settle(boolean menu) {
        open = menu;
        if (menu) expose(true);
        animateTo(menu ? -direction()*actions.getWidth() : 0,500,() -> expose(menu));
    }

    // Taps and accessible clicks belong to the content and menu children. Only drags arrive here.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!horizontal || speed==null || leaving) return true;
        int a=e.getActionMasked();
        if (a==MotionEvent.ACTION_CANCEL || e.getPointerCount()!=1 || e.getPointerId(0)!=pointer) {
            resetMotion();
            settle(false);
            return true;
        }
        speed.addMovement(e);
        float move = anchor + (e.getX()-originX)*direction();
        float bound = actions.getWidth();
        if (a == MotionEvent.ACTION_MOVE) {
            boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
            if (feedback.move(move/density,bound/density,landscape,remove!=null,false)) {
                performHapticFeedback(android.os.Build.VERSION.SDK_INT>=34
                        ? android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
                        : android.view.HapticFeedbackConstants.GESTURE_START);
            }
            if (move < 0) actions.setVisibility(VISIBLE);
            else actions.setVisibility(INVISIBLE);
            float translated=move;
            if (remove==null) {
                if (move>0) translated=move*.4f;
                if (move < -bound) translated= -bound + (move+bound)*.4f;
            }
            face.setTranslationX(direction()*Math.max(-getWidth(),Math.min(getWidth(),translated)));
        } else if (a == MotionEvent.ACTION_UP) {
            speed.computeCurrentVelocity(1000);
            float velocity=speed.getXVelocity(pointer)*direction()/density;
            Notices.Swipe choice=Notices.swipe(move/density,velocity,getWidth()/density,bound/density,open,
                    getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE,
                    remove!=null,false);
            resetMotion();
            if (choice==Notices.Swipe.REMOVE && remove!=null) {
                leaving=true;
                expose(false);
                float end=Math.copySign(getWidth(),move);
                animateTo(direction()*end,Notices.exitDuration((end-move)/density,velocity),remove);
            } else settle(choice==Notices.Swipe.MENU);
        }
        return true;
    }

    void cancel() {
        resetMotion();
        face.animate().cancel();
        face.setTranslationX(0);
        leaving=false;
        expose(false);
    }

    @Override protected void onDetachedFromWindow() { cancel(); super.onDetachedFromWindow(); }
}
