package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class Ui {
    private Ui() {}
    public static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    public static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    public static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    public static boolean dark(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    public static boolean highContrast(Context c) {
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            var accessibility = c.getSystemService(android.view.accessibility.AccessibilityManager.class);
            if (accessibility != null && accessibility.isHighContrastTextEnabled()) return true;
        }
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            var mode = c.getSystemService(android.app.UiModeManager.class);
            return mode != null && mode.getContrast() >= .5f;
        }
        return false;
    }

    public static boolean zh(Context c) {
        return "zh".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    public static String tr(Context c, String zh, String en) { return zh(c) ? zh : en; }
    public static int ink(Context c) { return dark(c) ? 0xfff2f5ff : 0xff141c30; }
    public static int secondary(Context c) {
        if (highContrast(c)) return ink(c);
        return dark(c) ? 0xffc0c9da : 0xff44516a;
    }
    public static int accent(Context c) { return dark(c) ? 0xffa0baff : 0xff2459cc; }
    public static int card(Context c) { return dark(c) ? 0xff202532 : 0xffffffff; }
    public static int page(Context c) { return dark(c) ? 0xff10131b : 0xfff3f5f9; }

    public static GradientDrawable round(Context c, float radius, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    public static RippleDrawable button(Context c, int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x2880aaff), round(c, radius, color), null);
    }

    public static TextView text(Context context, String label, float sp, int color, boolean strong) {
        TextView t = new TextView(context);
        t.setText(label);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        t.setIncludeFontPadding(false);
        if (strong) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    public static LinearLayout linear(Context c, boolean vertical) {
        LinearLayout layout = new LinearLayout(c);
        layout.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    public static void pad(View v, float x, float y) {
        int h = dp(v.getContext(), x), b = dp(v.getContext(), y);
        v.setPaddingRelative(h, b, h, b);
    }

    public static LinearLayout.LayoutParams row(Context c, int top) {
        var lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(c, top);
        return lp;
    }

    public static LinearLayout.LayoutParams flex() {
        return new LinearLayout.LayoutParams(0, WRAP, 1f);
    }

    public static void trackInsets(View root) {
        // First inset dispatch can precede measurement. Recompute gutters after the real width is known.
        root.addOnLayoutChangeListener((v,l,t,r,b,oldL,oldT,oldR,oldB) -> {
            if (r - l != oldR - oldL) v.requestApplyInsets();
        });
    }

    public static void clickable(View v, View.OnClickListener action) {
        v.setFocusable(true);
        v.setOnClickListener(action);
    }
}
