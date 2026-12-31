package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

public final class PreviewHome extends ScrollView {
    private final TextView scenario, clock;
    private final boolean wide, shortWindow;
    public PreviewHome(Context c, Runnable back, Runnable select, Runnable notices, Runnable controls) {
        super(c);
        setFillViewport(true);
        var config = getResources().getConfiguration();
        shortWindow = config.screenHeightDp < 520;
        wide = config.screenWidthDp >= 592 && config.screenWidthDp > config.screenHeightDp;
        setVerticalScrollBarEnabled(false);
        LinearLayout main=linear(c,true);
        main.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(main,MATCH,WRAP);
        LinearLayout top=linear(c,false);
        top.addView(PanelUi.iconAction(c,TileGlyph.Action.CLOSE,tr(c,"返回设置","Back to settings"),0xffffffff,0x18ffffff,back));
        TextView label=text(c,tr(c,"预览  ·  示例数据","Preview  ·  Sample data"),13,0xfff0f4ff,true);
        label.setGravity(Gravity.END);
        top.addView(label,flex());
        main.addView(top,row(c,shortWindow ? 2 : 12));
        LinearLayout timeArea = main, choices = main;
        if (wide) {
            var columns = linear(c,false);
            timeArea = linear(c,true);
            choices = linear(c,true);
            columns.addView(timeArea,flex());
            columns.addView(choices,PanelUi.weight(c,22,WRAP));
            main.addView(columns, new LinearLayout.LayoutParams(MATCH,WRAP,1));
        } else main.addView(new View(c),new LinearLayout.LayoutParams(1,0,1));
        clock=text(c,"10:08",!wide && shortWindow ? 42 : PanelUi.reflow(c)?50:72,0xffffffff,false);
        clock.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));
        clock.setFontFeatureSettings("'tnum'");
        clock.setGravity(Gravity.CENTER);
        clock.setMaxLines(1);
        clock.setTextDirection(TEXT_DIRECTION_LTR);
        timeArea.addView(clock,row(c,shortWindow||wide?0:12));
        TextView hint=text(c,tr(c,"左侧下拉通知，右侧下拉控制中心","Pull down on the left for notifications\nor on the right for controls"),15,0xfff4f8ff,false);
        hint.setGravity(Gravity.CENTER);
        timeArea.addView(hint,row(c,5));
        if (!wide) main.addView(new View(c),new LinearLayout.LayoutParams(1,0,3));
        scenario=buttonLabel(c,"",select,true);
        choices.addView(scenario,row(c,wide?0:shortWindow?8:22));
        LinearLayout actions=linear(c,wide || PanelUi.reflow(c));
        View a=buttonLabel(c,tr(c,"通知中心","Notifications"),notices,false);
        View b=buttonLabel(c,tr(c,"控制中心","Controls"),controls,false);
        if (wide || PanelUi.reflow(c)) {
            actions.addView(a,row(c,0));
            actions.addView(b,row(c,8));
        } else {
            actions.addView(a,flex()); actions.addView(b,PanelUi.weight(c,10,WRAP));
        }
        choices.addView(actions,row(c,11));
    }

    private TextView buttonLabel(Context c,String title,Runnable go,boolean light) {
        TextView t=text(c,title,light?14:16,light?0xffffffff:0xff112b64,true);
        t.setGravity(Gravity.CENTER);
        t.setMinimumHeight(dp(c,light?48:56));
        t.setBackground(button(c,light?0x590d2058:0xeaffffff,30));
        pad(t,11,11);
        clickable(t,v -> go.run());
        return t;
    }

    public void minute(String sample) {
        if (!sample.contentEquals(clock.getText())) clock.setText(sample);
    }

    public void scenario(String name) {
        Context c=getContext();
        scenario.setText(tr(c,"切换场景  ·  ","Scenario  ·  ")+name);
    }

    @Override protected void onMeasure(int width,int height) {
        int w=MeasureSpec.getSize(width);
        int pad=Math.max(dp(getContext(),20),(w-dp(getContext(),wide?658:420))/2);
        if(getPaddingLeft()!=pad) setPadding(pad,0,pad,dp(getContext(),shortWindow||wide?10:32));
        super.onMeasure(width,height);
    }
}
