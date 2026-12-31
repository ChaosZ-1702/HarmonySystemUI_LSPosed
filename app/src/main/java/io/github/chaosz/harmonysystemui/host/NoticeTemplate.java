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
 * Only touch framework fields resolved by a known SystemUI wrapper. No app subtree search,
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

    enum Face { BASIC, LONG_TEXT, PHOTO, MESSAGE, CONVERSATION, DOWNLOAD, PLAYER, CALL,
        SUMMARY, COLLAPSED, COMPACT, COMPACT_MESSAGE }
    private Face face;
    private View root;
    private boolean live, banner, ongoing;
    private NoticeParts details;

    private static Face family(Object bound) {
        if (bound==null) return null;
        return switch (bound.getClass().getName()) {
            case WRAPPER+END -> Face.BASIC;
            case LONG -> Face.LONG_TEXT;
            case WRAPPER+"BigPicture"+END -> Face.PHOTO;
            case WRAPPER+"Progress"+END -> Face.DOWNLOAD;
            case WRAPPER+"Messaging"+END -> Face.MESSAGE;
            case WRAPPER+"Conversation"+END -> Face.CONVERSATION;
            case WRAPPER+"Media"+END -> Face.PLAYER;
            case WRAPPER+"Call"+END -> Face.CALL;
            case WRAPPER+"HeaderViewWrapper" -> Face.SUMMARY;
            case PREFIX+"row.wrapper.HnGroupExpandAndTimeWrapper" -> Face.COLLAPSED;
            case WRAPPER+"CompactHeadsUp"+END -> Face.COMPACT;
            case WRAPPER+"CompactMessaging"+END -> Face.COMPACT_MESSAGE;
            default -> null;
        };
    }

    // An application-provided tree is never a candidate, even when it contains framework IDs.
    @SuppressWarnings("deprecation")
    static boolean stock(Notification n) {
        return n.contentView==null && n.bigContentView==null && n.headsUpContentView==null
                && !Notification.CATEGORY_ALARM.equals(n.category) && (n.flags & Notification.FLAG_BUBBLE)==0
                && (!promoted(n.flags) || (n.flags & Notification.FLAG_ONGOING_EVENT)!=0);
    }

    private static boolean compatible(Notification n,Face kind,boolean heads) {
        if (!stock(n) || kind==null) return false;
        if (Notification.CATEGORY_CALL.equals(n.category) || n.fullScreenIntent!=null)
            return kind==Face.CALL;
        if (Notification.CATEGORY_TRANSPORT.equals(n.category)) return kind==Face.PLAYER;
        return heads || kind!=Face.COMPACT && kind!=Face.COMPACT_MESSAGE;
    }

    private boolean trusted() {
        Object entry=get(row,"mEntry");
        if (!is(entry,PREFIX+"collection.HnNotificationEntry")
                || flag(entry,"mIsCustomViewNotif") || flag(entry,"mIsDynamicCard") || flag(entry,"mIsForceReinflate")
                || flag(entry,"mRemoteEditImeVisible") || yes(entry,"isCanceled") || !normal(row)
                || yes(row,"isSensitive") || yes(row,"isUserLocked") || yes(row,"isExpandAnimationRunning")
                || row.hasFocus() || !yes(row,"hasFinishedInitialization")) return false;
        if (yes(row,"isChildInGroup")) {
            if (!(get(row,"mNotificationParent") instanceof View parent) || current(parent)==null
                    || !normal(parent) || !yes(parent,"areChildrenExpanded") || yes(parent,"isSensitive")
                    || yes(parent,"isUserLocked") || parent.hasFocus()) return false;
        }
        return true;
    }

    private Object summary() {
        Object container=get(row,"mChildrenContainer");
        if (!is(container,CHILDREN) || get(container,"mContainingNotification")!=row
                || flag(container,"mUserLocked") || flag(container,"mIsMinimized")
                || yes(container,"isBundle") || yes(container,"showingAsLowPriority")) return null;
        // calculateDesiredHeader returns H's small-icon column while collapsed. Its
        // separate expand/time host is a sibling, not a child of the large group header.
        Object current=get(container,"mCurrentHeader");
        if (current instanceof View column && column==get(container,"hnGroupCollapsedIcons")
                && column.getId()==NoticeParts.COLUMN && column.getParent()==container
                && !flag(container,"mChildrenExpanded") && OverlaySlot.visible(column)
                && column.getTransitionAlpha()==1 && !column.hasFocus()) {
            Object time=get(container,"hnGroupExpandAndTimeWrapper");
            if (family(time)==Face.COLLAPSED && get(time,"mRow")==row
                    && get(container,"hnGroupExpandAndTime") instanceof View clock
                    && clock==get(time,"mView") && clock.getId()==NoticeParts.EXPAND
                    && clock.getParent()==container && clock.getTransitionAlpha()==1
                    && OverlaySlot.visible(clock) && !clock.hasFocus()) return time;
            return null;
        }
        Object bound=get(container,"mGroupHeaderWrapper");
        if (family(bound)!=Face.SUMMARY || get(bound,"mRow")!=row
                || !(get(container,"mGroupHeader") instanceof View header)
                || header!=current || header!=get(bound,"mView")
                || header.getParent()!=container || header.getId()!=NoticeParts.HEADER
                || header.getTransitionAlpha()!=1 || !OverlaySlot.visible(header) || header.hasFocus()) return null;
        return bound;
    }

    private Object confirmed(boolean heads) {
        if (!trusted()) return null;
        if (!heads && yes(row,"isSummaryWithChildren")) return summary();
        if (!(get(row,"mPrivateLayout") instanceof View content) || !is(content,CONTENT)
                || call(row,"getShowingLayout")!=content || get(content,"mContainingNotification")!=row
                || get(content,"mNotificationEntry")!=get(row,"mEntry")
                || !OverlaySlot.visible(content) || flag(content,"mUserExpanding")
                || number(content,"mAnimationStartVisibleType")!=-1
                || get(content,"mExpandedRemoteInput")!=null || get(content,"mHeadsUpRemoteInput")!=null)
            return null;
        int type=number(content,"mVisibleType");
        if (heads ? type!=2 : type!=0 && type!=1) return null;
        Object bound = get(content,"mShownWrapper");
        Face kind=family(bound);
        if (kind==null || kind==Face.SUMMARY || kind==Face.COLLAPSED || bound!=call(content,"getVisibleWrapper")) return null;
        if (get(bound,"mRow")!=row || !(get(bound,"mView") instanceof View template)
                || template!=get(content,heads ? "mHeadsUpChild" : type==0 ? "mContractedChild" : "mExpandedChild")
                || template.getParent()!=content || template.getId()!=ROOT || !OverlaySlot.visible(template)
                || template.getTransitionAlpha()!=1 || template.hasFocus()) return null;
        return bound;
    }

    void update() {
        boolean heads=yes(row,"isHeadsUpState");
        StatusBarNotification active=heads ? BannerWindow.displayed(row) : current(row);
        Object next = active==null ? null : confirmed(heads);
        Face kind=family(next);
        if (active==null || !compatible(active.getNotification(),kind,heads)) {
            close();
            return;
        }
        boolean promoted=promoted(active.getNotification().flags);
        View template=(View)get(next,"mView");
        if (next!=wrapper || notice==null || notice.get()!=active || template!=root || kind!=face
                || live!=promoted || banner!=heads || ongoing!=active.isOngoing()) {
            close();
            if (template.isLayoutRequested() || !(template.getParent() instanceof View parent)
                    || parent.isLayoutRequested()) return;
            wrapper=next;
            root=template;
            face=kind;
            live=promoted;
            banner=heads;
            ongoing=active.isOngoing();
            notice=new WeakReference<>(active);
            style=new Style();
            if (Ui.highContrast(row.getContext())) return;
            boolean basic=kind==Face.BASIC || kind==Face.LONG_TEXT || kind==Face.PHOTO || kind==Face.DOWNLOAD;
            if (basic && !live && !ongoing && !heads) {
                labels = new NoticeLabels();
                style.restore(labels::close);
                labels.add(template,next,"mTitle",TITLE,1);
                labels.add(template,next,"mHnTitle",SECOND,1);
                labels.add(template,next,"mText",BODY,NoticeMetrics.MAX_LINES);
                if (kind==Face.LONG_TEXT) labels.add(template,next,"mBigtext",BIG,NoticeMetrics.MAX_LINES);
                if (get(next,"mRightIcon") instanceof ImageView image) picture(template,image);
            }
            if (!basic || heads || ongoing || live || kind==Face.PHOTO || kind==Face.DOWNLOAD) {
                details=new NoticeParts(template);
                style.restore(details::close);
                details.bind(next,kind,labels==null,heads,ongoing,live);
            }
        } else {
            if (labels!=null) labels.verify(next);
            if (details!=null) details.verify();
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
        details=null;
        root=null;
        face=null;
        wrapper=null;
        notice=null;
        if (old!=null) old.close();
    }
}
