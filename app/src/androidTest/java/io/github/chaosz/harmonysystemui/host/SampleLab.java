package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.OrderActivity;
import io.github.chaosz.harmonysystemui.PreviewActivity;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.PanelRules.Page;
import io.github.chaosz.harmonysystemui.ui.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.tr;
import java.util.function.Predicate;

/** Exercise actual application window startup and child touch ownership on the AOSP emulator. */
final class SampleLab {
    final LabRunner lab;
    Activity screen;
    PanelDeck deck;
    ControlPane controls;
    SeekBar light;
    SampleLab(LabRunner lab) { this.lab=lab; }

    void launch(Class<?> type) {
        screen=lab.launch(type);
        lab.frames();
    }

    static View find(View root,Predicate<View> match) {
        if(match.test(root)) return root;
        if(root instanceof ViewGroup group)
            for(int i=0;i<group.getChildCount();i++) {
                View v=find(group.getChildAt(i),match);
                if(v!=null) return v;
            }
        return null;
    }

    View findType(Class<?> type) { return find(screen.getWindow().getDecorView(),type::isInstance); }
    View label(View root,String cn,String en) {
        String s=tr(screen,cn,en);
        View item=find(root,v -> v.isShown() && v instanceof TextView t && s.contentEquals(t.getText()));
        if(item==null) throw new AssertionError("Missing "+en);
        return item;
    }
    View desc(View root,String description) {
        View item=find(root,v -> v.isShown() && v.getContentDescription()!=null && description.contentEquals(v.getContentDescription()));
        if(item==null) throw new AssertionError("No control "+description);
        return item;
    }
    void drag(View v,float from,float to) {
        long time=SystemClock.uptimeMillis();
        int y=v.getHeight()/2;
        lab.check(y>0 && v.getWidth()>0,"measured slider");
        for(int i=0;i<6;i++) {
            MotionEvent e=MotionEvent.obtain(time,time+24L*i,i==0?MotionEvent.ACTION_DOWN:
                    i==5?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE,(from+(to-from)*i/5)*v.getWidth(),y,0);
            v.dispatchTouchEvent(e);
            e.recycle();
        }
    }

    boolean contains(View root,String cn,String en) {
        String value=tr(screen,cn,en);
        return find(root,v -> v instanceof TextView t && t.getText().toString().contains(value))!=null;
    }

