package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.media.VolumeProvider;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import com.hihonor.android.widget.HnIconVectorDrawable;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The playback service and controller are real. The inactive tokens, visual host, route and
 * all callbacks belong to this test. No audio focus, session discovery or local volume writes.
 */
final class MediaLab {
    private static final int PREV=1, PLAY=2, PAUSE=3, NEXT=4;
    private static final int INK=0xff019676;
    private static final int BASE=0x6f100000;
    private final Activity activity;
    private final LabRunner lab;
    private ControlLab.Media media;
    private Binding binding;
    private ImageButton center, prev, next;
    private final Handler main = new Handler(Looper.getMainLooper());

    MediaLab(Activity activity, LabRunner lab) { this.activity=activity; this.lab=lab; }

    @SuppressWarnings("deprecation")
    private static final class Catalog extends Resources {
        Catalog(Resources r) { super(r.getAssets(),r.getDisplayMetrics(),r.getConfiguration()); }
        @Override public int getIdentifier(String name,String type,String pkg) {
            if ("com.android.systemui".equals(pkg)) {
                return switch (type+"/"+name) {
                    case "drawable/ic_media_prev" -> BASE+PREV;
                    case "drawable/ic_media_play" -> BASE+PLAY;
                    case "drawable/ic_media_pause" -> BASE+PAUSE;
                    case "drawable/ic_media_next" -> BASE+NEXT;
                    case "color/media_btn_color_control_center" -> BASE+5;
                    default -> 0;
                };
            }
            return super.getIdentifier(name,type,pkg);
        }
        @Override public Drawable getDrawable(int id, Theme t) {
            return id>BASE && id<=BASE+4 ? new HnIconVectorDrawable(this,id-BASE) : super.getDrawable(id,t);
        }
        @Override public int getColor(int id, Theme t) { return id==BASE+5 ? INK : super.getColor(id,t); }
    }

    private ImageButton button(int left) {
        var b = new ImageButton(activity);
        b.setBackground(null);
        b.setImageTintList(null);
        b.setColorFilter(null);
        var lp=new FrameLayout.LayoutParams(160,160);
        lp.topMargin=240;
        lp.leftMargin=left;
        media.addView(b,lp);
        return b;
    }

    private void mount() {
        Catalog r=new Catalog(activity.getResources());
        media=new ControlLab.Media(new ContextWrapper(activity) {
            @Override public Resources getResources() { return r; }
        });
        prev=media.mActionPrev=button(0);
        center=media.mActionPlayPause=button(160);
        next=media.mActionNext=button(320);
        var holder=new FrameLayout(activity);
        holder.addView(media,520,480);
        activity.setContentView(holder);
        binding=Ports.create(Surface.MEDIA,media);
        binding.update();
    }

    private HnIconVectorDrawable icon(ImageButton button,int kind) {
        var d=new HnIconVectorDrawable(activity.getResources(),kind);
        d.setAutoMirrored(button==center);
        button.setImageDrawable(d);
        button.setEnabled(true);
        return d;
    }

