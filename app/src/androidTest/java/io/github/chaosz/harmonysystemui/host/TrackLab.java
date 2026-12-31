package io.github.chaosz.harmonysystemui.host;

import android.animation.ValueAnimator;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import com.android.systemui.utils.WeakHashSet;

/** Exercise both groups through the module's actual Chain.proceed overloads in our own window. */
final class TrackLab {
    private final LabRunner lab;
    private final FrameworkLab framework;
    private final GestureLab.Panel panel;
    private final float d;
    private final int w;
    private final boolean motion;

    TrackLab(LabRunner lab,FrameworkLab framework,GestureLab.Panel panel) {
        this.lab=lab;
        this.framework=framework;
        this.panel=panel;
        d=panel.getResources().getDisplayMetrics().density;
        w=panel.getWidth();
        motion=ValueAnimator.areAnimatorsEnabled();
    }

    private MotionEvent event(int action,float x) {
        var e=MotionEvent.obtain(8300,action==0?8300:8510,action,x,105,0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        return e;
    }

    private void step(GestureLab.Swipe s,WeakHashSet group,float nativeX,boolean source,
                      float expectedX,float opacity,boolean altered) {
        float alpha=(w-Math.abs(nativeX))/w;
        framework.invokeWith(s,"tracking",args -> {
            lab.check(args[0]==group && (boolean)args[3]==source,"same host group and role");
            float x=(float)args[1], a=(float)args[2];
            View layer=group.iterator().next();
            if (source && (s.mShowType==1 ? x>0 : x<0)) {
                layer.setTranslationX(x*s.mPhoneAnimParamsMap.get("reversedTrackingProportion"));
                layer.setAlpha(1);
            } else {
                layer.setTranslationX(x);
                layer.setAlpha(a);
            }
            if (altered && motion) {
                lab.check(Math.abs(layer.getTranslationX()-expectedX)<.01f &&
                        Math.abs(layer.getAlpha()-opacity)<.001f,
                        "frame mismatch type="+s.mShowType+" x="+layer.getTranslationX()+" want="+expectedX
                                +" alpha="+layer.getAlpha()+" want="+opacity);
            } else lab.check(x==nativeX && a==alpha,"native motion kept");
            return null;
        },group,nativeX,alpha,source);
    }

    void run() {
        panel.mTracking=false;
        for (int from=1;from<=2;from++) {
            for (int test=0;test<14;test++) drag(from,test);
        }
        panel.mKeyguardShowing=false;
        panel.mQsExpansionEnabled=true;
        panel.mTouchDisabled=false;
        panel.mTracking=false;
        stale();
    }

    private GestureLab.Swipe state(int from) {
        GestureLab.Swipe s=new GestureLab.Swipe(panel);
        s.mStartShowType=s.mShowType=from;
        s.mInitTouchPosX=w*.5f;
        s.mControlCenterTrackingStartPosX=from==1 ? w : 0;
        s.mNotificationCenterTrackingStartPosX=from==2 ? -w : 0;
        return s;
    }

    private void drag(int from,int test) {
        GestureLab.Swipe s=state(from);
        int sign=from==1?1:-1;
        boolean advancing=test!=1;
        float dx=d*sign*(advancing?-95:75);
        s.mCompensate=s.mTouchSlop*sign*(advancing?1:-1);
        WeakHashSet source=from==1?s.mNotificationCenterViews:s.mControlCenterViews;
        WeakHashSet target=from==1?s.mControlCenterViews:s.mNotificationCenterViews;
        if (test==2) source.iterator().next().setId(from==1?0x7f0a0b03:0x7f0a037f);
        panel.mKeyguardShowing=test==3;
        s.mIsAnimationCancelled=test==4;
        s.mIsLongPressForEditTriggered=test==5;
        s.mIsVerticalSlide=test==6;
        panel.mQsExpansionEnabled=test!=7;
        panel.mTouchDisabled=test==8;
        if (test==9) s.mControlCenterTrackingStartPosX+=100;
        if (test==10) s.mPhoneAnimParamsMap.put("widthProportion",.5f);
        if (test==11) s.mStatusBar.mState=1;
        MotionEvent down=event(0,s.mInitTouchPosX);
        MotionEvent move=event(2,s.mInitTouchPosX+dx);
        try {
            if(test!=12) framework.invokeWith(s,"onTouch",ignored -> false,panel,down);
            if (test==13) {
                MotionEvent finger=event(MotionEvent.ACTION_POINTER_DOWN,down.getX());
                try { framework.invokeWith(s,"onInterceptTouchEvent",ignored -> false,finger); }
                finally { finger.recycle(); }
            }
            float raw=dx+s.mCompensate;
            float angle=advancing ? (test==2?raw:0) : (float)(80*-Math.expm1(-70./80))*sign*d;
            float incoming=sign*(w-(advancing?100*d:0));
            framework.invokeWith(s,"onTouch",args -> {
                lab.check(args[1]==move && move.getX()==s.mInitTouchPosX+dx,"event identity and position");
                if (from==1) step(s,source,raw,true,angle,advancing?.5f:1,test<=2);
                step(s,target,sign*w+raw,false,incoming,advancing?1:0,test<=2);
                if (from==2) step(s,source,raw,true,angle,advancing?.5f:1,test<=2);
                step(s,source,raw+3,true,0,0,false);
                var unrelated=new WeakHashSet();
                unrelated.add(new View(panel.getContext()));
                step(s,unrelated,raw,true,0,0,false);
                return true;
            },panel,move);
            step(s,source,raw,true,0,0,false);
        } finally { down.recycle(); move.recycle(); }
    }

    private void stale() {
        long[] version={4};
        var gestures=new GestureWindow(()->version[0]);
        var s=state(1);
        s.mCompensate=s.mTouchSlop;
        var down=event(0,s.mInitTouchPosX);
        var move=event(2,s.mInitTouchPosX-95*d);
        var up=event(1,s.mInitTouchPosX-95*d);
        try {
            gestures.observe(s,down);
            float raw=-95*d+s.mCompensate;
            try (var scope=gestures.motion(s,move)) {
                lab.check((gestures.tracking(s,s.mNotificationCenterViews,raw,.7f,true)!=null)==motion,
                        "eligible in original generation");
                version[0]++;
                lab.check(gestures.tracking(s,s.mNotificationCenterViews,raw,.7f,true)==null,
                        "no stale drawing");
            }
            try (var scope=gestures.motion(s,up)) {
                lab.check(gestures.parameter(s,"widthProportionThreshold",.3f)>1,
                        "no stale acceptance");
            }
        } catch (Exception e) { throw new AssertionError(e); }
        finally { down.recycle(); move.recycle(); up.recycle(); }
    }
}
