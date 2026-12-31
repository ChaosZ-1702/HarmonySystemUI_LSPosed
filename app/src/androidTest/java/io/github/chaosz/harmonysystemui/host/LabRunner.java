package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.SettingsActivity;
import io.github.chaosz.harmonysystemui.core.Settings.Part;
import java.util.concurrent.atomic.AtomicReference;

/** Sign with the same debug key as the app. Synthetic in-process fixtures only. */
public final class LabRunner extends Instrumentation {
    private Activity activity;
    private int checks;

    private String mode;
    String roll = "unmeasured";
    private int rotation;
    private volatile Activity current, preview, settings;
    Activity preview() { return preview; }
    Activity settings() { return settings; }

    @Override public void callActivityOnResume(Activity activity) {
        super.callActivityOnResume(activity);
        current=activity;
        if(activity instanceof io.github.chaosz.harmonysystemui.PreviewActivity) preview=activity;
        if(activity instanceof SettingsActivity) settings=activity;
    }

    Activity launch(Class<?> type) {
        Intent intent = new Intent(getTargetContext(),type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity first=startActivitySync(intent);
        if (rotation>=0 && first.getDisplay().getRotation()!=rotation) {
            ui(() -> first.setRequestedOrientation(orientation(rotation)));
            return resumed(type,rotation,first);
        }
        return first;
    }

    static int orientation(int rotation) {
        return switch(rotation) {
            case 0 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
            case 1 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
            case 3 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE;
            default -> throw new IllegalArgumentException("unsupported rotation");
        };
    }

    Activity resumed(Class<?> type, int angle, Activity previous) {
        long until=SystemClock.uptimeMillis()+6000;
        while(SystemClock.uptimeMillis()<until) {
            frames();
            Activity a=current;
            if(a!=previous && type.isInstance(a) && !a.isDestroyed() && !a.isFinishing()
                    && a.getDisplay().getRotation()==angle && a.hasWindowFocus()) return a;
        }
        throw new AssertionError("Expected "+type.getSimpleName()+" at rotation "+angle);
    }
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        mode = args == null ? "standard" : args.getString("mode","standard");
        rotation = args == null ? -1 : Integer.parseInt(args.getString("rotation","-1"));
        start();
    }

    @Override public void onStart() {
        Bundle results = new Bundle();
        try {
            if (!android.os.Build.FINGERPRINT.contains("generic")
                    && !android.os.Build.MODEL.contains("Android SDK")
                    && !android.os.Build.HARDWARE.contains("ranchu")) {
                throw new IllegalStateException("Use an AOSP emulator");
            }
            if (rotation >= 0 && (!mode.equals("matrix") || rotation > 3))
                throw new IllegalArgumentException("rotation");
            activity = launch(SettingsActivity.class);
            waitForIdleSync();
            check(!Target.matches(activity), "non-target fail closed");
            if ("environment".equals(mode)) {
                results.putString("stream","HARMONY_PASS scale="+android.animation.ValueAnimator.getDurationScale());
                finish(Activity.RESULT_OK,results);
                return;
            }
            if ("projection".equals(mode)) {
                new ProjectionLab(activity,this).run();
                results.putString("stream","HARMONY_PASS checks="+checks);
                finish(Activity.RESULT_OK,results);
                return;
            }
            if ("strip".equals(mode)) {
                new StripLab(activity,this).run();
                results.putString("stream","HARMONY_PASS checks="+checks);
                finish(Activity.RESULT_OK,results);
                return;
            }
            if ("rich".equals(mode)) {
                new RichNoticeLab(activity,this).run();
                new LiveLab(activity,this).run();
                results.putString("stream","HARMONY_PASS checks="+checks);
                finish(Activity.RESULT_OK,results);
                return;
            }
            if ("templates".equals(mode)) {
                new TemplateLab(activity,this).run();
                results.putString("stream","HARMONY_PASS checks="+checks);
                finish(Activity.RESULT_OK,results);
                return;
            }
            if ("contrast".equals(mode)) {
                new FrameworkLab(activity,this).contrast();
                results.putString("stream","HARMONY_PASS checks="+checks+" changes=2 restored=true");
                finish(Activity.RESULT_OK,results);
                return;
            }
            if ("clock".equals(mode)) {
                String payload = new ClockLab(activity,this).soak();
                results.putString("stream","HARMONY_PASS checks="+checks+" "+payload);
                finish(Activity.RESULT_OK,results);
                return;
            }
            if ("perf".equals(mode)) {
                String payload=new PerformanceLab(activity,this).run();
                results.putString("stream","HARMONY_PASS checks="+checks+" data="+payload);
                finish(Activity.RESULT_OK,results);
                return;
            }
            if ("matrix".equals(mode) || "rotation".equals(mode) || "split".equals(mode)) {
                String report = switch (mode) {
                    case "rotation" -> new TransitionLab(activity,this).rotation();
                    case "split" -> new TransitionLab(activity,this).adjacent();
                    default -> new MatrixLab(activity,this).run();
                };
                results.putString("stream","HARMONY_PASS checks="+checks+" "+report);
                finish(Activity.RESULT_OK,results);
                return;
            }
            new io.github.chaosz.harmonysystemui.CompanionLab(
                    (SettingsActivity)activity,this::ui,this::check).run();
            lifecycle();
            new FrameworkLab(activity,this).run();
            new StatusLab(activity, this).run();
            new RadioLab(activity, this).run();
            new StripLab(activity,this).run();
            new ClockLab(activity,this).run();
            new GestureLab(activity, this).run();
            new DeckLab(activity, this).run();
            io.github.chaosz.harmonysystemui.ui.ToggleLab.run(activity, this::check);
            ui(() -> io.github.chaosz.harmonysystemui.ui.MotionLab.run(activity,this::check));
            new GridLab(activity, this).run();
            new ReceiptLab(activity, this).run();
            new CardLab(activity, this).run();
            new ProjectionLab(activity,this).run();
            new ControlLab(activity, this).run();
            new MediaLab(activity, this).run();
            new SliderLab(activity, this).run();
            new GroupLab(activity, this).run();
            new PageLab(activity,this).run();
            new NoticeLab(activity,this).run();
            new EffectsLab(activity,this).run();
            new BannerLab(activity,this).run();
            ui(() -> RankLab.run(activity,this));
            new TemplateLab(activity,this).run();
            new RichNoticeLab(activity,this).run();
            new LiveLab(activity,this).run();
            new RemoteLab(activity,this).run();
            ui(activity::finish);
            new SampleLab(this).run();
            results.putString("stream", "HARMONY_PASS checks=" + checks + " roll=" + roll);
            finish(Activity.RESULT_OK, results);
        } catch (Throwable e) {
            results.putString("stream", android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED, results);
        }
    }

