package io.github.chaosz.harmonysystemui.host;

import android.app.UiModeManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.view.accessibility.AccessibilityManager;
import java.util.function.Consumer;

/** One set of listeners on the host main looper. No per-row listeners or frame polling. */
final class AccessibilityWatch implements AutoCloseable {
    private final Handler main;
    private final AccessibilityManager access;
    private final UiModeManager appearance;
    private final Runnable refresh;
    private final Consumer<Throwable> failure;
    private final Runnable sample = this::check;
    private final AccessibilityManager.TouchExplorationStateChangeListener exploration = value -> changed();
    private final AccessibilityManager.HighContrastTextStateChangeListener text = value -> changed();
    private final UiModeManager.ContrastChangeListener contrast = value -> changed();
    private boolean active, queued, high, touch;

    AccessibilityWatch(Context app, Handler main, Runnable refresh, Consumer<Throwable> failure) {
        this.main = main;
        this.refresh = refresh;
        this.failure = failure;
        access = app.getSystemService(AccessibilityManager.class);
        appearance = app.getSystemService(UiModeManager.class);
    }

    void open() {
        if (active) return;
        if (Build.VERSION.SDK_INT < 36 || access == null || appearance == null)
            throw new IllegalStateException("missing display services");
        active = true;
        try {
            access.addTouchExplorationStateChangeListener(exploration, main);
            access.addHighContrastTextStateChangeListener(main::post, text);
            appearance.addContrastChangeListener(main::post, contrast);
            high = access.isHighContrastTextEnabled() || appearance.getContrast() >= .5f;
            touch = access.isTouchExplorationEnabled();
        } catch (Throwable error) {
            close();
            throw error;
        }
    }

    private void changed() {
        if (active && !queued) queued = main.post(sample);
    }

    private void check() {
        queued = false;
        if (!active || Build.VERSION.SDK_INT < 36) return;
        try {
            boolean next = access.isHighContrastTextEnabled() || appearance.getContrast() >= .5f;
            boolean exploring = access.isTouchExplorationEnabled();
            if (high == next && touch == exploring) return;
            high = next;
            touch = exploring;
            refresh.run();
        } catch (Throwable error) { failure.accept(error); }
    }

    @Override public void close() {
        if (!active || Build.VERSION.SDK_INT < 36) return;
        active = false;
        queued = false;
        main.removeCallbacks(sample);
        try { access.removeTouchExplorationStateChangeListener(exploration); } catch (Throwable ignored) { }
        try { access.removeHighContrastTextStateChangeListener(text); } catch (Throwable ignored) { }
        try { appearance.removeContrastChangeListener(contrast); } catch (Throwable ignored) { }
    }
}