    void notifications() {
        var n=(NoticePane)findType(NoticePane.class);
        lab.ui(() -> label(n,"回复","Reply").performClick());
        lab.frames();
        lab.ui(() -> {
            var editor=(android.widget.EditText)findType(android.widget.EditText.class);
            lab.check(editor!=null && editor.hasFocus(),"sample input focused");
            editor.setText("Synthetic");
            editor.setSelection(3);
            label(n,"模拟收到新消息","Simulate new message").performClick();
            lab.check(editor.hasFocus() && editor.getSelectionStart()==3 && editor.length()==9,
                    "revision retains draft");
            label(n,"模拟发送","Simulate send").performClick();
            lab.check(!n.inDetail() && contains(n,"已模拟回复","Reply simulated"),"reply receipt");
            lab.check(findType(android.widget.EditText.class)==null && editor.length()==0,"no retained editor");
        });
        lab.frames();
        lab.ui(() -> {
            View first=find(n,v -> v instanceof PanelDeck.HorizontalOwner);
            boolean rtl=first.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
            drag(first,rtl?.23f:.77f,rtl?.42f:.58f);
        });
        lab.frames();
        lab.ui(() -> desc(n,tr(screen,"清除通知","Clear notification")).performClick());
        lab.frames();
        lab.ui(() -> {
            lab.check(!contains(n,"林溪","Lin") && contains(n,"撤销","Undo"),"swipe menu clear");
            label(n,"已移除 1 条    ·    撤销","1 removed    ·    Undo").performClick();
            lab.check(contains(n,"林溪","Lin"),"undo restores reply");
            desc(n,tr(screen,"通知示例","Notification samples")).performClick();
            label(n,"锁屏、应用锁与工作资料","Lock screen, app and work locks").performClick();
            n.locked(true);
            lab.check(contains(n,"工作资料已锁定","Work profile locked") && contains(n,"应用已锁定","App locked"),
                    "profile and app redacted");
            lab.check(!contains(n,"林溪","Lin") && !contains(n,"周末出行","Weekend travel")
                    && !contains(n,"图库","Gallery") && !contains(n,"正在传输","Transferring"),
                    "redacted views exclude private and secret content");
            lab.check(contains(n,"多云转晴","Partly cloudy"),"public sample retained");
            n.locked(false);
            desc(n,tr(screen,"通知示例","Notification samples")).performClick();
            label(n,"切换示例用户","Switch sample user").performClick();
            lab.check(contains(n,"云朵","Yun") && !contains(n,"林溪","Lin"),"user switch");
            desc(n,tr(screen,"通知示例","Notification samples")).performClick();
            label(n,"同一组 · 25","One group · 25").performClick();
            lab.check(contains(n,"日程提醒 3","Reminder 3")&&!contains(n,"日程提醒 4","Reminder 4"),"collapsed three");
            desc(n,tr(screen,"展开分组","Expand group")).performClick();
            lab.check(contains(n,"日程提醒 24","Reminder 24")&&!contains(n,"日程提醒 25","Reminder 25"),"24 in slice");
            label(n,"其余 1 条","Next 1 item").performClick();
            lab.check(contains(n,"日程提醒 25","Reminder 25")&&!contains(n,"日程提醒 24","Reminder 24"),"25th accessible");
            desc(n,tr(screen,"清除可移除的通知","Clear dismissible notifications")).performClick();
            lab.check(contains(n,"暂无通知","No notifications"),"clear group all pages");
            label(n,"已移除 25 条    ·    撤销","25 removed    ·    Undo").performClick();
            n.activeSample();
            desc(n,tr(screen,"清除可移除的通知","Clear dismissible notifications")).performClick();
            lab.check(contains(n,"来电","Incoming call") && contains(n,"小夏","Xia")
                    && contains(n,"正在传输","Transferring") && contains(n,"04:26","04:26")
                    && !contains(n,"音乐","Music") && !contains(n,"松间","In the Pines"),"clear all preserves ongoing");
            desc(n,tr(screen,"通知示例","Notification samples")).performClick();
            label(n,"播放横幅与胶囊","Play banner and capsule").performClick();
        });
        lab.frames();
        lab.ui(() -> {
            LiveBanner banner=(LiveBanner)findType(LiveBanner.class);
            lab.check(deck.current()==Page.CLOSED && banner!=null,"banner owns current sample");
            desc(banner,tr(screen,"收至状态栏","Move to status bar")).performClick();
        });
        long until = SystemClock.uptimeMillis() + 4000;
        boolean[] arrived = {false};
        do {
            lab.frames();
            lab.ui(() -> arrived[0] = findType(LiveBanner.class)==null);
        } while (!arrived[0] && SystemClock.uptimeMillis() < until);
        lab.frames();
        lab.ui(() -> {
            SampleBar bar=(SampleBar)findType(SampleBar.class);
            lab.check(findType(LiveBanner.class)==null && bar.isClickable() && bar.capsuleBounds()!=null,
                    "banner reaches capsule");
            bar.performClick();
            lab.check(deck.current()==Page.NOTICES,"capsule returns to notifications");
        });
    }

