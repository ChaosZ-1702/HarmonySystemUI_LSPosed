package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.app.Notification;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import com.hihonor.systemui.dynamicserver.view.DynamicCardView;
import com.hihonor.systemui.dynamicserver.view.dynamiccapsule.*;
import com.hihonor.systemui.dynamicserver.view.statuscapsule.*;
import io.github.chaosz.harmonysystemui.core.Notices;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Synthetic H entrypoints. Text and clock rendering, sizing, animations and trees are real Android. */
@SuppressWarnings("deprecation")
final class LiveLab {
    private final Activity activity;
    private final LabRunner lab;
    private LinearLayout page;
    private DynamicCardView card;
    private HnStatusCapsuleSet colors;
    private HnDynamicCapsuleSetLayout ordinary;
    private HnStatusCapsule status;
    private HnDynamicCapsuleLayout live;
    private TextView title, end, right, clock;
    private LiveCard binding;
    private LiveCapsule pinned, neutral;
    private int taps;
    private float old;
    private HnExpandableNotificationRow source;

    LiveLab(Activity a,LabRunner l) { activity=a; lab=l; }

    private void mount() {
        page=linear(activity,true);
        source=new HnExpandableNotificationRow(activity);
        source.update(RichNoticeLab.LIVE);
        card=new DynamicCardView(activity);
        card.mDynamicCardRecord.sbn=source.mEntry.mSbn;
        card.mRemoteView.setId(NoticeTemplate.ROOT);
        title=RichNoticeLab.label((ViewGroup)card.mRemoteView,NoticeTemplate.TITLE);
        old=title.getTextSize();
        page.addView(card,MATCH,dp(activity,100));
        colors=new HnStatusCapsuleSet(activity);
        ordinary=new HnDynamicCapsuleSetLayout(activity);
        page.addView(colors,dp(activity,138),dp(activity,28));
        page.addView(ordinary,dp(activity,142),dp(activity,28));
        status=colors.mCurrentShowCapsule;
        live=ordinary.current;
        end=status.mEndCapsuleTextView.mCurrentTextView;
        right=live.mRightTextView;
        clock=live.mRightClock.mClockMmss;
        for (TextView t:new TextView[]{end,right,clock}) {
            t.setText("03:12");
            t.setGravity(Gravity.CENTER);
            t.setTextSize(16);
            t.setIncludeFontPadding(false);
        }
        for (View v:new View[]{card,status,live}) v.setOnClickListener(view -> taps++);
        binding=new LiveCard(card);
        pinned=new LiveCapsule(status);
        neutral=new LiveCapsule(live);
        activity.addContentView(page,new FrameLayout.LayoutParams(dp(activity,280),WRAP,Gravity.CENTER));
    }
    private void update() {
        binding.update();
        pinned.update();
        neutral.update();
    }
    private void settle() {
        lab.frames();
        lab.ui(this::update);
        lab.frames();
        lab.ui(this::update);
    }
    private void scale(TextView t,String scene) {
        if (highContrast(activity)) {
            lab.check(t.getScaleX()==1 && t.getScaleY()==1,scene+" preserves high contrast");
            return;
        }
        float px=14*t.getResources().getDisplayMetrics().density;
        lab.check(Math.abs(t.getScaleX()*t.getTextSize()-px)<.1f && t.getScaleX()==t.getScaleY(),
                scene+" actual "+t.getScaleX()+"@"+t.getTextSize()+" target "+px);
    }
    private void applied() {
        if (highContrast(activity)) restored("high contrast keeps original live card and captions");
        else lab.check(card.maxRadius==dp(activity,Notices.RADIUS) && title.getPaddingStart()==dp(activity,12)
                && title.getTextSize()>old && card.mRemoteView.getParent()==card.mGoogleCardLayout,
                "promoted card, original tree "+card.maxRadius+"/"+title.getTextSize()+"/"+title.getPaddingStart());
        scale(end,"status capsule");
        scale(right,"dynamic capsule");
        lab.check(live.getWidth()==dp(activity,142) && status.getWidth()==dp(activity,138)
                && status.getHeight()==dp(activity,28) && live.getHeight()==status.getHeight(),
                "physical occupancy always native");
    }
    private void restored(String scene) {
        lab.check(card.maxRadius==14 && title.getTextSize()==old && title.getPaddingStart()==0
                && end.getScaleX()==1 && end.getScaleY()==1 && right.getScaleX()==1 && right.getScaleY()==1
                && clock.getScaleX()==1 && clock.getScaleY()==1,scene);
    }
    private void remove() { ((ViewGroup)page.getParent()).removeView(page); }

