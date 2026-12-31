package io.github.chaosz.harmonysystemui.host;

import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import com.android.systemui.animation.HnQSRollUpAnimController;
import io.github.chaosz.harmonysystemui.core.Effects;
import io.github.chaosz.harmonysystemui.ui.Ui;

final class RollLab {
    private final LabRunner lab;
    private final FrameworkLab gateway;
    private final View scroll;

    RollLab(LabRunner lab,FrameworkLab gateway,View scroll) {
        this.lab=lab;
        this.gateway=gateway;
        this.scroll=scroll;
    }

    private void build(HnQSRollUpAnimController owner) {
        gateway.invokeWith(owner,"buildAnimator",args -> null);
    }

    HnQSRollUpAnimController run(ControlMotion adapter) {
        var context=scroll.getContext();
        boolean enabled=ValueAnimator.getDurationScale()==1 && !Ui.highContrast(context)
                && scroll.getRootView().getHeight()>scroll.getRootView().getWidth()
                && !context.getSystemService(AccessibilityManager.class).isTouchExplorationEnabled()
                && !context.getSystemService(KeyguardManager.class).isKeyguardLocked();
        lab.roll = enabled ? "adapted" : "native-" + ValueAnimator.getDurationScale()
                + "-" + scroll.getRootView().getWidth() + "x" + scroll.getRootView().getHeight()
                + "-contrast" + Ui.highContrast(context)
                + "-access" +context.getSystemService(AccessibilityManager.class).isTouchExplorationEnabled()
                + "-lock" +context.getSystemService(KeyguardManager.class).isKeyguardLocked();
        for (int condition=0; condition<8; condition++) {
            var blocked=new HnQSRollUpAnimController(scroll,true,4);
            switch (condition) {
                case 0 -> blocked.mIsAnimating=false;
                case 1 -> blocked.mIsLandScape=true;
                case 2 -> blocked.mRollUPBreakState=1;
                case 3 -> blocked.mScrollYOnExpandStart=5;
                case 4 -> blocked.mRollCurrentTime=1;
                case 5 -> blocked.mVerticalRollingAnimator.mFiledList.get(3).delayAlpha=12;
                case 6 -> blocked.mVerticalRollingAnimator.mFiledList.get(3).mScaleStartTime=20;
                default -> blocked.mVerticalRollingAnimator.mFiledList.get(3).mScaleInterpolator=x -> x;
            }
            build(blocked);
            lab.check(blocked.mRollMaxTime==720 && blocked.mVerticalRollingAnimator.mFiledList
                    .get(0).mAlphaDuration==480, "no partial changes when incompatible");
        }
        Interpolator curve=new PathInterpolator(.2f,0,.2f,1);
        for (boolean opening : new boolean[]{true,false}) {
            var c=new HnQSRollUpAnimController(scroll,opening,6);
            var rows=c.mVerticalRollingAnimator.mFiledList;
            var before=rows.get(3).mAlphaInterpolator;
            float span=c.mRollMaxTime;
            build(c);
            if (!enabled) {
                lab.check(c.mRollMaxTime==span && rows.get(3).mAlphaInterpolator==before,
                        "honor reduced motion, contrast and landscape");
                continue;
            }
            lab.check(c.mRollMaxTime==(opening ? 410 : 250),"bounded timeline");
            for (int i=0; i<6; i++) {
                var row=rows.get(i);
                long delay=opening ? 32L*i : 0;
                lab.check(row.delayAlpha==delay && row.delayScaleX==delay && row.delayScaleY==delay
                        && row.delayTranslateY==0, "stagger only opacity and scale on entry");
                lab.check(row.mAlphaDuration==250 && row.ScaleXDuration==250 && row.ScaleYDuration==250
                        && row.translateYDuration==250,"all tracks have the source duration");
                for (int j=0; j<=20; j++) {
                    float t=j/20f;
                    float expected=curve.getInterpolation(t);
                    lab.check(row.mAlphaInterpolator.getInterpolation(t)==expected
                            && row.mScaleInterpolator.getInterpolation(t)==expected
                            && row.mTranslateInterpolator.getInterpolation(t)==(opening?Effects.toggle(t):expected),
                            "friction and translation");
                }
            }
            var applied=rows.get(3).mAlphaInterpolator;
            build(c);
            lab.check(rows.get(3).mAlphaInterpolator==applied,"repeat announcement is idempotent");
            rows.get(2).delayAlpha=4242;
            adapter.release();
            lab.check(rows.get(2).delayAlpha==4242 && rows.get(3).mAlphaInterpolator==before
                    && c.mRollMaxTime==span && rows.get(3).delayScaleX==(opening?120:0)
                    && rows.get(3).mAlphaDuration==480,"preserve newer writes and restore remaining timings");
            c=new HnQSRollUpAnimController(scroll,opening,6);
            build(c);
            c.mRollUPBreakState=opening?1:0;
            c.mRollMaxTime=321;
            c.mVerticalRollingAnimator.mFiledList.get(3).mAlphaDuration=432;
            adapter.release();
            lab.check(c.mRollMaxTime==321 && c.mVerticalRollingAnimator.mFiledList.get(3).mAlphaDuration==432,
                    "do not roll back a reversed run");
        }
        var active=new HnQSRollUpAnimController(scroll,true,3);
        build(active);
        lab.check(active.mRollMaxTime==(enabled ? 314 : 680),"handoff to user disable");
        return active;
    }
}
