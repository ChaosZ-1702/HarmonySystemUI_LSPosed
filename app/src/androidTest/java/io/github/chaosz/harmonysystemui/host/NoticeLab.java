package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.app.Notification;
import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.EditText;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import com.android.systemui.statusbar.notification.stack.SectionHeaderView;
import com.android.systemui.statusbar.notification.row.HnSwipeLayoutRow;
import io.github.chaosz.harmonysystemui.core.Notices;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

final class NoticeLab {
    static class Stack extends com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout {
        boolean mClearAllInProgress, locked;
        Stack(Context c) { super(c); }
        public boolean onKeyguard() { return locked; }
    }
    private final Activity activity;
    private final LabRunner lab;
    private HnExpandableNotificationRow row;
    private HnSwipeLayoutRow swipe;
    private NoticeSwipe live;
    private Binding binding;
    private boolean enabled = true;
    private long generation;
    private NoticeSwipe.Hold old;
    private Throwable fault;

    NoticeLab(Activity activity, LabRunner lab) { this.activity=activity; this.lab=lab; }
    void run() {
        lab.ui(() -> {
            var stack=new Stack(activity);
            var section = new SectionHeaderView(activity);
            stack.addView(section);
            var title = section.mLabelView.getTypeface();
            Binding list = Ports.create(Surface.LIST,stack);
            list.update();
            lab.check(section.mLabelView.getTypeface().getWeight()==600,"system label");
            stack.locked=true;
            list.update();
            lab.check(section.mLabelView.getTypeface()==title,"header released on lock");
            list.close();
            row = new HnExpandableNotificationRow(activity);
            swipe = new HnSwipeLayoutRow(activity);
            row.mSwipeLayout = swipe;
            row.addView(swipe,-1,-1);
            stack.addView(row,-1,-1);
            activity.setContentView(stack);
            live = new NoticeSwipe(() -> enabled,() -> generation,e -> fault=e);
            binding = Ports.create(Surface.ROW,row);
        });
        lab.frames();
        lab.ui(() -> {
            for(int i=0;i<300;i++) binding.update();
            lab.check(row.radiusUpdates==1&&row.maxRadius==dp(activity,Notices.RADIUS),"one rounding update");
            lab.check(swipe.mVelocityThreshold==dp(activity,Notices.SPEED),"velocity in px/s");
            row.mOnKeyguard=true;
            binding.update();
            lab.check(row.maxRadius==11&&swipe.mVelocityThreshold==300,"lock restores host");
            row.mOnKeyguard=false;
            binding.update();
            var owner=row.mEntry.mSbn;
            row.mEntry.mSbn=new android.service.notification.StatusBarNotification("fixture","fixture",
                    1,null,123,0,0,new android.app.Notification(),
                    android.os.UserHandle.getUserHandleForUid(1010123),100);
            binding.update();
            lab.check(row.maxRadius==11 && swipe.mVelocityThreshold==300,"profile owns its original gesture");
            row.mEntry.mSbn=owner;
            row.mEntry.mRemoteEditImeVisible=true;
            binding.update();
            lab.check(row.maxRadius==11 && swipe.mVelocityThreshold==300,"reply takes priority before focus");
            row.mEntry.mRemoteEditImeVisible=false;
            binding.update();
            lab.check(swipe.mVelocityThreshold==dp(activity,Notices.SPEED),"resume only on valid owner");
            swipe.mVelocityThreshold=900;
            row.maxRadius=47;
            binding.close();
            lab.check(row.maxRadius==47&&swipe.mVelocityThreshold==900,"another writer wins");
            swipe.mVelocityThreshold=300;
            binding.update();
            swipe.empty=false;
            expectNativeMenu("locked stack");
            ((Stack)row.getParent()).locked=false;
            swipe.springMenu=true;
            expectNativeMenu("menu disallowed");
            swipe.springMenu=false;
            row.moving=true;
            expectNativeMenu("moving row");
            row.moving=false;
            event(0,null);
            event(1,() -> {
                try (var scope=live.menu(swipe)) {
                    lab.check(scope!=null&&swipe.mWillOpenPercentAfterClose<.25f,"menu 12vp");
                } catch (Exception e) { throw new AssertionError(e); }
            });
            lab.check(swipe.mWillOpenPercentAfterClose==.25f,"menu scope closed");
            swipe.empty=true;
            ((Stack)row.getParent()).mClearAllInProgress=true;
            slide(false);
            ((Stack)row.getParent()).mClearAllInProgress=false;
            var other = new com.hihonor.uikit.phone.hnswipelayout.widget.HnSwipeLayout(activity);
            row.mSwipeLayout=other;
            event(0,null);
            event(1,() -> lab.check(!live.intercept(other),"unrelated phone widget"));
            row.mSwipeLayout=swipe;
            event(0,null);
            event(3,this::intercept);
            lab.check(swipe.submitted==0&&live.pending(row)==null,"cancel");
            event(0,null);
            live.updated(row);
            event(1,this::intercept);
            lab.check(live.pending(row)==null,"update during gesture");
            event(0,null);
            generation++;
            event(1,this::intercept);
            lab.check(live.pending(row)==null && swipe.submitted==0,"environment changed during gesture");
            row.allowed=false;
            slide(false);
            row.allowed=true;
            row.mEntry.cancelled=true;
            slide(false);
            row.mEntry.cancelled=false;
            row.mEntry.mDismissState=com.android.systemui.statusbar.notification.collection.HnNotificationEntry.Dismiss.DISMISSED;
            slide(false);
            row.mEntry.mDismissState=com.android.systemui.statusbar.notification.collection.HnNotificationEntry.Dismiss.NOT_DISMISSED;
            for (int flag:new int[]{Notification.FLAG_ONGOING_EVENT,Notification.FLAG_NO_CLEAR,
                    Notification.FLAG_GROUP_SUMMARY,Notification.FLAG_PROMOTED_ONGOING,Notification.FLAG_BUBBLE}) {
                row.update(flag);
                slide(false);
            }
            row.update(0);
            swipe.spring=true;
            slide(false);
            swipe.spring=false;
            slide(true);
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(old.undo.performClick(),"undo click");
            old.run();
            lab.check(swipe.submitted==0&&row.getChildCount()==1,"undo and stale timer");
            slide(true);
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(old.undo.isShown(),"undo armed before settings change");
            generation++;
            old.run();
            lab.check(swipe.submitted==0 && live.pending(row)==null,"reconfiguration cancels pending action");
            slide(true);
            row.update(0);
            old.run();
            lab.check(swipe.submitted==0,"new revision");
            slide(true);
            row.mOnKeyguard=true;
            old.run();
            lab.check(swipe.submitted==0,"lock during undo");
            row.mOnKeyguard=false;
            slide(true);
            live.updated(row);
            lab.check(live.pending(row)==null&&row.getChildCount()==1,"rebind");
            slide(true);
        });
        interaction();
        lab.frames();
        lab.ui(() -> {
            lab.check(old.undo.isShown() && old.undo.getWidth()>0,"undo visible in host");
            old.run();
            old.run();
            if (fault!=null) throw new AssertionError(fault);
            lab.check(swipe.submitted==1&&row.getChildCount()==1,"submit once");
            lab.check(!live.intercept(swipe),"unrelated swipe unchanged");
            slide(true);
            enabled=false;
            live.revoke();
            old.run();
            lab.check(swipe.submitted==1&&live.pending(row)==null,"no action after stop");
            enabled=true;
            slide(true);
        });
        lab.frames();
        lab.ui(() -> lab.check(swipe.submitted==1 && live.pending(row)==old,"countdown initially armed"));
        // Let the real Handler dispatch a complete timeout, including its own animation handoff.
        long deadline = SystemClock.uptimeMillis()+6500;
        var complete=new java.util.concurrent.atomic.AtomicBoolean();
        while (!complete.get() && SystemClock.uptimeMillis()<deadline) {
            SystemClock.sleep(100);
            lab.ui(() -> complete.set(live.pending(row)==null));
        }
        lab.ui(() -> {
            lab.check(swipe.submitted==2 && row.getChildCount()==1,"automatic timeout once");
            old.run();
            lab.check(swipe.submitted==2,"no expired duplicate");
            slide(true);
            ((Stack)row.getParent()).removeView(row);
            row.removeAllViews();
            activity.setContentView(new FrameLayout(activity));
            lab.check(live.pending(row)==null,"detach releases undo");
            binding.close();
        });
        lab.frames();
        lab.ui(() -> {
            if (fault!=null) throw new AssertionError(fault);
            var input = new EditText(activity);
            row.addView(input);
            activity.setContentView(row);
            input.setText("synthetic");
            input.setSelection(4);
            input.requestFocus();
            row.mEntry.mRemoteEditImeVisible=true;
            binding.update();
            row.update(0);
            live.updated(row);
            binding.update();
            lab.check(input.hasFocus()&&input.getSelectionStart()==4&&input.length()==9,"same input after update");
            lab.check(NoticeRow.current(row)==null,"no release during reply");
            input.clearFocus();
            binding.close();
        });
    }

