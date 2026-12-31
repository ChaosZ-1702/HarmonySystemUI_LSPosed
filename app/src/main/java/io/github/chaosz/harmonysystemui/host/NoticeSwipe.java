package io.github.chaosz.harmonysystemui.host;

import android.app.KeyguardManager;
import android.app.Notification;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Notices;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import static io.github.chaosz.harmonysystemui.host.Names.*;
import static io.github.chaosz.harmonysystemui.host.NoticeRow.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/**
 * The Hn widget has already chosen a swipe removal when expandEmptyBottomViewSurface is
 * invoked. Allow undo BEFORE that call. Never reissue a notification, invoke a service,
 * press a hidden menu button, change a policy flag, or hold on to an input event.
 */
final class NoticeSwipe {
    private static final int BASE_MS = 4000;
    private final BooleanSupplier enabled;
    private final LongSupplier generation;
    private final Consumer<Throwable> failure;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final WeakHashMap<View,Press> presses = new WeakHashMap<>();
    private final LinkedHashMap<View,Hold> pending = new LinkedHashMap<>();
    private Window window;

    NoticeSwipe(BooleanSupplier enabled, LongSupplier generation, Consumer<Throwable> failure) {
        this.enabled = enabled;
        this.generation = generation;
        this.failure = failure;
    }

    private static final class Press {
        final WeakReference<StatusBarNotification> source;
        final long token;
        boolean cancelled;
        Press(StatusBarNotification notice, long token) {
            source = new WeakReference<>(notice);
            this.token = token;
        }
    }
    private record Window(FrameLayout row, View swipe, Press press) {}
    private static boolean main() { return Looper.getMainLooper() == Looper.myLooper(); }

    private static boolean clearStack(View row) {
        if (!(row.getParent() instanceof View stack)) return false;
        for (Class<?> c=stack.getClass(); c!=null; c=c.getSuperclass()) {
            if (Surface.LIST.host.equals(c.getName()))
                return !flag(stack,"mClearAllInProgress") && !yes(stack,"onKeyguard");
        }
        return false;
    }

    // Also runs with undo visible. Reserve explicit keyguard service checks for release and timeout.
    private boolean same(FrameLayout row, View swipe, Press press) {
        if (!enabled.getAsBoolean() || press == null || press.cancelled
                || press.token != generation.getAsLong() || !row.isShown()
                || row.getWindowVisibility()!=View.VISIBLE || row.getAlpha()<.98f || !row.hasWindowFocus()
                || !swipe.isAttachedToWindow() || get(row,"mSwipeLayout") != swipe
                || swipe.getParent()!=row || !clearStack(row) || yes(row,"isChangingPosition")
                || !yes(row,"isShadeExpanded") || !yes(swipe,"isSwipeEnabled")) return false;
        StatusBarNotification n = current(row);
        return n!=null && n==press.source.get() && !row.hasFocus() && !yes(row,"isUserLocked")
                && !yes(row,"isChildInGroup") && !yes(row,"isSummaryWithChildren")
                && !yes(row,"isBundle") && normal(row);
    }

    private boolean unlocked(FrameLayout row, View swipe, Press press) {
        if (!same(row,swipe,press)) return false;
        KeyguardManager guard = row.getContext().getSystemService(KeyguardManager.class);
        return guard!=null && !guard.isKeyguardLocked() && !guard.isDeviceLocked();
    }

