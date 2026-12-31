package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import io.github.chaosz.harmonysystemui.core.Samples;
import io.github.chaosz.harmonysystemui.ui.LiveBanner;
import io.github.chaosz.harmonysystemui.ui.SampleBar;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

final class BannerLab {
    private final Activity app;
    private final LabRunner lab;
    private FrameLayout frame;
    private LiveBanner banner;
    private SampleBar bar;
    private int opened, closed;
    private float density, mid;
    private long down;
    private float start;

    BannerLab(Activity app,LabRunner lab) { this.app=app; this.lab=lab; }

    private void show() {
        if (banner!=null) banner.stop();
        banner=new LiveBanner(app,bar,()->opened++,()->{ closed++; banner.stop(); });
        banner.showIn(frame);
        banner.animate().cancel();
        banner.setTranslationY(0);
    }

    private void input(int action,int dt,float dy,float dx) {
        MotionEvent e=MotionEvent.obtain(down,down+dt,action,mid+dx*density,start+dy*density,0);
        try { banner.dispatchTouchEvent(e); } finally { e.recycle(); }
    }

    private void begin() {
        mid=banner.getWidth()*.5f;
        start=banner.getHeight()*.65f;
        down=SystemClock.uptimeMillis();
        input(MotionEvent.ACTION_DOWN,0,0,0);
    }

    private void release(float change,boolean cancel) {
        begin();
        input(MotionEvent.ACTION_MOVE,150,change,0);
        float ratio=change<0?(.001f*150*300<Math.abs(change)?.25f:.5f):.15f;
        lab.check(Math.abs(banner.getTranslationY()-change*density*ratio)<.05f,"live resistance "+change);
        input(cancel?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP,180,change,0);
    }

    private void expectClosed(int expected) {
        long end=SystemClock.uptimeMillis()+3500;
        boolean[] done={false};
        do {
            lab.frames();
            lab.ui(()->done[0]=closed>=expected);
        } while (!done[0] && SystemClock.uptimeMillis()<end);
        lab.check(closed==expected && opened==0,"one closure");
        lab.ui(()->lab.check(banner.getParent()==null,"no touch layer after closure"));
    }

    void run() {
        density=app.getResources().getDisplayMetrics().density;
        lab.ui(()->{
            frame=new FrameLayout(app);
            app.setContentView(frame);
            bar=new SampleBar(app,Samples.NORMAL,0xff111111,true);
            frame.addView(bar,MATCH,dp(app,46));
        });
        lab.frames();
        for (float travel : new float[]{-25,32,-80}) {
            lab.ui(this::show);
            lab.frames();
            lab.ui(()-> {
                release(travel,travel==-80);
                lab.check(!(boolean)Names.get(banner,"closing"),"threshold and cancel reset");
            });
            lab.frames();
            lab.check(opened==0 && closed==0,"no flick activation");
        }
        lab.ui(this::show);
        lab.frames();
        lab.ui(()->{
            begin();
            input(MotionEvent.ACTION_MOVE,90,0,65);
            input(MotionEvent.ACTION_UP,100,0,65);
            lab.check(opened==0 && closed==0,"horizontal drift cannot open or dismiss");
            release(-27,false);
        });
        expectClosed(1);
        lab.ui(this::show);
        lab.frames();
        lab.ui(()->{
            begin();
            ((Runnable)Names.get(banner,"timeout")).run();
            lab.check(!(boolean)Names.get(banner,"closing"),"defer timeout while held");
            input(MotionEvent.ACTION_MOVE,120,-14,0);
            input(MotionEvent.ACTION_UP,140,-14,0);
        });
        expectClosed(2);
        lab.ui(this::show);
        lab.frames();
        lab.ui(()->{
            release(-75,false);
            int before=closed;
            banner.stop();
            lab.check(Names.get(banner,"transition")==null && before==closed,"detach cancels completion");
        });
        lab.frames();
    }
}
