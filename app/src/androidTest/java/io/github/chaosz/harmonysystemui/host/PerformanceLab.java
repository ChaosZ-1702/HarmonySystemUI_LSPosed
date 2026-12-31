package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.graphics.Color;
import android.os.Debug;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Choreographer;
import android.view.FrameMetrics;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.android.systemui.controllercenter.views.TileGridItemContainer;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import com.android.systemui.statusbar.notification.row.NotificationBackgroundView;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Settings.Part;
import io.github.chaosz.harmonysystemui.ui.Glyphs;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/**
 * The same Activity, views, state changes, VSYNC driver, and measuring code in both arms.
 * These synthetic roots exercise the production adapters but neither LSPosed nor a real SystemUI.
 * No APK frame timing is guessed from the performance of a command on the workstation.
 */
final class PerformanceLab implements Window.OnFrameMetricsAvailableListener, Anchor.Owner {
    private static final int ROWS = 8;
    private static final int ROOTS = ROWS+3;
    private static final int[] METRICS = {
        FrameMetrics.TOTAL_DURATION,FrameMetrics.DRAW_DURATION,FrameMetrics.LAYOUT_MEASURE_DURATION,
        FrameMetrics.GPU_DURATION,FrameMetrics.DEADLINE,FrameMetrics.UNKNOWN_DELAY_DURATION,
        FrameMetrics.INTENDED_VSYNC_TIMESTAMP
    };
    private final Activity app;
    private final LabRunner lab;
    private final HandlerThread collector = new HandlerThread("HarmonyLab-Metrics");
    private final PowerManager power;
    private final FrameLayout container;
    private volatile Throwable fault;
    private boolean active;
    private int created,closed,forgotten,updates,maxLive;
    private FrameLayout scene;
    private StatusLab.Bar bar;
    private GridLab.Container grid;
    private NoticeLab.Stack list;
    private final TileGridItemContainer[] tiles = new TileGridItemContainer[12];
    private final HnExpandableNotificationRow[] rows = new HnExpandableNotificationRow[ROWS];
    private final TextView[] bodies = new TextView[ROWS];
    private float baseSize;
    private final String[] numbers = new String[101];
    private volatile Batch batch;
    // UI-thread only. Sum the actual adapters' time within each driven step.
    private long[] adapterNs;
    private int stepIndex;

    PerformanceLab(Activity app,LabRunner lab) {
        this.app=app;
        this.lab=lab;
        power=app.getSystemService(PowerManager.class);
        for(int i=0;i<numbers.length;i++) numbers[i]=Integer.toString(i);
        FrameLayout[] frame = new FrameLayout[1];
        lab.ui(() -> {
            frame[0]=new FrameLayout(app);
            app.setContentView(frame[0]);
        });
        container=frame[0];
    }

    @Override public long token() { return 1; }
    @Override public boolean allows(Part p) { return active; }
    @Override public void forget(View v) { forgotten++; }
    @Override public void failed(Part part, Throwable failure) { fault=failure; }
    @Override public Binding create(Surface s,View view) {
        Binding target=Ports.create(s,view);
        created++;
        maxLive=Math.max(maxLive,created-closed);
        return new Binding() {
            @Override public void update() {
                updates++;
                if (adapterNs == null || stepIndex < 0) {
                    target.update();
                    return;
                }
                long start=System.nanoTime();
                target.update();
                adapterNs[stepIndex]+=System.nanoTime()-start;
            }
            @Override public void close() { target.close(); closed++; }
        };
    }

    private static final class Batch {
        final ArrayList<long[]> frames=new ArrayList<>();
        int dropped;
        synchronized void frame(FrameMetrics m,int missing) {
            long[] sample=new long[METRICS.length];
            for(int i=0;i<METRICS.length;i++) sample[i]=m.getMetric(METRICS[i]);
            frames.add(sample);
            dropped+=missing;
        }
        synchronized JSONObject result() throws Exception {
            JSONArray data=new JSONArray();
            for(long[] sample:frames) {
                JSONArray row=new JSONArray();
                for(long value:sample) row.put(value);
                data.put(row);
            }
            return new JSONObject().put("frames",data).put("missedReports",dropped);
        }
    }

    @Override public void onFrameMetricsAvailable(Window window, FrameMetrics metrics,int dropped) {
        Batch target=batch;
        if(target!=null) target.frame(metrics,dropped);
    }

    private static FrameLayout.LayoutParams place(int x,int y,int width,int height) {
        var p=new FrameLayout.LayoutParams(width,height);
        p.leftMargin=x;
        p.topMargin=y;
        return p;
    }

