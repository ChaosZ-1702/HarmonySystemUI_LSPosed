package io.github.chaosz.harmonysystemui.host;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Notices;
import io.github.chaosz.harmonysystemui.core.Notices.Window;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import static android.view.View.MeasureSpec.*;
import static io.github.chaosz.harmonysystemui.host.Names.*;
import static io.github.chaosz.harmonysystemui.host.NoticeRow.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/**
 * Navigation is only offered for groups with an additional row accepted by the native filters.
 * Move nodes in the newly built, temporary display tree. Never change a notification list,
 * an entry, a privacy flag, or any child View's click handler. The platform applies its own
 * diff. The buttons stay invisible until the observed child positions prove a free gap.
 */
final class GroupPages {
    static final String RENDER = PREFIX + "collection.render.";
    static final String NODE = RENDER+"NodeSpecImpl";
    static final String BUILDER = RENDER+"NodeSpecBuilder";
    static final String ITEM = PREFIX+"collection.PipelineEntry";
    private static final String HN_GROUP = PREFIX+"collection.HnGroupEntry";
    private static final int CAP = Notices.MAX_GROUP;
    private final WeakHashMap<ViewGroup,Page> pages = new WeakHashMap<>();
    private final Runnable refresh;
    private final Consumer<Throwable> fault;
    private final Predicate<ViewGroup> measured;

    GroupPages(Runnable refresh, Predicate<ViewGroup> measured, Consumer<Throwable> fault) {
        this.refresh=refresh;
        this.measured=measured;
        this.fault=fault;
    }

    private static final class Page {
        int requested;
        Window current = Window.of(0,0);
        WeakReference<Strip> strip = new WeakReference<>(null);
        final ArrayList<WeakReference<View>> expected = new ArrayList<>();
        boolean queued, frozen, resuming;

        boolean matches(List<?> rows) {
            if (expected.isEmpty() || rows.size()<expected.size()) return false;
            for(int i=0;i<expected.size();i++) if (expected.get(i).get()!=rows.get(i)) return false;
            return true;
        }
    }

    private static boolean editing(View child) {
        Object entry=get(child,"mEntry");
        return child.hasFocus() || child.isPressed()
                || entry!=null && flag(entry,"mRemoteEditImeVisible");
    }

    private static boolean busy(ViewGroup box) {
        for (Object item:GroupBridge.children(box)) {
            if (item instanceof View row && is(row,ROW) && editing(row)) return true;
        }
        return false;
    }

    int limit(ViewGroup box,List<?> entries) {
        Page state=pages.get(box);
        if (state==null) return Window.bindLimit(0);
        if (!busy(box)) return Window.bindLimit(state.requested);
        // A new item can push a reply past the previous prefetch boundary before the diff.
        // Preserve that binding inside the existing preparation ceiling.
        state.requested=state.current.page();
        int n=Window.bindLimit(state.requested);
        int max=Math.min(entries.size(),Window.bindLimit(Notices.PREPARED_PAGES-1));
        for(int i=n;i<max;i++) {
            Object entry=entries.get(i);
            if (entry!=null && get(entry,"row") instanceof View v && is(v,ROW)
                    && v.getParent()==box && editing(v)) n=i+1;
        }
        return n;
    }

    private static boolean unlocked(View row) {
        var guard=row.getContext().getSystemService(KeyguardManager.class);
        return guard!=null && !guard.isKeyguardLocked() && !guard.isDeviceLocked();
    }

