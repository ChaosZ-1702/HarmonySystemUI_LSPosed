package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.app.Notification;
import android.service.notification.NotificationListenerService.Ranking;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.List;
import static io.github.chaosz.harmonysystemui.core.Notices.*;

@SuppressWarnings("deprecation")
final class RankLab {
    static final class Build {
        final Build f$0=this;
        final List<Object> mNotifComparators=new ArrayList<>();
        final Object mTopLevelComparator=new Object();
        final List<Entry> mNotifList=new ArrayList<>();
    }
    static final class Section { Object comparator; }
    static final class Entry {
        enum Dismiss { NOT_DISMISSED, DISMISSED }
        Dismiss mDismissState=Dismiss.NOT_DISMISSED;
        boolean isSeenInShade, mRemoteEditImeVisible, cancelled;
        public boolean isCanceled() { return cancelled; }
        Object row;
        final Entry attachState=this;
        final Section section;
        final Ranking mRanking=new Ranking();
        StatusBarNotification mSbn;
        Entry(Section section,int date) {
            this.section=section;
            mSbn=new StatusBarNotification("test.local","test.local",date,"test",10,10,0,
                    new Notification(),android.os.Process.myUserHandle(),date);
        }
        public Entry asListEntry() { return this; }
        public Entry getRepresentativeEntry() { return this; }
    }

    static void run(Activity activity,LabRunner lab) {
        var build=new Build();
        Object comparator=build.mTopLevelComparator;
        var section=new Section();
        var a=new Entry(section,10);
        var b=new Entry(section,15);
        var c=new Entry(section,21);
        var d=new Entry(new Section(),4);
        build.mNotifList.addAll(List.of(a,b,c,d));
        var order=new NoticeOrder(e -> { throw new AssertionError(e); });
        lab.check(order.compare(comparator,c,b,1)==1,"unscoped sort untouched");
        try (var window=order.begin(build,activity)) {
            lab.check(window!=null,"unlocked sort");
            lab.check(order.compare(comparator,c,b,1)<0 && order.compare(comparator,b,a,1)<0
                    && order.compare(comparator,c,a,1)<0,"transitive delivery order");
            lab.check(order.compare(comparator,c,d,1)==1,"section preserved");
            lab.check(order.compare(new Object(),c,a,1)==1,"other comparator unchanged");
            b.mSbn=null;
            lab.check(order.compare(comparator,b,a,1)<0,"sort snapshot frozen");
        } catch(Exception e) { throw new AssertionError(e); }
        lab.check(order.compare(comparator,c,a,1)==1,"no retained order");
        try (var scope=order.begin(build,activity)) {
            lab.check(order.compare(comparator,c,a,1)==1,"whole section retained when incomplete");
        } catch(Exception e) { throw new AssertionError(e); }
        b.mSbn=new Entry(section,30).mSbn;
        for(int i=0;i<3;i++) {
            b.cancelled=i==0;
            b.mRemoteEditImeVisible=i==1;
            b.mDismissState=i==2 ? Entry.Dismiss.DISMISSED : Entry.Dismiss.NOT_DISMISSED;
            try (var scope=order.begin(build,activity)) {
                lab.check(order.compare(comparator,c,a,1)==1,"interaction keeps whole section stable "+i);
            } catch (Exception e) { throw new AssertionError(e); }
        }
        b.mDismissState=Entry.Dismiss.NOT_DISMISSED;
        section.comparator=new Object();
        try(var scope=order.begin(build,activity)) {
            lab.check(order.compare(comparator,b,a,1)==1,"section has its own comparator");
        } catch(Exception e) { throw new AssertionError(e); }
        build.mNotifComparators.add(new Object());
        lab.check(order.begin(build,activity)==null,"vendor comparator active");
        Notification n=new Notification();
        n.category=Notification.CATEGORY_CALL;
        lab.check(NoticeOrder.mapped(n,true,false,false,false,10,2).live()==Live.CALL,"call");
        n.category=Notification.CATEGORY_TRANSPORT;
        lab.check(NoticeOrder.mapped(n,true,false,false,false,10,2).live()==Live.MEDIA,"transport");
        n.category=Notification.CATEGORY_MESSAGE;
        lab.check(NoticeOrder.mapped(n,false,true,false,false,1,1).category()==Category.NEW_PRIORITY,"important");
        lab.check(NoticeOrder.mapped(n,false,true,true,false,1,1).category()==Category.SEEN_PRIORITY,"seen");
        lab.check(NoticeOrder.mapped(n,false,false,false,true,1,1).category()==Category.OTHER,"ambient");
        n.flags=Notification.FLAG_PROMOTED_ONGOING;
        lab.check(NoticeOrder.mapped(n,true,false,false,false,4,5).category()==Category.LIVE,"promoted");
    }
}
