package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

final class GestureLab {
    private final LabRunner lab;
    private final Activity activity;
    private Panel panel;
    private final GestureWindow stream = new GestureWindow();

    GestureLab(Activity activity, LabRunner lab) { this.lab = lab; this.activity = activity; }

    void run() {
        lab.ui(() -> {
            panel = new Panel(activity);
            activity.setContentView(panel);
        });
        lab.frames();
        lab.ui(() -> {
            try { exercise(); } catch (Exception e) { throw new AssertionError(e); }
        });
    }

    private void begin(long time, float x) throws IllegalAccessException {
        panel.mTracking=false;
        Controller controller = panel.mPanelViewControllerEx;
        MotionEvent down = MotionEvent.obtain(time,time,MotionEvent.ACTION_DOWN,x,18,0);
        down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        controller.mInitialX=down.getRawX();
        controller.mInitialY=down.getY();
        try { stream.down(panel,down); stream.down(panel,down); }
        finally { down.recycle(); }
        panel.mTracking=true;
    }

    private void desktop() throws Exception {
        long[] session={7};
        GestureWindow local=new GestureWindow(()->session[0]);
        Controller c=panel.mPanelViewControllerEx;
        float x=panel.getWidth()*.65f, d=panel.getResources().getDisplayMetrics().density;
        for(int n=0;n<10;n++) {
            boolean ordinary=n==5;
            long t=2000+n*1000;
            float peak=(n==8 || n==9 ? 41 : 125)*d;
            float y=peak-d*(n==0 ? 4 : n==1 ? 5 : n==3 || n==8 || n==9 ? 0 : 6);
            panel.mTracking=false;
            MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x,750,0);
            down.offsetLocation(0,-750);
            down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            c.mInitialX=down.getRawX();
            c.mInitialY=down.getY();
            c.mTouchArea=1;
            try(var delivery=ordinary?null:local.launcher()){
                local.down(panel,down);
                lab.check(down.getRawY()==750 && down.getY()==0 && c.mTouchArea==0,"desktop origin retained");
            } finally { down.recycle(); }
            panel.mTracking=true;
            MotionEvent move=MotionEvent.obtain(t,t+120,MotionEvent.ACTION_MOVE,x,750+peak,0);
            move.addBatch(t+150,x,750+y,1,1,0);
            move.offsetLocation(0,-750);
            move.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            try(var delivery=ordinary?null:local.launcher()) {
                local.down(panel,move);
                lab.check(move.getHistorySize()==1,"historical maximum");
            } finally { move.recycle(); }
            if(n==6) session[0]++;
            int action=n==4?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP;
            MotionEvent up=MotionEvent.obtain(t,t+250,action,x,750+y,0);
            up.offsetLocation(0,-750);
            up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            try(var delivery=ordinary||n==7?null:local.launcher();
                    var scope=local.vertical(panel,up,y,n==9)) {
                lab.check((scope!=null)==(n!=6&&n!=7&&n!=9),"desktop delivery and session "+n);
                lab.check(!local.expands(panel,0,0,false),"launcher rejection wins");
                lab.check(local.expands(panel,0,0,true)==(n!=2&&n!=4),"reverse peak and cancel "+n);
            } finally { up.recycle(); }
            lab.check(local.expands(panel,0,0,true),"launcher state released");
        }
    }

    private void exercise() throws Exception {
        Controller c = panel.mPanelViewControllerEx;
        c.mInitialX = panel.getWidth() * .65f;
        c.mInitialY = 18;
        c.mTouchArea = 1;
        PanelAdapter.route(c, c.mInitialX, 18);
        lab.check(c.mTouchArea == 0, "raw x inside new notification range");
        c.mInitialX = panel.getWidth() * .8f;
        for (int i = 0; i < 5; i++) {
            panel.mQsExpansionEnabled = i != 0;
            panel.mKeyguardShowing = i == 1;
            panel.mTracking = i == 2;
            c.banner = i == 3;
            PanelAdapter.route(c, c.mInitialX, 18);
            lab.check(c.mTouchArea == (i == 4 ? 1 : 0), "routing guard " + i);
        }
        panel.mTracking = true;
        for (int action : new int[]{MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL}) {
            begin(100,410);
            MotionEvent end = MotionEvent.obtain(100, 350, action, 410, 155, 0);
            end.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            try (var scope = stream.vertical(panel, end, 18 + dp(activity, 50), false)) {
                lab.check(scope != null, "scoped end");
                lab.check(!stream.expands(panel, 0, 0, true), "short slow pull");
                lab.check(!stream.expands(panel, dp(activity, 1200), dp(activity, 1200), false), "framework rejection");
                lab.check(stream.expands(panel, dp(activity, 1200), dp(activity, 1200), true) == (action == MotionEvent.ACTION_UP),
                        "fast pull and cancellation");
            } finally { end.recycle(); }
            lab.check(stream.expands(panel, 0, 0, true), "no release state retained");
        }
        c.mInitialX=panel.getWidth()*.87f;
        c.mTouchArea=0;
        panel.mTracking=false;
        MotionEvent pointer=MotionEvent.obtain(376,376,MotionEvent.ACTION_DOWN,c.mInitialX,18,0);
        pointer.setSource(android.view.InputDevice.SOURCE_MOUSE);
        try { stream.down(panel,pointer); } finally { pointer.recycle(); }
        lab.check(c.mTouchArea==0,"mouse keeps host behavior");
        begin(370,c.mInitialX);
        MotionEvent secondFinger=MotionEvent.obtain(370,374,MotionEvent.ACTION_POINTER_DOWN,0,0,0);
        MotionEvent finish=MotionEvent.obtain(370,390,MotionEvent.ACTION_UP,0,720,0);
        finish.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        stream.down(panel,secondFinger);
        try(var scope=stream.vertical(panel,finish,720,false)) {
            lab.check(scope!=null,"multi-touch test matched the same touch region "+c.mInitialX+"/"+c.mTouchArea);
            lab.check(!stream.expands(panel,1200,1200,true),"extra pointer cancels release");
        } finally { secondFinger.recycle(); finish.recycle(); }
        for (int stage=0;stage<7;stage++) {
            c.mShowingType=c.mInitialStatus=1;
            panel.mPanelClosedOnDown=false;
            panel.mDozingOnDown = stage==5;
            c.windowed = stage==6;
            float x=panel.getWidth()*.9f;
            begin(400,x);
            if (stage==4) {
                MotionEvent second = MotionEvent.obtain(400,410,MotionEvent.ACTION_POINTER_DOWN,x,36,0);
                stream.down(panel,second);
                second.recycle();
            }
            float y=18+dp(activity,stage==0||stage==1 ? 55 : 112);
            float speed=dp(activity,stage==1 ? 255 : 220);
            MotionEvent terminal=MotionEvent.obtain(400,720,stage==3?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP,x,y,0);
            terminal.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            try(var scope = stream.vertical(panel,terminal,y,false)) {
                lab.check((scope!=null)==(stage<5),"open panel eligibility");
                lab.check(!stream.expands(panel,speed,speed,false),"never change native refusal");
                lab.check(!stream.switchPanel(panel,false),"unapproved panel");
                lab.check(stream.expands(panel,speed,speed,true),"do not turn page swap into shade collapse");
                boolean expected=stage==1 || stage==2;
                lab.check(stream.switchPanel(panel,false)==expected,"opposite top edge pull");
                lab.check(stream.switchPanel(panel,true)==(expected || stage>=5),"opposite top edge cancellation");
            } finally { terminal.recycle(); }
            lab.check(!stream.switchPanel(panel,false),"no state after top release");
        }
        c.mShowingType=c.mInitialStatus=0;
        c.windowed=panel.mDozingOnDown=false;
        panel.mPanelClosedOnDown=true;
        desktop();
        Swipe s = new Swipe(panel);
        s.mInitTouchPosX = dp(activity, 300);
        for (int i = 0; i < 6; ++i) {
            int action = i == 1 ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP;
            s.mIsLongPressForEditTriggered = i == 4;
            panel.mKeyguardShowing = i == 5;
            float endX = s.mInitTouchPosX - dp(activity, i == 0 ? 12 : 230);
            MotionEvent event = MotionEvent.obtain(1000, 1500, action, endX, 100, 0);
            if (i == 3) {
                MotionEvent second = MotionEvent.obtain(1000, 1100, MotionEvent.ACTION_POINTER_DOWN, 0, 0, 0);
                stream.observe(s, second);
                second.recycle();
            }
            event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            try (var scope = stream.horizontal(s, event)) {
                lab.check((scope != null) == (i < 4), "eligible swipe");
                float threshold = stream.parameter(s, "widthProportionThreshold", .3f);
                if (i == 2) {
                    lab.check(threshold == 0 && s.mInitTouchPosX != endX, "complete horizontal swipe");
                    lab.check(stream.parameter(s, "widthProportionThreshold", .3f) == .3f, "duration unaffected");
                    for (String key : new String[]{"minStiff","maxStiff","damping"}) {
                        lab.check(stream.parameter(s,key,60)==(key.equals("damping") ? 28 : 228), "phone spring");
                    }
                    try(var reverse=stream.rebound(s)) {
                        lab.check(stream.parameter(s,"widthProportionThreshold",.3f)>1,"final velocity reversed");
                        lab.check(stream.parameter(s,"widthProportionThreshold",.3f)==.3f,"rebound duration");
                        lab.check(stream.parameter(s,"minStiff",50)==50,"retain rebound factory");
                    }
                } else if (i < 4) {
                    lab.check(threshold > 1 && s.mInitTouchPosX == endX, "rebound to original side");
                }
                lab.check(stream.parameter(new Object(), "widthProportionThreshold", .3f) == .3f, "owner isolation");
                lab.check(event.getX() == endX && event.getActionMasked() == action, "event never edited");
            } finally { event.recycle(); }
            lab.check(s.mInitTouchPosX == dp(activity, 300), "temporary horizontal value restored");
            lab.check(stream.parameter(s, "widthProportionThreshold", .3f) == .3f, "outside release");
        }
    }

    static final class Controller extends com.android.systemui.statusbar.phone.HnPanelViewControllerImpl {
        Panel mPanelView;
        int mBarState;
        byte mShowingType, mInitialStatus;
        float mInitialX, mInitialY, mHeightForTouchExpand = 200;
        boolean mIsGoingToSleep, banner, windowed;
        byte mTouchArea;
        public boolean isTouchingHeadsUpNtf(float x, float y) { return banner; }
        public boolean shouldBlockWindowedPanelPullDown(float x,float y) { return windowed; }
        public boolean isNeedToSwitchPanelByPull() { return mShowingType==1 && mTouchArea==1 || mShowingType==2 && mTouchArea==0; }
        public boolean shouldBlockControlCenterCollapseByUpGesture() { return false; }
    }

    static final class Panel extends com.android.systemui.statusbar.phone.NotificationPanelView {
        boolean mDozingOnDown, mTracking, mKeyguardShowing, mTouchDisabled, mIsDownWhenHeadUpPined;
        boolean mQsExpansionEnabled = true, mPanelClosedOnDown = true;
        Controller mPanelViewControllerEx = new Controller();
        Object mQsExpansionAnimator;
        Panel(Context context) { super(context); mPanelViewControllerEx.mPanelView = this; }
    }

    static final class Status { int mState; }

    static final class Swipe extends com.android.systemui.statusbar.phone.HnSwipeSwitchControllerImpl {
        Panel mPanelView;
        Status mStatusBar = new Status();
        int mStartShowType = 1, mShowType = 1;
        float mInitTouchPosX;
        boolean mIsTracking = true, mIsVerticalSlide, mIsLongPressForEditTriggered, mIsBottomSheetShowingOnDown;
        boolean mIsAnimationPlaying, mIsMoveInKeyguard, mIsLastMoveInKeyguard;
        final com.android.systemui.utils.WeakHashSet mNotificationCenterViews=new com.android.systemui.utils.WeakHashSet();
        final com.android.systemui.utils.WeakHashSet mControlCenterViews=new com.android.systemui.utils.WeakHashSet();
        final java.util.HashMap<String,Float> mPhoneAnimParamsMap=new java.util.HashMap<>();
        float mNotificationCenterTrackingStartPosX,mControlCenterTrackingStartPosX,mCompensate;
        int mTouchSlop;
        boolean mIsAnimationCancelled;
        Swipe(Panel p) {
            mPanelView = p;
            mTouchSlop=dp(p.getContext(),8);
            mNotificationCenterViews.add(new View(p.getContext()));
            mControlCenterViews.add(new View(p.getContext()));
            mPhoneAnimParamsMap.put("widthProportion",1f);
            mPhoneAnimParamsMap.put("reversedTrackingProportion",.3f);
        }
    }
}
