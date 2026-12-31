package io.github.chaosz.harmonysystemui.host;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.OrderActivity;
import io.github.chaosz.harmonysystemui.PreviewActivity;
import io.github.chaosz.harmonysystemui.core.PanelRules.Page;
import io.github.chaosz.harmonysystemui.ui.*;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Real Activity layouts, own sample text and controls only. No accessibility service or screen capture. */
final class MatrixLab {
    private final LabRunner lab;
    private final SampleLab sample;
    private int labels, actions, headings, stages, truncated;
    private final ArrayList<String> faults = new ArrayList<>();
    private Activity screen;
    private String stage;
    private View top;
    private PanelDeck deck;
    private NoticePane notices;
    private boolean ime;

    MatrixLab(Activity activity, LabRunner lab) {
        this.lab=lab;
        sample=new SampleLab(lab);
        screen=activity;
        sample.screen=screen;
    }

    private void issue(View v,String what) {
        if (faults.size()>=16) return;
        String tag=v.getClass().getSimpleName();
        if (v instanceof TextView t) {
            String s=t.getText().toString();
            tag += " " + s.substring(0,Math.min(s.length(),24));
        }
        String message=stage+" "+tag+" "+v.getWidth()+"x"+v.getHeight()+" "+what;
        if (!faults.contains(message)) faults.add(message);
    }

    private void check(View v) {
        if (v.getVisibility()!=View.VISIBLE || v.getAlpha()<=0) return;
        if (v.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS) return;
        if (v instanceof TextView t && t.getText().length()>0) {
            labels++;
            if (t.getWidth()==0 || t.getHeight()==0 || t.getLayout()==null || t.getLineCount()==0)
                issue(t,"empty bounds");
            else if (!(t instanceof EditText)) {
                int actual = t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom();
                int lines = Math.min(t.getLayout().getLineCount(), t.getLineCount());
                if (t.getLayout().getLineBottom(lines-1)>actual+2) issue(t,"cut line");
                boolean ellipsis = false;
                for (int i=0;i<lines;i++) if (t.getLayout().getEllipsisCount(i)>0) ellipsis=true;
                if (ellipsis) {
                    truncated++;
                    if (t.isClickable() || t.isAccessibilityHeading()) issue(t,"truncated control");
                }
            }
            if (t.isAccessibilityHeading()) headings++;
        }
        if (v.isClickable() && v.isEnabled() && v.isFocusable() && !(v instanceof SampleBar)) {
            actions++;
            if (v.getWidth()+2<dp(screen,48) || v.getHeight()+2<dp(screen,48)) issue(v,"touch smaller than 48dp");
            if (v instanceof TileGlyph && (v.getContentDescription()==null || v.getContentDescription().length()==0))
                issue(v,"unlabeled icon");
        }
        if (v instanceof ViewGroup parent) {
            for (int i=0;i<parent.getChildCount();i++) {
                View child=parent.getChildAt(i);
                if (child.getVisibility()==View.VISIBLE && !(parent instanceof ScrollView)
                        && child.getWidth()>0 && child.getHeight()>0 && !(parent instanceof PanelDeck)) {
                    if (child.getLeft() < -1 || child.getRight() > parent.getWidth()+1
                            || child.getTop() < -1 || child.getBottom()>parent.getHeight()+1)
                        issue(child,"outside "+parent.getClass().getSimpleName()+" "+parent.getWidth()+"x"+parent.getHeight());
                }
                check(child);
            }
        }
    }

    private void inspect(String name) {
        lab.frames();
        lab.ui(() -> {
            stage=name;
            top=screen.findViewById(android.R.id.content);
            lab.check(top.isAttachedToWindow() && top.getWidth()>0 && top.getHeight()>0,name+" attached");
            check(top);
            stages++;
        });
    }

    private void launch(Class<?> type) {
        sample.launch(type);
        screen=sample.screen;
    }

    private void click(View root,String cn,String en) {
        lab.check(sample.label(root,cn,en).performClick(),"click "+en);
    }

    private void waitFor(BooleanSupplier condition) {
        long until=android.os.SystemClock.uptimeMillis()+3200;
        boolean[] ready={false};
        do {
            lab.frames();
            lab.ui(() -> ready[0]=condition.getAsBoolean());
        } while (!ready[0] && android.os.SystemClock.uptimeMillis() < until);
        lab.check(ready[0],"transition in "+stage);
    }