    private boolean ready(FrameLayout row, View swipe, Press press) {
        if (!unlocked(row,swipe,press)) return false;
        StatusBarNotification n = current(row);
        if (n == null || n != press.source.get() || !eligible(row,n)
                || (n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) return false;
        return yes(swipe,"isEmptyBottomView") && !yes(swipe,"getIsEmptyBottomViewSpringBackEnabled");
    }

    /** Scope to one original dispatch. A cancel or an update during a drag can only close it. */
    AutoCloseable event(View target, MotionEvent e) {
        if (!main() || !is(target,ROW) || !(target instanceof FrameLayout row)) return null;
        int a = e.getActionMasked();
        Hold hold = pending.get(row);
        if (hold != null) {
            // Let the button consume the whole gesture. Do not let its UP fall through.
            if (a == MotionEvent.ACTION_DOWN) {
                hold.press.cancelled = true;
                presses.put(row,hold.press);
            }
            if (a == MotionEvent.ACTION_CANCEL || a == MotionEvent.ACTION_UP) {
                Window prior = window;
                hold.press.cancelled = true;
                window = new Window(row,hold.swipe,hold.press);
                return () -> { window = prior; presses.remove(row); hold.cancel(); };
            }
            return null;
        }
        if (a == MotionEvent.ACTION_DOWN) {
            presses.remove(row);
            if (!yes(row,"isSummaryWithChildren") && !yes(row,"isChildInGroup")) {
                StatusBarNotification n = current(row);
                if (n != null) presses.put(row,new Press(n,generation.getAsLong()));
            }
            return null;
        }
        if (a == MotionEvent.ACTION_MOVE && e.getPointerCount()==1) return null;
        Press press = presses.get(row);
        if (press == null) return null;
        if (a == MotionEvent.ACTION_CANCEL || a == MotionEvent.ACTION_POINTER_DOWN
                || e.getPointerCount()!=1) press.cancelled = true;
        if (a != MotionEvent.ACTION_CANCEL && a != MotionEvent.ACTION_UP) return null;
        presses.remove(row);
        Object object = get(row,"mSwipeLayout");
        // status_bar_notification_row.xml instantiates the row subclass. The field is declared
        // with a different phone widget type that is also used by unrelated cards.
        if (!is(object,SWIPE_ROW) || !(object instanceof View swipe)) return null;
        Window prior = window;
        window = new Window(row,swipe,press);
        return () -> window = prior;
    }

    /** Only change the distance to reveal the existing menu, never the full-delete capability. */
    AutoCloseable menu(View swipe) throws IllegalAccessException {
        Window w = window;
        if (w == null || w.swipe != swipe || w.press.cancelled || !main()
                || yes(swipe,"isEmptyBottomView") || yes(swipe,"getIsBtnBottomViewSpringBackEnabled")
                || !unlocked(w.row,swipe,w.press)) return null;
        int width = number(swipe,"mDragDistance");
        if (width <= 0) return null;
        Field ratio = field(swipe.getClass(),"mWillOpenPercentAfterClose");
        float old = ratio.getFloat(swipe);
        if (old != .25f) return null;
        float next = Math.min(1f, Math.max(0,dp(swipe.getContext(),Notices.MENU_START)-.5f)/width);
        AutoCloseable restore = () -> { if (ratio.getFloat(swipe)==next) ratio.setFloat(swipe,old); };
        ratio.setFloat(swipe,next);
        return restore;
    }

    /** Return true only to consume a call to the original *empty* edge release. */
    boolean intercept(View swipe) {
        Window w = window;
        if (!main() || w == null || w.swipe != swipe) return false;
        try {
            int height = dp(w.row.getContext(),48);
            if (!ready(w.row,swipe,w.press) || w.row.getWidth() < dp(w.row.getContext(),150)
                    || (int)call(w.row,"getActualHeight") < height || pending.containsKey(w.row)) {
                call(swipe,"close");
                return true;
            }
            Hold hold = new Hold(w);
            call(swipe,"close");
            hold.offer();
        } catch (Throwable problem) {
            // A questionable release cannot submit a dismissal.
            revoke();
            failure.accept(problem);
        }
        return true;
    }

    void updated(View row) {
        if (!main()) return;
        Press press = presses.get(row);
        if (press != null) press.cancelled = true;
        Hold hold = pending.get(row);
        if (hold != null) hold.cancel();
    }

    void revoke() {
        if (!main()) { handler.post(this::revoke); return; }
        presses.clear();
        if (window != null) window.press.cancelled = true;
        for (Hold h:new ArrayList<>(pending.values())) {
            try { h.cancel(); } catch (Throwable problem) { failure.accept(problem); }
        }
    }

    final class Hold implements Runnable, View.OnAttachStateChangeListener,
            ViewTreeObserver.OnPreDrawListener, ViewTreeObserver.OnWindowFocusChangeListener {
        final FrameLayout row;
        final View swipe;
        final Press press;
        final Object edge;
        final TextView undo;
        private final Rect shown = new Rect();
        private final Runnable dismiss = this::cancel;
        private ViewTreeObserver tree;
        private boolean armed, aborted;
        Hold(Window w) {
            row = w.row;
            swipe = w.swipe;
            press = w.press;
            edge = call(swipe,"getDragEdge");
            var c = row.getContext();
            undo = text(c,tr(c,"即将清除   ·   撤销","Clearing soon   ·   Undo"),15,0xffffffff,true);
            undo.setGravity(Gravity.CENTER);
            undo.setBackground(button(c,0xff194baf,24));
            undo.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            undo.setMinimumHeight(dp(c,48));
            undo.setElevation(dp(c,4));
            pad(undo,12,4);
            clickable(undo,v -> cancel());
        }

        void offer() {
            if (pending.size() >= 4) pending.values().iterator().next().cancel();
            pending.put(row,this);
            row.addOnAttachStateChangeListener(this);
            tree=row.getViewTreeObserver();
            tree.addOnPreDrawListener(this);
            tree.addOnWindowFocusChangeListener(this);
            // FrameLayout child in the existing row, no new window or full-screen layer.
            var lp = new FrameLayout.LayoutParams(WRAP,WRAP,Gravity.CENTER_HORIZONTAL|Gravity.TOP);
            row.addView(undo,lp);
            // A window which never draws must not start a destructive countdown.
            handler.postDelayed(dismiss,BASE_MS);
        }

        private boolean reachable() {
            if (aborted || !same(row,swipe,press) || edge==null || edge!=call(swipe,"getDragEdge")
                    || undo.getParent()!=row || undo.getWidth()<=0 || undo.getHeight()<=0
                    || !undo.isShown() || !undo.isEnabled() || !undo.isClickable()
                    || !undo.getLocalVisibleRect(shown) || shown.width()<undo.getWidth()
                    || shown.height()<undo.getHeight()) return false;
            // ExpandableView draws only its actual unoccluded band, even if the measured row
            // and getLocalVisibleRect are larger.
            int top=Math.max(number(row,"mClipTopAmount"),number(row,"mTopOverlap"));
            int bottom=Math.max(number(row,"mClipBottomAmount"),number(row,"mBottomOverlap"));
            if (undo.getTop()<top || undo.getBottom()>(int)call(row,"getActualHeight")-bottom) return false;
            for (View v=undo;v!=null;v=v.getParent() instanceof View parent ? parent : null) {
                if (v.getAlpha()<.98f || v.getTransitionAlpha()<.98f) return false;
            }
            return true;
        }

        // Revoke synchronously, but never mutate the row's child list during a tree callback.
        private void abort() {
            if (aborted || pending.get(row)!=this) return;
            aborted=true;
            handler.removeCallbacks(this);
            handler.removeCallbacks(dismiss);
            handler.post(dismiss);
        }

        @Override public void onWindowFocusChanged(boolean focused) { if (!focused) abort(); }
        @Override public boolean onPreDraw() {
            if (aborted || pending.get(row)!=this || press.cancelled) return true;
            try {
                if (!reachable()) abort();
                else if (!armed) {
                    AccessibilityManager a = row.getContext().getSystemService(AccessibilityManager.class);
                    int delay = a == null ? BASE_MS : a.getRecommendedTimeoutMillis(BASE_MS,
                            AccessibilityManager.FLAG_CONTENT_TEXT | AccessibilityManager.FLAG_CONTENT_CONTROLS);
                    armed=true;
                    handler.removeCallbacks(dismiss);
                    handler.postDelayed(this,Math.max(BASE_MS,delay));
                }
            } catch (Throwable e) { abort(); failure.accept(e); }
            return true;
        }

        void cancel() {
            if (pending.get(row)!=this) return;
            pending.remove(row);
            handler.removeCallbacks(this);
            handler.removeCallbacks(dismiss);
            if (tree!=null && tree.isAlive()) {
                tree.removeOnPreDrawListener(this);
                tree.removeOnWindowFocusChangeListener(this);
            }
            tree=null;
            row.removeOnAttachStateChangeListener(this);
            if (undo.getParent()==row) row.removeView(undo);
        }
        @Override public void onViewAttachedToWindow(View v) {}
        @Override public void onViewDetachedFromWindow(View v) { cancel(); }

        @Override public void run() {
            try {
                if (pending.get(row)!=this) return;
                boolean shown = armed && reachable() && !undo.isHovered() && !undo.isPressed()
                        && !undo.isAccessibilityFocused();
                cancel();
                if (!shown || !ready(row,swipe,press) || edge != call(swipe,"getDragEdge")
                        || flag(swipe,"mIsTouched") || !yes(row,"isMenuClose")) return;
                // Replay just the vetted widget animation. Its original listener handles dismissal.
                call(swipe,"expandEmptyBottomViewSurface");
            } catch (Throwable problem) { failure.accept(problem); }
            finally { cancel(); }
        }
    }

    Hold pending(View row) { return pending.get(row); }
}