    private void mount(boolean enabled) {
        active=enabled;
        int w=container.getWidth(),h=container.getHeight();
        scene=new FrameLayout(app);
        scene.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scene.setBackgroundColor(0xffe3ebfa);
        bar=new StatusLab.Bar(app);
        bar.setPadding(dp(app,16),dp(app,24),dp(app,16),0);
        int top=dp(app,72);
        scene.addView(bar,place(0,0,w,top));
        grid=new GridLab.Container(app);
        int tileH=(h-top)/10, tileW=w/4;
        for(int i=0;i<tiles.length;i++) {
            int y=i/4,x=i%4;
            var key=Controls.DEFAULT.keys().get(tiles.length-1-i);
            var t=tiles[i]=new TileGridItemContainer(app,key.spec(),y,x);
            t.tileView.mLabel.setText(numbers[i]);
            t.tileView.mLabel.setTextColor(Color.WHITE);
            grid.addView(t,place(x*tileW+8,y*tileH+8,tileW-16,tileH-16));
        }
        scene.addView(grid,place(0,top,w,tileH*3));
        int listTop=top+tileH*3, rowH=(h-listTop)/ROWS;
        list=new NoticeLab.Stack(app);
        for(int i=0;i<ROWS;i++) {
            var row=rows[i]=new HnExpandableNotificationRow(app);
            var background=row.mBackgroundNormal=new NotificationBackgroundView(app);
            background.setBackground(round(app,16,0xfff0f3ff));
            row.addView(background,MATCH,MATCH);
            bodies[i]=TemplateLab.compact(app,lab,row,i);
            baseSize=bodies[i].getTextSize();
            list.addView(row,place(12,rowH*i+5,w-24,rowH-10));
        }
        scene.addView(list,place(0,listTop,w,h-listTop));
        container.addView(scene,MATCH,MATCH);
        if (enabled) {
            new Anchor(this,Surface.BAR,bar).open();
            new Anchor(this,Surface.GRID,grid).open();
            new Anchor(this,Surface.LIST,list).open();
            for(var row:rows) new Anchor(this,Surface.ROW,row).open();
        }
    }

    private void unmount() {
        if(scene==null) return;
        container.removeView(scene);
        lab.check(created==closed && created==forgotten,"detach count differs");
        lab.check(bar.battery().getTransitionAlpha()==1,"restored battery alpha");
        lab.check(rows[0].maxRadius==11,"restored card radius");
        for (var body:bodies) lab.check(body.getTextSize()==baseSize,"restored card text");
        lab.check(!tiles[0].tileView.mActiveBg.getClipToOutline(),"restored tile mask");
        scene=null;
    }

    private void step(String stage,int index,int count) {
        float t=(float)index/(count-1);
        switch(stage) {
            case "open" -> {
                grid.setTranslationY((t-1)*grid.getHeight()*.80f);
                list.setTranslationY((t-1)*list.getHeight()*.40f);
                list.setAlpha(.45f+.55f*t);
            }
            case "slide" -> {
                float wave=(float)Math.sin(t*Math.PI*4);
                list.setTranslationY(wave*rows[0].getHeight()*.4f);
                rows[1].setTranslationX(wave*rows[1].getWidth()*.4f);
            }
            case "update" -> {
                var battery=bar.mSystemIconArea.mBatteryView;
                battery.mLevel=index%101;
                battery.mInsidePercentView.setText(numbers[battery.mLevel]);
                var tile=tiles[index%tiles.length].tileView;
                tile.report((index/tiles.length)%2+1);
                tile.mLabel.setText(numbers[battery.mLevel]);
                int changed=index%ROWS;
                rows[changed].update(0);
                bodies[changed].setText(numbers[battery.mLevel]);
                grid.requestLayout();
                list.requestLayout();
            }
            default -> throw new IllegalStateException(stage);
        }
        scene.invalidate();
    }

    private static long allocated() {
        String s=Debug.getRuntimeStat("art.gc.bytes-allocated");
        return s==null ? -1 : Long.parseLong(s);
    }