    private void editor() {
        launch(OrderActivity.class);
        inspect("tiles");
        var root = new OrderEditor[1];
        lab.ui(() -> {
            root[0]=(OrderEditor)sample.findType(OrderEditor.class);
            ((View)sample.label(root[0],"手电筒","Flashlight").getParent()).performClick();
        });
        inspect("move");
        lab.ui(() -> click(root[0],"编辑大卡","Edit cards"));
        inspect("cards");
        lab.ui(() -> root[0].abort());
    }

    String run() {
        inspect("settings");
        Configuration cfg=screen.getResources().getConfiguration();
        var cutout=top.getRootWindowInsets().getDisplayCutout();
        String dimensions=String.format(Locale.ROOT,
                "rotation=%d width=%d height=%d dpi=%d font=%.2f language=%s rtl=%b dark=%b contrast=%b motion=%b cutout=%b",
                screen.getDisplay().getRotation(),top.getWidth(),top.getHeight(),cfg.densityDpi,cfg.fontScale,
                cfg.getLocales().get(0).getLanguage(),top.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL,
                dark(screen),highContrast(screen),ValueAnimator.areAnimatorsEnabled(),
                cutout!=null && !cutout.getBoundingRects().isEmpty());
        lab.ui(screen::finish);
        lab.frames();
        launch(PreviewActivity.class);
        inspect("home");
        lab.ui(() -> {
            deck=(PanelDeck)sample.findType(PanelDeck.class);
            notices=(NoticePane)sample.findType(NoticePane.class);
            View v=SampleLab.find(top,view -> view instanceof TextView t && t.isClickable()
                    && t.getText().toString().startsWith(tr(screen,"切换场景","Scenario")));
            lab.check(v!=null && v.performClick(),"samples gallery");
        });
        inspect("gallery");
        lab.ui(() -> click(top,"返回预览","Back to preview"));
        lab.ui(() -> deck.show(Page.CONTROLS,false));
        inspect("controls");
        lab.ui(() -> {
            var controls=(ControlPane)sample.findType(ControlPane.class);
            lab.check(controls.isShown() && !notices.isShown(),"one pane");
            click(controls,"设备与输出","Devices");
        });
        inspect("routes");
        lab.ui(() -> {
            lab.check(deck.back() && deck.current()==Page.CONTROLS,"dismiss one layer");
            deck.show(Page.NOTICES,false);
        });
        inspect("list");
        lab.ui(() -> {
            var header=notices.getRootWindowInsets();
            lab.check(header!=null,"insets available");
            click(notices,"回复","Reply");
        });
        waitFor(() -> top.getRootWindowInsets().isVisible(WindowInsets.Type.ime()));
        ime=true;
        inspect("compose");
        lab.ui(() -> {
            EditText input=(EditText)sample.findType(EditText.class);
            lab.check(input!=null && input.hasFocus(),"IME focus");
            Rect rect=new Rect();
            if(!input.getGlobalVisibleRect(rect) || rect.height()<=0) issue(input,"no visible input");
            lab.check(deck.back() && !notices.inDetail(),"close reply");
        });
        waitFor(() -> !top.getRootWindowInsets().isVisible(WindowInsets.Type.ime()));
        lab.ui(() -> {
            notices.locked(true);
            lab.check(sample.findType(EditText.class)==null,"editor released");
        });
        inspect("locked");
        lab.ui(() -> {
            lab.check(!sample.contains(notices,"林溪","Lin"),"lock hides sample");
            notices.locked(false);
            notices.activeSample();
        });
        inspect("media-call");
        lab.ui(() -> {
            deck.show(Page.CLOSED,false);
            lab.check(!notices.isShown() && !notices.hasFocus(),"hidden panel");
            screen.finish();
        });
        lab.frames();
        editor();
        lab.check(headings>=6 && actions>=40 && labels>=80,"all panels inspected");
        lab.check(faults.isEmpty(),dimensions+"\n"+String.join("\n",faults));
        return dimensions+" ime="+ime+" stages="+stages+" labels="+labels+" headings="+headings
                +" actions="+actions+" summaries="+truncated;
    }
}
