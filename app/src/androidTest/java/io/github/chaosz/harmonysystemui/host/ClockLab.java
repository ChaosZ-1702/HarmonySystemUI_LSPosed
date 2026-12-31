package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import com.android.systemui.operatorname.HwOperatorNameParentView;
import com.android.systemui.statusbar.phone.HwPhoneStatusBarView;
import com.android.systemui.time.HwStatusBarClock;
import io.github.chaosz.harmonysystemui.core.ClockRules;
import io.github.chaosz.harmonysystemui.core.Settings.Part;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Real looper and TextView. No settings provider, radio, real clock or system shade. */
final class ClockLab implements Anchor.Owner {
    private final Activity activity;
    private final LabRunner lab;
    private final int[] point=new int[2];
    private long generation=1;
    private int faults, removed;
    private StatusLab.Bar bar;
    private HwPhoneStatusBarView phone;
    private GestureLab.Panel panel;
    private HwStatusBarClock clock;
    private HwOperatorNameParentView labels;
    private Typeface old, heavy;
    private Anchor anchor;
    private long start;

    ClockLab(Activity activity, LabRunner lab) { this.activity=activity; this.lab=lab; }
    @Override public long token() { return generation; }
    @Override public boolean allows(Part p) { return p==Part.STATUS && faults==0; }
    @Override public void failed(Part p, Throwable error) { faults++; }
    @Override public void forget(View v) { removed++; }
    @Override public Binding create(Surface surface, View v) { return Ports.create(surface,v); }

    private void mount() {
        phone=new HwPhoneStatusBarView(activity);
        panel=new GestureLab.Panel(activity);
        clock=new HwStatusBarClock(activity);
        bar=new StatusLab.Bar(activity,clock);
        clock.setTextSize(12);
        clock.getLayoutParams().width=dp(activity,85);
        clock.setSingleLine(true);
        phone.mPanel=panel;
        phone.mBarView=bar;
        labels=new HwOperatorNameParentView(activity);
        labels.mOperatorName1.setText("Northern Coast International Mobile");
        labels.mOperatorName1.setSingleLine();
        labels.mOperatorName1.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.mOperatorName2.setTypeface(heavy=Typeface.create(Typeface.DEFAULT,800,false));
        old=labels.mOperatorName1.getTypeface();
        bar.mOperatorNameArea=labels;
        bar.addView(labels,1,new LinearLayout.LayoutParams(dp(activity,46),dp(activity,24)));
        bar.mSystemIconUnstableArea=new View(activity);
        bar.addView(bar.mSystemIconUnstableArea,2,new LinearLayout.LayoutParams(dp(activity,100),dp(activity,24)));
        phone.addView(panel,MATCH,MATCH);
        phone.addView(bar,MATCH,WRAP);
        activity.setContentView(phone);
        anchor=new Anchor(this,Surface.BAR,bar);
        anchor.open();
    }

    private void event(int action, int dx, boolean ok, int source, boolean history) {
        clock.getLocationOnScreen(point);
        long t=SystemClock.uptimeMillis();
        MotionEvent e=MotionEvent.obtain(start,t,action,point[0]+clock.getWidth()/2f+dp(activity,dx),
                point[1]+clock.getHeight()/2f,0);
        if (history) e.addBatch(t+1,point[0]+clock.getWidth()/2f,point[1]+clock.getHeight()/2f,1,1,0);
        e.setSource(source);
        try {
            anchor.statusTouch(phone,e,ok);
            lab.check(e.getActionMasked()==action && e.getDownTime()==start,"clock observer preserves input");
        } finally { e.recycle(); }
    }
    private void start(boolean late) {
        start=SystemClock.uptimeMillis()-(late ? ClockRules.HOLD_MS : 0);
        event(MotionEvent.ACTION_DOWN,0,true,InputDevice.SOURCE_TOUCHSCREEN,false);
    }
    private void up() { event(MotionEvent.ACTION_UP,0,true,InputDevice.SOURCE_TOUCHSCREEN,false); }

