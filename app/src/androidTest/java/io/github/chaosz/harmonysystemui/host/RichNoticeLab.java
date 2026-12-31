package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RemoteViews;
import android.widget.TextView;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import com.android.systemui.statusbar.notification.row.NotificationContentView;
import com.android.systemui.statusbar.notification.row.wrapper.*;
import com.android.systemui.statusbar.notification.stack.HnNotificationChildrenContainer;
import io.github.chaosz.harmonysystemui.core.NoticeMetrics;
import static io.github.chaosz.harmonysystemui.host.NoticeTemplate.*;
import static io.github.chaosz.harmonysystemui.host.NoticeParts.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Real shapes, measurement, clicks, focus and rollback with in-process synthetic wrapper identities. */
@SuppressWarnings("deprecation")
final class RichNoticeLab {
    static final int ON=Notification.FLAG_ONGOING_EVENT, LIVE=ON|Notification.FLAG_PROMOTED_ONGOING;
    private final Activity activity;
    private final LabRunner lab;
    private HnExpandableNotificationRow row;
    private NoticeRow binding;
    private NotificationContentView content;
    private NotificationTemplateViewWrapper wrapper;
    private LinearLayout root;
    private TextView primary;
    private float before, target;
    private Typeface face;
    private View button;
    private int hits;
    private ProgressBar progress;
    private ImageView photo;

    RichNoticeLab(Activity a,LabRunner l) { activity=a; lab=l; }

    static TextView label(ViewGroup parent,int id) {
        var t=new TextView(parent.getContext());
        t.setId(id);
        t.setText("Example");
        t.setTextSize(NoticeMetrics.HOST_TEXT);
        t.setIncludeFontPadding(false);
        parent.addView(t,MATCH,WRAP);
        return t;
    }
    private void mount(NotificationTemplateViewWrapper w,int flags,int type) {
        if (binding!=null) binding.close();
        row=new HnExpandableNotificationRow(activity);
        row.update(flags);
        row.mIsHeadsUp=type==2;
        wrapper=w;
        content=row.mPrivateLayout=new NotificationContentView(activity);
        content.mContainingNotification=row;
        content.mNotificationEntry=row.mEntry;
        content.mShownWrapper=content.current=w;
        content.mVisibleType=type;
        root=linear(activity,true);
        root.setId(ROOT);
        w.mView=root;
        w.mRow=row;
        if (type==2) content.mHeadsUpChild=root;
        else if (type==1) content.mExpandedChild=root;
        else content.mContractedChild=root;
        content.addView(root,MATCH,WRAP);
        row.addView(content,MATCH,WRAP);
        var page=new FrameLayout(activity);
        page.addView(row,new FrameLayout.LayoutParams(dp(activity,260),WRAP,Gravity.CENTER));
        activity.setContentView(page);
        binding=new NoticeRow(row);
        hits=0;
    }

