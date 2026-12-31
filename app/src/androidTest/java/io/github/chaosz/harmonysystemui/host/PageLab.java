package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.android.systemui.statusbar.notification.collection.HnGroupEntry;
import com.android.systemui.statusbar.notification.collection.render.NodeSpecImpl;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import com.android.systemui.statusbar.notification.stack.HnNotificationChildrenContainer;
import java.util.ArrayList;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Synthetic group, native-like diff and child hit testing. Does not post notifications. */
final class PageLab {
    private final Activity app;
    private final LabRunner lab;
    private final HnGroupEntry group=new HnGroupEntry();
    private final ArrayList<HnExpandableNotificationRow> source=new ArrayList<>();
    private final GroupLab.Preparation prep=new GroupLab.Preparation(9);
    private HnExpandableNotificationRow row;
    private HnNotificationChildrenContainer box;
    private GroupBridge groups;
    private LinearLayout strip;
    private android.widget.EditText editor;
    private int moves;
    private boolean active=true, honorGap=true;
    private Throwable failure;

    PageLab(Activity app,LabRunner lab) { this.app=app; this.lab=lab; }

    void run() {
        lab.ui(() -> {
            try { groups=new GroupBridge(error -> failure=error); }
            catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            groups.capture(prep);
            groups.enablePages();
            row=new HnExpandableNotificationRow(app);
            box=new HnNotificationChildrenContainer(app);
            box.mContainingNotification=row;
            row.mChildrenContainer=box;
            row.expanded=box.mChildrenExpanded=true;
            group.mSummary=row.mEntry;
            box.mGroupHeader=new View(app);
            box.mCollapsedHeaderMargin=dp(app,38);
            box.addView(box.mGroupHeader);
            for(int i=0;i<25;i++) add();
            box.extraMeasure=(w,h) -> {
                if(active) try { groups.measure(box,w,h); } catch (Throwable e) { failure=e; }
            };
            box.extraLayout=() -> {
                if(active) groups.layout(box);
                int total=active ? groups.visible(box,false,8) : 8;
                int gap=honorGap && active ? groups.topPadding(box,0) : 0;
                for(int i=0;i<box.mAttachedChildren.size();i++) {
                    View child=box.mAttachedChildren.get(i);
                    child.setVisibility(i<total ? View.VISIBLE : View.INVISIBLE);
                    child.setTranslationY(box.mCollapsedHeaderMargin+gap+i*65);
                }
            };
            row.addView(box,new FrameLayout.LayoutParams(MATCH,WRAP));
            app.setContentView(row);
        });
        lab.frames();
        lab.ui(() -> {
            groups.expansion(row);
            prepare(25);
            render();
        });
        lab.frames();
        lab.ui(() -> {
            check();
            View added=box.getChildAt(box.getChildCount()-1);
            lab.check(added instanceof LinearLayout,"navigation belongs to the group");
            strip=(LinearLayout)added;
            verify(1,24);
            lab.check(!back().isEnabled() && next().isEnabled(),"first page");
            lab.check(hit(next()),"tap next");
        });
        lab.frames();
        lab.ui(() -> {
            check();
            lab.check(prep.passes==2,"one expansion and one navigation request");
            prepare(49);
            render();
        });
        lab.frames();
        lab.ui(() -> {
            verify(18,25);
            lab.check(back().isEnabled() && !next().isEnabled(),"tail page");
            lab.check(hit(source.get(24)),"notification 25 reachable");
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(source.get(24).hits==1 && row.hits==0,"exactly one original row click");
            editor=new android.widget.EditText(app);
            editor.setShowSoftInputOnFocus(false);
            editor.setText("local fixture");
            editor.setSelection(5);
            source.get(24).addView(editor,MATCH,60);
            editor.requestFocus();
            source.get(24).mEntry.mRemoteEditImeVisible=true;
            back().performClick();
            prepare(49);
            // Ranking changes underneath an active reply on the last page.
            swap(0,24);
            render();
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(moves==0 && box.mAttachedChildren.get(7)==source.get(0),"no detach on ranking update");
            lab.check(editor.hasFocus() && editor.getSelectionStart()==5 && editor.length()==13,
                    "same input identity, value and cursor");
            lab.check(strip.isShown() && !back().isEnabled() && !next().isEnabled(),"hold page while replying");
            swap(0,24);
            source.get(24).mEntry.mRemoteEditImeVisible=false;
            editor.clearFocus();
            source.get(24).removeView(editor);
            strip.invalidate();
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(prep.passes==3,"exactly one reconciliation after editing");
            render();
        });
        lab.frames();
        lab.ui(() -> {
            verify(18,25);
            lab.check(hit(back()),"tap previous");
        });
        lab.frames();
        lab.ui(() -> { prepare(25); render(); });
        lab.frames();
        lab.ui(() -> {
            verify(1,24);
            honorGap=false;
            box.requestLayout();
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(!strip.isShown(),"inlined or missing gap has no touch target");
            honorGap=true;
            box.requestLayout();
        });
        lab.frames();
        lab.ui(() -> {
            verify(1,24);
            var locked=source.get(2);
            locked.appLock=true;
            lab.check(groups.visible(box,false,8)==8,"restricted child immediately returns native limit");
            locked.appLock=false;
            var replacement=source.get(12);
            var entry=replacement.mEntry;
            var original=entry.mSbn;
            entry.mSbn=new android.service.notification.StatusBarNotification("fixture","fixture",
                    12,null,123,0,0,new android.app.Notification(),
                    android.os.UserHandle.getUserHandleForUid(1010123),100);
            lab.check(groups.visible(box,false,8)==8 && groups.topPadding(box,0)==0,
                    "same row rebound to another user invalidates height and count");
            entry.mSbn=original;
            entry.row=locked;
            lab.check(groups.visible(box,false,8)==8,"stale back-reference");
            entry.row=replacement;
            entry.cancelled=true;
            lab.check(groups.visible(box,false,8)==8,"cancelled after measure");
            entry.cancelled=false;
            replacement.mNotificationParent=locked;
            lab.check(groups.visible(box,false,8)==8,"child changed group before layout");
            replacement.mNotificationParent=row;
            lab.check(groups.visible(box,false,8)==24,"identity restored");
            row.mOnKeyguard=true;
            render();
            lab.check(strip.getParent()==null && groups.visible(box,false,8)==8,"lock drops navigation");
            row.mOnKeyguard=false;
            for(int i=25;i<49;i++) add();
            render();
        });
        lab.frames();
        lab.ui(() -> {
            strip=(LinearLayout)box.getChildAt(box.getChildCount()-1);
            verify(1,24);
            next().performClick();
            prepare(49);
            render();
        });
        lab.frames();
        lab.ui(() -> {
            verify(25,48);
            next().performClick();
            prepare(73);
            render();
        });
        lab.frames();
        lab.ui(() -> {
            verify(42,49);
            var last=source.get(48);
            last.appLock=true;
            render();
            lab.check(strip.getParent()==null && box.mAttachedChildren.get(0)==source.get(0),
                    "new restriction restores original display order");
            last.appLock=false;
            render();
        });
        lab.frames();
        lab.ui(() -> {
            strip=(LinearLayout)box.getChildAt(box.getChildCount()-1);
            verify(1,24);
            active=false;
            groups.release();
        });
        lab.frames();
        lab.ui(() -> {
            check();
            lab.check(strip.getParent()==null && box.mRealHeight==box.mCollapsedHeaderMargin+520,
                    "pager and extra height removed");
        });
    }

