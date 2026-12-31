package io.github.chaosz.harmonysystemui.host;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import io.github.chaosz.harmonysystemui.core.HostIcons;
import io.github.chaosz.harmonysystemui.core.StatusRules.*;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Read the last applied drawable, or the Compose State that is also drawn by the vendor. */
final class RadioModels {
    private RadioModels() {}
    static final String MOBILE = "com.android.systemui.statusbar.pipeline.mobile.ui.";
    static final String STACK = MOBILE + "binder.HnStackedMobileIconBinder";
    private static final WeakHashMap<View, WeakReference<Object>> stacked = new WeakHashMap<>();

    static void remember(View container, Object model) {
        synchronized (stacked) { stacked.put(container, new WeakReference<>(model)); }
    }

    static boolean is(Object value, String type) {
        return value != null && value.getClass().getName().equals(type);
    }

    static String resource(View child) {
        if (!(child instanceof ImageView v)) return "";
        Drawable drawable = v.getDrawable();
        if (is(drawable, "com.android.systemui.statusbar.ResScalingDrawableWrapper"))
            return Names.drawable(v, Names.number(drawable, "iconId"));
        // The resource loader can reject an ID without changing the previously applied icon.
        return "";
    }

    // A partially faded badge or a failed drawable lookup is not an empty badge. Preserve all
    // host pixels for the whole SIM until the individual streams have settled.
    private static String layer(View item, String id, BarTint tint) {
        View child=Names.find(item,id);
        if (child==null || !child.isShown()) return "";
        if (!(child instanceof ImageView image) || !OverlaySlot.visible(child)
                || child.getTransitionAlpha()!=1 || child.getAnimation()!=null
                || child.hasTransientState() || image.getImageAlpha()!=255
                || tint!=null && !tint.include(child)) return null;
        String name=resource(image);
        return name.isEmpty() ? null : name;
    }

    private static Sim read(View item, BarTint tint) {
        boolean uct=is(item,"com.android.systemui.statusbar.SignalUnitUCTView");
        boolean ct=is(item,"com.android.systemui.statusbar.SignalUnitTelecomView");
        if (!uct && !ct && !is(item,"com.android.systemui.statusbar.SignalUnitNormalView")) return null;
        String icon=layer(item,"mobile_signal",tint);
        int bars=icon==null ? -1 : HostIcons.bars(icon);
        if (bars<0) return null;
        String type=layer(item,"mobile_type",tint);
        String activity=layer(item,"mobile_inout",tint);
        if (type==null || activity==null) return null;
        Flow flow=HostIcons.flow(activity);
        if (!activity.isEmpty() && flow==Flow.NONE) return null;
        if (uct || ct) {
            String master=layer(item,"mobile_signal_type",tint);
            String extra=layer(item,uct ? "uct_mobile_type_roam" : "clg_mobile_type_roam",tint);
            if (master==null || extra==null) return null;
            return HostIcons.carrier(bars,master,extra,type,flow);
        }
        String roaming=layer(item,"mobile_roam",tint);
        if (roaming==null || !roaming.isEmpty() && !"stat_sys_data_connected_roam".equals(roaming)) return null;
        Radio radio=HostIcons.radio(type);
        if (!type.isEmpty() && radio==Radio.UNKNOWN) return null;
        return new Sim(bars,radio,!roaming.isEmpty(),flow,false);
    }

    static Signal normal(ViewGroup group) { return normal(group, null); }

    static Signal normal(ViewGroup group, BarTint tint) {
        if (tint != null) tint.beginCells();
        Sim first = null, second = null;
        for (int i = 0; i < group.getChildCount(); ++i) {
            View item = group.getChildAt(i);
            if (item.getVisibility() != View.VISIBLE) continue;
            if (!OverlaySlot.visible(item) || second != null) return null;
            Sim next=read(item,tint);
            if (next==null) return null;
            if (first == null) first = next;
            else second = next;
        }
        return first == null ? null : new Signal(first, second, false, false, false);
    }

    static Signal dual(ViewGroup group) {
        if (group.getChildCount() != 1) return null;
        View view = group.getChildAt(0);
        if (!OverlaySlot.visible(view) || !is(view, MOBILE + "HnSingleBindableStatusBarComposeIconView")) return null;
        Object binding = Names.get(view, "binding");
        View content = (View) Names.get(view, "composeView");
        // Hides can arrive before the parent is removed or before Compose updates its subtree.
        if (!is(binding, MOBILE + "HnSingleBindableStatusBarComposeIconView$Companion$withDefaultBinding$2")
                || !OverlaySlot.visible(content) || content.getTransitionAlpha() != 1
                || !Boolean.TRUE.equals(Names.call(binding, "getShouldIconBeVisible"))) return null;
        Object owner;
        synchronized (stacked) {
            WeakReference<Object> ref = stacked.get(view);
            owner = ref == null ? null : ref.get();
        }
        if (owner == null) return null;
        Object state = Names.get(owner, "dualSim$delegate");
        Object dual = state == null ? null : Names.call(state, "getValue");
        if (!is(dual, MOBILE + "model.HnDualSim")) return null;
        Sim top = asSim(Names.get(dual, "primary")), bottom = asSim(Names.get(dual, "secondary"));
        if (top == null || bottom == null) return null;
        return new Signal(top, bottom, false, false, true);
    }

    private static Sim asSim(Object icon) {
        if (icon == null || Names.flag(icon, "carrierNetworkChange") || Names.flag(icon, "showExclamationMark"))
            return null;
        int bars = Names.number(icon, "level");
        return bars >= 0 && bars <= 5 ? new Sim(bars, Radio.UNKNOWN, false, Flow.NONE, false) : null;
    }

    static Wifi wifi(View v, View image) {
        if (!is(v, "com.android.systemui.statusbar.pipeline.wifi.ui.view.HnModernStatusBarWifiView")) return null;
        Object model = Names.get(v, "hnWifiViewModel");
        Object icon = model == null ? null : Names.get(model, "hnWifiIcon");
        Object current = icon == null ? null : Names.call(icon, "getValue");
        if (!is(current, "com.android.systemui.statusbar.pipeline.wifi.ui.model.HnWifiIcon$Visible")) return null;
        Object resource = Names.get(current, "icon");
        if (resource == null) return null;
        // StateFlow may have changed before the view binder. Wait for both to show the same icon.
        String expected = Names.drawable(v, Names.number(resource, "res"));
        return !expected.isEmpty() && expected.equals(resource(image)) ? HostIcons.wifi(expected) : null;
    }
}