    private void interaction() {
        lab.frames();
        lab.ui(() -> {
            var undo=old.undo;
            lab.check(undo.isShown() && undo.isClickable(),"visible button");
            long start=SystemClock.uptimeMillis();
            for (int a:new int[]{0,2,1}) {
                MotionEvent ev=MotionEvent.obtain(start,SystemClock.uptimeMillis(),a,
                        undo.getLeft()+undo.getWidth()/2f,undo.getTop()+undo.getHeight()/2f,0);
                ev.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                try (var session=live.event(row,ev)) {
                    lab.check(row.dispatchTouchEvent(ev),"real undo pointer "+a);
                } catch(Exception e) { throw new AssertionError(e); }
                finally { ev.recycle(); }
            }
            old.run();
            lab.check(row.hits==0 && swipe.submitted==0 && live.pending(row)==null,"no tap through");
            slide(true);
        });
        lab.frames();
        for (int mode=0;mode<9;mode++) {
            int step=mode;
            lab.ui(() -> {
                lab.check(live.pending(row)==old,"can reach undo "+step);
                switch (step) {
                    case 0 -> row.mClipTopAmount=1;
                    case 1 -> ((Stack)row.getParent()).mClearAllInProgress=true;
                    case 2 -> old.onWindowFocusChanged(false);
                    case 3 -> row.setAlpha(.5f);
                    case 4 -> swipe.edge=new Object();
                    case 5 -> row.appLock=true;
                    case 6 -> row.mEntry.mRemoteEditImeVisible=true;
                    case 7 -> row.mShowingPublic=true;
                    case 8 -> row.mOnKeyguard=true;
                }
                row.invalidate();
            });
            lab.frames();
            lab.ui(() -> {
                row.mClipTopAmount=0;
                ((Stack)row.getParent()).mClearAllInProgress=false;
                row.setAlpha(1);
                row.appLock=row.mEntry.mRemoteEditImeVisible=row.mShowingPublic=row.mOnKeyguard=false;
                if (fault!=null) throw new AssertionError(fault);
                lab.check(live.pending(row)==null && row.getChildCount()==1,"suspended action revoked "+step);
                old.run();
                lab.check(swipe.submitted==0 && row.hits==0,"stale timer is inert "+step);
                slide(true);
            });
            lab.frames();
        }
    }
    private void expectNativeMenu(String reason) {
        event(0,null);
        event(1,() -> {
            try (var scope=live.menu(swipe)) {
                lab.check(scope==null && swipe.mWillOpenPercentAfterClose==.25f,reason);
            } catch(Exception e) { throw new AssertionError(e); }
        });
    }

    void intercept() {
        boolean handled=live.intercept(swipe);
        if (fault!=null) throw new AssertionError(fault);
        lab.check(handled,"native removal decision intercepted");
    }
    void slide(boolean pending) {
        event(0,null);
        event(1,this::intercept);
        old=live.pending(row);
        lab.check((old!=null)==pending,"offer only eligible undo "+pending);
    }
    void event(int action, Runnable execute) {
        long time=SystemClock.uptimeMillis();
        MotionEvent ev=MotionEvent.obtain(time,time,action,350,180,0);
        try (AutoCloseable scope=live.event(row,ev)) {
            if(execute!=null) execute.run();
        } catch(Exception e) { throw new AssertionError(e); }
        finally { ev.recycle(); }
    }
}
