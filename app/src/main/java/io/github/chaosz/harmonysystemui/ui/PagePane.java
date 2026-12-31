package io.github.chaosz.harmonysystemui.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;
import static io.github.chaosz.harmonysystemui.ui.PanelUi.*;

/** Shared navigation and focus boundary for the two sample panels. */
abstract class PagePane extends PanelDeck.Pane {
    final Context c;
    final LinearLayout content;
    final ScrollView scroll;
    private View shade;
    private View savedFocus;
    private Runnable undo;
    private final int cap;

    PagePane(Context c, int cap) {
        super(c);
        this.c = c;
        this.cap = cap;
        scroll = new ScrollView(c);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        content = linear(c,true);
        content.setGravity(Gravity.TOP);
        scroll.addView(content, MATCH, WRAP);
        addView(scroll, MATCH, MATCH);
    }

    @Override protected void onMeasure(int width, int height) {
        int space = MeasureSpec.getSize(width);
        int inner = contentWidth(c,space,cap,space < dp(c,320) ? 10 : 16);
        int edge = (space-inner)/2;
        if (edge != scroll.getPaddingLeft() || scroll.getPaddingBottom() == 0)
            scroll.setPadding(edge,dp(c,8),space-inner-edge,dp(c,28));
        super.onMeasure(width,height);
    }

    LinearLayout bar(String title, View action, Runnable collapse) {
        LinearLayout header = linear(c, false);
        header.addView(heading(c,title), flex());
        if (action != null) header.addView(action);
        header.addView(iconAction(c, TileGlyph.Action.UP, tr(c,"收起面板","Close panel"),
                ink(c),0,collapse));
        return header;
    }

    LinearLayout sheet(String title, Runnable onDismiss) {
        closeSheet();
        savedFocus = findFocus();
        undo = onDismiss;
        FrameLayout overlay = new FrameLayout(c);
        shade = overlay;
        overlay.setBackgroundColor(0x67081024);
        overlay.setOnClickListener(v -> closeSheet());
        overlay.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ScrollView panel = new ScrollView(c);
        panel.setBackground(round(c,30,card(c)));
        panel.setClickable(true);
        panel.setAccessibilityPaneTitle(title);
        LinearLayout card = linear(c,true);
        pad(card,18,16);
        panel.addView(card,MATCH,WRAP);
        LinearLayout top = linear(c,false);
        TextView heading = text(c,title,21,ink(c),true);
        heading.setAccessibilityHeading(true);
        top.addView(heading,flex());
        top.addView(iconAction(c,TileGlyph.Action.CLOSE,tr(c,"关闭","Close"),ink(c),0,this::closeSheet));
        card.addView(top, MATCH, WRAP);
        var lp = new LayoutParams(contentWidth(c,getWidth(),410,12), WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = lp.bottomMargin = dp(c,12);
        overlay.addView(panel,lp);
        scroll.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        scroll.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        addView(overlay,MATCH,MATCH);
        if (ValueAnimator.areAnimatorsEnabled() && isAttachedToWindow()) {
            panel.setTranslationY(dp(c,32));
            panel.setAlpha(.45f);
            panel.animate().translationY(0).alpha(1).setDuration(180).start();
        }
        if (!isInTouchMode()) top.getChildAt(1).requestFocus();
        return card;
    }

    void choice(LinearLayout sheet, String label, Runnable onClick) {
        sheet.addView(action(c, label, false, onClick),row(c,9));
    }

    void explain(LinearLayout sheet, String label) {
        TextView v = text(c,label,14,secondary(c),false);
        pad(v,2,7);
        sheet.addView(v,row(c,4));
    }

    void closeSheet() {
        if (shade == null) return;
        removeView(shade);
        shade = null;
        scroll.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        scroll.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        if (savedFocus != null && savedFocus.isShown() && !isInTouchMode()) savedFocus.requestFocus();
        savedFocus=null;
        Runnable next=undo;
        undo=null;
        if (next != null) next.run();
    }

    @Override public boolean back() {
        if (shade == null) return false;
        closeSheet();
        return true;
    }
    @Override public boolean inDetail() { return shade != null; }
    @Override public void dismiss() { closeSheet(); }
}
