package io.github.chaosz.harmonysystemui.samples;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.widget.RemoteViews;
import java.util.HashMap;
import java.util.Map;
import static io.github.chaosz.harmonysystemui.samples.Receipt.*;

/** A standalone sender with no Xposed code and no access to other packages' messages. */
final class SampleSet {
    static final String TAG="HSUI_SAMPLE", GROUP="demo.batch", BASIC="demo_quiet", HEADS="demo_banner";
    static final int SUMMARY=100, BANNER=200, CHAT=201, LAST=12, EARLY=97, LATE=98;
    static final java.util.concurrent.ExecutorService WORKER=java.util.concurrent.Executors.newSingleThreadExecutor();
    static final String ANSWERED="test.answered";
    private static final String MESSAGES="demo.messages", OTHER="demo.privacy";
    static final long LIFETIME=300_000;
    private static final String GENERATION="test.batch", VERSION="test.revision";
    private static volatile long nextUpdate;
    enum Result { SUBMITTED, CLEARED, DENIED, CHANNEL_OFF, NOTHING, REJECTED }
    private final Context c;
    private final NotificationManager manager;
    private final SharedPreferences counters;
    private long batch;
    private int revision;
    private final boolean zh;

    static SharedPreferences state(Context c) {
        return c.getSharedPreferences("samples",Context.MODE_PRIVATE);
    }

