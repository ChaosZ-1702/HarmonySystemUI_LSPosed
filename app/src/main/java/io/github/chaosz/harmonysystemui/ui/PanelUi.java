package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Effects;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

final class PanelUi {
    private PanelUi() {}
    static boolean reflow(Context c) {
        var config = c.getResources().getConfiguration();
        return config.fontScale > 1.32f || config.screenWidthDp < 320;
    }
    static int fill(Context c) {
        return highContrast(c) ? card(c) : dark(c) ? Effects.TILE_NIGHT : Effects.TILE_DAY;
    }
    static int noticeFill(Context c) {
        if (highContrast(c)) return card(c);
        // Night source has zero alpha and depends on the material compositor. Supply an opaque base.
        return dark(c) ? 0xf42b3243 : Effects.NOTICE_DAY;
    }
    static int active(Context c) {
        if (highContrast(c)) return 0xff0e419c;
        return dark(c) ? Effects.TOGGLE_ON_NIGHT : Effects.TOGGLE_ON;
    }
    static int muted(Context c) { return dark(c) ? 0xff38415a : 0xffe4eeff; }

    static TileGlyph iconAction(Context c, TileGlyph.Action icon, String description, int color,
                                int bg, Runnable action) {
        int size = switch (icon) {
            case PREV, PLAY, PAUSE, NEXT -> 24;
            default -> 21;
        };
        TileGlyph view = new TileGlyph(c, icon, size, color);
        view.setContentDescription(description);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        view.setBackground(button(c, bg, 26));
        clickable(view, v -> action.run());
        view.setMinimumWidth(dp(c, 48));
        view.setMinimumHeight(dp(c, 48));
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(c,48), dp(c,48)));
        return view;
    }

    static TextView action(Context c, String label, boolean primary, Runnable onClick) {
        TextView v = text(c, label, 14, primary ? 0xffffffff : accent(c), true);
        v.setBackground(button(c, primary ? 0xff164fcb : muted(c), 26));
        v.setGravity(Gravity.CENTER);
        v.setMinimumHeight(dp(c,48));
        v.setMinimumWidth(dp(c,48));
        pad(v, 12, 7);
        clickable(v, x -> onClick.run());
        return v;
    }

    static void enable(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1 : .5f);
    }

    static TextView heading(Context c, String value) {
        TextView t = text(c, value, 25, ink(c), true);
        t.setAccessibilityHeading(true);
        return t;
    }

    static TextView caption(Context c, String value, float sp, int color, boolean strong, int lines) {
        TextView v = text(c, value, sp, color, strong);
        v.setMaxLines(lines);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    static LinearLayout.LayoutParams weight(Context c, int start, int height) {
        var params = flex();
        if (height != WRAP) params.height = height == MATCH ? MATCH : dp(c, height);
        params.setMarginStart(dp(c, start));
        return params;
    }

    static int contentWidth(Context c, int viewport, int cap, int margin) {
        return Math.max(0, Math.min(dp(c,cap), viewport - 2 * dp(c,margin)));
    }
}