    void run() {
        lab.ui(this::mount);
        settle();
        lab.ui(()->{
            applied();
            for (int i=0;i<120;i++) update();
            lab.check(!page.isLayoutRequested(),"stable live layout");
            lab.check(card.performClick() && status.performClick() && live.performClick() && taps==3,"native click count");
            card.keyguard=true;
            colors.mIsCapsuleHidedByUser=true;
            live.mIsControlCapsule=true;
            update();
            restored("lock and hidden or control capsule");
            card.keyguard=false;
            colors.mIsCapsuleHidedByUser=false;
            live.mIsControlCapsule=false;
            live.mUserId=status.mUserId=card.mDynamicCardRecord.userId=10;
        });
        settle();
        lab.ui(()->{
            restored("other user");
            live.mUserId=status.mUserId=card.mDynamicCardRecord.userId=0;
            card.mDynamicCardRecord.sbn.getNotification().bigContentView=new RemoteViews(activity.getPackageName(),1);
            status.mEndTextChangeAnimDoing=true;
            ordinary.mIsCapsuleStretchAnim=true;
        });
        settle();
        lab.ui(()->{
            restored("custom RemoteViews and animators");
            status.mEndTextChangeAnimDoing=false;
            ordinary.mIsCapsuleStretchAnim=false;
            source.update(RichNoticeLab.LIVE);
            card.mDynamicCardRecord.sbn=source.mEntry.mSbn;
        });
        settle();
        lab.ui(()->{
            applied();
            card.mDynamicCardRecord.sbn.getNotification().visibility=Notification.VISIBILITY_SECRET;
            live.mRightClock.setVisibility(View.VISIBLE);
            right.setVisibility(View.GONE);
            colors.mCurrentShowCapsule=null;
        });
        settle();
        lab.ui(()->{
            scale(clock,"clock");
            lab.check(right.getScaleX()==1 && end.getScaleX()==1 && card.maxRadius==14,"previous labels and secret released");
            live.mRightClock.mIsMmssFormat=false;
            card.mDynamicCardRecord.sbn.getNotification().visibility=Notification.VISIBILITY_PUBLIC;
            card.mDynamicCardRecord.is2x2Card=true;
            update();
            restored("other clock and different card type");
            colors.mCurrentShowCapsule=status;
            live.mRightClock.setVisibility(View.GONE);
            right.setVisibility(View.VISIBLE);
            card.mDynamicCardRecord.is2x2Card=false;
        });
        settle();
        lab.ui(()->{
            applied();
            card.maxRadius=69;
            end.setScaleX(.4f);
            pinned.close();
            neutral.close();
            binding.close();
            lab.check(card.maxRadius==69 && end.getScaleX()==.4f && end.getScaleY()==1
                    && right.getScaleX()==1 && title.getTextSize()==old,"later system edits win");
            remove();
        });
    }

    void framework(FrameworkLab hook) {
        lab.ui(this::mount);
        lab.frames();
        lab.ui(()->{
            hook.invokeWith(card,"onAttachedToWindow",args -> null);
            hook.invokeWith(status,"onAttachedToWindow",args -> null);
            for (int i=0;i<5;i++)
                hook.invokeWith(live,"onLayout",args -> null,false,0,0,live.getWidth(),live.getHeight());
            page.invalidate();
        });
        lab.frames();
        lab.ui(page::invalidate);
        lab.frames();
        lab.ui(()->{
            applied();
            remove();
        });
        lab.frames();
        lab.ui(()->restored("framework detach releases each presentation"));
    }
}
