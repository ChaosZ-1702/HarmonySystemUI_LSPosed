package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Samples;
import java.util.function.Consumer;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

public final class StatusGallery extends ScrollView {
    public StatusGallery(Context c, Consumer<Samples> select, Runnable close) {
        super(c);
        setBackgroundColor(page(c));
        setClipToPadding(false);
        LinearLayout list = linear(c, true);
        addView(list, MATCH, WRAP);
        TextView back = text(c, tr(c, "返回预览", "Back to preview"), 15, accent(c), true);
        back.setMinHeight(dp(c, 48));
        pad(back, 20, 0);
        clickable(back, v -> close.run());
        list.addView(back);
        TextView title = text(c, tr(c, "状态栏场景", "Status bar scenarios"), 25, ink(c), true);
        pad(title, 20, 4);
        list.addView(title);
        TextView hint = text(c, tr(c, "使用模拟数据。轻触任意场景即可切换。", "Sample data. Tap a scenario to preview it."),
                14, secondary(c), false);
        pad(hint, 20, 8);
        list.addView(hint);
        for (Samples sample : Samples.values()) {
            LinearLayout card = linear(c, true);
            card.setBackground(button(c, card(c), 0));
            card.setPadding(0, dp(c, 11), 0, dp(c, 4));
            TextView label = text(c, SampleBar.label(c, sample), 14, secondary(c), true);
            pad(label, 20, 0);
            card.addView(label);
            SampleBar bar = new SampleBar(c, sample, ink(c), true);
            bar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            card.addView(bar, MATCH, dp(c, sample == Samples.LOCKED ? 48 : 38));
            clickable(card, v -> select.accept(sample));
            list.addView(card, row(c, 5));
        }
        pad(list, 0, 10);
        setOnApplyWindowInsetsListener((v, insets) -> {
            var cut = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            setPadding(cut.left, cut.top, cut.right, cut.bottom);
            return insets;
        });
    }
}