    void run() {
        launch(PreviewActivity.class);
        lab.ui(() -> {
            deck=(PanelDeck)findType(PanelDeck.class);
            controls=(ControlPane)findType(ControlPane.class);
            lab.check(deck!=null && deck.current()==Page.CLOSED,"preview starts");
            deck.show(Page.CONTROLS,false);
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(controls.isShown() && controls.getAlpha()==1f,"control panel visible");
            var track=label(controls,"松间","Pine Trail");
            ((View)track.getParent()).performClick();
            label(controls,"模拟播放控制失败","Simulate playback failure").performClick();
            lab.check(!desc(controls,tr(screen,"播放","Play")).isEnabled(),"wait for failure");
        });
        android.os.SystemClock.sleep(380);
        lab.frames();
        lab.ui(() -> {
            View play=desc(controls,tr(screen,"播放","Play"));
            lab.check(play.isEnabled() && contains(controls,"播放控制失败","Playback failed"),"failed control stays paused");
            play.performClick();
            lab.check(!desc(controls,tr(screen,"播放","Play")).isEnabled(),"play awaiting ack");
        });
        android.os.SystemClock.sleep(380);
        lab.frames();
        lab.ui(() -> {
            lab.check(desc(controls,tr(screen,"暂停","Pause")).isEnabled(),"ack changes icon");
            desc(controls,tr(screen,"下一首","Next")).performClick();
            var track=label(controls,"松间","Pine Trail");
            ((View)track.getParent()).performClick();
            label(controls,"播客","Podcast").performClick();
        });
        android.os.SystemClock.sleep(380);
        lab.frames();
        lab.ui(() -> {
            lab.check(label(controls,"旅行随记 1","Field notes 1")!=null,"stale skip dropped");
            ((View)label(controls,"旅行随记 1","Field notes 1").getParent()).performClick();
            label(controls,"音乐","Music").performClick();
        });
        lab.frames();
        lab.ui(() -> {
            var track=label(controls,"松间","Pine Trail");
            lab.check(track.getHeight()>0 && track.getWidth()>0,"media title has space");
            light=(SeekBar)desc(controls,TileGlyph.label(screen,Key.BRIGHTNESS));
            drag(light,.5f,.24f);
            lab.check(light.getProgress()!=65 && deck.current()==Page.CONTROLS,"brightness slider");
            light.performLongClick();
            lab.check(controls.inDetail(),"brightness details");
            label(controls,"切换为手动","Use manual").performClick();
            lab.check(!controls.inDetail(),"auto mode");
            label(controls,"设备与输出","Devices").performClick();
            label(controls,"蓝牙耳机","Headphones").performClick();
            SeekBar level=(SeekBar)desc(controls,TileGlyph.label(screen,Key.VOLUME));
            boolean rtl=level.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
            drag(level,rtl?.81f:.19f,rtl?.1f:.9f);
            lab.check(controls.inDetail() && level.getProgress()<=70,"headset safety");
            int old=level.getProgress();
            deck.back();
            lab.check(!controls.inDetail() && old==level.getProgress(),"cancel warning");
            drag(level,rtl?.8f:.2f,rtl?.08f:.92f);
            label(controls,"继续调高","Raise level").performClick();
            lab.check(level.getProgress()>70 && !controls.inDetail(),"sample warning confirmation");
            ((View)track.getParent()).performClick();
            label(controls,"播客","Podcast").performClick();
            lab.check(label(controls,"旅行随记 1","Field notes 1")!=null,"switch session");
            ((View)track.getParent()).performClick();
            label(controls,"结束会话","End session").performClick();
            lab.check(label(controls,"暂无媒体","No media")!=null,"no session");
            lab.check(!desc(controls,tr(screen,"播放","Play")).isEnabled(),"empty session controls disabled");
            controls.locked(true);
            lab.check(!level.isEnabled() && !light.isEnabled(),"simulated lock");
            controls.locked(false);
            deck.show(Page.NOTICES,false);
            lab.check(deck.current()==Page.NOTICES && !controls.isShown(),"switched panels");
        });
        lab.frames();
        notifications();
        lab.ui(() -> {
            deck.show(Page.CLOSED,false);
            lab.check(!deck.back(),"home has no hidden layer");
            screen.finish();
        });
        lab.frames();
        launch(OrderActivity.class);
        lab.ui(() -> {
            OrderEditor editor=(OrderEditor)findType(OrderEditor.class);
            var saved=editor.draft();
            lab.check(!editor.busy(),"draft ready");
            label(editor,"编辑大卡","Edit cards").performClick();
            lab.check(editor.editingCards(),"card editor");
            ((View)label(editor,"媒体","Media").getParent()).performClick();
            ((View)label(editor,"蓝牙","Bluetooth").getParent()).performClick();
            lab.check(!editor.draft().equals(saved),"tap exchange");
            desc(editor,tr(screen,"撤销","Undo")).performClick();
            lab.check(editor.draft().equals(saved),"undo restores");
            editor.abort();
        });
        lab.frames();
    }
}
