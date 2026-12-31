package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.app.Notification;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import com.android.systemui.statusbar.notification.row.NotificationContentView;
import com.android.systemui.statusbar.notification.row.wrapper.*;
import io.github.chaosz.harmonysystemui.core.NoticeMetrics;
import static io.github.chaosz.harmonysystemui.host.NoticeTemplate.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Actual Android measurement and rollback, synthetic template wrapper identities. */
final class TemplateLab {
    private final Activity activity;
    private final LabRunner lab;
    private HnExpandableNotificationRow row;
    private NoticeRow binding;
    private NotificationContentView content;
    private LinearLayout template;
    private NotificationTemplateViewWrapper view;
    private TextView title, sub, text, big;
    private ImageView image;
    private float original, target;

    TemplateLab(Activity a,LabRunner l) { activity=a; lab=l; }
    private TextView label(int id, String s) {
        var t=new TextView(activity);
        t.setId(id);
        t.setTextSize(NoticeMetrics.HOST_TEXT);
        t.setText(s);
        t.setIncludeFontPadding(false);
        template.addView(t,MATCH,WRAP);
        return t;
    }
    private void show(NotificationTemplateViewWrapper w) {
        view=w;
        content.mShownWrapper=content.current=w;
        w.mRow=row;
        w.mView=template;
        w.mTitle=title;
        w.mText=text;
        w.mRightIcon=image;
        w.mHnTitle=sub;
        if (w instanceof NotificationBigTextTemplateViewWrapper v) v.mBigtext=big;
    }
    private void populate(HnExpandableNotificationRow targetRow) {
        row=targetRow;
        content=new NotificationContentView(activity);
        row.mPrivateLayout=content;
        content.mContainingNotification=row;
        content.mNotificationEntry=row.mEntry;
        template=linear(activity,true);
        template.setId(ROOT);
        content.mContractedChild=template;
        content.addView(template,MATCH,WRAP);
        title=label(TITLE,"Title");
        title.setTypeface(Typeface.create("sans-serif-medium",0));
        row.addView(content,MATCH,WRAP);
    }

    static TextView compact(Activity activity, LabRunner lab, HnExpandableNotificationRow row, int i) {
        var card=new TemplateLab(activity,lab);
        card.populate(row);
        card.title.setText("Example "+i);
        card.text=card.label(BODY,"Short body");
        pad(card.template,18,4);
        card.show(new NotificationTemplateViewWrapper());
        return card.text;
    }

