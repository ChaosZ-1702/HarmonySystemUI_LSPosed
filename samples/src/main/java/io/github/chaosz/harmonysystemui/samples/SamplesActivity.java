package io.github.chaosz.harmonysystemui.samples;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.function.Supplier;
import static android.view.ViewGroup.LayoutParams.*;
import static io.github.chaosz.harmonysystemui.samples.SampleSet.*;

/** Manual on-device checks are an explicit opt-in, separate from the module and its switches. */
public final class SamplesActivity extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ArrayList<Button> buttons=new ArrayList<>();
    private final SharedPreferences.OnSharedPreferenceChangeListener observer=(p,k) -> schedule();
    private final Runnable read=this::read;
    private SampleSet samples;
    private LinearLayout content;
    private TextView counts,report,rule;
    private Button permission,later;
    private boolean dark,active,busy;
    private boolean waiting;
    private final Runnable delayed=() -> {
        cancelDelay();
        if (!isDestroyed()) submit(samples::update);
    };
    private int ink,muted,accent,surface;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        samples=new SampleSet(this);
        dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        ink=dark?0xffeff6fa:0xff142632;
        muted=dark?0xffbed0d9:0xff485e6a;
        accent=dark?0xff94efe0:0xff075966;
        surface=dark?0xff1c3039:0xffffffff;
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(dark?0xff0b1d24:0xfff0f5f7);
        content=line(true);
        scroll.addView(content,new ScrollView.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        scroll.setOnApplyWindowInsetsListener((v,w) -> {
            var safe=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            int margin=dp(20)+Math.max(0,(getResources().getDisplayMetrics().widthPixels-dp(620))/2);
            v.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            content.setPadding(margin,dp(24),margin,dp(28));
            return w;
        });
        label(t("通知样例","Notification samples"),29,ink,true,0);
        label(t("只发送本应用的测试卡片，约 5 分钟后过期。回复只计次数，测试时请使用虚构文字。",
                "Only this app’s samples are posted. They expire in about five minutes. Replies count once. Use made-up text."),14,muted,false,6);
        permission=button(content,t("开启通知权限","Allow notifications"),this::grant);
        counts=label("",16,ink,true,18);
        report=label("",14,muted,false,4);
        report.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        button(content,t("清除样例并重置计数","Clear samples and counters"),() -> submit(() -> samples.post(0)));
        label(t("发送一组新样例","New sample set"),18,ink,true,22);
        label(t("每次替换上一组。分组按钮的数字只计算子项。","Replaces the previous set. Group counts exclude the summary."),14,muted,false,4);
        var row=section();
        button(row,t("普通单条","One"),() -> post(1));
        button(row,t("两组共 12 条","Two groups × 6"),() -> post(LAST));
        var groups=section();
        for(int n:new int[]{23,24,25}) button(groups,t("分组 ","Group ")+n,() -> post(n));
        var single=section();
        button(single,t("消息与回复","Direct reply"),() -> post(CHAT));
        button(single,t("请求横幅","Request a banner"),() -> post(BANNER));
        label(t("更新与回执","Updates and receipts"),18,ink,true,21);
        label(t("可更新普通单条、消息和两组样例。媒体与来电按钮只计次，横幅和锁屏显示由系统决定。",
                "Update the single note, direct reply or two groups. Media and call buttons only count. The system controls banners and lock-screen visibility."),14,muted,false,4);
        button(content,t("更新现有卡片","Update existing cards"),() -> submit(samples::update));
        later=button(content,t("5 秒后更新","Update in 5 seconds"),this::toggleDelay);
        button(content,t("刷新计数","Refresh counters"),this::read);
        rule=label("",13,muted,false,12);
        button(content,t("通知类别设置","Notification settings"),this::openSettings);
        setContentView(scroll);
    }

    private void post(int n) { submit(() -> samples.post(n)); }
    private String t(String cn,String en) { return samples.text(cn,en); }
    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private LinearLayout line(boolean vertical) {
        var group=new LinearLayout(this);
        group.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        return group;
    }
    private LinearLayout section() {
        var group=line(false);
        content.addView(group,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        return group;
    }
    private TextView label(String s,int sp,int color,boolean bold,int margin) {
        TextView v=new TextView(this);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(color);
        if(bold) v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        if(sp>=18) v.setAccessibilityHeading(true);
        var lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
        lp.topMargin=dp(margin);
        content.addView(v,lp);
        return v;
    }
    private Button button(LinearLayout group,String s,Runnable action) {
        Button v=new Button(this);
        v.setAllCaps(false);
        v.setSingleLine(false);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(15);
        v.setText(s);
        v.setTextColor(accent);
        var shape=new GradientDrawable();
        shape.setColor(surface);
        shape.setCornerRadius(dp(17));
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2631a49b),shape,null));
        v.setElevation(0);
        v.setStateListAnimator(null);
        v.setMinimumHeight(dp(50));
        v.setPadding(dp(6),dp(10),dp(6),dp(10));
        v.setOnClickListener(ignored -> action.run());
        var lp=group==content?new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT)
                :new LinearLayout.LayoutParams(0,WRAP_CONTENT,1);
        if(group!=content && group.getChildCount()>0) lp.setMarginStart(dp(8));
        lp.topMargin=dp(9);
        group.addView(v,lp);
        buttons.add(v);
        return v;
    }

    private void grant() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},1);
        else openSettings();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        if (code!=1) return;
        if (!samples.allowed()) {
            report.setText(t("权限未开启。可以在系统设置里更改。","Notifications are off. Check system settings."));
            permission.setText(t("打开系统设置","Open settings"));
            permission.setOnClickListener(v -> openSettings());
        } else {
            report.setText(t("选择一组样例开始。","Choose a sample set."));
        }
        schedule();
    }

    private void openSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
        } catch (android.content.ActivityNotFoundException missing) {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:"+getPackageName()))); }
            catch (android.content.ActivityNotFoundException e) {
                report.setText(t("请在系统设置中查看通知权限。","Check notifications in device settings."));
            }
        }
    }

    private void submit(Supplier<Result> job) {
        if(busy) return;
        cancelDelay();
        busy=true;
        for (Button button:buttons) button.setEnabled(false);
        report.setText(t("等待系统处理…","Waiting for the system…"));
        WORKER.execute(() -> {
            Result result;
            try { result=job.get(); }
            catch(SecurityException denied) { result=Result.DENIED; }
            catch(RuntimeException error) { result=Result.REJECTED; }
            Result value=result;
            ui.post(() -> finishBatch(value));
        });
    }

    private void toggleDelay() {
        if (waiting) {
            cancelDelay();
            report.setText(t("更新已取消。","Update cancelled."));
            return;
        }
        waiting=true;
        later.setText(t("取消更新","Cancel update"));
        report.setText(t("5 秒后更新。现在可以下拉并打开回复框。","Updating in 5 seconds. Pull down and open the reply field."));
        ui.postDelayed(delayed,5000);
    }

    private void cancelDelay() {
        if (!waiting) return;
        waiting=false;
        ui.removeCallbacks(delayed);
        later.setText(t("5 秒后更新","Update in 5 seconds"));
    }

    @Override protected void onDestroy() {
        cancelDelay();
        super.onDestroy();
    }

    private void finishBatch(Result result) {
        if(isDestroyed()) return;
        busy=false;
        for (Button button:buttons) button.setEnabled(true);
        report.setText(switch(result) {
            case SUBMITTED -> t("系统已接收。请下拉查看实际显示。","Accepted by Android. Pull down to check the result.");
            case CLEARED -> t("已请求清除本应用的样例。","Requested removal of this app’s samples.");
            case DENIED -> t("通知权限未开启。","Notifications are disabled.");
            case CHANNEL_OFF -> t("此通知类别已关闭，请在系统设置中查看。","This notification channel is disabled in system settings.");
            case NOTHING -> t("没有可更新的样例。","No active cards to update.");
            case REJECTED -> t("部分请求未完成，请刷新计数。","Some requests failed. Refresh the count.");
        });
        schedule();
    }

    @Override protected void onResume() {
        super.onResume();
        active=true;
        state(this).registerOnSharedPreferenceChangeListener(observer);
        read();
    }
    @Override protected void onPause() {
        active=false;
        ui.removeCallbacks(read);
        state(this).unregisterOnSharedPreferenceChangeListener(observer);
        super.onPause();
    }
    private void schedule() {
        ui.removeCallbacks(read);
        if(active) ui.postDelayed(read,550);
    }
    private void read() {
        if (!active) return;
        boolean enabled=samples.allowed();
        permission.setVisibility(enabled?View.GONE:View.VISIBLE);
        var prefs=state(this);
        int taps=prefs.getInt(Receipt.TAP,0), replies=prefs.getInt(Receipt.REPLY,0),
                removed=prefs.getInt(Receipt.REMOVE,0), actions=prefs.getInt(Receipt.ACTION,0);
        try {
            var list=samples.active();
            String title=t("系统中有 ","Active  ")+list.size()+t(" 条","");
            long summaries=list.values().stream().filter(s -> (s.getNotification().flags
                    &android.app.Notification.FLAG_GROUP_SUMMARY)!=0).count();
            if(summaries>0) title+=t("（含 "," (incl. ")+summaries+t(" 条摘要）",summaries==1?" summary)":" summaries)");
            counts.setText(title);
        } catch (RuntimeException unavailable) {
            counts.setText(t("系统计数暂不可用","Active count unavailable"));
        }
        String detail=t("点按 ","Taps ")+taps+"  ·  "+t("回复 ","Replies ")+replies
                +"  ·  "+t("按钮 ","Buttons ")+actions+"  ·  "+t("移除 ","Removed ")+removed;
        rule.setText(detail);
        if (report.length()==0) report.setText(enabled?t("选择一组样例开始。","Choose a sample set.")
                :t("请先允许本应用发送通知。","Allow this app to send notifications first."));
    }
}