    private void expect(boolean seconds, int feedback, String label) {
        lab.check(clock.mShowSeconds==seconds && clock.feedback==feedback,
                label+" seconds="+clock.mShowSeconds+" haptic="+clock.feedback+" errors="+faults);
    }

    /** Real 15 minute timer. The synthetic host and preview share the same activity,
     * independent start paths and the actual Android message queue. No clock changes. */
    String soak() {
        var sample = new io.github.chaosz.harmonysystemui.ui.SampleBar[1];
        var ticker = new io.github.chaosz.harmonysystemui.ui.ClockPress[1];
        String[] home={"10:08"};
        lab.ui(()->{
            mount();
            sample[0] = new io.github.chaosz.harmonysystemui.ui.SampleBar(activity,
                    io.github.chaosz.harmonysystemui.core.Samples.NORMAL,0xff000000,true);
            phone.addView(sample[0],new android.widget.FrameLayout.LayoutParams(
                    MATCH,dp(activity,38),android.view.Gravity.CENTER_VERTICAL));
            ticker[0]=sample[0].enableClock(()->true, minute->home[0]=minute);
        });
        lab.frames();
        lab.ui(()->start(false));
        SystemClock.sleep(830);
        lab.ui(()->{
            up();
            expect(true,1,"host started");
            lab.check(sample[0].performAccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,null),"accessible clock started");
        });
        long since=SystemClock.elapsedRealtime();
        int[] last={0};
        for (int minute=1; minute<=15; minute++) {
            long target=since+minute*60000L-2300;
            SystemClock.sleep(Math.max(0,target-SystemClock.elapsedRealtime()));
            lab.ui(()->{
                expect(true,1,"host still active");
                lab.check(ticker[0].active() && sample[0].getStateDescription()!=null,"sample active");
                String shown=(String)Names.get(sample[0],"clockText");
                lab.check(shown.length()==8 && shown.startsWith(home[0]+":"),"minute synchronization");
                int progress=clock.updates-last[0];
                lab.check(progress>=50 && progress<=65,"per minute tick count "+progress);
                last[0]=clock.updates;
            });
        }
        SystemClock.sleep(Math.max(0,since+900700-SystemClock.elapsedRealtime()));
        lab.ui(()->{
            expect(false,1,"15 minute return without haptic");
            lab.check(!ticker[0].active() && sample[0].getStateDescription()==null
                    && "10:08".equals(home[0]) && home[0].equals(Names.get(sample[0],"clockText")),
                    "sample reset");
            last[0]=clock.updates;
        });
        SystemClock.sleep(2250);
        lab.ui(()->{
            lab.check(faults==0 && clock.updates==last[0],"no work after expiry");
            phone.removeAllViews();
        });
        return "minutes=15 updates="+last[0]+" elapsed_ms="+(SystemClock.elapsedRealtime()-since)
                +" idle_updates=0";
    }

    void run() {
        lab.ui(this::mount);
        lab.frames();
        lab.ui(()->{
            lab.check(clock.getTypeface().getWeight()>=600 && labels.mOperatorName1.getTypeface().getWeight()>=600
                    && labels.mOperatorName2.getTypeface().getWeight()>=800
                    && labels.mOperatorName1.getEllipsize()==android.text.TextUtils.TruncateAt.END
                    && labels.mOperatorName1.getText().length()==35,"preserve label and heavier type");
            int scroll=clock.getScrollX();
            clock.scrollTo(clock.getWidth()*2,0);
            android.graphics.Rect rect=new android.graphics.Rect();
            lab.check(clock.getLocalVisibleRect(rect) && rect.left>=clock.getWidth(),
                    "scrolled content coordinates differ from the visible clock");
            start(false);
            clock.scrollTo(scroll,0);
        });
        lab.frames();
        lab.ui(()->expect(false,0,"before threshold"));
        SystemClock.sleep(760);
        lab.ui(()->{
            expect(true,1,"long press");
            up();
            lab.check(clock.getText().length()==8 && clock.mTimeManager.mTimeDisplayPrecision==-1,
                    "formatter without settings write");
        });
        int before=clock.updates;
        SystemClock.sleep(1110);
        lab.ui(()->{
            lab.check(clock.updates>before && clock.updates<=before+2,"per-second updates");
            start(true);
        });
        lab.frames();
        lab.ui(()->{ expect(false,2,"second hold ends"); up(); });
        for (int i=0;i<15;i++) {
            int test=i;
            lab.ui(()->{
                start=SystemClock.uptimeMillis()-ClockRules.HOLD_MS;
                if(test==0) event(MotionEvent.ACTION_DOWN,100,true,InputDevice.SOURCE_TOUCHSCREEN,false);
                else if(test==1) event(MotionEvent.ACTION_DOWN,0,false,InputDevice.SOURCE_TOUCHSCREEN,false);
                else if(test==2) event(MotionEvent.ACTION_DOWN,0,true,InputDevice.SOURCE_MOUSE,false);
                else {
                    start(true);
                    switch(test) {
                        case 3 -> event(MotionEvent.ACTION_CANCEL,0,true,InputDevice.SOURCE_TOUCHSCREEN,false);
                        case 4 -> event(MotionEvent.ACTION_MOVE,13,true,InputDevice.SOURCE_TOUCHSCREEN,true);
                        case 5 -> event(MotionEvent.ACTION_POINTER_DOWN,0,true,InputDevice.SOURCE_TOUCHSCREEN,false);
                        case 6 -> phone.mIsTouchInCapsuleSet=true;
                        case 7 -> panel.mIsDownWhenHeadUpPined=true;
                        case 8 -> panel.mKeyguardShowing=true;
                        case 9 -> panel.mTouchDisabled=true;
                        case 10 -> phone.mIsTriggerVerticalSwipe=true;
                        case 11 -> panel.collapsed=false;
                        case 12 -> clock.setLongClickable(true);
                        case 13 -> panel.mPanelViewControllerEx.mIsGoingToSleep=true;
                        case 14 -> generation++;
                    }
                }
            });
            lab.frames();
            lab.ui(()->{
                expect(false,2,"cancel "+test);
                phone.mIsTouchInCapsuleSet=panel.mIsDownWhenHeadUpPined=panel.mKeyguardShowing=false;
                panel.mTouchDisabled=phone.mIsTriggerVerticalSwipe=panel.mPanelViewControllerEx.mIsGoingToSleep=false;
                panel.collapsed=true;
                clock.setLongClickable(false);
                up();
                if (test==14) anchor.post(generation);
            });
        }
        lab.frames();
        lab.ui(()->start(true));
        lab.frames();
        lab.ui(()->{
            expect(true,3,"reenabled");
            up();
            clock.mTimeManager.mTimeDisplayPrecision=1;
            bar.invalidate();
        });
        lab.frames();
        lab.ui(()->{
            start(true);
            expect(true,3,"native permanent seconds honored");
        });
        lab.frames();
        lab.ui(()->{
            expect(true,3,"no override or feedback");
            clock.mTimeManager.mTimeDisplayPrecision=0;
            clock.mShowSeconds=false;
            clock.updateCurrentTime();
            start(true);
        });
        lab.frames();
        lab.ui(()->{
            expect(true,4,"temporary again");
            panel.mKeyguardShowing=true;
            bar.invalidate();
        });
        lab.frames();
        lab.ui(()->{
            expect(false,4,"lock releases ticker");
            panel.mKeyguardShowing=false;
            clock.fault=true;
            start(true);
        });
        lab.frames();
        lab.ui(()->{
            expect(false,4,"failure restores precision");
            lab.check(faults==1 && labels.mOperatorName1.getTypeface()==old
                    && labels.mOperatorName2.getTypeface()==heavy,"fault releases labels");
            phone.removeView(bar);
            lab.check(removed==1,"release once");
        });
        int calls=clock.updates;
        SystemClock.sleep(1080);
        lab.ui(()->lab.check(calls==clock.updates,"no delayed formatter calls after detach"));
    }
}
