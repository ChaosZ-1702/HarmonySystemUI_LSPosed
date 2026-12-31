package io.github.chaosz.harmonysystemui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.window.OnBackInvokedDispatcher;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Controls.Order;
import io.github.chaosz.harmonysystemui.ui.OrderEditor;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

public final class OrderActivity extends Activity {
    static final String PREVIEW = "preview";
    private static final String STORE = "sample_v1";
    private OrderEditor editor;
    private Companion app;
    private Order initial;
    private boolean demo;

    static Order sample(Context c) {
        return Order.read(c.getSharedPreferences(STORE, MODE_PRIVATE).getAll().get(Controls.PREF));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        app = ((ModuleApp) getApplication()).client();
        demo = getIntent().getBooleanExtra(PREVIEW, true);
        initial = state == null ? (demo ? sample(this) : app.order) : Order.read(state.getString("initial"));
        Order working = state == null ? initial : Order.read(state.getString("working"));
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(page(this));
        editor = new OrderEditor(this, initial, working, state == null ? null : state.getStringArrayList("history"),
                state != null && state.getBoolean("cards"),
                demo, this::finish, this::store);
        frame.addView(editor, MATCH, MATCH);
        trackInsets(frame);
        frame.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int space = Math.max(0,(v.getWidth() - safe.left - safe.right - dp(this,540))/2);
            v.setPadding(safe.left + space, safe.top, safe.right + space, safe.bottom);
            return insets;
        });
        setContentView(frame);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                () -> { if (editor.busy()) finish(); else editor.abort(); });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("working", editor.draft().encode());
        out.putStringArrayList("history",editor.history());
        out.putString("initial", initial.encode());
        out.putBoolean("cards", editor.editingCards());
        super.onSaveInstanceState(out);
    }

    private void store(Order order) {
        if (demo) {
            getSharedPreferences(STORE, MODE_PRIVATE).edit().putString(Controls.PREF, order.encode()).apply();
            finish();
            return;
        }
        if (app.order.equals(order) && app.writable()) { finish(); return; }
        if (!initial.equals(app.order)) { editor.failed(); return; }
        app.saveOrder(order, ok -> {
            if (isFinishing() || isDestroyed()) return;
            if (ok) finish();
            else editor.failed();
        });
    }
}
