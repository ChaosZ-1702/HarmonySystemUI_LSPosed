package io.github.chaosz.harmonysystemui.host;

import android.view.View;
import java.util.IdentityHashMap;

/** Reclaim any disappeared, moved or no-longer-recognised icon in the same pre-draw. */
final class SlotPool implements AutoCloseable {
    private final IdentityHashMap<View, OverlaySlot> slots = new IdentityHashMap<>();
    private final CapsuleBoundary capsule;

    SlotPool() { this(null); }
    SlotPool(CapsuleBoundary capsule) { this.capsule = capsule; }

    void draw(View target, Object key, float width, float height, OverlaySlot.Renderer renderer) {
        if (!OverlaySlot.visible(target) || capsule != null && !capsule.permits(target)) return;
        slot(target).show(target, key, width, height, renderer);
    }

    OverlaySlot slot(View target) {
        OverlaySlot slot = slots.get(target);
        if (slot == null) {
            slot = new OverlaySlot();
            slots.put(target, slot);
        }
        return slot;
    }

    void finish() {
        var it = slots.values().iterator();
        while (it.hasNext()) {
            OverlaySlot slot = it.next();
            if (!slot.used) {
                slot.close();
                it.remove();
            } else slot.used = false;
        }
    }

    @Override public void close() {
        Throwable fault = null;
        for (OverlaySlot slot : slots.values()) {
            try { slot.close(); } catch (Throwable e) { fault = e; }
        }
        slots.clear();
        if (fault != null) throw new IllegalStateException(fault);
    }
}
