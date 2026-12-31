package io.github.chaosz.harmonysystemui.samples;

import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/** Only counts actions directed to this package. Never persists text, keys, callers or times. */
public final class Receipt extends BroadcastReceiver {
    static final String TAP="tap", REPLY="reply", REMOVE="remove", ACTION="button";
    static final String ANSWER="sample-answer";
    private static final String EPOCH="batch";

    static PendingIntent token(Context c,long batch,int id,String kind,int slot) {
        Uri data=new Uri.Builder().scheme("fixture").authority("local")
                .appendPath(Long.toString(batch)).appendPath(Integer.toString(id))
                .appendPath(Integer.toString(slot)).build();
        var intent=new Intent(c,Receipt.class).setAction(kind).setData(data)
                .putExtra(EPOCH,batch).putExtra("item",id);
        int type=REPLY.equals(kind)?PendingIntent.FLAG_MUTABLE:PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c,id,intent,type|PendingIntent.FLAG_ONE_SHOT);
    }

    @Override public void onReceive(Context context,Intent intent) {
        String kind=intent.getAction();
        var counters=SampleSet.state(context);
        long batch=intent.getLongExtra(EPOCH,-1);
        if (batch<0 || batch!=counters.getLong(EPOCH,0)) return;
        if (REPLY.equals(kind)) {
            var results=RemoteInput.getResultsFromIntent(intent);
            if (results==null || !results.containsKey(ANSWER)) return;
        } else if (!TAP.equals(kind) && !ACTION.equals(kind) && !REMOVE.equals(kind)) return;
        counters.edit().putInt(kind,counters.getInt(kind,0)+1).apply();
        if (REPLY.equals(kind)) {
            var pending=goAsync();
            int id=intent.getIntExtra("item",-1);
            Context app=context.getApplicationContext();
            SampleSet.WORKER.execute(() -> {
                try { new SampleSet(app).acknowledge(id,batch); }
                catch (RuntimeException ignored) { /* A missing authorization cannot trigger another send. */ }
                finally { pending.finish(); }
            });
        }
    }
}