    /** Called only after the native tree builder has accepted, deduplicated and bound the entries. */
    void render(Object group, Object node) {
        if (Looper.myLooper()!=Looper.getMainLooper() || !is(group,HN_GROUP) || !is(node,NODE)) return;
        Object summary=get(group,"mSummary");
        if (summary==null || !(get(summary,"row") instanceof View row) || !is(row,ROW)
                || get(row,"mEntry")!=summary || !(get(row,"mChildrenContainer") instanceof ViewGroup box)
                || !is(box,CHILDREN)) return;
        List<?> entries=(List<?>)get(group,"mUnmodifiableChildren");
        List<?> nodes=(List<?>)get(node,"children");
        int size=nodes.size();
        Page state = pages.get(box);
        boolean freeze=state!=null && busy(box);
        if (size<=CAP && !freeze || size<=GroupBridge.NATIVE || size>Window.bindLimit(Notices.PREPARED_PAGES-1)
                || size!=entries.size() || nodes.getClass()!=ArrayList.class
                || !GroupBridge.permitted(row,box) || !unlocked(row)) {
            remove(box);
            return;
        }
        Window window=Window.of(size,state==null ? 0 : state.requested);
        var accepted=new ArrayList<View>(size);
        var seen = new IdentityHashMap<View,Boolean>();
        for(int i=0;i<size;i++) {
            Object child=nodes.get(i), entry=entries.get(i);
            if (!is(child,NODE) || get(child,"parent")!=node || entry==null
                    || !(get(entry,"row") instanceof View v) || !is(v,ROW)
                    || get(v,"mEntry")!=entry || call(get(child,"controller"),"getView")!=v
                    || !((List<?>)get(child,"children")).isEmpty() || seen.put(v,true)!=null
                    || flag(v,"mOnKeyguard") || flag(v,"mShowingPublic")
                    || flag(v,"mHideSensitiveForIntrinsicHeight") || yes(v,"shouldShowPublic")
                    || yes(v,"isHeadsUpState") || yes(v,"areGutsExposed") || yes(v,"isRemoved")
                    || yes(v,"isDismissed") || yes(entry,"isCanceled")
                    || !(get(entry,"mSbn") instanceof android.service.notification.StatusBarNotification notice)
                    || !android.os.Process.myUserHandle().equals(notice.getUser())) {
                remove(box);
                return;
            }
            accepted.add(v);
        }
        if (state==null) {
            state=new Page();
            pages.put(box,state);
        }
        if (freeze) {
            // The host implements moveChildTo as remove + add. Moving an editing row would
            // detach the IME. Keep surviving rows in their actual order, omit newly filtered
            // entries completely and append only the newly accepted nodes.
            keepSurvivors(nodes,accepted,GroupBridge.children(box));
            Window prior=Window.of(size,state.current.page());
            int length=Math.min(size,Math.max(prior.length(),state.current.length()));
            window=new Window(prior.page(),Math.min(prior.first(),size-length),length,prior.next());
        }
        state.frozen=freeze;
        state.resuming=false;
        state.requested=window.page();
        state.current=window;
        state.expected.clear();
        int first=freeze ? 0 : window.first();
        for(int i=first;i<first+window.length();i++)
            state.expected.add(new WeakReference<>(accepted.get(i)));
        schedule(box,state);
        if (first>0) Collections.rotate(nodes,-first);
    }

    private static <T> void keepSurvivors(List<T> nodes,ArrayList<View> accepted,List<?> current) {
        var order=new IdentityHashMap<View,Integer>();
        for (int i=0;i<accepted.size();i++) order.put(accepted.get(i),i);
        var originals=new ArrayList<>(nodes);
        var views=new ArrayList<>(accepted);
        int write=0;
        for (Object view:current) {
            Integer index=order.remove(view);
            if (index==null) continue;
            accepted.set(write,views.get(index));
            nodes.set(write++,originals.get(index));
        }
        for (int i=0;i<views.size();i++) if (order.containsKey(views.get(i))) {
            accepted.set(write,views.get(i));
            nodes.set(write++,originals.get(i));
        }
    }

    private void schedule(ViewGroup box,Page state) {
        Strip bar=state.strip.get();
        if (bar!=null && bar.getParent()==box) {
            bar.present(state.current);
            return;
        }
        if (state.queued) return;
        state.queued=box.post(() -> {
            state.queued=false;
            try {
                if (!box.isAttachedToWindow() || pages.get(box)!=state
                        || !(get(box,"mContainingNotification") instanceof View row)
                        || !GroupBridge.permitted(row,box)) return;
                Strip strip=new Strip(box.getContext(),state);
                state.strip=new WeakReference<>(strip);
                box.addView(strip,new ViewGroup.LayoutParams(MATCH,WRAP));
            } catch (Throwable e) { fault.accept(e); }
        });
    }

    /** Return zero unless the display diff has installed the exact, expected row identities. */
    int measure(ViewGroup box,List<?> rows) {
        Page state=pages.get(box);
        if (state==null || !state.matches(rows)) return 0;
        Strip strip=state.strip.get();
        if (strip==null || strip.getParent()!=box || box.getMeasuredWidth()<dp(box.getContext(),184)
                || !(get(box,"mGroupHeader") instanceof View)) return 0;
        strip.measure(makeMeasureSpec(box.getMeasuredWidth(),EXACTLY),makeMeasureSpec(0,UNSPECIFIED));
        return strip.getMeasuredHeight();
    }

    int count(ViewGroup box,List<?> rows) {
        Page state=pages.get(box);
        return state!=null && state.matches(rows) ? state.current.length() : Math.min(rows.size(),CAP);
    }

    void layout(ViewGroup box,int height) {
        Page state=pages.get(box);
        Strip strip=state==null ? null : state.strip.get();
        if (strip==null || strip.getParent()!=box) return;
        int top=number(box,"mCollapsedHeaderMargin");
        strip.layout(0,top,box.getWidth(),top+height);
    }

