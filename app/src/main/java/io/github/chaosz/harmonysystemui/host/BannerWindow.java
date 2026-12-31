package io.github.chaosz.harmonysystemui.host;

import android.app.KeyguardManager;
import android.app.Notification;
import android.os.Looper;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import java.util.WeakHashMap;
import io.github.chaosz.harmonysystemui.core.BannerRules;
import static io.github.chaosz.harmonysystemui.host.Names.*;
import static io.github.chaosz.harmonysystemui.host.NoticeRow.*;

/**
 * A short flick would snooze an app's future alerts on this host. Veto that decision below
 * the phone's hide threshold. Never turn a native refusal into a snooze or start an action.
 * The two native queries (snooze and animation) see the same decision on this call stack.
 */
final class BannerWindow {
    static final String HELPER = PREFIX + "HwHeadsUpTouchHelperImpl";
    static final String TOUCH = PREFIX + "headsup.HeadsUpTouchHelper";
    private final WeakHashMap<Object,Boolean> multiple = new WeakHashMap<>();
    private Release active;

    private static final class Release {
        final MotionEvent event;
        final boolean cancel;
        Object veto;
        Release(MotionEvent event, boolean cancel) { this.event=event; this.cancel=cancel; }
    }

    AutoCloseable dispatch(Object owner, MotionEvent event) {
        if (Looper.myLooper()!=Looper.getMainLooper() || event==null
                || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return null;
        int action=event.getActionMasked();
        if (action==MotionEvent.ACTION_DOWN) multiple.remove(owner);
        if (action==MotionEvent.ACTION_POINTER_DOWN || event.getPointerCount()>1) multiple.put(owner,true);
        if (action!=MotionEvent.ACTION_UP && action!=MotionEvent.ACTION_CANCEL) return null;
        Release prior=active;
        boolean mixed=multiple.remove(owner)!=null;
        active=new Release(event,mixed || action!=MotionEvent.ACTION_UP);
        return () -> active=prior;
    }

    /** A display-only gate. Calls and promoted updates never enter the swipe override below. */
    static StatusBarNotification displayed(View row) {
        if (!is(row,ROW) || !row.isAttachedToWindow() || !row.isShown() || row.hasFocus()
                || row.getDisplay()==null || row.getDisplay().getDisplayId()!=0
                || !flag(row,"mIsHeadsUp") || flag(row,"mOnKeyguard") || flag(row,"mShowingPublic")
                || flag(row,"mHideSensitiveForIntrinsicHeight") || flag(row,"mRemoved")
                || yes(row,"isDismissed") || yes(row,"areGutsExposed") || yes(row,"isHeadsUpAnimatingAway")
                || yes(row,"isHeadsUpTransitionRunning") || yes(row,"isBundle")
                || !yes(row,"isPinned") || !yes(row,"isOnlyHeadsUp")) return null;
        Object entry=get(row,"mEntry");
        if (!is(entry,PREFIX+"collection.HnNotificationEntry") || get(entry,"row")!=row
                || flag(entry,"mRemoteEditImeVisible") || flag(entry,"mIsDynamicCard")
                || yes(entry,"isCanceled") || yes(row,"shouldShowPublic")) return null;
        if (!(get(entry,"mSbn") instanceof StatusBarNotification sbn)
                || !Process.myUserHandle().equals(sbn.getUser()) || sbn.getNotification()==null) return null;
        return sbn;
    }

    static boolean ordinary(View row) {
        StatusBarNotification sbn=displayed(row);
        if (sbn==null || sbn.isOngoing()) return false;
        Notification n=sbn.getNotification();
        return n!=null && n.fullScreenIntent==null && !Notification.CATEGORY_CALL.equals(n.category)
                && !Notification.CATEGORY_ALARM.equals(n.category) && !Notification.CATEGORY_TRANSPORT.equals(n.category)
                && !NoticeRow.promoted(n.flags)
                && (n.flags & (Notification.FLAG_BUBBLE | Notification.FLAG_FOREGROUND_SERVICE))==0;
    }

    void release(Object helper, MotionEvent event, float startY) {
        Release r=active;
        if (r==null || r.event!=event || Looper.myLooper()!=Looper.getMainLooper()
                || !is(helper,HELPER) || !flag(helper,"mIsTouchOnHeadsUp")
                || flag(helper,"mWasTriggerTransition") || get(helper,"mEvent")!=event
                || !(get(helper,"mPickedChild") instanceof View row) || !ordinary(row)) return;
        WindowInsets insets=row.getRootWindowInsets();
        var guard=row.getContext().getSystemService(KeyguardManager.class);
        if (insets==null || guard==null || guard.isKeyguardLocked() || guard.isDeviceLocked()) return;
        float amount=(event.getY()-startY)/row.getResources().getDisplayMetrics().density;
        boolean immersive=!insets.isVisible(WindowInsets.Type.statusBars());
        if (r.cancel || !BannerRules.hide(amount,immersive)) r.veto=helper;
    }

    boolean collapse(Object helper, boolean result) {
        return result && (Looper.myLooper()!=Looper.getMainLooper() || active==null || active.veto!=helper);
    }
}