    private void create() {
        populate(new HnExpandableNotificationRow(activity));
        sub=label(SECOND,"Subtitle");
        text=label(BODY,"Short body");
        big=label(BIG,"Additional line");
        image=new ImageView(activity);
        image.setId(IMAGE);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setImageDrawable(new android.graphics.drawable.ColorDrawable(0xff123456));
        int size=dp(activity,NoticeMetrics.HOST_THUMB);
        template.addView(image,size,size);
        show(new NotificationTemplateViewWrapper());
        var page=new FrameLayout(activity);
        page.addView(row,new FrameLayout.LayoutParams(dp(activity,272),WRAP,Gravity.CENTER));
        activity.setContentView(page);
        binding=new NoticeRow(row);
        original=text.getTextSize();
        target=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,14,activity.getResources().getDisplayMetrics());
    }

    private void update() { lab.ui(binding::update); lab.frames(); }
    private void restored(String scene) {
        lab.check(title.getTextSize()==original && sub.getTextSize()==original && text.getTextSize()==original
                && big.getTextSize()==original && image.getScaleX()==1 && image.getScaleY()==1
                && !image.getClipToOutline(),scene);
    }
    private void changed(boolean expanded) {
        lab.check(title.getTextSize()==target && sub.getTextSize()==target && text.getTextSize()==target,
                "readable stock template "+title.getTextSize()+"/"+sub.getTextSize()+"/"+text.getTextSize());
        lab.check(big.getTextSize()==(expanded ? target : original),"big template only");
        lab.check(Math.round(image.getScaleX()*image.getWidth())==dp(activity,28)
                && image.getScaleX()==image.getScaleY() && image.getClipToOutline(),"right thumbnail");
    }

    void run() {
        lab.ui(this::create);
        lab.frames();
        update();
        update();
        if (highContrast(activity)) {
            lab.ui(()->{
                restored("honor high contrast and platform caption sizes");
                show(new NotificationBigTextTemplateViewWrapper());
                binding.update();
                restored("high contrast while changing wrappers");
                binding.close();
            });
            return;
        }
        lab.ui(()->{
            changed(false);
            for(int i=0;i<150;i++) binding.update();
            lab.check(!row.isLayoutRequested(),"no resize loop");
            var f=title.getTypeface();
            title.setTextSize(16);
            row.appLock=true;
            binding.update();
            lab.check(title.getTextSize()>target && title.getTypeface()==f && text.getTextSize()==original,
                    "a later system size always wins");
            title.setTextSize(NoticeMetrics.HOST_TEXT);
            row.appLock=false;
            content.mVisibleType=1;
            content.mExpandedChild=template;
            show(new NotificationBigTextTemplateViewWrapper());
        });
        lab.frames();
        update();
        update();
        lab.ui(()->{
            changed(true);
            content.mExpandedRemoteInput=new Object();
            binding.update();
            restored("no editing");
            content.mExpandedRemoteInput=null;
        });
        lab.frames();
        lab.ui(()->{
            int cases=26;
            for (int i=0;i<cases;i++) {
                switch (i) {
                    case 0 -> row.sensitive=true;
                    case 1 -> row.mOnKeyguard=true;
                    case 2 -> row.concealed=true;
                    case 3 -> row.mShowingPublic=true;
                    case 4 -> row.mEntry.mIsCustomViewNotif=true;
                    case 5 -> row.mEntry.mIsDynamicCard=true;
                    case 6 -> row.mEntry.mIsForceReinflate=true;
                    case 7 -> row.mEntry.mRemoteEditImeVisible=true;
                    case 8 -> row.mEntry.cancelled=true;
                    case 9 -> row.appLock=true;
                    case 10 -> content.mNotificationEntry=null;
                    case 11 -> content.mUserExpanding=true;
                    case 12 -> content.mHeadsUpRemoteInput=new Object();
                    case 13 -> content.mAnimationStartVisibleType=0;
                    case 14 -> content.current=null;
                    case 15 -> content.mVisibleType=2;
                    case 16 -> view.mRow=null;
                    case 17 -> show(new NotificationDecoratedCustomViewWrapper());
                    case 18 -> template.setId(View.NO_ID);
                    case 19 -> row.mEntry.mSbn.getNotification().category=Notification.CATEGORY_CALL;
                    case 20 -> row.mEntry.mSbn.getNotification().category=Notification.CATEGORY_TRANSPORT;
                    case 21 -> row.mEntry.mSbn.getNotification().contentView=
                            new RemoteViews(activity.getPackageName(),android.R.layout.simple_list_item_1);
                    case 22 -> row.launching=true;
                    case 23 -> row.mHideSensitiveForIntrinsicHeight=true;
                    case 24 -> row.mEntry.mSbn.getNotification().flags=Notification.FLAG_PROMOTED_ONGOING;
                    case 25 -> row.mRemoved=true;
                }
                binding.update();
                restored("private/ambiguous branch "+i);
                row.sensitive=row.mOnKeyguard=row.concealed=row.mShowingPublic=row.appLock=false;
                row.mEntry.mIsCustomViewNotif=row.mEntry.mIsDynamicCard=row.mEntry.mIsForceReinflate=false;
                row.mEntry.mRemoteEditImeVisible=row.mEntry.cancelled=content.mUserExpanding=false;
                content.mNotificationEntry=row.mEntry;
                content.mAnimationStartVisibleType=-1;
                content.mHeadsUpRemoteInput=null;
                content.mVisibleType=1;
                template.setId(ROOT);
                row.launching=row.mHideSensitiveForIntrinsicHeight=row.mRemoved=false;
                row.update(0);
                show(new NotificationProgressTemplateViewWrapper());
            }
        });
        lab.frames();
        update();
        update();
        lab.ui(()->{
            changed(false);
            title.setText("Too wide for this single line. ".repeat(8));
            title.setMaxLines(1);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            image.setScaleX(.51f);
        });
        lab.frames();
        update();
        lab.ui(()->{
            lab.check(title.getTextSize()==original && text.getTextSize()==target,"rollback truncation only");
            lab.check(image.getScaleX()==.51f && image.getScaleY()==1 && !image.getClipToOutline(),
                    "retain host transform");
            for(int i=0;i<50;i++) binding.update();
            lab.check(!row.isLayoutRequested(),"do not retry rejected size");
            image.setScaleX(1);
            binding.close();
            restored("release all");
            title.setText("Short");
            show(new NotificationBigPictureTemplateViewWrapper());
        });
        lab.frames();
        update();
        update();
        lab.ui(()->{
            changed(false);
            binding.close();
            binding.close();
            restored("detached");
            lab.check(row.hits==0,"no action dispatched");
        });
        rounding();
        platform();
    }

    private void rounding() {
        float px = Math.round(original);
        var metrics=activity.getResources().getDisplayMetrics();
        int sp=TypedValue.COMPLEX_UNIT_SP;
        float rounded=TypedValue.deriveDimension(sp,px,metrics);
        lab.ui(() -> {
            title.setTextSize(sp,rounded);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_PX,px);
            text.setTextSize(sp,NoticeMetrics.HOST_TEXT+.05f);
        });
        lab.frames();
        update();
        update();
        lab.ui(() -> {
            lab.check(title.getTextSize()==target && sub.getTextSize()==target && text.getTextSize()!=target,
                    "rounded XML caption only");
            view.mTitle=null;
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            binding.update();
            lab.check(title.getTextSizeUnit()==sp && title.getTextSize()==px && sub.getTextSize()==target,
                    "same wrapper rebound, rounded SP released");
            lab.check(image.getScaleX()==1 && image.getScaleY()==1 && !image.getClipToOutline(),
                    "semantic thumbnail released");
            sub.setClickable(true);
            binding.update();
            lab.check(sub.getTextSizeUnit()==TypedValue.COMPLEX_UNIT_PX && sub.getTextSize()==px,
                    "interactive caption released, original PX");
            binding.close();
        });
    }

    /** Apply a real AOSP template in our own window. The template ID and sizes can differ from H. */
    @SuppressWarnings("deprecation")
    private void platform() {
        View[] card=new View[1];
        TextView[] heading=new TextView[1];
        RemoteViews[] layout=new RemoteViews[1];
        LinearLayout[] line = new LinearLayout[1];
        TextView[] trailing = new TextView[1];
        var labels=new NoticeLabels();
        lab.ui(() -> {
            row=new HnExpandableNotificationRow(activity);
            layout[0]=new Notification.Builder(activity,"synthetic")
                    .setSmallIcon(android.R.drawable.ic_menu_info_details)
                    .setContentTitle("Title").setContentText("Body")
                    .createContentView();
            card[0]=layout[0].apply(activity,row);
            row.addView(card[0],MATCH,WRAP);
            heading[0]=card[0].findViewById(TITLE);
            lab.check(heading[0]!=null,"framework title available");
            // Only this test substitutes the H caption dimension.
            heading[0].setTextSize(NoticeMetrics.HOST_TEXT);
            view=new NotificationTemplateViewWrapper();
            view.mTitle=heading[0];
            activity.setContentView(row);
        });
        lab.frames();
        lab.ui(() -> {
            labels.add(card[0],view,"mTitle",TITLE,1);
            lab.check(heading[0].getParent().getClass().getName().equals("android.view.NotificationTopLineView")
                    && heading[0].getTextSize()==original,"no extra room inferred in AOSP's shared header");
            layout[0].reapply(activity,card[0]);
            lab.check(heading[0].getText().toString().equals("Title"),"native reapply");
            // Same framework TextView, now in the PTP notification_template_part_line1
            // hierarchy with the optional text_line_1 slot. No private OEM class is loaded.
            ((android.view.ViewGroup)heading[0].getParent()).removeView(heading[0]);
            row.removeAllViews();
            line[0]=linear(activity,false);
            heading[0].setTextSize(NoticeMetrics.HOST_TEXT);
            line[0].addView(heading[0],WRAP,WRAP);
            trailing[0]=new TextView(activity);
            trailing[0].setText("Additional");
            line[0].addView(trailing[0],MATCH,WRAP);
            row.addView(line[0],MATCH,WRAP);
        });
        lab.frames();
        lab.ui(() -> {
            labels.add(line[0],view,"mTitle",TITLE,1);
            lab.check(heading[0].getTextSize()==original,"no extra room when text_line_1 is visible");
            trailing[0].setVisibility(View.GONE);
        });
        lab.frames();
        lab.ui(() -> {
            labels.add(line[0],view,"mTitle",TITLE,1);
            lab.check(heading[0].getTextSize()==target,"framework title in own line");
        });
        lab.frames();
        lab.ui(() -> {
            labels.verify(view);
            lab.check(heading[0].getTextSize()==target && heading[0].getLayout().getEllipsisCount(0)==0,
                    "fits framework template after layout");
            heading[0].setTextSize(16);
            labels.verify(view);
            labels.close();
            lab.check(heading[0].getTextSize()>target && heading[0].getText().toString().equals("Title"),
                    "respect native reapply and later typography");
        });
    }
}
