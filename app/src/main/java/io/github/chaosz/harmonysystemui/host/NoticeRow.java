package io.github.chaosz.harmonysystemui.host;

import android.app.Notification;
import android.content.res.Configuration;
import android.os.Process;
import android.service.notification.StatusBarNotification;
import android.view.View;
import io.github.chaosz.harmonysystemui.core.Notices;
import io.github.chaosz.harmonysystemui.core.BannerRules;
import io.github.chaosz.harmonysystemui.ui.Ui;
import static io.github.chaosz.harmonysystemui.host.Names.*;

/**
 * Restyle the platform's frame. The private, public, progress, media, call, custom and
 * RemoteInput layouts remain children of the same host with the same focus and listeners.
 */
final class NoticeRow implements Binding {
    static final String PREFIX = "com.android.systemui.statusbar.notification.";
    static final String ROW = PREFIX + "row.HnExpandableNotificationRow";
    static final String CHILDREN = PREFIX + "stack.HnNotificationChildrenContainer";
    static final String SWIPE = "com.hihonor.uikit.hnswipelayout.widget.HnSwipeLayout";
    static final String SWIPE_ROW = PREFIX + "row.HnSwipeLayoutRow";
    private static final Class<?>[] FLOAT = {float.class};
    private final View row;
    private Style lease;
    private boolean banner, child, contentOnly;
    private int radius;
    private Object decoration;
    private NoticeSurface surface;
    private NoticeTemplate template;
    private final boolean known;

    NoticeRow(View row) {
        this.row = row;
        known = is(row,ROW);
    }

    static boolean is(Object object, String name) {
        return object != null && name.equals(object.getClass().getName());
    }

    static boolean yes(Object o,String method) { return Boolean.TRUE.equals(call(o,method)); }

    static boolean shade(View row) {
        return is(row, ROW) && row.isAttachedToWindow() && row.getDisplay() != null
                && row.getDisplay().getDisplayId() == 0 && !flag(row,"mOnKeyguard")
                && get(row,"mEntry") != null && !flag(row,"mShowingPublic") && !flag(row,"mHideSensitiveForIntrinsicHeight")
                && !yes(row,"isRemoved") && !yes(row,"isDismissed")
                && !yes(row,"isHeadsUpState") && !yes(row,"areGutsExposed")
                && !yes(row,"shouldShowPublic");
    }

    /** Kept on the caller's stack only. No keys, package names, titles or RemoteViews are copied. */
    static StatusBarNotification current(View row) { return current(row,false); }

    static StatusBarNotification current(View row, boolean retaining) {
        if (!shade(row)) return null;
        Object entry = get(row,"mEntry");
        if (entry == null || !retaining && flag(entry,"mRemoteEditImeVisible") || get(entry,"row") != row) return null;
        Object object = get(entry,"mSbn");
        if (!(object instanceof StatusBarNotification notice) || notice.getNotification() == null
                || !Process.myUserHandle().equals(notice.getUser())) return null;
        return notice;
    }

    static boolean promoted(int flags) {
        return android.os.Build.VERSION.SDK_INT >= 36 && (flags & Notification.FLAG_PROMOTED_ONGOING) != 0;
    }

    static boolean eligible(View row, StatusBarNotification notice) {
        if (notice == null || row.hasFocus() || yes(row,"isUserLocked")
                || yes(row,"isChildInGroup") || yes(row,"isSummaryWithChildren")
                || yes(row,"isBundle") || !yes(row,"hasFinishedInitialization")) return false;
        int flags = notice.getNotification().flags;
        boolean live = promoted(flags);
        Object entry=get(row,"mEntry");
        if (entry==null || yes(entry,"isCanceled") || (flags & Notification.FLAG_BUBBLE)!=0) return false;
        Object state=get(entry,"mDismissState");
        return state instanceof Enum<?> e && e.name().equals("NOT_DISMISSED")
                && Notices.removable(notice.isClearable(), notice.isOngoing(), live, false)
                && yes(row,"canViewBeCleared") && yes(row,"canViewBeDismissed") && normal(row);
    }

    static boolean normal(View row) {
        Object state = get(row,"mNotificationViewStatus");
        return state instanceof Enum<?> e && e.name().equals("NORMAL");
    }

    @Override public void update() {
        if (!known) return;
        // Do not alter the reveal mask, lock-screen stack, app launch or a pressed row.
        if (flag(row,"mRemoved") || row.hasFocus() || yes(row,"isBundle")) {
            close();
            return;
        }
        boolean heads = yes(row,"isHeadsUpState");
        if (heads ? BannerWindow.displayed(row)==null
                : current(row)==null || yes(get(row,"mEntry"),"isCanceled")) {
            close();
            return;
        }
        boolean special = heads && !BannerWindow.ordinary(row);
        boolean grouped = yes(row,"isChildInGroup");
        Object bg = get(row,"mBackgroundNormal");
        boolean landscape = row.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int px=Ui.dp(row.getContext(),heads ? BannerRules.radius(landscape) : Notices.RADIUS);
        if (lease != null && contentOnly==special && banner == heads && child == grouped && decoration == bg && px == radius) {
            if (surface != null) surface.update();
            if (template != null) template.update();
            return;
        }
        close();
        decoration = bg;
        banner = heads;
        child = grouped;
        radius = px;
        lease = new Style();
        contentOnly = special;
        template = new NoticeTemplate(row);
        lease.restore(template::close);
        template.update();
        if (contentOnly) return;
        Object rounding = call(row,"getRoundableState");
        float original = decimal(rounding,"maxRadius");
        float target = px;
        if (original > 0 && original != target) {
            lease.restore(() -> {
                if (call(row,"getRoundableState") == rounding && decimal(rounding,"maxRadius") == target)
                    call(row,"setMaxRadius",FLOAT,original);
            });
            call(row,"setMaxRadius",FLOAT,target);
        }
        if (grouped) return;
        surface = NoticeSurface.bind(lease,bg,heads);
        if (surface != null) surface.update();
        if (heads) return;
        // Leave the native shadow, ripple and blur drawable intact.
        Object swipe = get(row,"mSwipeLayout");
        if (is(swipe, SWIPE_ROW)) {
            int old = number(swipe,"mVelocityThreshold");
            int threshold = Math.round(Notices.SPEED * row.getResources().getDisplayMetrics().density);
            if (old == 300 && threshold > old) {
                lease.restore(() -> {
                    if (number(swipe,"mVelocityThreshold") == threshold)
                        call(swipe,"setVelocityThreshold",new Class<?>[]{int.class},old);
                });
                call(swipe,"setVelocityThreshold",new Class<?>[]{int.class},threshold);
            }
        }
    }

    @Override public void close() {
        Style old = lease;
        lease = null;
        surface = null;
        template = null;
        decoration = null;
        if (old != null) old.close();
    }
}
