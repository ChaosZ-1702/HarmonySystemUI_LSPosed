package io.github.chaosz.harmonysystemui.host;

import android.app.Notification;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.widget.ImageView;
import io.github.chaosz.harmonysystemui.core.NoticeMetrics;
import io.github.chaosz.harmonysystemui.ui.Ui;
import java.lang.ref.WeakReference;
import static io.github.chaosz.harmonysystemui.host.Names.*;
import static io.github.chaosz.harmonysystemui.host.NoticeRow.*;

/**
 * Only touch framework fields resolved by a known SystemUI wrapper. No subtree search,
 * content reads, action changes, synthesized RemoteViews, changes to maxLines or rebinding.
 * A new wrapper is a new owner even if the user hasn't changed.
 */
final class NoticeTemplate implements AutoCloseable {
    static final String CONTENT = PREFIX+"row.NotificationContentView";
    private static final String WRAPPER = PREFIX+"row.wrapper.Notification";
    private static final String END = "TemplateViewWrapper";
    private static final String LONG = WRAPPER+"BigText"+END;
    // IDs from the matched framework-res and NotificationTemplateViewWrapper.resolveTemplateViews.
    static final int ROOT = 0x010205fa, TITLE = android.R.id.title, SECOND = 0x010203c7;
    static final int BODY = 0x0102061c, BIG = 0x01020295, IMAGE = 0x0102057a;
    private final View row;
    private Object wrapper;
    private WeakReference<StatusBarNotification> notice;
    private NoticeLabels labels;
    private Style style;
    private ImageView thumb;
    private Style picture;
    private float ratio;

    NoticeTemplate(View row) { this.row=row; }

    // The three deprecated fields are checked for presence only, including on a legacy update.
    @SuppressWarnings("deprecation")
    private static boolean standard(Notification n) {
        return n.contentView==null && n.bigContentView==null && n.headsUpContentView==null
                && n.fullScreenIntent==null && !Notification.CATEGORY_CALL.equals(n.category)
                && !Notification.CATEGORY_TRANSPORT.equals(n.category) && !Notification.CATEGORY_ALARM.equals(n.category)
                && !promoted(n.flags) && (n.flags & Notification.FLAG_BUBBLE)==0;
    }

    private Object confirmed(View content) {
        Object entry = get(row,"mEntry");
        if (call(row,"getShowingLayout")!=content || get(content,"mContainingNotification")!=row
                || get(content,"mNotificationEntry")!=entry || !is(entry,PREFIX+"collection.HnNotificationEntry")
                || flag(entry,"mIsCustomViewNotif") || flag(entry,"mIsDynamicCard") || flag(entry,"mIsForceReinflate")
                || flag(entry,"mRemoteEditImeVisible") || yes(entry,"isCanceled") || !normal(row)
                || yes(row,"isSensitive") || yes(row,"isUserLocked") || yes(row,"isExpandAnimationRunning")
                || yes(row,"isSummaryWithChildren") || !yes(row,"hasFinishedInitialization")
                || !OverlaySlot.visible(content) || flag(content,"mUserExpanding")
                || number(content,"mAnimationStartVisibleType")!=-1
                || get(content,"mExpandedRemoteInput")!=null || get(content,"mHeadsUpRemoteInput")!=null)
            return null;
        int type=number(content,"mVisibleType");
        if (type!=0 && type!=1) return null;
        Object bound = get(content,"mShownWrapper");
        if (bound==null || bound!=call(content,"getVisibleWrapper")) return null;
        switch (bound.getClass().getName()) {
            case WRAPPER+END, LONG, WRAPPER+"BigPicture"+END, WRAPPER+"Progress"+END -> { }
            default -> { return null; }
        }
        if (get(bound,"mRow")!=row || !(get(bound,"mView") instanceof View template)
                || template!=get(content,type==0?"mContractedChild":"mExpandedChild")
                || template.getParent()!=content || template.getId()!=ROOT || !OverlaySlot.visible(template)
                || template.getTransitionAlpha()!=1 || template.hasFocus()) return null;
        return bound;
    }

