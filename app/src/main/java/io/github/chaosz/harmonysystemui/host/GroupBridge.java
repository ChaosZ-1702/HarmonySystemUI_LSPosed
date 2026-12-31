package io.github.chaosz.harmonysystemui.host;

import android.app.ActivityManager;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import io.github.chaosz.harmonysystemui.core.Notices;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import static android.view.View.MeasureSpec.*;
import static io.github.chaosz.harmonysystemui.host.Names.*;
import static io.github.chaosz.harmonysystemui.host.NoticeRow.*;

/**
 * Extend only the unlocked Hn ordinary expanded group. The collection still owns all
 * rows, filters, ordering, hierarchy, reveal, touch, child offsets and remote input.
 * The 25th bound row is a prefetch, like the native ninth row. Never delete overflow.
 */
final class GroupBridge {
    static final String COORD = PREFIX + "collection.coordinator.PreparationCoordinator";
    static final String ENTRY = PREFIX + "collection.GroupEntry";
    static final String PIPELINE = PREFIX + "collection.NotifPipeline";
    static final String BASE = PREFIX + "stack.NotificationChildrenContainer";
    static final int NATIVE = 8;
    private static final Class<?>[] BOOL = {boolean.class};
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Consumer<Throwable> fault;
    private final Method dimension;
    private final WeakHashMap<View,Frame> frames = new WeakHashMap<>();
    private final WeakHashMap<View,Boolean> requested = new WeakHashMap<>();
    private WeakReference<Object> coordinator = new WeakReference<>(null);
    private GroupPages pages;
    private boolean queued;
    private record Frame(int count, int attached, long signature, int base, int height, int navigation) {}

    GroupBridge(Consumer<Throwable> fault) throws NoSuchMethodException {
        this.fault = fault;
        // Protected, documented SDK method. Called only inside the owner's onMeasure.
        dimension = View.class.getDeclaredMethod("setMeasuredDimension",int.class,int.class);
        dimension.setAccessible(true);
    }

    private static boolean mainThread() { return Looper.myLooper() == Looper.getMainLooper(); }

    void capture(Object obj) {
        if (mainThread() && coordinator.get() != obj) coordinator = new WeakReference<>(obj);
    }

    private static boolean expanded(ViewGroup box) {
        return is(box,CHILDREN) && flag(box,"mChildrenExpanded") && !flag(box,"mIsMinimized")
                && !flag(box,"mUserLocked") && !yes(box,"isBundle")
                && !yes(box,"showingAsLowPriority");
    }

    static boolean permitted(View row, ViewGroup box) {
        if (!expanded(box) || get(box,"mContainingNotification") != row
                || get(row,"mChildrenContainer") != box || !yes(row,"isSummaryWithChildren")
                || !yes(row,"areChildrenExpanded") || current(row,true) == null) return false;
        var memory = row.getContext().getSystemService(ActivityManager.class);
        return memory != null && !memory.isLowRamDevice();
    }

    static List<?> children(ViewGroup box) { return (List<?>)get(box,"mAttachedChildren"); }

    void enablePages() {
        pages = new GroupPages(this::refresh,box -> {
            Frame f=frame(box);
            return f!=null && f.navigation>0;
        },fault);
    }

    void render(Object group,Object node) {
        if (pages!=null && mainThread() && coordinator.get()!=null) pages.render(group,node);
    }

    int topPadding(ViewGroup box,int original) {
        if (pages==null || original!=0) return original;
        Frame f=frame(box);
        return f==null ? original : f.navigation;
    }

    /** Only this invocation of the original coordinator sees the wider preparation bound. */
    AutoCloseable prepare(Object owner, Object group) throws IllegalAccessException {
        if (!mainThread()) return null;
        capture(owner);
        List<?> entries=(List<?>)get(group,"mUnmodifiableChildren");
        if (entries.size() <= NATIVE + 1) return null;
        Object summary = get(group,"mSummary");
        if (summary == null || !(get(summary,"row") instanceof View row) || !is(row,ROW)
                || get(row,"mEntry") != summary || !(get(row,"mChildrenContainer") instanceof ViewGroup box)
                || !permitted(row,box)) return null;
        Field bound = field(owner.getClass(),"mChildBindCutoff");
        int old = bound.getInt(owner);
        if (old != NATIVE + 1) return null;
        int target = pages==null ? Notices.MAX_GROUP + 1 : pages.limit(box,entries);
        AutoCloseable restore = () -> {
            if (bound.getInt(owner) == target) bound.setInt(owner,old);
        };
        requested.put(box, Boolean.TRUE);
        bound.setInt(owner,target);
        return restore;
    }

