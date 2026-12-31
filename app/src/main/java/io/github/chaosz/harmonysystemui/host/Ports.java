package io.github.chaosz.harmonysystemui.host;

import android.view.View;
import io.github.chaosz.harmonysystemui.core.Controls;

/** All drawing work stays on the original window and its actual looper. */
final class Ports {
    private Ports() {}
    static Binding create(Surface surface, View root) {
        return create(surface, root, Controls.DEFAULT);
    }

    static Binding create(Surface surface, View root, Controls.Order order) {
        return switch (surface) {
            case BAR -> new BarBinding(root);
            case GRID -> new GridBinding((android.view.ViewGroup) root, order);
            case HEADER, MEDIA -> new ControlBinding(surface, root);
            case SLIDER -> new SliderBinding(root);
            case LIST -> new NoticeStack((android.view.ViewGroup) root);
            case ROW -> new NoticeRow(root);
            case LIVE_CARD -> new LiveCard(root);
            case STATUS_CAPSULE, DYNAMIC_CAPSULE -> new LiveCapsule(root);
        };
    }

}