    void update() {
        if (!(get(row,"mPrivateLayout") instanceof View content) || !is(content,CONTENT)) {
            close();
            return;
        }
        Object next = confirmed(content);
        StatusBarNotification active = next==null ? null : current(row);
        if (active==null || !standard(active.getNotification())) {
            close();
            return;
        }
        if (next!=wrapper || notice==null || notice.get()!=active) {
            close();
            View template = (View)get(next,"mView");
            if (template.isLayoutRequested() || content.isLayoutRequested()) return;
            wrapper=next;
            notice=new WeakReference<>(active);
            style=new Style();
            if (Ui.highContrast(row.getContext())) return;
            labels = new NoticeLabels();
            style.restore(labels::close);
            labels.add(template,next,"mTitle",TITLE,1);
            labels.add(template,next,"mHnTitle",SECOND,1);
            labels.add(template,next,"mText",BODY,NoticeMetrics.MAX_LINES);
            if (is(next,LONG)) labels.add(template,next,"mBigtext",BIG,NoticeMetrics.MAX_LINES);
            // Keep the original hit area and the native spacing. Only shrink a decorative,
            // square, center-cropped 40 dp framework thumbnail. A photo or caller fills its own layout.
            if (get(next,"mRightIcon") instanceof ImageView image) picture(template,image);
        } else {
            if (labels!=null) labels.verify(next);
            if (picture!=null && (get(next,"mRightIcon")!=thumb || !OverlaySlot.visible(thumb)
                    || thumb.getScaleX()!=ratio || thumb.getScaleY()!=ratio
                    || thumb.getScaleType()!=ImageView.ScaleType.CENTER_CROP || thumb.isPivotSet()
                    || thumb.isFocusable() || thumb.isImportantForAccessibility()
                    || !part((View)get(next,"mView"),thumb,IMAGE,ratio)
                    || thumb.getWidth()!=thumb.getHeight() || thumb.getWidth()!=Ui.dp(row.getContext(),NoticeMetrics.HOST_THUMB))) {
                Style done=picture;
                picture=null;
                done.close();
            }
        }
    }

    static boolean part(View root, View view, int id) {
        return part(root,view,id,1);
    }

    private static boolean part(View root, View view, int id, float scale) {
        if (view.getId()!=id || !OverlaySlot.visible(view) || view.getTransitionAlpha()!=1
                || view.hasTransientState() || view.isClickable() || view.isLongClickable()
                || view.getScaleX()!=scale || view.getScaleY()!=scale || view.getAnimation()!=null) return false;
        View parent=view;
        for (int depth=0; depth<14 && parent.getParent() instanceof View v; depth++) {
            if (v==root) return true;
            parent=v;
        }
        return false;
    }

    private void picture(View template, ImageView image) {
        int size=image.getWidth();
        if (!part(template,image,IMAGE) || size!=image.getHeight()
                || size!=Ui.dp(row.getContext(),NoticeMetrics.HOST_THUMB)
                || image.isFocusable() || image.isImportantForAccessibility() || image.isPivotSet()
                || image.getScaleType()!=ImageView.ScaleType.CENTER_CROP
                || image.getClass()!=ImageView.class && !is(image,"com.android.internal.widget.CachingIconView")) return;
        ratio = (float)Ui.dp(row.getContext(),NoticeMetrics.THUMB)/size;
        if (!(ratio>0 && ratio<1)) return;
        thumb=image;
        picture=new Style();
        style.restore(picture::close);
        Material.add(picture,image,NoticeMetrics.RADIUS/ratio,true,0,0);
        final float applied=ratio;
        picture.restore(() -> { if (image.getScaleX()==applied) image.setScaleX(1); });
        picture.restore(() -> { if (image.getScaleY()==applied) image.setScaleY(1); });
        image.setScaleX(applied);
        image.setScaleY(applied);
    }

    @Override public void close() {
        Style old=style;
        style=null;
        picture=null;
        thumb=null;
        labels=null;
        wrapper=null;
        notice=null;
        if (old!=null) old.close();
    }
}
