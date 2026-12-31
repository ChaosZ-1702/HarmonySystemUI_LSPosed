package io.github.chaosz.harmonysystemui.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import io.github.chaosz.harmonysystemui.core.Effects;
import io.github.chaosz.harmonysystemui.core.Samples;
import io.github.chaosz.harmonysystemui.core.StatusRules.*;
import java.util.ArrayList;

/** Short, synthetic-only transitions. Live status indicators always use the host's own timeline. */
final class IconMotion {
    private static final PathInterpolator FRICTION = new PathInterpolator(.2f,0,.2f,1);
    private final ArrayList<Box> incoming = new ArrayList<>(), outgoing = new ArrayList<>();
    private ValueAnimator motion;
    private float add, remove;

    private static boolean restricted(Samples s) {
        return s==Samples.CAPSULE || s==Samples.IMMERSIVE || s==Samples.LOCKED;
    }

    private static boolean animate(Box b) {
        return b.visible() && switch (b.slot()) {
            case APP, MORE -> true;
            case MARK -> b.index()!=Mark.PRIVACY.ordinal() && b.index()!=Mark.LOCATION.ordinal()
                    && b.index()!=Mark.VPN.ordinal() && b.index()!=Mark.SCREEN.ordinal();
            default -> false;
        };
    }

    private static boolean contains(Plan plan, Box b, boolean checkSpace) {
        for (Box other:plan.boxes()) {
            if (!other.visible()) continue;
            if (b.slot()==other.slot() && b.index()==other.index()) return true;
            if (checkSpace && b.x()<other.end() && other.x()<b.end()) return true;
        }
        return false;
    }

    void start(View owner, Samples before, Plan oldPlan, Samples after, Plan next) {
        stop();
        if (oldPlan==null || next==null || restricted(before) || restricted(after)
                || !owner.isAttachedToWindow() || !owner.isShown() || !ValueAnimator.areAnimatorsEnabled()
                || Ui.highContrast(owner.getContext())) return;
        AccessibilityManager a=owner.getContext().getSystemService(AccessibilityManager.class);
        if (a==null || a.isTouchExplorationEnabled()) return;
        for (Box b:next.boxes()) if (animate(b) && !contains(oldPlan,b,false)) incoming.add(b);
        // Never retain an old mark under newly occupied space, even during a single draw.
        for (Box b:oldPlan.boxes()) if (animate(b) && !contains(next,b,true)) outgoing.add(b);
        if (incoming.isEmpty() && outgoing.isEmpty()) return;

        int duration=Math.max(incoming.isEmpty()?0:Effects.INSERT_MS, outgoing.isEmpty()?0:Effects.DELETE_MS);
        add=0;
        remove=1;
        motion=ValueAnimator.ofFloat(0,duration);
        motion.setDuration(duration);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(v -> {
            float ms=(float)v.getAnimatedValue();
            add=FRICTION.getInterpolation(Effects.clamp(ms/Effects.INSERT_MS));
            remove=1-FRICTION.getInterpolation(Effects.clamp(ms/Effects.DELETE_MS));
            owner.invalidate();
        });
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animator) {
                if (motion==animator) {
                    motion=null;
                    incoming.clear();
                    outgoing.clear();
                    owner.invalidate();
                }
            }
        });
        motion.start();
    }

    boolean stop() {
        ValueAnimator old=motion;
        motion=null;
        if (old!=null) old.cancel();
        incoming.clear();
        outgoing.clear();
        return old!=null;
    }

    float progress(Box box) { return motion!=null && incoming.contains(box) ? add : 1; }
    float remaining() { return remove; }
    int count() { return outgoing.size(); }
    Box outgoing(int i) { return outgoing.get(i); }
}