    void ui(Runnable action) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try { action.run(); } catch (Throwable e) { failure.set(e); }
        });
        if (failure.get() != null) throw new AssertionError("UI", failure.get());
    }

    void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    void frames() {
        SystemClock.sleep(90);
        waitForIdleSync();
    }

    private void lifecycle() {
        class Owner implements Anchor.Owner {
            boolean active = true;
            long gen = 1;
            int errors, attaches, restores, removed;
            boolean fault;
            @Override public long token() { return gen; }
            @Override public boolean allows(Part part) { return active; }
            @Override public void forget(View v) { removed++; }
            @Override public void failed(Part part, Throwable e) { errors++; active = false; }
            @Override public Binding create(Surface surface, View v) {
                attaches++;
                return new Binding() {
                    final float old = v.getAlpha();
                    @Override public void update() {
                        v.setAlpha(0.42f);
                        if (fault) throw new IllegalStateException("synthetic failure");
                    }
                    @Override public void close() { restores++; v.setAlpha(old); }
                };
            }
        }
        Owner owner = new Owner();
        FrameLayout[] parent = new FrameLayout[1];
        TextView[] label = new TextView[1];
        Anchor[] anchor = new Anchor[1];
        ui(() -> {
            parent[0] = new FrameLayout(activity);
            label[0] = new TextView(activity);
            label[0].setText("fixture");
            parent[0].addView(label[0], 280, 100);
            activity.setContentView(parent[0]);
            anchor[0] = new Anchor(owner, Surface.BAR, label[0]);
            anchor[0].open();
            check(label[0].getAlpha() == 1f, "original until the first valid frame");
        });
        frames();
        ui(() -> {
            check(label[0].getAlpha() == .42f, "bound");
            check(owner.attaches == 1, "one binding");
            owner.active = false;
            anchor[0].post(++owner.gen);
            anchor[0].post(owner.gen - 1);
        });
        frames();
        ui(() -> {
            check(label[0].getAlpha() == 1f && owner.restores == 1, "disabled and stale callback");
            owner.active = true;
            owner.fault = true;
            anchor[0].post(++owner.gen);
        });
        frames();
        ui(() -> {
            check(owner.errors == 1 && owner.restores == 2, "exception restores once");
            check(label[0].getAlpha() == 1f, "native retained");
            owner.fault = false;
            owner.active = true;
            anchor[0].post(++owner.gen);
        });
        frames();
        ui(() -> {
            check(owner.attaches == 3, "re-enabled");
            parent[0].removeView(label[0]);
            check(label[0].getAlpha() == 1 && owner.removed == 1 && owner.restores == 3, "detach");
            anchor[0].post(++owner.gen);
            parent[0].addView(label[0]);
        });
        frames();
        ui(() -> check(owner.attaches == 3 && label[0].getAlpha() == 1f, "no post-detach changes"));
    }
}