    private void drive(String stage,int count) throws Exception {
        CountDownLatch done=new CountDownLatch(1);
        lab.ui(() -> Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            int i;
            @Override public void doFrame(long time) {
                try {
                    stepIndex=i;
                    step(stage,i++,count);
                    if(i<count) Choreographer.getInstance().postFrameCallback(this);
                    else done.countDown();
                } catch (Throwable t) { fault=t; done.countDown(); }
            }
        }));
        if(!done.await(25,TimeUnit.SECONDS)) throw new AssertionError("stalled animation");
        lab.frames();
        if(fault!=null) throw new AssertionError(fault);
    }

    private Batch finishBatch() throws Exception {
        CountDownLatch drained=new CountDownLatch(1);
        new Handler(collector.getLooper()).post(drained::countDown);
        if(!drained.await(3,TimeUnit.SECONDS)) throw new AssertionError("stalled metrics");
        Batch completed=batch;
        batch=null;
        return completed;
    }

    private JSONObject capture(String stage,int count) throws Exception {
        long[] costs=new long[count];
        lab.ui(() -> { stepIndex=-1; adapterNs=costs; });
        int start=updates;
        long before=allocated();
        batch=new Batch();
        drive(stage,count);
        Batch done=finishBatch();
        long after=allocated();
        lab.ui(() -> adapterNs=null);
        lab.check(done.frames.size()>=count*.8,"insufficient frame observations: "+stage+" "+done.frames.size());
        return done.result().put("requested",count).put("updates",updates-start)
                .put("adapterNs",new JSONArray(costs))
                .put("allocated",before<0||after<0?-1:after-before);
    }

    private JSONObject trial(boolean enabled,int count) throws Exception {
        lab.ui(this::unmount);
        lab.frames();
        int attach=created, detach=closed;
        JSONObject output=new JSONObject().put("active",enabled)
                .put("thermalBefore",power.getCurrentThermalStatus()).put("pssBeforeKb",Debug.getPss());
        JSONArray mounts=new JSONArray();
        for(int n=0;n<5;n++) {
            if(n!=0) { lab.ui(this::unmount); lab.frames(); }
            batch=new Batch();
            lab.ui(() -> mount(enabled));
            lab.frames();
            Batch startup=finishBatch();
            lab.check(!startup.frames.isEmpty(),"missing first frame");
            mounts.put(startup.result());
            lab.ui(() -> {
                lab.check(bar.battery().getTransitionAlpha()==(enabled?0:1),"first frame state");
                for (var body:bodies) lab.check((body.getTextSize()>baseSize)==enabled,"template applied");
                lab.check(created-closed==(enabled?ROOTS:0),"exactly one adapter per view");
            });
        }
        output.put("mount",mounts);
        for(String stage:new String[]{"open","slide","update"}) output.put(stage,capture(stage,count));
        lab.frames();
        int idleBefore=updates;
        long cpu=android.os.Process.getElapsedCpuTime();
        long wall=SystemClock.elapsedRealtime();
        batch=new Batch();
        SystemClock.sleep(1000);
        Batch idle=finishBatch();
        long duration=SystemClock.elapsedRealtime()-wall;
        long cpuMs=android.os.Process.getElapsedCpuTime()-cpu;
        lab.ui(() -> {
            lab.check(created-closed==(enabled?ROOTS:0),"no listener churn");
            lab.check(created-attach==(enabled?5*ROOTS:0),"bounded mounts");
        });
        output.put("idleMs",duration).put("idleProcessCpuMs",cpuMs)
                .put("idleFrames",idle.frames.size()).put("idleUpdates",updates-idleBefore)
                .put("pssVisibleKb",Debug.getPss()).put("thermalAfter",power.getCurrentThermalStatus());
        lab.ui(this::unmount);
        lab.frames();
        output.put("attached",created-attach).put("closed",closed-detach)
                .put("glyphs",Glyphs.size()).put("pssAfterKb",Debug.getPss());
        return output;
    }

    String run() throws Exception {
        collector.start();
        try {
            lab.ui(() -> app.getWindow().addOnFrameMetricsAvailableListener(this,new Handler(collector.getLooper())));
            lab.frames();
            var rates=new JSONArray();
            for(var mode:app.getDisplay().getSupportedModes()) rates.put(mode.getRefreshRate());
            var data=new JSONObject().put("refresh",app.getDisplay().getRefreshRate()).put("templates",ROWS)
                    .put("supportedRates",rates).put("width",container.getWidth()).put("height",container.getHeight())
                    .put("density",app.getResources().getConfiguration().densityDpi)
                    .put("glyphs",Glyphs.size()).put("warmupPerArm",24);
            for(boolean flag:new boolean[]{false,true}) {
                lab.ui(() -> mount(flag));
                lab.frames();
                drive("update",24);
                lab.ui(this::unmount);
                lab.frames();
            }
            var runs=new JSONArray();
            for(boolean on:new boolean[]{false,true,true,false}) runs.put(trial(on,60));
            lab.check(maxLive==ROOTS,"no duplicate live adapters");
            data.put("runs",runs).put("maxLive",maxLive);
            var bytes=new ByteArrayOutputStream();
            try(var stream=new GZIPOutputStream(bytes)) {
                stream.write(data.toString().getBytes(StandardCharsets.UTF_8));
            }
            return Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP);
        } finally {
            lab.ui(() -> {
                app.getWindow().removeOnFrameMetricsAvailableListener(this);
                unmount();
                app.finish();
            });
            collector.quitSafely();
            collector.join(2000);
        }
    }
}