    /** Re-run through the system pipeline, outside setChildrenExpanded and at most once a turn. */
    void expansion(View row) {
        if (!mainThread() || !is(row,ROW) || !(get(row,"mChildrenContainer") instanceof ViewGroup box)
                || !is(box,CHILDREN)) return;
        if (!flag(box,"mChildrenExpanded")) {
            if (pages!=null) pages.remove(box);
            retire(box);
            if (requested.remove(box) != null) refresh();
        } else if (!requested.containsKey(box) && (children(box).size() > NATIVE
                || number(box,"mUntruncatedChildCount") > NATIVE) && permitted(row,box)) {
            requested.put(box, Boolean.TRUE);
            box.requestLayout();
            refresh();
        }
    }

    private void refresh() {
        if (queued || coordinator.get() == null) return;
        queued = main.post(() -> {
            queued = false;
            try {
                Object owner = coordinator.get();
                if (owner != null) call(get(owner,"mNotifInflatingFilter"),"invalidateList",
                        new Class<?>[]{String.class},"group expansion");
            } catch (Throwable e) { fault.accept(e); }
        });
    }

    // Detect an insert, removal or in-place row replacement between measurement and layout.
    private static long signature(List<?> rows, int n) {
        long s = n;
        for (int i=0; i<n; i++) s = s*1000003L ^ System.identityHashCode(rows.get(i));
        return s;
    }

    private static void notifyHost(View box) {
        if (!box.isAttachedToWindow()) return;
        box.requestLayout();
        Object parent = get(box,"mContainingNotification");
        if (is(parent,ROW) && get(parent,"mChildrenContainer") == box)
            call(parent,"notifyHeightChanged",BOOL,false);
    }

