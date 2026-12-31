package io.github.chaosz.harmonysystemui.host;

import android.app.KeyguardManager;
import android.app.Notification;
import android.content.res.Configuration;
import android.os.Process;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.widget.FrameLayout;
import io.github.chaosz.harmonysystemui.core.BannerRules;
import io.github.chaosz.harmonysystemui.core.Notices;
import io.github.chaosz.harmonysystemui.ui.Ui;
import java.lang.ref.WeakReference;
import static io.github.chaosz.harmonysystemui.host.Names.*;
import static io.github.chaosz.harmonysystemui.host.NoticeRow.*;

/** H's promoted notification card has its own window and is not an ExpandableNotificationRow. */
final class LiveCard implements Binding {
    static final String BASE="com.hihonor.systemui.dynamicserver.";
    static final String TYPE=BASE+"view.DynamicCardView";
    private static final String RECORD=BASE+"record.NotificationDynamicCardRecord";
    private static final String CONTAINER=BASE+"view.HnGoogleCardLayout";
    private final View card;
    private final KeyguardManager lock;
    private Style lease;
    private NoticeParts parts;
    private WeakReference<StatusBarNotification> owner;
    private View frame, template;
    private int radius;
    private boolean banner;

    LiveCard(View card) {
        this.card=card;
        lock=card.getContext().getSystemService(KeyguardManager.class);
    }

    static boolean primary(int user) {
        return user==0 && Process.myUserHandle().equals(UserHandle.getUserHandleForUid(0));
    }

    static boolean unlocked(View view,KeyguardManager lock) {
        return view.isAttachedToWindow() && view.getDisplay()!=null && view.getDisplay().getDisplayId()==0
                && view.isShown() && view.getWindowVisibility()==View.VISIBLE && view.getAlpha()==1
                && view.getTransitionAlpha()==1 && !view.hasFocus() && !view.isPressed()
                && view.getAnimation()==null && view.getScaleX()==1 && view.getScaleY()==1
                && lock!=null && !lock.isKeyguardLocked() && !lock.isDeviceLocked();
    }

    private StatusBarNotification confirmed() {
        if (!is(card,TYPE) || flag(card,"mIsAnimatingDismiss") || flag(card,"mIsMenuContainerVisible")
                || flag(card,"mIsTouchInContainer") || !(get(card,"mDynamicStatus") instanceof Enum<?> e)
                || !"NORMAL".equals(e.name()) || yes(card,"isKeyguardState$3") || !unlocked(card,lock)) return null;
        Object record=get(card,"mDynamicCardRecord");
        if (!is(record,RECORD) || get(record,"dynamicCardView")!=card || flag(record,"is2x2Card")
                || flag(record,"mCustomLockScreenInteraction")
                || !(get(record,"sbn") instanceof StatusBarNotification sbn)
                || !Process.myUserHandle().equals(sbn.getUser())
                || !primary(number(record,"userId"))) return null;
        Notification n=sbn.getNotification();
        if (n==null || !NoticeTemplate.stock(n) || n.visibility==Notification.VISIBILITY_SECRET
                || !promoted(n.flags) && !Notification.CATEGORY_CALL.equals(n.category)) return null;
        return sbn;
    }

    @Override public void update() {
        StatusBarNotification active=confirmed();
        if (active==null || !(get(card,"mGoogleCardLayout") instanceof View container)
                || !is(container,CONTAINER) || call(card,"getCardContentView")!=container
                || !(get(card,"mRemoteView") instanceof View root) || root.getParent()!=container
                || !OverlaySlot.visible(container) || !OverlaySlot.visible(root)
                || root.getId()!=NoticeTemplate.ROOT || root.hasFocus() || root.getTransitionAlpha()!=1) {
            close();
            return;
        }
        boolean call=Notification.CATEGORY_CALL.equals(active.getNotification().category);
        if (call ? !is(root,"hihonor.com.android.internal.widget.HnCallLayout")
                && !is(root,"com.android.internal.widget.CallLayout")
                : root.getClass()!=FrameLayout.class || active.getNotification().fullScreenIntent!=null) {
            close();
            return;
        }
        boolean heads=flag(card,"mIsHeadsUp");
        boolean wide=card.getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        int target=Ui.dp(card.getContext(),heads ? BannerRules.radius(wide) : Notices.RADIUS);
        if (frame==container && root==template && owner!=null && owner.get()==active
                && heads==banner && target==radius) {
            parts.verify();
            return;
        }
        close();
        if (card.isLayoutRequested() || container.isLayoutRequested() || root.isLayoutRequested()
                || Ui.highContrast(card.getContext())) return;
        frame=container;
        template=root;
        radius=target;
        banner=heads;
        owner=new WeakReference<>(active);
        lease=new Style();
        Object round=Names.call(card,"getRoundableState");
        float original=decimal(round,"maxRadius");
        if (original>0 && original!=target && target*2<=Math.min(card.getWidth(),card.getHeight())) {
            lease.restore(() -> {
                if (Names.call(card,"getRoundableState")==round && decimal(round,"maxRadius")==target)
                    Names.call(card,"setMaxRadius",new Class<?>[]{float.class},original);
            });
            Names.call(card,"setMaxRadius",new Class<?>[]{float.class},(float)target);
        }
        // Never replace the card, change its top cutout inset, actions, owner, or hide timeout.
        parts=new NoticeParts(root);
        lease.restore(parts::close);
        parts.live(call);
    }

    @Override public void close() {
        Style previous=lease;
        lease=null;
        frame=template=null;
        parts=null;
        owner=null;
        if (previous!=null) previous.close();
    }
}