    SampleSet(Context context) {
        c=context.getApplicationContext();
        zh="zh".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage());
        manager=c.getSystemService(NotificationManager.class);
        counters=state(c);
        batch=counters.getLong("batch",0);
        revision=counters.getInt("revision",0);
    }

    String text(String cn,String en) { return zh ? cn : en; }

    boolean allowed() {
        return c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED
                && manager.areNotificationsEnabled();
    }

    private boolean ready(String id) {
        boolean banner=HEADS.equals(id);
        String title=banner?text("横幅测试","Banner test"):text("静默样例","Quiet samples");
        var spec=new NotificationChannel(id,title,banner?NotificationManager.IMPORTANCE_HIGH
                :NotificationManager.IMPORTANCE_LOW);
        spec.setSound(null,null);
        spec.enableVibration(false);
        manager.createNotificationChannel(spec);
        var actual=manager.getNotificationChannel(id);
        return actual!=null && actual.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }

    Map<Integer,StatusBarNotification> active() {
        Map<Integer,StatusBarNotification> result=new HashMap<>();
        for (var s:manager.getActiveNotifications()) {
            if (TAG.equals(s.getTag()) && c.getPackageName().equals(s.getPackageName())) result.put(s.getId(),s);
        }
        return result;
    }

    Result clear() {
        // Rotate the batch first. A stale action cannot count against the next sample set.
        batch=counters.getLong("batch",0)+1;
        revision=0;
        counters.edit().clear().putLong("batch",batch).apply();
        manager.cancelAll();
        return Result.CLEARED;
    }

    Result post(int count) {
        if (count==0) return clear();
        if (!allowed()) return Result.DENIED;
        String channel=count==BANNER?HEADS:BASIC;
        if (!ready(channel)) return Result.CHANNEL_OFF;
        if (count!=1 && count!=LAST && count!=23 && count!=24 && count!=25 && count!=BANNER && count!=CHAT)
            throw new IllegalArgumentException("unsupported fixture");
        clear();
        if (count==BANNER) {
            submit(BANNER,base(HEADS,BANNER,text("横幅样例","Banner sample"),
                    text("能否显示横幅由系统决定。","The system chooses how to display this.")));
        } else if (count==CHAT) {
            submit(4,build(4));
        } else if (count>LAST) {
            var label=text("同组通知","One group");
            submit(SUMMARY,base(BASIC,SUMMARY,label,text("摘要与 ","Summary and ")+count+text(" 个子项"," children"))
                    .setGroup(GROUP).setGroupSummary(true).setNumber(count)
                    .setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY));
            for (int i=1;i<=count;i++) {
                int id=SUMMARY+i;
                var item=base(BASIC,id,label+"  "+i+" / "+count,
                        text("点按编号可核对一次回执。","Tap a number to check one receipt."))
                        .setGroup(GROUP).setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
                if (i==count) addReply(id,item);
                submit(id,item);
            }
        } else if (count==LAST) {
            // Native Android may only make eight children reachable in one expanded group.
            // Make every template reachable before installing or enabling any module.
            String hint=text("展开查看样例","Expand for samples");
            submit(EARLY,base(BASIC,EARLY,text("消息与媒体","Messages and media"),hint)
                    .setGroup(MESSAGES).setGroupSummary(true));
            submit(LATE,base(BASIC,LATE,text("常驻与隐私","Ongoing and privacy"),hint)
                    .setGroup(OTHER).setGroupSummary(true));
            for (int i=1;i<=LAST;i++) submit(i,build(i).setGroup(i<=6?MESSAGES:OTHER));
        } else submit(1,build(1));
        nextUpdate=SystemClock.elapsedRealtime()+2000;
        int expected=count==BANNER || count==CHAT?1:count==LAST?LAST+2:count>LAST?count+1:count;
        return confirm(expected,null);
    }

    /** Update surviving samples in place. Never repost a child the user already cleared. */
    Result update() {
        if (!allowed()) return Result.DENIED;
        if (!ready(BASIC)) return Result.CHANNEL_OFF;
        var existing=active();
        int[] ids={1,4,5,9,12};
        boolean any=false;
        for (int id:ids) if (existing.containsKey(id)) any=true;
        if (!any) return Result.NOTHING;
        // NotificationManager may discard fast updates after a burst. Space the original
        // requests on the sender's worker thread. Do not retry a missing card.
        pace();
        var sent=new java.util.HashSet<Integer>();
        batch=counters.getLong("batch",0);
        revision=counters.getInt("revision",0)+1;
        counters.edit().putInt("revision",revision).apply();
        for (int id:ids) {
            if (!existing.containsKey(id)) continue;
            if (!sent.isEmpty()) SystemClock.sleep(280);
            Notification.Builder next=build(id);
            var item=active().get(id);
            if (item==null || item.getPostTime()!=existing.get(id).getPostTime()
                    || item.getNotification().extras.getLong(GENERATION,-1)!=batch) continue;
            String group=item.getNotification().getGroup();
            if (MESSAGES.equals(group) || OTHER.equals(group)) next.setGroup(group);
            submit(id,next);
            sent.add(id);
        }
        nextUpdate=SystemClock.elapsedRealtime()+450;
        return sent.isEmpty()? Result.NOTHING : confirm(sent.size(),sent);
    }

    private static void pace() {
        long remaining=nextUpdate-SystemClock.elapsedRealtime();
        if (remaining>0 && remaining<=2000) SystemClock.sleep(remaining);
    }

    /** Release Android's pending reply state with an in-place acknowledgement. Never echo input. */
    void acknowledge(int id,long original) {
        if (batch!=original || !allowed()) return;
        pace();
        var old=active().get(id);
        if (old==null || old.getNotification().extras.getLong(GENERATION,-1)!=batch) return;
        var notification=old.getNotification();
        Notification.Builder b;
        if (id==4) b=build(4);
        else if (id>=SUMMARY+23 && id<=SUMMARY+25 && GROUP.equals(notification.getGroup()))
            b=base(BASIC,id,text("同组通知 ","One group ")+(id-SUMMARY),
                    text("已收到模拟回复。","Test reply received."))
                    .setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
        else return;
        b.setGroup(notification.getGroup()).setWhen(notification.when);
        var data=new Bundle();
        data.putBoolean(ANSWERED,true);
        b.addExtras(data);
        if (counters.getLong("batch",0)==batch && active().containsKey(id)) submit(id,b);
        nextUpdate=SystemClock.elapsedRealtime()+450;
    }

    private Result confirm(int expected,java.util.Set<Integer> ids) {
        long deadline=SystemClock.elapsedRealtime()+1800;
        do {
            int found=0;
            for (var e:active().entrySet()) {
                if (ids!=null && !ids.contains(e.getKey())) continue;
                var data=e.getValue().getNotification().extras;
                if (data.getLong(GENERATION,-1)==batch && data.getInt(VERSION,-1)==revision) found++;
            }
            if (found==expected) return Result.SUBMITTED;
            SystemClock.sleep(80);
        } while (SystemClock.elapsedRealtime()<deadline);
        return Result.REJECTED;
    }

    private void submit(int id,Notification.Builder builder) {
        // Check immediately before each post as the permission can be revoked during a batch.
        if (c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("post permission revoked");
        var extra=new Bundle();
        extra.putLong(GENERATION,batch);
        extra.putInt(VERSION,revision);
        manager.notify(TAG,id,builder.addExtras(extra).build());
    }

    private Notification.Builder base(String channel,int id,String title,String body) {
        return new Notification.Builder(c,channel).setSmallIcon(R.drawable.small_icon)
                .setContentTitle(title).setContentText(body).setOnlyAlertOnce(true)
                .setTimeoutAfter(LIFETIME).setShowWhen(true)
                .setContentIntent(token(c,batch,id,TAP,0)).setDeleteIntent(token(c,batch,id,REMOVE,0))
                .setVisibility(Notification.VISIBILITY_PRIVATE);
    }

    private void addReply(int id,Notification.Builder b) {
        String reply=text("模拟回复","Test reply");
        var input=new RemoteInput.Builder(ANSWER).setLabel(reply).build();
        b.addAction(new Notification.Action.Builder(null,reply,token(c,batch,id,REPLY,1))
                .addRemoteInput(input).setAllowGeneratedReplies(false).setAuthenticationRequired(true).build());
    }

    private Person person(String name) { return new Person.Builder().setName(name).build(); }

    private Notification.Builder build(int id) {
        int progress=(34+revision*17)%100;
        String notice=text("通知样例","Notification sample");
        String label=text("第 ","Revision ")+revision+text(" 次更新","");
        var b=base(BASIC,id,notice,label);
        switch (id) {
            case 1 -> b.setContentTitle(text("普通通知","Short note")).setVisibility(Notification.VISIBILITY_PUBLIC);
            case 2 -> b.setContentTitle(text("长文本","Long text")).setStyle(new Notification.BigTextStyle()
                    .bigText(text("展开这张卡片，检查每一行能否完整阅读。放大系统字体，再收起并展开。","Expand this card, check each line, increase the font size, then collapse and expand it again. ").repeat(4)));
            case 3 -> b.setContentTitle(text("大图","Wide image")).setStyle(new Notification.BigPictureStyle()
                    .bigPicture(picture()).setContentDescription(text("蓝色山峦与日出","Blue hills at sunrise")));
            case 4 -> {
                var user=person(text("我","Me"));
                var sample=person(text("样例联系人","Sample contact"));
                boolean answered=counters.getInt(REPLY,0)>0;
                b.setCategory(Notification.CATEGORY_MESSAGE).setStyle(new Notification.MessagingStyle(user)
                        .addMessage(text("回复只计次，不保存文字。","The reply counts once. Text is discarded."),
                                System.currentTimeMillis()-15000,sample)
                        .addMessage(answered?text("已收到模拟回复。","Test reply received."):label,
                                System.currentTimeMillis(),sample));
                if (!answered) addReply(id,b);
            }
            case 5 -> b.setContentTitle(text("进度","Progress")).setProgress(100,progress,false)
                    .setContentText(progress+"%").setCategory(Notification.CATEGORY_PROGRESS);
            case 6 -> {
                b.setContentTitle(text("媒体按钮样例","Media controls")).setContentText(text("只计次，不播放。","Counts only. No playback."))
                        .setCategory(Notification.CATEGORY_TRANSPORT)
                        .setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0,1));
                int[] icons={android.R.drawable.ic_media_play,android.R.drawable.ic_media_next};
                for(int i=0;i<icons.length;i++) b.addAction(new Notification.Action.Builder(
                        Icon.createWithResource("android",icons[i]),i==0?text("模拟播放","Test play"):text("模拟切换","Test skip"),
                        token(c,batch,id,ACTION,i+1)).build());
            }
            // CallStyle posting requires a qualifying call, service, job or full-screen intent.
            // This sender tests the category and actions only. Never start a simulated call.
            case 7 -> b.setContentTitle(text("来电分类样例","Call category sample"))
                    .setContentText(text("仅测试分类和按钮。","For category and action checks only."))
                    .setCategory(Notification.CATEGORY_CALL).setOngoing(true)
                    .addAction(new Notification.Action.Builder(null,text("按钮 A","Button A"),
                            token(c,batch,id,ACTION,1)).build())
                    .addAction(new Notification.Action.Builder(null,text("按钮 B","Button B"),
                            token(c,batch,id,ACTION,2)).build());
            case 8 -> b.setContentTitle(text("常驻样例","Ongoing sample")).setOngoing(true)
                    .setContentText(text("清除策略由系统决定。","The system sets dismissal rules."));
            case 9 -> {
                var rv=new RemoteViews(c.getPackageName(),R.layout.remote_sample);
                rv.setTextViewText(R.id.message,text("自定义卡片","Custom card")+"   "+progress+"%");
                rv.setOnClickPendingIntent(R.id.message,token(c,batch,id,ACTION,2));
                rv.setProgressBar(R.id.gauge,100,progress,false);
                b.setStyle(new Notification.DecoratedCustomViewStyle()).setCustomContentView(rv);
            }
            case 10 -> b.setContentTitle(text("私密样例","Private sample"))
                    .setContentText("SAMPLE · 103").setPublicVersion(new Notification.Builder(c,BASIC)
                            .setSmallIcon(R.drawable.small_icon).setContentTitle(text("内容已隐藏","Content hidden")).build());
            case 11 -> b.setContentTitle(text("锁屏隐藏样例","Secret sample"))
                    .setContentText("SAMPLE · 209").setVisibility(Notification.VISIBILITY_SECRET);
            case 12 -> {
                b.setContentTitle(text("行程进度","Journey progress")).setContentText(progress+"%")
                        .setCategory(Notification.CATEGORY_PROGRESS).setOngoing(true);
                if (Build.VERSION.SDK_INT>=36) b.setStyle(new Notification.ProgressStyle()
                        .addProgressSegment(new Notification.ProgressStyle.Segment(100)).setProgress(progress));
                else b.setProgress(100,progress,false);
            }
            default -> throw new IllegalArgumentException("unknown card");
        }
        return b;
    }

    private static Bitmap picture() {
        var bitmap=Bitmap.createBitmap(640,320,Bitmap.Config.ARGB_8888);
        var canvas=new Canvas(bitmap);
        var ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setShader(new LinearGradient(0,0,0,320,0xff365692,0xffffceb5,Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,640,320,ink);
        ink.setShader(null);
        ink.setColor(0xffffe8c0);
        canvas.drawCircle(460,155,55,ink);
        ink.setColor(0xff406697);
        canvas.drawOval(150,195,820,435,ink);
        ink.setColor(0xff234361);
        canvas.drawOval(-120,170,480,530,ink);
        ink.setColor(0xff152b50);
        canvas.drawOval(90,260,830,540,ink);
        return bitmap;
    }
}