    private void track(TextView v) {
        primary=v;
        before=v.getTextSize();
        face=v.getTypeface();
        target=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                NoticeMetrics.TEXT,v.getResources().getDisplayMetrics());
    }
    private void action(ViewGroup parent) {
        button=new View(activity);
        button.setOnClickListener(v -> hits++);
        parent.addView(button,dp(activity,48),dp(activity,44));
    }
    private void applied(String scene) {
        if (highContrast(activity)) restored(scene+" preserves high contrast");
        else lab.check(primary.getTextSize()==target && primary.getPaddingStart()==dp(activity,12)
                && primary.getPaddingEnd()==dp(activity,12) && primary.getTypeface().getWeight()==500,
                scene+" "+primary.getTextSize()+"/"+primary.getPaddingStart()+"/"+primary.getTypeface().getWeight());
        lab.check(primary.getLayout()!=null && primary.getLayout().getLineCount()==1
                && primary.getLayout().getEllipsisCount(0)==0 && primary.getText().toString().equals("Example"),
                scene+" preserves text");
    }
    private void restored(String scene) {
        lab.check(primary.getTextSize()==before && primary.getPaddingStart()==0
                && primary.getPaddingEnd()==0 && primary.getTypeface()==face,scene);
    }
    private void update() { lab.frames(); lab.ui(binding::update); }
    private void settle() { update(); update(); lab.frames(); }

    private void message() {
        lab.ui(()->{
            var w=new NotificationMessagingTemplateViewWrapper();
            mount(w,0,1);
            track(label(root,EXTRA));
            w.mTitleInHeader=primary;
            w.mText=label(root,BODY);
            action(root);
        });
        settle();
        lab.ui(()->{
            applied("message header");
            for(int i=0;i<100;i++) binding.update();
            lab.check(!root.isLayoutRequested() && wrapper.mText.getTextSize()==(highContrast(activity)?before:target),"stable messaging body");
            Object editor=new Object();
            content.mExpandedRemoteInput=editor;
            binding.update();
            restored("editor owns line");
            lab.check(content.mExpandedRemoteInput==editor && button.performClick() && hits==1,"reply control untouched");
            content.mExpandedRemoteInput=null;
            row.update(0);
        });
        settle();
        lab.ui(()->{
            applied("rebound entry");
            row.mEntry.mSbn.getNotification().contentView=new RemoteViews(activity.getPackageName(),1);
            binding.update();
            restored("app RemoteViews with system IDs");
            var w=new NotificationConversationTemplateViewWrapper();
            mount(w,0,1);
            TextView conversation=label(root,PERSON);
            conversation.setTextSize(12);
            track(conversation);
            w.conversationTitleView=primary;
            row.mNotificationParent=new HnExpandableNotificationRow(activity);
            row.mNotificationParent.expanded=true;
            ((FrameLayout)row.getParent()).addView(row.mNotificationParent,1,1);
        });
        settle();
        lab.ui(()->{
            applied("expanded group conversation");
            row.mNotificationParent.expanded=false;
            binding.update();
            restored("collapsed group");
            row.mNotificationParent.expanded=true;
            row.mNotificationParent.appLock=true;
        });
        update();
        lab.ui(()->restored("concealed group"));
    }

    private void mediaAndCall() {
        lab.ui(()->{
            var w=new NotificationMediaTemplateViewWrapper();
            mount(w,ON,1);
            row.mEntry.mSbn.getNotification().category=Notification.CATEGORY_TRANSPORT;
            track(w.mTitle=label(root,TITLE));
            var actions=linear(activity,false);
            w.mActions=actions;
            actions.setId(MEDIA_ACTIONS);
            root.addView(actions,MATCH,WRAP);
            action(actions);
        });
        settle();
        lab.ui(()->{
            applied("media");
            lab.check(button.getParent()==((NotificationMediaTemplateViewWrapper)wrapper).mActions
                    && button.performClick() && hits==1,"transport controls remain native");
            row.appLock=true;
            binding.update();
            restored("locked media");
            var w=new NotificationCallTemplateViewWrapper();
            mount(w,ON,2);
            w.callLayout=root;
            Notification n=row.mEntry.mSbn.getNotification();
            n.category=Notification.CATEGORY_CALL;
            n.fullScreenIntent=PendingIntent.getActivity(activity,219,new Intent(activity,activity.getClass()),
                    PendingIntent.FLAG_IMMUTABLE);
            track(w.mTitle=label(root,TITLE));
            label(root,TIMER);
            action(root);
        });
        var call=row.mEntry.mSbn.getNotification().fullScreenIntent;
        try {
            settle();
            lab.ui(()->{
                applied("call banner");
                lab.check(!BannerWindow.ordinary(row) && row.maxRadius==11
                        && row.mEntry.mSbn.getNotification().fullScreenIntent==call
                        && button.performClick() && hits==1,"full screen and answer action retained");
                row.mOnKeyguard=true;
                binding.update();
                restored("locked call");
            });
        } finally { call.cancel(); }
    }
    private void heads() {
        lab.ui(()->{
            var w=new NotificationCompactHeadsUpTemplateViewWrapper();
            mount(w,0,2);
            track(w.mTitle=label(root,TITLE));
        });
        settle();
        lab.ui(()->{
            applied("compact heads-up");
            row.animatingAway=true;
            binding.update();
            restored("heads-up animating");
            var w=new NotificationCompactMessagingTemplateViewWrapper();
            mount(w,0,2);
            track(label(root,TITLE));
            w.titleView=primary;
            w.subText=label(root,CAPTION);
        });
        settle();
        lab.ui(()->{
            applied("compact message");
            content.mHeadsUpRemoteInput=new Object();
            binding.update();
            restored("heads-up reply");
        });
    }
    private void persistent() {
        lab.ui(()->{
            var w=new NotificationTemplateViewWrapper();
            mount(w,ON,0);
            track(w.mTitle=label(root,TITLE));
        });
        settle();
        lab.ui(()->{
            applied("persistent");
            lab.check(!NoticeRow.eligible(row,NoticeRow.current(row)),"ongoing is not dismissible");
            row.mEntry.mIsForceReinflate=true;
            binding.update();
            restored("reinflate");
            var w=new NotificationProgressTemplateViewWrapper();
            mount(w,LIVE,1);
            track(w.mTitle=label(root,TITLE));
            progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);
            w.mProgressBar=progress;
            progress.setId(android.R.id.progress);
            progress.setProgress(37);
            root.addView(progress,MATCH,dp(activity,8));
        });
        settle();
        lab.ui(()->{
            applied("promoted ongoing");
            lab.check(!NoticeRow.eligible(row,NoticeRow.current(row))
                    && progress.getPaddingStart()==(highContrast(activity)?0:dp(activity,12)) && progress.getProgress()==37,"track and flags");
            progress.setProgress(68);
            binding.update();
            lab.check(progress.getProgress()==68 && progress.getMax()==100,"native progress updates");
            row.mEntry.mRemoteEditImeVisible=true;
            binding.update();
            lab.check(progress.getPaddingStart()==0 && progress.getProgress()==68,"restore progress");
            restored("IME visible");
            var w=new NotificationBigPictureTemplateViewWrapper();
            mount(w,0,1);
            photo=w.mImageView=new ImageView(activity);
            photo.setId(PICTURE);
            root.addView(photo,MATCH,dp(activity,96));
        });
        settle();
        lab.ui(()->{
            lab.check(photo.getClipToOutline()!=highContrast(activity),"large picture or high contrast fallback");
            wrapper.mImageView=null;
            binding.update();
            lab.check(!photo.getClipToOutline(),"large picture unbound");
        });
    }
    private void summary() {
        lab.ui(()->{
            var w=new NotificationHeaderViewWrapper();
            mount(w,Notification.FLAG_GROUP_SUMMARY,0);
            row.removeView(content);
            content.removeView(root);
            var children=row.mChildrenContainer=new HnNotificationChildrenContainer(activity);
            row.expanded=children.mChildrenExpanded=true;
            children.mContainingNotification=row;
            children.mCollapsedHeaderMargin=dp(activity,60);
            children.mGroupHeader=children.mCurrentHeader=root;
            children.mGroupHeaderWrapper=w;
            root.setId(HEADER);
            children.addView(root);
            row.addView(children,MATCH,WRAP);
            track(label(root,APP));
            w.mAppNameText=primary;
            w.mHeaderText=label(root,CAPTION);
        });
        settle();
        lab.ui(()->{
            applied("summary label");
            row.mChildrenContainer.mCurrentHeader=null;
            binding.update();
            restored("summary replacement");
            var children=row.mChildrenContainer;
            row.expanded=children.mChildrenExpanded=false;
            children.mCurrentHeader=children.hnGroupCollapsedIcons=root;
            root.setId(COLUMN);
            var w=new HnGroupExpandAndTimeWrapper();
            children.hnGroupExpandAndTimeWrapper=w;
            w.mRow=row;
            var expand=new FrameLayout(activity);
            children.hnGroupExpandAndTime=w.mView=expand;
            expand.setId(EXPAND);
            expand.setOnClickListener(v -> hits++);
            track(label(expand,TIME));
            primary.setTextSize(12);
            before=primary.getTextSize();
            children.addView(expand);
        });
        settle();
        lab.ui(()->{
            String features=primary.getFontFeatureSettings();
            boolean expected=highContrast(activity) ? features==null : features!=null && features.contains("tnum");
            lab.check(primary.getTextSize()==before && expected
                    && row.mChildrenContainer.hnGroupExpandAndTime.performClick() && hits==1,"collapsed time and expand");
            row.mChildrenContainer.mUserLocked=true;
            binding.update();
            lab.check(primary.getFontFeatureSettings()==null,"collapsed clock handed back");
            binding.close();
        });
    }

    void run() {
        message();
        mediaAndCall();
        heads();
        persistent();
        summary();
    }
}