    void remove(ViewGroup box) {
        Page state=pages.remove(box);
        Strip strip=state==null ? null : state.strip.get();
        if (strip==null) return;
        strip.setVisibility(View.INVISIBLE);
        Runnable remove=() -> {
            try { if (strip.getParent()==box) box.removeView(strip); }
            catch (Throwable e) { fault.accept(e); }
        };
        if (box.isInLayout()) box.post(remove);
        else remove.run();
    }

    void clear() {
        for (ViewGroup box:new ArrayList<>(pages.keySet())) if(box!=null) remove(box);
        pages.clear();
    }

    private final class Strip extends LinearLayout implements ViewTreeObserver.OnPreDrawListener {
        final Page state;
        final TextView back,range,forward;
        private ViewTreeObserver observer;
        private Window shown;
        private boolean paused;

        Strip(Context c,Page state) {
            super(c);
            this.state=state;
            setGravity(Gravity.CENTER);
            setVisibility(INVISIBLE);
            setOrientation(HORIZONTAL);
            pad(this,8,3);
            back=nav(c,-1);
            range=text(c,"",14,ink(c),true);
            range.setGravity(Gravity.CENTER);
            range.setTextDirection(TEXT_DIRECTION_LTR);
            addView(range,new LayoutParams(0,WRAP,1));
            forward=nav(c,1);
            present(state.current);
        }

        private TextView nav(Context c,int step) {
            var label=tr(c,step<0?"上一页":"下一页",step<0?"Previous":"Next");
            boolean left=(step<0) ^ (c.getResources().getConfiguration().getLayoutDirection()==LAYOUT_DIRECTION_RTL);
            TextView button=text(c,left?"‹":"›",22,0xffffffff,true);
            button.setGravity(Gravity.CENTER);
            button.setBackground(button(c,0xff194baf,24));
            button.setMinimumHeight(dp(c,48));
            button.setContentDescription(label);
            clickable(button,v -> {
                try {
                    if (state.frozen || !v.isShown() || !v.isEnabled() || !(getParent() instanceof ViewGroup box)
                            || !free(box) || !unlocked(box)) return;
                    View row=(View)Names.get(box,"mContainingNotification");
                    if (current(row)==null || !row.hasWindowFocus() || !GroupBridge.permitted(row,box)) return;
                    for (Object child:GroupBridge.children(box))
                        if (!(child instanceof View view) || current(view)==null || view.hasFocus()
                                || view.isPressed() || yes(view,"isUserLocked")) return;
                    state.requested=Math.max(0,state.current.page()+step);
                    refresh.run();
                } catch (Throwable e) { fault.accept(e); }
            });
            addView(button,new LayoutParams(dp(c,52),WRAP));
            return button;
        }

        void present(Window next) {
            if (next.equals(shown) && paused==state.frozen) return;
            shown=next;
            paused=state.frozen;
            back.setEnabled(!paused && next.page()>0);
            forward.setEnabled(!paused && next.next());
            back.setAlpha(back.isEnabled()?1:.38f);
            forward.setAlpha(forward.isEnabled()?1:.38f);
            if (paused) {
                String label=tr(getContext(),"已暂停","Paused");
                range.setText(label);
                range.setContentDescription(label);
                return;
            }
            int start=next.first()+1, end=next.first()+next.length();
            range.setText(start+"–"+end);
            range.setContentDescription(tr(getContext(),"第 "+start+" 至 "+end+" 条",
                    "Notifications "+start+" through "+end));
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            observer=getViewTreeObserver();
            observer.addOnPreDrawListener(this);
        }

        @Override protected void onDetachedFromWindow() {
            if (observer!=null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer=null;
            super.onDetachedFromWindow();
        }

        private boolean free(ViewGroup box) {
            if (pages.get(box)!=state || getHeight()==0 || !measured.test(box)
                    || !(Names.get(box,"mGroupHeader") instanceof View header)
                    || !header.isShown() || header.getAlpha()<.99f || header.getY()+header.getHeight()>getTop()+1
                    || !state.matches(GroupBridge.children(box))) return false;
            View first=state.expected.get(0).get();
            if (first==null || !first.isShown() || first.getAlpha()<.99f) return false;
            List<?> children=GroupBridge.children(box);
            for (int i=0;i<children.size();i++) {
                if (children.get(i) instanceof View item && item.getVisibility()==VISIBLE
                        && item.getAlpha()>0 && item.getY()<getBottom()-1) return false;
            }
            return true;
        }

        @Override public boolean onPreDraw() {
            try {
                if (state.frozen && !state.resuming && getParent() instanceof ViewGroup box
                        && pages.get(box)==state && !busy(box)) {
                    state.resuming=true;
                    refresh.run();
                }
                boolean show=getParent() instanceof ViewGroup box && free(box);
                if (show!=(getVisibility()==VISIBLE)) setVisibility(show?VISIBLE:INVISIBLE);
            } catch (Throwable error) { setVisibility(INVISIBLE); fault.accept(error); }
            return true;
        }
    }
}
