package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import com.android.systemui.statusbar.notification.stack.HnNotificationChildrenContainer;
import java.util.List;

final class GroupLab {
    static final class Preparation {
        final int mChildBindCutoff;
        final Preparation mNotifInflatingFilter = this;
        int passes;
        Preparation(int limit) { mChildBindCutoff=limit; }
        public void invalidateList(String reason) { passes++; }
    }
    static final class Group {
        Object mSummary;
        List<View> mUnmodifiableChildren;
    }
    private final LabRunner lab;
    private final Activity activity;
    private final Preparation prep = new Preparation(9);
    private final Group group = new Group();
    private GroupBridge bridge;
    private HnExpandableNotificationRow row;
    private HnNotificationChildrenContainer box;
    private Throwable error;
    private boolean active;

    GroupLab(Activity activity, LabRunner lab) { this.activity=activity; this.lab=lab; }

    void run() {
        lab.ui(() -> {
            try { bridge = new GroupBridge(e -> error=e); } catch (Throwable e) { throw new AssertionError(e); }
            bridge.capture(prep);
            row = new HnExpandableNotificationRow(activity);
            box = new HnNotificationChildrenContainer(activity);
            row.mChildrenContainer = box;
            box.mContainingNotification = row;
            group.mSummary = row.mEntry;
            group.mUnmodifiableChildren = box.mAttachedChildren;
            for (int i=0;i<23;i++) box.add();
            box.extraMeasure = (w,h) -> {
                if (active) try { bridge.measure(box,w,h); } catch (Throwable e) { error=e; }
            };
            box.extraLayout = () -> {
                if (active) bridge.layout(box);
                // The host sets offsets and accessibility after its state pass.
                int total = bridge.visible(box,false,8);
                for (int i=0;i<box.mAttachedChildren.size();i++) {
                    View child = box.mAttachedChildren.get(i);
                    child.setVisibility(i<total?View.VISIBLE:View.INVISIBLE);
                    child.setTranslationY(i*65);
                }
            };
            row.addView(box,new FrameLayout.LayoutParams(-1,-2));
            activity.setContentView(row);
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(box.mRealHeight==520 && box.getHeight()==520,"native eight measured");
            lab.check(bridge.visible(box,true,3)==3,"native collapsed");
            active = true;
            row.expanded = box.mChildrenExpanded = true;
            for(int i=0;i<20;i++) bridge.expansion(row);
            scoped(true);
            box.requestLayout();
        });
        lab.frames();
        lab.ui(() -> {
            check(23);
            lab.check(prep.passes==1,"one rebind");
            lab.check(bridge.visible(box,true,3)==3 && bridge.visible(box,false,50)==50,"collapsed & bundle");
            hit(8);
            ((HnExpandableNotificationRow)box.mAttachedChildren.get(8)).expanded=true;
            lab.check(bridge.maxHeight(box,520)==23*65+30,"tall child");
            ((HnExpandableNotificationRow)box.mAttachedChildren.get(8)).expanded=false;
            box.add();
            lab.check(bridge.visible(box,false,8)==8,"unmeasured insertion");
        });
        lab.frames();
        lab.ui(() -> { check(24); hit(23); box.add(); });
        lab.frames();
        lab.ui(() -> {
            check(24);
            lab.check(box.mAttachedChildren.size()==25 && box.mAttachedChildren.get(24).getVisibility()!=View.VISIBLE,
                    "one prefetch without losing entries");
            row.mOnKeyguard = true;
            lab.check(bridge.visible(box,false,8)==8,"keyguard");
            scoped(false);
            row.mOnKeyguard = false;
            box.mUserLocked = true;
            lab.check(bridge.visible(box,false,8)==8,"dragging");
            box.mUserLocked = false;
            box.bundle = true;
            scoped(false);
            lab.check(bridge.maxHeight(box,520)==520,"bundle untouched");
            box.bundle = false;
            row.mEntry.mRemoteEditImeVisible=true;
            scoped(true);
            lab.check(bridge.visible(box,false,8)==24,"reply keeps its row bound");
            row.mEntry.mRemoteEditImeVisible=false;
            row.appLock=true;
            scoped(false);
            row.appLock=false;
            row.expanded = box.mChildrenExpanded = false;
            bridge.expansion(row);
            lab.check(bridge.visible(box,false,8)==8,"collapsed restore");
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(box.getMeasuredHeight()==520 && prep.passes==2,"release larger group on collapse");
            row.expanded=box.mChildrenExpanded=true;
            bridge.expansion(row);
        });
        lab.frames();
        lab.ui(() -> {
            check(24);
            active=false;
            bridge.release();
            bridge.release();
        });
        lab.frames();
        lab.ui(() -> {
            if (error!=null) throw new AssertionError(error);
            lab.check(box.mRealHeight==520 && box.getHeight()==520 && bridge.visible(box,false,8)==8,
                    "measured and interactive extent restored");
            lab.check(prep.passes==4,"no rebind loop");
            lab.check(!touch(23),"no invisible child target");
        });
    }

    private void scoped(boolean expected) {
        try (AutoCloseable scope=bridge.prepare(prep,group)) {
            lab.check((scope!=null)==expected,"preparation eligibility");
            lab.check(Names.number(prep,"mChildBindCutoff")==(expected?25:9),"bound inside scope");
            if (expected) throw new InterruptedException();
        } catch (InterruptedException expectedError) {
            // An interrupted host invocation must also release the preparation bound.
        } catch (Exception e) { throw new AssertionError(e); }
        lab.check(Names.number(prep,"mChildBindCutoff")==9,"bound restored");
    }

    private boolean touch(int index) {
        long now = SystemClock.uptimeMillis();
        boolean ok = true;
        for(int action=0;action<=1;action++) {
            MotionEvent event = MotionEvent.obtain(now,now+action*20,action,50,65*index+25,0);
            ok &= box.dispatchTouchEvent(event);
            event.recycle();
        }
        return ok;
    }
    private void hit(int index) {
        var child = (HnExpandableNotificationRow) box.mAttachedChildren.get(index);
        int hits=child.hits;
        lab.check(touch(index),"child consumes touch");
        // View posts the click to the UI queue after ACTION_UP.
        child.post(() -> { if (child.hits!=hits+1) error=new AssertionError("child click count"); });
    }
    private void check(int n) {
        if (error!=null) throw new AssertionError(error);
        lab.check(bridge.visible(box,false,8)==n,"expanded size "+n);
        lab.check(bridge.maxHeight(box,520)==65*n,"content height "+n);
        lab.check(box.mRealHeight==65*n && box.getMeasuredHeight()==65*n,"measured height "+n);
        lab.check(box.mAttachedChildren.get(n-1).getHeight()==60 && box.mDividers.get(n-1).getHeight()==2,
                "last child and divider "+n);
        lab.check(box.mDividers.get(n-1).getRight()==box.getWidth()-11,"trailing inset");
    }
}
