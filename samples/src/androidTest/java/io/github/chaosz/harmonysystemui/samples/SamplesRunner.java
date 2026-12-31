package io.github.chaosz.harmonysystemui.samples;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import java.util.Map;
import java.util.function.BooleanSupplier;
import static io.github.chaosz.harmonysystemui.samples.SampleSet.*;

/** Dedicated QEMU guest only. Uses the posting app's own notification service interface. */
public final class SamplesRunner extends Instrumentation {
    private String mode;
    private int checks;
    private SampleSet samples;
    private Context c;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        mode=args.getString("mode","");
        start();
    }

    private void check(boolean ok,String note) {
        checks++;
        if (!ok) throw new AssertionError(note);
    }

    private void until(BooleanSupplier condition,String note) {
        long deadline=SystemClock.uptimeMillis()+6000;
        while (!condition.getAsBoolean() && SystemClock.uptimeMillis()<deadline) SystemClock.sleep(70);
        check(condition.getAsBoolean(),note);
    }

    private Map<Integer,StatusBarNotification> count(int expected) {
        until(() -> samples.active().size()==expected,"expected "+expected+" own active entries");
        return samples.active();
    }
    private void empty() {
        check(samples.clear()==Result.CLEARED,"clear");
        count(0);
    }

    @Override public void onStart() {
        Bundle results=new Bundle();
        int code=Activity.RESULT_CANCELED;
        try {
            check(android.os.Build.HARDWARE.contains("ranchu") && android.os.Build.VERSION.SDK_INT==37,
                    "use API 37 emulator");
            check("denied".equals(mode) || "allowed".equals(mode),"unknown mode");
            c=getTargetContext();
            samples=new SampleSet(c);
            var activity=startActivitySync(new Intent(c,SamplesActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();
            try {
                empty();
                if ("denied".equals(mode)) {
                    check(!samples.allowed(),"denied state");
                    check(samples.post(1)==Result.DENIED && samples.post(25)==Result.DENIED,"permission blocks all");
                    check(samples.update()==Result.DENIED,"permission blocks updates");
                    count(0);
                } else {
                    check(samples.allowed(),"permission");
                    simple();
                    for(int n:new int[]{23,24,25}) group(n);
                    mixed();
                    check(samples.post(CHAT)==Result.SUBMITTED,"single chat");
                    var old=count(1).get(4).getNotification();
                    check(samples.update()==Result.SUBMITTED,"chat rebind");
                    var fresh=count(1).get(4).getNotification();
                    check(old.actions[0].actionIntent.equals(fresh.actions[0].actionIntent),"reply token retained");
                    reply(old);
                    empty();
                    check(samples.post(BANNER)==Result.SUBMITTED,"banner request");
                    check(count(1).get(BANNER).getNotification().getChannelId().equals(HEADS),"banner channel");
                    empty();
                }
            } finally {
                samples.clear();
                runOnMainSync(activity::finish);
            }
            results.putString("stream","SAMPLES_PASS "+mode+" checks="+checks+" remaining="+samples.active().size());
            code=Activity.RESULT_OK;
        } catch(Throwable e) {
            results.putString("stream",android.util.Log.getStackTraceString(e));
        }
        finish(code,results);
    }

    private void simple() throws Exception {
        check(samples.post(1)==Result.SUBMITTED,"single");
        var s=count(1).get(1);
        Notification original=s.getNotification();
        check(s.isClearable() && original.visibility==Notification.VISIBILITY_PUBLIC,"public single");
        check(original.getTimeoutAfter()==LIFETIME,"expiry");
        check(samples.update()==Result.SUBMITTED,"revision");
        until(() -> {
            var revised=samples.active().get(1);
            return revised!=null && revised.getKey().equals(s.getKey()) &&
                    !revised.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT).toString().equals(
                            original.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
        },"updated in place");
        original.contentIntent.send();
        until(() -> state(c).getInt(Receipt.TAP,0)==1,"tap delivered");
        cancelled(original.contentIntent);
        var stale=original.deleteIntent;
        empty();
        try { stale.send(); } catch(PendingIntent.CanceledException ignored) { }
        SystemClock.sleep(200);
        check(state(c).getInt(Receipt.REMOVE,0)==0,"old batch cannot update new counter");
    }

    private void cancelled(PendingIntent p) throws Exception {
        try { p.send(); throw new AssertionError("token reused"); }
        catch(PendingIntent.CanceledException expected) { check(true,"single use"); }
    }

    private void reply(Notification n) throws Exception {
        var a=n.actions[0];
        RemoteInput[] inputs=a.getRemoteInputs();
        check(inputs!=null && inputs.length==1 && a.isAuthenticationRequired(),"one protected reply");
        var data=new Bundle();
        data.putCharSequence(Receipt.ANSWER,"synthetic-only");
        var fill=new Intent();
        RemoteInput.addResultsToIntent(inputs,fill,data);
        a.actionIntent.send(c,0,fill);
        until(() -> state(c).getInt(Receipt.REPLY,0)==1,"reply receipt");
        until(() -> samples.active().values().stream().anyMatch(s ->
                s.getNotification().extras.getBoolean(ANSWERED,false)
                && (s.getNotification().actions==null || s.getNotification().actions.length==0)),
                "receiver acknowledged reply and released action");
        cancelled(a.actionIntent);
        check(!state(c).getAll().containsValue("synthetic-only"),"reply was discarded");
    }

    private void group(int n) throws Exception {
        check(samples.post(n)==Result.SUBMITTED,"group submission");
        var set=count(n+1);
        Notification head=set.get(SUMMARY).getNotification();
        check((head.flags & Notification.FLAG_GROUP_SUMMARY)!=0 && head.number==n,"summary size");
        for(int i=1;i<=n;i++) {
            var card=set.get(SUMMARY+i);
            check(card!=null && card.isGroup() && GROUP.equals(card.getNotification().getGroup())
                    && card.getGroupKey().equals(set.get(SUMMARY).getGroupKey()),"child identity "+i);
        }
        if (n==25) reply(set.get(SUMMARY+25).getNotification());
        check(samples.update()==Result.NOTHING,"no accidental ungrouped updates");
        empty();
    }

    private void mixed() throws Exception {
        check(samples.post(LAST)==Result.SUBMITTED,"mixed");
        var cards=count(LAST+2);
        check(!cards.get(EARLY).getGroupKey().equals(cards.get(LATE).getGroupKey()),"two summaries");
        for(int i=1;i<=LAST;i++) {
            check(cards.containsKey(i) && cards.get(i).getNotification().getChannelId().equals(BASIC),"mixed "+i);
            check(cards.get(i).getGroupKey().equals(cards.get(i<=6?EARLY:LATE).getGroupKey()),"membership "+i);
        }
        check(cards.get(5).getNotification().extras.getInt(Notification.EXTRA_PROGRESS)==34,"progress snapshot");
        check(cards.get(6).getNotification().actions.length>=2,"media button count");
        check(cards.get(7).getNotification().category.equals(Notification.CATEGORY_CALL),"call category");
        check(cards.get(8).isOngoing(),"ongoing");
        check(cards.get(9).getNotification().contentView!=null,"custom content");
        Notification mask=cards.get(10).getNotification();
        check(mask.visibility==Notification.VISIBILITY_PRIVATE && mask.publicVersion!=null,"public fallback");
        check(cards.get(11).getNotification().visibility==Notification.VISIBILITY_SECRET,"secret");
        check(cards.get(12).getNotification().extras.getString(Notification.EXTRA_TEMPLATE,"")
                .endsWith("ProgressStyle"),"progress template");
        reply(cards.get(4).getNotification());
        var manager=c.getSystemService(NotificationManager.class);
        manager.cancel(TAG,1);
        count(LAST+1);
        check(samples.update()==Result.SUBMITTED,"update remaining");
        until(() -> samples.active().get(5).getNotification().extras.getInt(Notification.EXTRA_PROGRESS)==51,
                "new progress snapshot");
        check(!samples.active().containsKey(1),"already removed card stays gone");
        check(samples.active().get(5).getGroupKey().equals(cards.get(5).getGroupKey()),"stable membership");
        var action=cards.get(6).getNotification().actions[0].actionIntent;
        action.send();
        until(() -> state(c).getInt(Receipt.ACTION,0)==1,"button receipt");
        cancelled(action);
        empty();
    }
}
