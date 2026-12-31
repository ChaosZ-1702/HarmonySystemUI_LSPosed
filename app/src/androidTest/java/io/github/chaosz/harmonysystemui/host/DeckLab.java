package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.ui.PanelDeck;
import static io.github.chaosz.harmonysystemui.core.PanelRules.Page.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Drives real ViewGroup dispatch so a parent stealing the end of a child click is detected. */
final class DeckLab {
    private final Activity activity;
    private final LabRunner lab;
    private PanelDeck deck;
    private Stub a,b;
    private int taps;

    DeckLab(Activity activity, LabRunner lab) { this.activity = activity; this.lab = lab; }
    private final class Stub extends PanelDeck.Pane {
        final SeekBar seek;
        Stub(Context c) {
            super(c);
            TextView button = new TextView(c);
            button.setOnClickListener(v -> taps++);
            addView(button, MATCH, dp(c, 85));
            seek = new SeekBar(c);
            seek.setMax(100);
            var placement = new LayoutParams(MATCH, dp(c, 65));
            placement.topMargin = dp(c, 100);
            addView(seek, placement);
        }
    }

    void run() {
        lab.ui(() -> {
            View home = new View(activity);
            home.setClickable(true);
            deck = new PanelDeck(activity, home, a = new Stub(activity), b = new Stub(activity), null);
            deck.centerHole(dp(activity, 20));
            deck.setPadding(0,dp(activity,38),0,0);
            activity.setContentView(deck);
        });
        lab.frames();
        lab.ui(() -> {
            drag(50, 12, 54, 190, true);
            lab.check(deck.current() == CLOSED, "cancel pull");
            deck.show(CLOSED, false);
            drag(50, 12, 54, 190, false);
            lab.check(deck.current() == NOTICES, "left down");
            deck.show(NOTICES, false);
            drag(275, 42, 24, 44, true);
            lab.check(deck.current() == NOTICES, "swipe cancel");
            deck.show(NOTICES, false);
            drag(275, 42, 24, 44, false);
            lab.check(deck.current() == CONTROLS, "swipe to controls");
            deck.show(CONTROLS, false);
            float track = b.seek.getWidth() / activity.getResources().getDisplayMetrics().density;
            boolean rtl = b.seek.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            drag(20,12,20,145,false);
            lab.check(deck.current()==NOTICES,"open left edge switches from controls");
            deck.show(NOTICES,false);
            drag(track-20,12,track-20,147,true);
            lab.check(deck.current()==NOTICES,"cancel restores original region");
            deck.show(NOTICES,false);
            drag(track-20,12,track-20,147,false);
            lab.check(deck.current()==CONTROLS,"open right edge switches from notices");
            deck.show(CONTROLS,false);
            drag(track*(rtl?.84f:.16f),165,track*(rtl?.18f:.82f),166,false);
            lab.check(deck.current() == CONTROLS && b.seek.getProgress() > 40, "slider keeps stream");
            drag(30, 235, 35, 51, false);
            lab.check(deck.current() == CLOSED, "collapse");
            deck.show(CLOSED, false);
            float x = deck.getWidth() / activity.getResources().getDisplayMetrics().density - 15;
            drag(x, 8, x, 145, false);
            lab.check(deck.current() == CONTROLS, "right down");
            deck.interrupt();
            if (android.animation.ValueAnimator.areAnimatorsEnabled())
                lab.check(deck.current() == CLOSED && b.getVisibility() != View.VISIBLE, "interrupted open");
            else lab.check(deck.current()==CONTROLS && b.isShown(),"reduced motion finishes immediately");
        });
        lab.frames();
        lab.ui(() -> lab.check(taps == 0, "no click after swipe or cancel"));
    }

    private void drag(float x, float y, float u, float v, boolean cancel) {
        long start = SystemClock.uptimeMillis() - 310;
        for (int i = 0; i <= 10; ++i) {
            int action = i == 0 ? 0 : i < 10 ? 2 : cancel ? 3 : 1;
            MotionEvent e = MotionEvent.obtain(start, start + 30L*i, action,
                    dp(activity, x + (u - x)*i/10f), dp(activity, y + (v - y)*i/10f), 0);
            try { deck.dispatchTouchEvent(e); } finally { e.recycle(); }
        }
    }
}