    private void add() {
        box.add();
        var child=(HnExpandableNotificationRow)box.mAttachedChildren.get(box.mAttachedChildren.size()-1);
        group.mUnmodifiableChildren.add(child.mEntry);
        source.add(child);
    }

    private void check() { if (failure!=null) throw new AssertionError(failure); }
    private View next() { return strip.getChildAt(2); }
    private View back() { return strip.getChildAt(0); }

    private void verify(int start,int end) {
        check();
        String label=start+"–"+end;
        lab.check(strip.isShown() && ((TextView)strip.getChildAt(1)).getText().toString().equals(label),
                "visible range "+label);
        int count=groups.visible(box,false,8);
        lab.check(count==end-start+1 && group.mUnmodifiableChildren.size()==box.mAttachedChildren.size(),
                "view window and group total "+count);
        lab.check(groups.topPadding(box,0)==strip.getHeight() && groups.topPadding(box,4)==4,"gap");
        for(int i=0;i<count;i++)
            lab.check(box.mAttachedChildren.get(i)==source.get(start-1+i),"one to one position");
    }

    private void prepare(int expected) {
        try(var scope=groups.prepare(prep,group)) {
            lab.check(scope!=null && Names.number(prep,"mChildBindCutoff")==expected,
                    "bounded preparation "+expected);
        } catch(Exception ex) { throw new AssertionError(ex); }
        lab.check(Names.number(prep,"mChildBindCutoff")==9,"temporary bound restored");
    }

    private void swap(int a,int b) {
        java.util.Collections.swap(source,a,b);
        java.util.Collections.swap(group.mUnmodifiableChildren,a,b);
    }

    private void render() {
        var node=new NodeSpecImpl(null,row);
        for(var child:source) node.children.add(new NodeSpecImpl(node,child));
        groups.render(group,node);
        // Stand in for ShadeViewDiffer applying the node order to the same native children.
        moves=0;
        for(int i=0;i<source.size();i++) {
            lab.check(group.mUnmodifiableChildren.get(i)==source.get(i).mEntry,"source order unchanged");
            View child=node.children.get(i).controller.getView();
            if (box.mAttachedChildren.get(i)!=child) {
                moves++;
                box.mAttachedChildren.remove(child);
                box.mAttachedChildren.add(i,child);
                // Host controller moveChildTo removes and adds the View.
                box.removeView(child);
                box.addView(child,0);
            }
        }
        box.requestLayout();
    }

    private boolean hit(View child) {
        int[] origin=new int[2], point=new int[2];
        box.getLocationInWindow(origin);
        child.getLocationInWindow(point);
        float x=point[0]-origin[0]+child.getWidth()/2f, y=point[1]-origin[1]+child.getHeight()/2f;
        long now=SystemClock.uptimeMillis();
        boolean ok=true;
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}) {
            var e=MotionEvent.obtain(now,now+action*20,action,x,y,0);
            try { ok &= box.dispatchTouchEvent(e); } finally { e.recycle(); }
        }
        return ok;
    }
}
