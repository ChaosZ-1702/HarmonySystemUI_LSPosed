package io.github.chaosz.harmonysystemui;

import static io.github.chaosz.harmonysystemui.ui.Ui.*;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Settings;
import java.util.EnumMap;

public final class SettingsActivity extends Activity {
    private final EnumMap<Settings.Part, Switch> parts = new EnumMap<>(Settings.Part.class);
    private final Runnable render = this::refresh;
    private Companion app;
    private TextView status;
    private TextView details;
    private TextView reset, order;
    private Switch master;
    private boolean rendering;
    private boolean openEditor;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        openEditor = state==null && io.github.chaosz.harmonysystemui.core.Controls.EDIT_ACTION
                .equals(getIntent().getAction());
        app = ((ModuleApp) getApplication()).client();
        if (android.os.Build.VERSION.SDK_INT < 35) getWindow().setDecorFitsSystemWindows(false);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(page(this));
        scroll.setClipToPadding(false);
        trackInsets(scroll);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets cut = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int side = Math.max(dp(this, 18), (view.getWidth() - cut.left - cut.right - dp(this, 560)) / 2);
            view.setPadding(cut.left + side, cut.top + dp(this, 16), cut.right + side, cut.bottom + dp(this, 24));
            return insets;
        });
        LinearLayout content = linear(this, true);
        scroll.addView(content, new FrameLayout.LayoutParams(MATCH, WRAP));
        TextView title = text(this, "Harmony SystemUI", 27, ink(this), true);
        title.setAccessibilityHeading(true);
        content.addView(title, row(this, 6));

        LinearLayout demo = linear(this, false);
        var bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xff316eee, 0xff213cb1});
        bg.setCornerRadius(dp(this, 24));
        demo.setBackground(bg);
        demo.setForeground(button(this, 0, 24));
        pad(demo, 20, 18);
        LinearLayout left = linear(this, true);
        left.addView(text(this, tr(this, "体验界面", "Preview"), 21, 0xffffffff, true));
        left.addView(text(this, tr(this, "用示例数据试用下拉与切换", "Try gestures with sample data"), 13, 0xffe0ebff, false), row(this, 5));
        demo.addView(left, flex());
        var config = getResources().getConfiguration();
        if (config.screenWidthDp >= 320 && (config.fontScale <= 1.4f || config.screenWidthDp >= 412))
            demo.addView(new Miniature(), dp(this, 76), dp(this, 70));
        clickable(demo, v -> startActivity(new Intent(this, PreviewActivity.class)));
        content.addView(demo, row(this, 18));

        LinearLayout info = linear(this, true);
        info.setBackground(round(this, 22, card(this)));
        pad(info, 18, 16);
        status = text(this, "", 16, accent(this), true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        details = text(this, "", 13, secondary(this), false);
        info.addView(status);
        info.addView(details, row(this, 6));
        master = toggle(null, "启用模块", "Enable module");
        info.addView(master, row(this, 6));
        content.addView(info, row(this, 14));

        TextView categories = text(this, tr(this, "界面组件", "Components"), 14, secondary(this), true);
        categories.setAccessibilityHeading(true);
        pad(categories, 10, 0);
        content.addView(categories, row(this, 20));
        LinearLayout options = linear(this, true);
        options.setBackground(round(this, 22, card(this)));
        pad(options, 18, 4);
        content.addView(options, row(this, 8));
        options.addView(toggle(Settings.Part.STATUS, "状态栏", "Status bar"), row(this, 0));
        options.addView(toggle(Settings.Part.PULL, "左右下拉分区", "Pull-down regions"), row(this, 0));
        options.addView(toggle(Settings.Part.CONTROL, "控制中心", "Control center"), row(this, 0));
        options.addView(toggle(Settings.Part.NOTICE, "通知中心", "Notifications"), row(this, 0));

        order = text(this, "", 15, accent(this), true);
        order.setBackground(button(this,card(this),24));
        pad(order,16,12);
        order.setGravity(Gravity.CENTER);
        order.setMinHeight(dp(this,48));
        clickable(order, v -> startActivity(new Intent(this, OrderActivity.class)
                .putExtra(OrderActivity.PREVIEW, !app.writable())));
        content.addView(order,row(this,12));
        reset = text(this, tr(this, "恢复原生界面", "Restore system UI"), 15, dark(this) ? 0xffffafa8 : 0xffb33328, true);
        reset.setBackground(button(this, card(this), 24));
        pad(reset, 16, 13);
        reset.setGravity(Gravity.CENTER);
        reset.setMinHeight(dp(this, 48));
        clickable(reset, v -> app.change(null, false));
        content.addView(reset, row(this, 14));
        TextView caption = text(this, "MagicOS 11   ·   PTP-AN10   ·   0.1.0", 12, secondary(this), false);
        caption.setGravity(Gravity.CENTER);
        content.addView(caption, row(this, 16));
        setContentView(scroll);
        refresh();
    }

    private Switch toggle(Settings.Part part, String chinese, String english) {
        Switch toggle = new Switch(this);
        toggle.setText(tr(this, chinese, english));
        toggle.setTextColor(ink(this));
        toggle.setTextSize(16);
        toggle.setMinHeight(dp(this, 54));
        toggle.setSwitchPadding(dp(this, 12));
        // A thumb drag can change a Switch without performing a click. Also cover accessibility
        // actions and always render the last confirmed value while a write is in flight.
        toggle.setOnCheckedChangeListener((button, value) -> {
            if (rendering) return;
            refresh();
            app.change(part, value);
        });
        if (part != null) parts.put(part, toggle);
        return toggle;
    }

    @Override protected void onResume() {
        super.onResume();
        app.listen(render);
        app.refresh();
    }

    @Override protected void onPause() {
        app.unlisten(render);
        super.onPause();
    }

    private void refresh() {
        if (rendering) return;
        rendering = true;
        try {
            renderState();
            // The public action carries no values. Only the private editor may accept a user save.
            if (openEditor && hasWindowFocus() && app.writable()
                    && app.settings.enabled(Settings.Part.CONTROL)) {
                openEditor = false;
                startActivity(new Intent(this,OrderActivity.class).putExtra(OrderActivity.PREVIEW,false));
                finish();
            }
        } finally { rendering = false; }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && openEditor && app!=null) refresh();
    }

    private void renderState() {
        boolean on = app.settings.master;
        master.setChecked(on);
        master.setEnabled(app.writable() || (on && app.connected() && !app.busy));
        master.setAlpha(master.isEnabled() ? 1f : .55f);
        for (var item : parts.entrySet()) {
            Switch toggle = item.getValue();
            toggle.setChecked(app.settings.enabled(item.getKey()));
            toggle.setEnabled(on && app.writable());
            toggle.setAlpha(toggle.isEnabled() ? 1f : .55f);
        }
        order.setText(app.writable() ? tr(this,"调整控制中心顺序","Edit control order")
                : tr(this,"调整预览顺序","Edit preview order"));
        order.setEnabled(!app.busy);
        reset.setVisibility((on || app.previousBuild) && app.connected() ? View.VISIBLE : View.GONE);
        reset.setEnabled(!app.busy);
        if (app.error != null) {
            status.setText(tr(this, "设置未确认", "Settings unavailable"));
            details.setText(tr(this, "请在 LSPosed 检查作用域，必要时停用模块。", "Check scope or disable the module in LSPosed."));
        } else if (!app.checked || app.busy) {
            status.setText(tr(this, "正在核对", "Checking"));
            details.setText(tr(this, "等待系统确认", "Waiting for confirmation"));
        } else if (app.previousBuild) {
            status.setText(tr(this, "系统版本有变化", "System build changed"));
            details.setText(tr(this, "旧配置已暂停。请恢复原生界面，再核对系统版本和作用域。",
                    "Old preferences are paused. Restore system UI and verify the build and scope."));
        } else if (!app.recognized) {
            status.setText(tr(this, "仅可预览", "Preview only"));
            details.setText(tr(this, "当前系统与目标版本不匹配，保留原生界面。", "This build does not match the supported phone. System UI is unchanged."));
        } else if (app.api != 0 && !app.capabilities) {
            status.setText(tr(this, "框架能力不足", "Framework support required"));
            details.setText(tr(this, "需要支持系统进程和远程设置的新版 LSPosed。",
                    "Requires modern LSPosed with system process and remote preference support."));
        } else if (!app.connected() || !app.inScope) {
            status.setText(tr(this, "等待 LSPosed", "Waiting for LSPosed"));
            details.setText(tr(this, "需要新版模块接口和系统界面作用域。", "Requires modern API and System UI scope."));
        } else {
            status.setText(app.waitingForLoad() ? tr(this, "等待重新加载", "Waiting for reload")
                    : app.settings.active() ? tr(this, "配置已保存", "Preferences saved")
                    : tr(this, "使用原生界面", "System UI retained"));
            String load = switch (app.load) {
                case CURRENT -> tr(this, "系统界面已加载当前模块。", "System UI has loaded this module version.");
                case NOT_LISTED -> tr(this, "框架暂未列出系统界面。", "System UI is not listed by the framework yet.");
                case STALE -> tr(this, "系统界面仍加载旧版。", "System UI still has the old version.");
                case RELOADING -> tr(this, "框架正在重新加载，请稍后重新打开设置。", "Reloading. Reopen settings later.");
                case FAILED -> tr(this, "重新加载失败，请在框架内核实。", "Reload failed. Check the framework.");
                case UNKNOWN -> tr(this, "框架未提供加载状态。", "Loading status unavailable.");
            };
            String hint = app.waitingForLoad()
                    ? (on ? tr(this, "当前仅可恢复原生界面，请在 LSPosed 核对加载状态。",
                            "Only restore is available. Check loading in LSPosed.")
                          : tr(this, "已暂停启用，请先在 LSPosed 核对加载状态。",
                            "Activation paused. Check loading in LSPosed."))
                    : app.load != Companion.Load.CURRENT
                    ? tr(this, "可预先保存配置。是否生效请在 LSPosed 核对。",
                        "Preferences can be saved. Verify activation in LSPosed.")
                    : on ? tr(this, "各项可单独开启。若系统保护生效，请先恢复原生界面。",
                    "Enable components individually. Restore system UI first after a safety stop.")
                    : tr(this, "首次启用只观察界面状态，所有组件默认关闭。",
                    "Each component starts off. Enable them one at a time.");
            details.setText(load + "\n" + hint);
        }
    }

    private final class Miniature extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Miniature() {
            super(SettingsActivity.this);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas c) {
            c.scale(getWidth() / 76f, getHeight() / 70f);
            paint.setColor(0x42ffffff);
            c.drawRoundRect(10, 0, 76, 70, 17, 17, paint);
            paint.setColor(0xeaffffff);
            c.drawRoundRect(18, 9, 41, 32, 8, 8, paint);
            c.drawRoundRect(45, 9, 68, 19, 5, 5, paint);
            c.drawRoundRect(45, 22, 68, 32, 5, 5, paint);
            c.drawRoundRect(18, 37, 68, 46, 5, 5, paint);
            for (int i = 0; i < 4; i++) c.drawCircle(23f + 13.3f * i, 56f, 5f, paint);
        }
    }
}
