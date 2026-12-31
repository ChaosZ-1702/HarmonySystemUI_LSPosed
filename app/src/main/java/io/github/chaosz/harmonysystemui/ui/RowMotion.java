package io.github.chaosz.harmonysystemui.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import io.github.chaosz.harmonysystemui.core.Effects;
import java.util.ArrayList;

/** One timeline for all visible sample rows. The Android host uses its own animator. */
final class RowMotion {
    private static final PathInterpolator FRICTION = new PathInterpolator(.2f,0,.2f,1);
    private final ArrayList<Row> rows = new ArrayList<>();
    private int count;
    private ValueAnimator motion;

    private static final class Row {
        final View item;
        final int index;
        float opacity, scale, y;

        Row(View item, int index) {
            this.item=item;
            this.index=index;
        }

        void from(boolean entering) {
            opacity = entering ? 0 : item.getAlpha();
            scale = entering ? Effects.ROW_SCALE : item.getScaleX();
            y = entering ? -Effects.ROW_OFFSET_PX : item.getTranslationY();
        }

        void draw(float alpha, float size, float translation) {
            item.setAlpha(alpha);
            item.setScaleX(size);
            item.setScaleY(size);
            item.setTranslationY(translation);
        }

        void at(boolean entering, float ms, float shift) {
            float ratio = Effects.clamp((ms-Effects.rowDelay(entering,index))/Effects.rowDuration(entering));
            float t = FRICTION.getInterpolation(ratio);
            float a = opacity + ((entering ? 1 : 0)-opacity)*t;
            float z = scale + ((entering ? 1 : Effects.ROW_SCALE)-scale)*t;
            draw(a, z, y + ((entering ? 0 : -Effects.ROW_OFFSET_PX)-y)*shift);
        }
    }

    void clear() {
        stop();
        rows.clear();
        count=0;
    }

    void add(View item, int index) {
        rows.add(new Row(item,index));
        count=Math.max(count,index+1);
    }

    boolean stop() {
        ValueAnimator old=motion;
        motion=null;
        if (old==null) return false;
        old.cancel();
        for (Row r:rows) r.draw(1,1,0);
        return true;
    }

    void play(boolean entering, View owner) {
        AccessibilityManager a=owner.getContext().getSystemService(AccessibilityManager.class);
        if (rows.isEmpty() || !owner.isAttachedToWindow() || !ValueAnimator.areAnimatorsEnabled()
                || a==null || a.isTouchExplorationEnabled() || Ui.highContrast(owner.getContext())) {
            stop();
            return;
        }
        ValueAnimator old=motion;
        motion=null;
        if (old!=null) old.cancel();
        for (Row r:rows) r.from(entering);
        int duration=Effects.span(entering,count);
        motion=ValueAnimator.ofFloat(0,duration);
        motion.setInterpolator(new LinearInterpolator());
        motion.setDuration(duration);
        motion.addUpdateListener(anim -> {
            float ms=(float)anim.getAnimatedValue();
            float t=Effects.clamp(ms/Effects.rowDuration(entering));
            float shift=entering ? Effects.toggle(t) : FRICTION.getInterpolation(t);
            for (int i=0;i<rows.size();i++) rows.get(i).at(entering,ms,shift);
        });
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                // A closing panel stays at its final pose until it is hidden or interrupted.
                if (a==motion && entering) motion=null;
            }
        });
        motion.start();
    }
}