    private void retire(View box) {
        Frame frame = frames.remove(box);
        if (frame == null) return;
        try {
            if (number(box,"mRealHeight") == frame.height)
                field(box.getClass(),"mRealHeight").setInt(box,frame.base);
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        notifyHost(box);
    }

    void release() {
        if (!mainThread()) {
            main.post(this::release);
            return;
        }
        if (pages!=null) pages.clear();
        if (!requested.isEmpty()) {
            requested.clear();
            refresh();
        }
        if (frames.isEmpty()) return;
        for (var box : new ArrayList<>(frames.keySet())) {
            try { if (box != null) retire(box); }
            catch (Throwable e) { fault.accept(e); }
        }
    }

    /** Invoked after the native measurement of the header and first eight children. */
    void measure(ViewGroup box, int widthSpec, int heightSpec) throws ReflectiveOperationException {
        if (!mainThread() || !is(box,CHILDREN)) return;
        Frame previous = frames.remove(box);
        List<?> rows = children(box);
        if (rows.size() <= NATIVE || !expanded(box)) return;
        int n = pages==null ? Math.min(Notices.MAX_GROUP,rows.size()) : pages.count(box,rows);
        Object parent = get(box,"mContainingNotification");
        if (!(parent instanceof View row) || !permitted(row,box)) return;
        List<?> dividers = (List<?>) get(box,"mDividers");
        if (dividers.size() < n || box.getMeasuredWidth() <= 0) return;
        int spacing = number(box,"mDividerHeight");
        int rule = number(box,"mHnDividerHeight");
        if (spacing < 0 || rule < 0) return;
        int base = number(box,"mRealHeight");
        int height = base;
        int max = getSize(heightSpec);
        int mode = getMode(heightSpec);
        int childSpec = mode == UNSPECIFIED ? heightSpec : makeMeasureSpec(max,AT_MOST);
        int dividerSpec = makeMeasureSpec(rule,EXACTLY);
        for (int i=0; i<n; i++) {
            if (!(rows.get(i) instanceof View child) || !is(child,ROW) || child.getParent() != box
                    || !(dividers.get(i) instanceof View divider) || divider.getParent() != box
                    || get(child,"mNotificationParent") != row || child.getVisibility() == View.GONE
                    || current(child,true) == null) return;
            if (i<NATIVE) continue;
            child.measure(widthSpec,childSpec);
            divider.measure(widthSpec,dividerSpec);
            if (child.getMeasuredWidth() <= 0 || child.getMeasuredHeight() <= 0) return;
            height = Math.addExact(height,Math.addExact(child.getMeasuredHeight(),spacing));
        }
        int navigation=pages==null ? 0 : pages.measure(box,rows);
        height=Math.addExact(height,navigation);
        if (height <= base || height >= 1<<24) return;
        int measured = mode == UNSPECIFIED ? height : Math.min(max,height);
        Frame frame = new Frame(n,rows.size(),signature(rows,n),base,height,navigation);
        field(box.getClass(),"mRealHeight").setInt(box,height);
        try {
            dimension.invoke(box,box.getMeasuredWidthAndState(),measured);
            frames.put(box,frame);
        } catch (Throwable failure) {
            field(box.getClass(),"mRealHeight").setInt(box,base);
            throw failure;
        }
        if (previous == null || previous.count != frame.count || previous.signature != frame.signature
                || previous.navigation != navigation) {
            main.post(() -> {
                try { if (frames.get(box) == frame) notifyHost(box); }
                catch (Throwable e) { fault.accept(e); }
            });
        }
    }

    private Frame frame(ViewGroup box) {
        if (!mainThread() || frames.isEmpty()) return null;
        Frame f = frames.get(box);
        if (f == null || !expanded(box)) return null;
        Object parent = get(box,"mContainingNotification");
        if (!(parent instanceof View row) || get(row,"mChildrenContainer")!=box
                || current(row,true)==null) return null;
        List<?> rows = children(box);
        if (rows.size() != f.attached || signature(rows,f.count) != f.signature)
            return null;
        // The same row can be rebound between measurement and a height or hit-test query.
        // View identity alone does not establish its current user, entry or privacy state.
        for (int i=0;i<f.count;i++) {
            if (!(rows.get(i) instanceof View child) || child.getParent()!=box
                    || current(child,true)==null || get(child,"mNotificationParent")!=row
                    || yes(get(child,"mEntry"),"isCanceled")) return null;
        }
        return f;
    }

    int visible(ViewGroup box, boolean forceCollapsed, int original) {
        if (forceCollapsed || original != NATIVE) return original;
        Frame frame = frame(box);
        return frame == null ? original : frame.count;
    }

    int maxHeight(ViewGroup box, int original) {
        Frame frame = frame(box);
        if (frame == null) return original;
        int total = original;
        int spacing = number(box,"mDividerHeight");
        List<?> rows = children(box);
        for (int i=NATIVE; i<frame.count; i++) {
            Object child = rows.get(i);
            int h = Boolean.TRUE.equals(call(child,"isExpanded",BOOL,true))
                    ? (int)call(child,"getMaxExpandHeight")
                    : (int)call(call(child,"getShowingLayout"),"getMinHeight",BOOL,true);
            total = Math.addExact(total,Math.addExact(h,spacing));
        }
        return total;
    }

    void layout(ViewGroup box) {
        Frame f = frame(box);
        if (f == null) return;
        int start = number(box,"mNotificationLeftPadding");
        int end = box.getWidth() - number(box,"mNotificationRightPadding");
        int rule = number(box,"mHnDividerHeight");
        List<?> rows = children(box);
        List<?> dividers = (List<?>) get(box,"mDividers");
        if (dividers.size() < f.count) { retire(box); return; }
        if (pages!=null) pages.layout(box,f.navigation);
        for (int i=NATIVE; i<f.count; i++) {
            View child = (View) rows.get(i);
            child.layout(0,0,child.getMeasuredWidth(),child.getMeasuredHeight());
            ((View)dividers.get(i)).layout(start,0,end,rule);
        }
    }
}