    private final class Player extends MediaSession.Callback implements AutoCloseable {
        final MediaSession session;
        final MediaController controller;
        final MediaController.TransportControls controls;
        final LinkedBlockingQueue<String> received=new LinkedBlockingQueue<>();
        boolean released;
        long submitted, lastReport;
        int confirmed;
        Player(String id) {
            session=new MediaSession(activity,id);
            session.setCallback(this,main);
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,id)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION,80000L).build());
            controller=new MediaController(activity,session.getSessionToken());
            controls=controller.getTransportControls();
            report(false,12000L,true);
        }
        void report(boolean playing,long position,boolean hasNext) {
            long actions=PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_SEEK_TO
                    | PlaybackState.ACTION_SKIP_TO_PREVIOUS | (hasNext ? PlaybackState.ACTION_SKIP_TO_NEXT : 0);
            submitted=SystemClock.elapsedRealtime();
            lastReport=position;
            session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
                    .setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,position,playing?1:0)
                    .build());
        }
        @Override public void onPlay() { received.add("play"); }
        @Override public void onPause() { received.add("pause"); }
        @Override public void onSkipToPrevious() { received.add("prev"); }
        @Override public void onSkipToNext() { received.add("next"); }
        @Override public void onSeekTo(long value) { received.add("seek"+value); }
        void expect(String command) throws InterruptedException {
            String actual=received.poll(3,TimeUnit.SECONDS);
            lab.check(command.equals(actual),"controller callback "+command+" vs "+actual);
        }
        void render() {
            var state=controller.getPlaybackState();
            boolean playing=state.getState()==PlaybackState.STATE_PLAYING;
            var metadata=controller.getMetadata();
            // Android extrapolates active playback to the binder read time.
            confirmed=(int)state.getPosition();
            long elapsed=SystemClock.elapsedRealtime()-submitted;
            lab.check(confirmed>=lastReport && confirmed<=lastReport+(playing?elapsed:0),
                    "playback time within reported interval "+lastReport+" "+confirmed+" "+elapsed);
            lab.ui(() -> {
                media.mFirstTitle.setText(metadata.getString(MediaMetadata.METADATA_KEY_TITLE));
                media.mMediaProgressBar.setMax((int)metadata.getLong(MediaMetadata.METADATA_KEY_DURATION));
                media.mMediaProgressBar.setProgress((int)state.getPosition());
                icon(prev,PREV);
                icon(center,playing?PAUSE:PLAY);
                icon(next,NEXT);
                prev.setOnClickListener(v -> controls.skipToPrevious());
                next.setOnClickListener(v -> controls.skipToNext());
                next.setEnabled((state.getActions()&PlaybackState.ACTION_SKIP_TO_NEXT)!=0);
                center.setContentDescription(playing?"Pause sample":"Play sample");
                center.setOnClickListener(v -> { if(playing) controls.pause(); else controls.play(); });
                binding.update();
            });
        }
        @Override public void close() {
            if (!released) {
                session.setCallback(null);
                session.release();
                released=true;
            }
        }
    }

    private int colored(int x,int y) {
        Bitmap b=Bitmap.createBitmap(center.getWidth(),center.getHeight(),Bitmap.Config.ARGB_8888);
        try { center.draw(new Canvas(b)); return b.getPixel(x,y); }
        finally { b.recycle(); }
    }

    private void variants() {
        lab.ui(() -> {
            lab.check(center.getImageAlpha()==0 && prev.getImageAlpha()==0 && next.getImageAlpha()==0,
                    "three confirmed native transport icons "+center.getWidth());
            HnIconVectorDrawable original=(HnIconVectorDrawable)center.getDrawable();
            for(int i=0;i<120;i++) binding.update();
            lab.check(original.clones==1 && original.getAlpha()==0,"cache stable vector without drawing source");
            lab.check(colored(80,80)==INK,"play symbol pixel");
            lab.check(center.getContentDescription().toString().equals("Play sample"),"a11y description retained");
            center.setAlpha(.38f); binding.update();
            lab.check(center.getImageAlpha()==255 && original.getAlpha()==255,"disabled native tone");
            center.setAlpha(1f);
            for(int kind : new int[]{PREV,NEXT,5,6}) {
                icon(center,kind);
                binding.update();
                lab.check(center.getImageAlpha()==255,"custom/uncloneable action visible "+kind);
            }
            center.setImageDrawable(new ColorDrawable(0xffff0000)); binding.update();
            lab.check(center.getImageAlpha()==255,"foreign icon untouched");
            center.setImageDrawable(null); binding.update();
            lab.check(center.getImageAlpha()==255,"empty action");
            icon(center,PLAY); binding.update();
            boolean rtl = center.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            lab.check((colored(60,62)==INK)!=rtl && (colored(100,62)==INK)==rtl,
                    "play follows inherited direction");
            center.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
            center.requestLayout();
        });
        lab.frames();
        lab.ui(() -> {
            binding.update();
            boolean rtl = center.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            lab.check(center.getLayoutDirection()!=media.getLayoutDirection()
                    && (colored(60,62)==INK)!=rtl && (colored(100,62)==INK)==rtl,"mirror only when host mirrors");
            center.setLayoutDirection(View.LAYOUT_DIRECTION_INHERIT);
            center.setImageAlpha(135); binding.update();
            lab.check(center.getImageAlpha()==135,"native owner can retake opacity "+center.getImageAlpha());
            center.setImageAlpha(255);
            center.setEnabled(false); binding.update();
            lab.check(center.getImageAlpha()==255,"disabled yields");
            center.setEnabled(true); binding.update();
            lab.check(center.performClick(),"transport listener live");
            binding.update();
            lab.check(colored(80,80)==INK,"no predicted pause state");
        });
    }

    private void route(Player player) throws InterruptedException {
        var route=new VolumeProvider(VolumeProvider.VOLUME_CONTROL_ABSOLUTE,15,6,"fixture") {
            @Override public void onSetVolumeTo(int level) { player.received.add("level"+level); }
            @Override public void onAdjustVolume(int direction) { player.received.add("adjust"+direction); }
        };
        player.session.setPlaybackToRemote(route);
        long deadline=SystemClock.uptimeMillis()+3000;
        var info=player.controller.getPlaybackInfo();
        while (SystemClock.uptimeMillis()<deadline && info.getPlaybackType()!=MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) {
            SystemClock.sleep(20);
            info=player.controller.getPlaybackInfo();
        }
        lab.check(info.getPlaybackType()==MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
                && info.getMaxVolume()==15 && info.getCurrentVolume()==6,"test provider route");
        route.setCurrentVolume(9);
        deadline=SystemClock.uptimeMillis()+3000;
        while(SystemClock.uptimeMillis()<deadline && player.controller.getPlaybackInfo().getCurrentVolume()!=9)
            SystemClock.sleep(20);
        lab.check(player.controller.getPlaybackInfo().getCurrentVolume()==9 && player.received.isEmpty(),
                "route feedback remains independent");
    }

    void run() throws InterruptedException {
        lab.ui(this::mount);
        lab.frames();
        try (var a=new Player("sample A");var b=new Player("sample B")) {
            a.render();
            variants();
            a.expect("play");
            a.report(true,17000,false);
            a.render();
            lab.ui(() -> {
                lab.check(colored(80,80)!=INK && colored(62,80)==INK,"pause only after state");
                lab.check(next.getImageAlpha()==255 && !next.isEnabled(),"missing next command");
                lab.check(a.confirmed>=17000 && media.mMediaProgressBar.getProgress()==a.confirmed,"confirmed position");
                prev.performClick();
                center.performClick();
            });
            a.expect("prev");
            a.expect("pause");
            b.render();
            a.report(true,42000,true);
            lab.ui(() -> {
                binding.update();
                lab.check(media.mFirstTitle.getText().toString().equals("sample B") && colored(80,80)==INK,
                        "late report from previous session cannot change bound action");
                next.performClick();
                center.performClick();
            });
            b.expect("next");
            b.expect("play");
            b.controls.seekTo(61000);
            b.expect("seek61000");
            lab.ui(() -> lab.check(media.mMediaProgressBar.getProgress()==12000,"seek waits for receipt"));
            b.report(true,61000,true);
            b.render();
            lab.ui(() -> lab.check(b.confirmed>=61000 && media.mMediaProgressBar.getProgress()==b.confirmed,"seek receipt"));
            route(b);
            var destroyed=new LinkedBlockingQueue<Boolean>();
            var callback=new MediaController.Callback() {
                @Override public void onSessionDestroyed() { destroyed.add(true); }
            };
            b.controller.registerCallback(callback,main);
            try {
                b.close();
                lab.check(Boolean.TRUE.equals(destroyed.poll(3,TimeUnit.SECONDS)),"real session teardown");
            } finally { b.controller.unregisterCallback(callback); }
            lab.check(a.received.isEmpty() && b.received.isEmpty(),"no duplicate or cross-session commands");
            lab.ui(() -> {
                for(ImageButton button : new ImageButton[]{center,prev,next}) {
                    button.setImageDrawable(null);
                    button.setOnClickListener(null);
                    button.setEnabled(false);
                }
                binding.update();
                lab.check(center.getImageAlpha()==255 && next.getImageAlpha()==255 && prev.getImageAlpha()==255,
                        "no-media leaves no transport layer");
                int[] opens={0};
                icon(center,PLAY);
                center.setOnClickListener(v -> opens[0]++);
                binding.update();
                lab.check(center.performClick() && opens[0]==1,"host default app action");
            });
        } finally {
            lab.ui(() -> {
                binding.close();
                binding.close();
            });
        }
        lab.ui(() -> lab.check(center.getImageAlpha()==255 && !media.mBackground.getClipToOutline(),
                "unbind media alpha="+center.getImageAlpha()+" clip="+media.mBackground.getClipToOutline()));
    }
}
