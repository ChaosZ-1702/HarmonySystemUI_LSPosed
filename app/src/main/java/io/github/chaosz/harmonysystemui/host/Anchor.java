package io.github.chaosz.harmonysystemui.host;

import android.view.View;
import android.view.ViewTreeObserver;

/** The listener is owned by the root. No process-global strong reference to an Activity or View. */
final class Anchor implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    interface Owner {
        long token();
        boolean allows(io.github.chaosz.harmonysystemui.core.Settings.Part part);
        void forget(View view);
        void failed(io.github.chaosz.harmonysystemui.core.Settings.Part part, Throwable cause);
        Binding create(Surface surface, View view);
    }
    private final Owner runtime;
    private final Surface surface;
    private final View view;
    private boolean ended, touching;
    private long generation = -1;
    private Binding binding;
    private ViewTreeObserver observer;

    Anchor(Owner runtime, Surface surface, View view) {
        this.runtime = runtime;
        this.surface = surface;
        this.view = view;
    }

    void open() {
        view.addOnAttachStateChangeListener(this);
        reconcile(runtime.token());
    }

    Object releaseGrid(Object argument) {
        if (binding instanceof GridBinding grid) return grid.releaseForHost(argument);
        return argument;
    }

    void pointer(boolean down) {
        if (ended) return;
        touching = down;
        if (binding instanceof GridBinding grid) grid.pointer(down);
    }

    void post(long token) {
        var handler = view.getHandler();
        if (handler != null) handler.post(() -> reconcile(token));
    }

    void retire() {
        var handler = view.getHandler();
        if (handler != null) handler.post(() -> onViewDetachedFromWindow(view));
    }

    private void reconcile(long token) {
        if (ended || token != runtime.token()) return;
        try {
            if (generation != token || !runtime.allows(surface.part)) release();
            generation = token;
            if (runtime.allows(surface.part) && observer == null && view.isAttachedToWindow()) {
                observer = view.getViewTreeObserver();
                observer.addOnPreDrawListener(this);
                view.invalidate();
            }
        } catch (Throwable e) { fault(e); }
    }

    @Override public boolean onPreDraw() {
        try {
            if (ended || generation != runtime.token() || !runtime.allows(surface.part)) {
                release();
            } else if (view.getWindowVisibility() != View.VISIBLE || !view.isShown()
                    || view.getWidth() == 0 || view.getHeight() == 0) {
                touching = false;
                dropPresentation();
            } else {
                if (binding == null) {
                    binding = runtime.create(surface, view);
                    if (binding instanceof GridBinding grid) grid.pointer(touching);
                }
                binding.update();
            }
        } catch (Throwable e) { fault(e); }
        // We never veto traversal, even during an error or transition.
        return true;
    }

    private void dropPresentation() {
        if (binding == null) return;
        Binding previous = binding;
        binding = null;
        previous.close();
        view.invalidate();
    }

    private void release() {
        if (observer != null) {
            ViewTreeObserver old = observer;
            observer = null;
            if (old.isAlive()) old.removeOnPreDrawListener(this);
        }
        dropPresentation();
    }

    boolean current() {
        return !ended && generation == runtime.token() && runtime.allows(surface.part);
    }

    void statusTouch(View phone, android.view.MotionEvent event, boolean handled) {
        if (current() && binding instanceof BarBinding bar) {
            try { bar.observe(this, phone, event, handled); }
            catch (Throwable error) { fault(error); }
        }
    }

    void fault(Throwable e) {
        try { release(); } catch (Throwable ignored) { }
        runtime.failed(surface.part, e);
    }

    @Override public void onViewAttachedToWindow(View v) { }
    @Override public void onViewDetachedFromWindow(View v) {
        if (ended) return;
        ended = true;
        v.removeOnAttachStateChangeListener(this);
        runtime.forget(v);
        try { release(); } catch (Throwable error) { runtime.failed(surface.part, error); }
    }
}
