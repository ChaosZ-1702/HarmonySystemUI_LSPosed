package io.github.chaosz.harmonysystemui.ui;

import android.os.Handler;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import io.github.chaosz.harmonysystemui.core.ClockRules;

/** Observe only. Keep the original target and pending panel gestures intact. */
public abstract class ClockPress implements AutoCloseable {
    private final ClockRules hold = new ClockRules();
    private final Runnable toggle = () -> guard(this::toggle);
    private final Runnable pulse = () -> guard(this::step);
    private final View view;
    private Handler handler;
    private long since = -1;

    protected ClockPress(View view) { this.view = view; }

    protected abstract boolean hit(float rawX, float rawY);
    protected abstract boolean eligible();
    protected abstract void show(long elapsed, boolean initial);
    protected abstract void restore();
    protected abstract void failed(Throwable error);

    public boolean active() { return since >= 0; }

    public final void observe(MotionEvent e, boolean handled) {
        int action = e.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN && !hold.waiting()) return;
        if (!handled || e.getPointerCount() != 1 || !e.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                || (e.getFlags() & (MotionEvent.FLAG_WINDOW_IS_OBSCURED
                        | MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED)) != 0) {
            cancel();
            return;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            cancel();
            Handler target = view.getHandler();
            if (target == null || !hit(e.getRawX(), e.getRawY()) || !eligible()) return;
            handler = target;
            if (hold.begin(e.getDownTime(), e.getX(), e.getY(), view.getResources().getDisplayMetrics().density)
                    && !target.postAtTime(toggle, hold.due())) cancel();
            return;
        }
        if (action != MotionEvent.ACTION_MOVE) { cancel(); return; }
        for (int i = 0; i < e.getHistorySize(); i++) {
            if (!hold.move(e.getDownTime(), e.getHistoricalX(i), e.getHistoricalY(i))) { cancel(); return; }
        }
        if (!hold.move(e.getDownTime(), e.getX(), e.getY()) || !eligible()) cancel();
    }

    private void cancel() {
        hold.cancel();
        if (handler != null) handler.removeCallbacks(toggle);
    }

    private void toggle() {
        if (!hold.fire(SystemClock.uptimeMillis()) || !eligible()) return;
        change();
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    protected final boolean accessible() {
        Handler target = view.getHandler();
        if (target == null || !eligible()) return false;
        cancel();
        handler = target;
        guard(this::change);
        return true;
    }

    private void change() {
        if (active()) close();
        else {
            since = SystemClock.elapsedRealtime();
            show(0, true);
            schedule(0);
        }
    }

    private void schedule(long elapsed) {
        long delay = ClockRules.delay(elapsed, System.currentTimeMillis());
        if (delay == 0 || !handler.postDelayed(pulse, delay)) close();
    }

    private void step() {
        long elapsed = SystemClock.elapsedRealtime() - since;
        if (!active() || elapsed >= ClockRules.DURATION_MS || !eligible()) { close(); return; }
        show(elapsed, false);
        schedule(elapsed);
    }

    private void guard(Runnable action) {
        try { action.run(); }
        catch (Throwable failure) {
            try { close(); } catch (Throwable ignored) { }
            try { failed(failure); } catch (Throwable ignored) { }
        }
    }

    @Override public final void close() {
        cancel();
        if (handler != null) handler.removeCallbacks(pulse);
        handler = null;
        if (!active()) return;
        since = -1;
        restore();
    }
}
