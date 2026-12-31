package io.github.chaosz.harmonysystemui.host;

import android.app.KeyguardManager;
import android.app.Notification;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.os.Process;
import android.service.notification.NotificationListenerService.Ranking;
import android.service.notification.StatusBarNotification;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Consumer;
import io.github.chaosz.harmonysystemui.core.Notices.*;
import static io.github.chaosz.harmonysystemui.host.Names.*;

/**
 * Supply only the final comparison within an unlocked, unpinned, uncustomized system section.
 * Snapshot once for the duration of ShadeListBuilder.buildList so TimSort sees one total order.
 * No writes to the list, channel, group membership, stableIndex, Ranking, filters or notification.
 */
final class NoticeOrder {
    static final String BUILD = NoticeRow.PREFIX+"collection.ShadeListBuilder$$ExternalSyntheticLambda7";
    static final String SORT = NoticeRow.PREFIX+"collection.ShadeListBuilder$$ExternalSyntheticLambda1";

    private final Consumer<Throwable> failure;
    private Pass pass;

    NoticeOrder(Consumer<Throwable> failure) { this.failure=failure; }

    AutoCloseable begin(Object task, Context context) {
        if (Looper.myLooper()!=Looper.getMainLooper() || context==null) return null;
        var guard=context.getSystemService(KeyguardManager.class);
        if (guard==null || guard.isKeyguardLocked() || guard.isDeviceLocked()) return null;
        Object builder=get(task,"f$0");
        if (!((List<?>)get(builder,"mNotifComparators")).isEmpty()) return null;
        Pass prior=pass;
        pass=new Pass(builder,get(builder,"mTopLevelComparator"));
        return () -> pass=prior;
    }

    private record Pair(Object section,Rank order) {}
    private static final class Pass {
        final Object owner, comparator;
        final IdentityHashMap<Object,Pair> keys=new IdentityHashMap<>();
        final IdentityHashMap<Object,Boolean> skip=new IdentityHashMap<>();
        boolean read;
        Pass(Object owner,Object comparator) { this.owner=owner; this.comparator=comparator; }

        void snapshot() {
            read=true;
            List<?> entries=(List<?>)get(owner,"mNotifList");
            if (entries.size()>512 || !((List<?>)get(owner,"mNotifComparators")).isEmpty()) return;
            for (Object item:entries) {
                Object section=get(get(item,"attachState"),"section");
                if (section==null || skip.containsKey(section)) continue;
                if (get(section,"comparator")!=null) { skip.put(section,true); continue; }
                Object entry=call(item,"asListEntry");
                if (entry==null) { skip.put(section,true); continue; }
                Object notice=call(entry,"getRepresentativeEntry");
                Rank key=notice==null?null:rank(notice);
                if (key==null) skip.put(section,true);
                else keys.put(item,new Pair(section,key));
            }
        }
    }

    private static Rank rank(Object entry) {
        if (!(get(entry,"mSbn") instanceof StatusBarNotification n)
                || !(get(entry,"mRanking") instanceof Ranking ranking) || ranking.isSuspended()
                || !Process.myUserHandle().equals(n.getUser()) || n.getNotification()==null) return null;
        Object state=get(entry,"mDismissState");
        if (flag(entry,"mRemoteEditImeVisible") || NoticeRow.yes(entry,"isCanceled")
                || !(state instanceof Enum<?> e) || !e.name().equals("NOT_DISMISSED")) return null;
        Object view=get(entry,"row");
        if (view!=null && (!NoticeRow.is(view,NoticeRow.ROW) || get(view,"mEntry")!=entry
                || flag(view,"mOnKeyguard") || flag(view,"mShowingPublic")
                || flag(view,"mHideSensitiveForIntrinsicHeight") || flag(view,"mRemoved")
                || NoticeRow.yes(view,"shouldShowPublic") || NoticeRow.yes(view,"isHeadsUpState")
                || NoticeRow.yes(view,"areGutsExposed") || NoticeRow.yes(view,"isDismissed")
                || !(view instanceof android.view.View v) || v.isPressed() || v.hasFocus())) return null;
        var channel=ranking.getChannel();
        boolean important=channel!=null && channel.isImportantConversation();
        var note=n.getNotification();
        return mapped(note,n.isOngoing(),important,flag(entry,"isSeenInShade"),
                ranking.isAmbient(),n.getPostTime(),ranking.getRank());
    }

    static Rank mapped(Notification note,boolean ongoing,boolean important,boolean seen,
                       boolean ambient,long posted,int hostRank) {
        boolean promoted=Build.VERSION.SDK_INT>=36 && (note.flags&Notification.FLAG_PROMOTED_ONGOING)!=0;
        boolean call=ongoing && Notification.CATEGORY_CALL.equals(note.category);
        boolean music=ongoing && Notification.CATEGORY_TRANSPORT.equals(note.category);
        Category category=promoted || call || music ? Category.LIVE : important
                ? (seen?Category.SEEN_PRIORITY:Category.NEW_PRIORITY) : ambient?Category.OTHER:Category.NORMAL;
        Live live=call?Live.CALL:music?Live.MEDIA:Live.DEFAULT;
        return new Rank(category,live,posted>0?posted:note.when,hostRank);
    }

    int compare(Object instance,Object a,Object b,int fallback) {
        if (Looper.myLooper()!=Looper.getMainLooper()) return fallback;
        Pass p=pass;
        if (p==null || p.comparator!=instance) return fallback;
        if (!p.read) {
            try { p.snapshot(); }
            catch (Throwable problem) {
                // No comparison has yet been changed. Abandon this entire pass.
                p.keys.clear();
                failure.accept(problem);
                return fallback;
            }
        }
        Pair left=p.keys.get(a), right=p.keys.get(b);
        if (left==null || right==null || left.section!=right.section || p.skip.containsKey(left.section))
            return fallback;
        int result=left.order.compareTo(right.order);
        return result!=0?result:fallback;
    }
}
