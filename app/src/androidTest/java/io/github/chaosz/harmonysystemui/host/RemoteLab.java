package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Real framework RemoteViews, reapply, PendingIntent and RemoteInput, entirely in-process with a
 * package-restricted test receiver. No notification is posted. Never queries a notification service.
 */
final class RemoteLab {
    private final Activity activity;
    private final LabRunner lab;
    private final CountDownLatch delivered=new CountDownLatch(2);
    private final AtomicInteger clicks=new AtomicInteger(),replies=new AtomicInteger(),bad=new AtomicInteger();
    private final RemoteInput input=new RemoteInput.Builder("sample").setLabel("Sample").build();
    private final BroadcastReceiver receiver=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            if (visit.equals(intent.getAction())) clicks.incrementAndGet();
            else if (reply.equals(intent.getAction())) {
                Bundle result=RemoteInput.getResultsFromIntent(intent);
                if(result!=null && "Demo".contentEquals(result.getCharSequence("sample",""))) replies.incrementAndGet();
                else bad.incrementAndGet();
            } else bad.incrementAndGet();
            delivered.countDown();
        }
    };
    private final String visit,reply;
    private Binding binding;
    private HnExpandableNotificationRow row;
    private EditText editor;
    private View custom;
    private PendingIntent tap, answer;
    RemoteLab(Activity activity, LabRunner lab) {
        this.activity=activity;
        this.lab=lab;
        visit=activity.getPackageName()+".TEST_VISIT";
        reply=activity.getPackageName()+".TEST_REPLY";
    }
    void run() {
        IntentFilter filter=new IntentFilter(visit);
        filter.addAction(reply);
        activity.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
        try {
            String sameApp=activity.getPackageName();
            tap=PendingIntent.getBroadcast(activity,90,new Intent(visit).setPackage(sameApp),
                    PendingIntent.FLAG_CANCEL_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            answer=PendingIntent.getBroadcast(activity,91,new Intent(reply).setPackage(sameApp),
                    PendingIntent.FLAG_CANCEL_CURRENT|PendingIntent.FLAG_MUTABLE);
            lab.ui(this::attach);
            lab.frames();
            lab.ui(this::exercise);
            try { lab.check(delivered.await(4,TimeUnit.SECONDS),"remote callbacks arrived"); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new AssertionError(e); }
            lab.frames();
            lab.check(clicks.get()==1 && replies.get()==1 && bad.get()==0,"one click and one remote reply");
            lab.ui(this::callTemplates);
            lab.frames();
            lab.ui(() -> {
                binding.update();
                lab.check(row.getChildCount()==1 && row.getChildAt(0).isShown()
                        && row.getChildAt(0).getMeasuredHeight()>0,"framework call content retained");
                lab.check(clicks.get()==1 && replies.get()==1,"binding a call template has no action");
            });
            answer.cancel();
            try {
                answer.send();
                throw new AssertionError("cancelled action accepted");
            } catch(PendingIntent.CanceledException expected) {
                lab.check(replies.get()==1,"cancelled token not retried");
            }
        } finally {
            if(tap!=null) tap.cancel();
            if(answer!=null) answer.cancel();
            activity.unregisterReceiver(receiver);
            lab.ui(() -> { if(binding!=null) binding.close(); });
        }
    }

    // Render framework layouts without posting a call, starting a service or making a call.
    @SuppressWarnings("deprecation")
    private void callTemplates() {
        var who=new android.app.Person.Builder().setName("Sample caller").build();
        var builder=new Notification.Builder(activity,"synthetic")
                .setSmallIcon(android.R.drawable.sym_call_incoming)
                .setCategory(Notification.CATEGORY_CALL).setOngoing(true)
                .setStyle(Notification.CallStyle.forIncomingCall(who,tap,answer));
        Notification notification=builder.build();
        var incoming=Notification.Builder.recoverBuilder(activity,notification);
        RemoteViews[] templates={incoming.createContentView(),incoming.createBigContentView(),
                incoming.createHeadsUpContentView()};
        binding.close();
        row=new HnExpandableNotificationRow(activity);
        row.mIsHeadsUp=true;
        row.mEntry.mSbn=new android.service.notification.StatusBarNotification(
                activity.getPackageName(),activity.getPackageName(),2,"fixture",android.os.Process.myUid(),
                android.os.Process.myPid(),0,notification,android.os.Process.myUserHandle(),100);
        int shown=0;
        for(RemoteViews template:templates) if(template!=null) {
            View layout=template.apply(activity,row);
            template.reapply(activity,layout);
            shown++;
            row.removeAllViews();
            row.addView(layout,new FrameLayout.LayoutParams(-1,-2));
        }
        lab.check(shown>=2,"platform call layouts available");
        binding=Ports.create(Surface.ROW,row);
        activity.setContentView(row);
        binding.update();
        lab.check(NoticeRow.current(row)==null,"banner never joins swipe removal");
    }

    private RemoteViews layout(String value) {
        var views=new RemoteViews("android",android.R.layout.simple_list_item_1);
        views.setTextViewText(android.R.id.text1,value);
        views.setOnClickPendingIntent(android.R.id.text1,tap);
        return views;
    }
    private void attach() {
        row=new HnExpandableNotificationRow(activity);
        custom=layout("First").apply(activity,row);
        row.addView(custom,new FrameLayout.LayoutParams(-1,-2));
        editor=new EditText(activity);
        row.addView(editor,new FrameLayout.LayoutParams(-1,-2,android.view.Gravity.BOTTOM));
        binding=Ports.create(Surface.ROW,row);
        activity.setContentView(row);
    }

    private void exercise() {
        binding.update();
        var label=(TextView)custom.findViewById(android.R.id.text1);
        lab.check("First".contentEquals(label.getText()),"RemoteViews applied");
        editor.requestFocus();
        editor.setText("Demo");
        editor.setSelection(2);
        row.mEntry.mRemoteEditImeVisible=true;
        row.update(0);
        layout("Second").reapply(activity,custom);
        binding.update();
        lab.check("Second".contentEquals(label.getText()) && editor.hasFocus()
                && editor.getSelectionStart()==2,"RemoteViews.reapply preserves focus");
        lab.check(label.performClick(),"native PendingIntent listener retained");
        var action=new Notification.Action.Builder(null,"Reply",answer).addRemoteInput(input).build();
        var results=new Bundle();
        results.putCharSequence(input.getResultKey(),editor.getText().toString());
        Intent fill=new Intent();
        RemoteInput.addResultsToIntent(action.getRemoteInputs(),fill,results);
        try { action.actionIntent.send(activity,0,fill); }
        catch(PendingIntent.CanceledException e) { throw new AssertionError(e); }
        editor.setText("");
        editor.clearFocus();
        binding.close();
        lab.check(custom.getParent()==row && label.hasOnClickListeners(),"host still owns custom content");
    }
}
