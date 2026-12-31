package io.github.chaosz.harmonysystemui.host;

import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.HostIcons;
import io.github.chaosz.harmonysystemui.core.ClockRules;
import io.github.chaosz.harmonysystemui.core.StatusRules.*;
import io.github.chaosz.harmonysystemui.ui.StatusPainter;
import static io.github.chaosz.harmonysystemui.host.OverlaySlot.visible;

/** Mount only in verified SystemUI slots. User content, tint callbacks and accessibility remain native. */
final class BarBinding implements Binding {
    record Picture(Object item, int color, boolean rtl, int flags) {}
    private final CapsuleBoundary capsule = new CapsuleBoundary();
    private final SlotPool slots = new SlotPool(capsule);
    private final StatusPainter painter = new StatusPainter();
    private final View root;
    private final BarBudget budget = new BarBudget();
    private final StatusStrip strip;
    private float density;
    private boolean rtl;
    private final BarTint tint = new BarTint();
    private static final String[] LABELS = {"mOperatorName1", "mOperatorName2", "mOperatorNameVSim", "mSatelliteName"};
    private Style style;
    private View carrier;
    private ClockMode clockMode;
    private Class<?> inaccessibleIcon;
    private boolean keyguard;
    private int width;

    BarBinding(View root) {
        this.root = root;
        strip = new StatusStrip((ViewGroup)root,slots,painter,budget);
        density = root.getResources().getDisplayMetrics().density;
        rtl = root.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    Plan positions() { return strip.positions(); }

    void observe(Anchor owner, View phone, MotionEvent event, boolean handled) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            Object child = Names.get(root, "mClockArea");
            if (!(child instanceof TextView clock) || !RadioModels.is(clock, ClockMode.CLOCK) || style == null) {
                releaseClock();
                return;
            }
            if (clockMode != null && !clockMode.uses(phone, clock)) releaseClock();
            if (clockMode == null) clockMode = new ClockMode(owner, phone, root, clock);
        }
        if (clockMode != null) clockMode.observe(event, handled);
    }

    private void releaseClock() {
        ClockMode old = clockMode;
        clockMode = null;
        if (old != null) old.close();
    }

    @Override public void update() {
        Object system = Names.get(root, "mSystemIconArea");
        tint.update(root);
        boolean locked = Names.flag(root, "mIsKeyGuard");
        View zone = (View) Names.get(root, "mSystemIconUnstableArea");
        if (root.getAlpha() != 1 || system == null || Color.alpha(tint.base()) == 0) {
            close();
            return;
        }
        float scale = root.getResources().getDisplayMetrics().density;
        boolean reverse = root.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        var state = capsule.read(root, system, locked, scale);
        if (state == CapsuleBoundary.State.YIELD) {
            close();
            return;
        }
        if (state == CapsuleBoundary.State.READY) {
            // Keep host type metrics and gestures. Reserve both physical capsule boundaries.
            if (style!=null) clearStyle();
            density = scale;
            rtl = reverse;
        } else {
            View operator = (View) Names.get(root, "mOperatorNameArea");
            if (style == null || locked != keyguard || width != root.getWidth() || scale != density
                    || rtl != reverse || carrier != operator) {
                clearStyle();
                density = scale;
                rtl = reverse;
                carrier = operator;
                style = new Style();
                width = root.getWidth();
                keyguard = locked;
                prepare(style);
            }
            if (clockMode != null) clockMode.reconcile();
        }
        strip.begin(zone,density,rtl,tint.uniform(root));
        if (system instanceof View view && visible(view)) {
            battery((View) Names.get(system, "mBatteryView"));
            wifi((View) Names.get(system, "mWifiCombo"));
            network(system);
            systemIcons((ViewGroup) Names.get(system, "mStatusIcons"));
            systemIcons((ViewGroup) Names.get(system, "mNetIcons"));
        }
        // NotchDarkIconManager reparents the very same objects as space changes.
        // Observe the receiving zones after layout. Never reorder or reparent here.
        if (visible(zone) && RadioModels.is(zone, "com.android.systemui.statusbar.HwSystemIconParentView")) {
            more((ViewGroup) Names.get(zone, "mIconAreaMore"));
            more((ViewGroup) Names.get(zone, "mNetWorkAreaMore"));
        }
        if (!strip.finish(capsule,locked)) {
            if (state==CapsuleBoundary.State.CLEAR) budget.update(root,zone,density,rtl);
            else budget.close();
        }
        slots.finish();
    }

    /** Do not move a host cluster into the cutout or reduce the host's safe padding. */
    private void prepare(Style lease) {
        Object clock = Names.get(root, "mClockArea");
        if (clock instanceof TextView t) typography(lease, t, true);
        if (RadioModels.is(carrier, "com.android.systemui.operatorname.HwOperatorNameParentView")) {
            for (String key : LABELS) {
                if (Names.get(carrier, key) instanceof TextView label) typography(lease, label, false);
            }
        }
        if (width != root.getRootView().getWidth() || width < 280 * density || root.isInEditMode()
                || Names.flag(root, "mIsLeftCornerNotch")) return;
        WindowInsets insets = root.getRootWindowInsets();
        DisplayCutout cutout = insets == null ? null : insets.getDisplayCutout();
        int left = cutout == null ? 0 : cutout.getSafeInsetLeft();
        int right = cutout == null ? 0 : cutout.getSafeInsetRight();
        int start = Math.max(root.getPaddingStart(), Math.max(rtl ? right : left, Math.round(23 * density)));
        int end = Math.max(root.getPaddingEnd(), Math.max(rtl ? left : right, Math.round((keyguard ? 26 : 12) * density)));
        View middle = (View) Names.get(root, "mSystemIconUnstableArea");
        int extra = start + end - root.getPaddingStart() - root.getPaddingEnd();
        if (extra > 0 && middle != null && middle.getWidth() - extra > 96 * density) {
            lease.padding(root, start, root.getPaddingTop(), end, root.getPaddingBottom());
        }
    }

    private static void typography(Style lease, TextView text, boolean numeric) {
        int weight = text.getTypeface() == null ? 400 : text.getTypeface().getWeight();
        lease.font(text, Math.max(ClockRules.WEIGHT, weight), numeric);
    }

    private void battery(View v) {
        if (!visible(v) || Names.flag(v, "mIsInManufacturingState")
                || Names.flag(v, "mIsCapsuleExtremeStatus") || Names.flag(v, "mIsShowLargeCapsule")) return;
        View body = (View) Names.get(v, "mBatteryContainer");
        int level = Names.number(v, "mLevel");
        if (level < 0 || level > 100 || !visible(body)) return;
        int ink = Names.number(v, "mTintColor");
        if (Color.alpha(ink) == 0) return;
        boolean inside = visible((View) Names.get(v, "mInsidePercentView"));
        boolean badge = visible((View) Names.get(v, "mInsideChargeView"))
                || visible((View) Names.get(v, "mInsideSaveView"));
        Battery b = power(v, level, inside);
        if (b == null) return;
        // Honor chooses whether the indicator belongs inside or beside the digits.
        float design = badge ? b.width() : 28;
        strip.offer(body, new Picture(b, ink, rtl, badge ? 1 : 0), design,
                c -> painter.battery(c, b, ink, rtl, badge));
        if (!badge && !b.sideBadge().isEmpty()) {
            View side = (View) Names.get(v, b.charging() ? "mOutsideChargeView" : "mOutsideSaveView");
            if (visible(side)) slots.draw(side, new Picture(b, ink, rtl, 2), 8, 16,
                    c -> painter.sideBadge(c, b, ink, rtl));
        }
    }

    static Battery power(View v, int level, boolean inside) {
        Label label = inside ? Label.INSIDE : Label.OFF;
        boolean save = Names.flag(v, "mIsPowerSave") && !Names.flag(v, "mIsPlugged");
        if (!Names.flag(v, "mIsCharging")) return new Battery(level, Charge.NONE, save, label);
        // onBatteryUpdate chooses one image manager, then publishes these flags on completion.
        long flags = Names.longNumber(v, "mBatteryStateFlags");
        if (flags < 0 || (flags & 3) != 3 || Names.number(v,"mLastLevel") != level) return null;
        Object manager = Names.get(v, (flags & 512) != 0 ? "mBatteryNewStyleImageManager" : "mHwBatteryImageSourceManager");
        if (manager == null) return null;
        boolean wireless = Names.flag(manager, "mIsWirelessCharge");
        boolean fast = (flags & 8192) != 0, superFast = (flags & 16384) != 0;
        if (fast != Names.flag(manager, "mIsQuickWirelessStatus")
                || superFast != Names.flag(manager, "mIsSuperWirelessStatus")) return null;
        boolean quick = fast || !wireless && Names.flag(v, "mIsQuickStatus");
        boolean rapid = superFast || !wireless && Names.flag(v, "mIsSuperQuickStatus");
        Charge charge = quick ? Charge.QUICK : rapid ? Charge.SUPER : Charge.NORMAL;
        return new Battery(level, charge, false, label, wireless);
    }

    private void wifi(View v) {
        if (!visible(v)) return;
        View body = Names.find(v, "wifi_signal");
        if (!visible(body)) return;
        Wifi state = RadioModels.wifi(v, body);
        if (state != null) {
            // Badge views stay in their own position. Warnings and hotspot indicators keep their native art.
            int ink = tint.image(body);
            if (Color.alpha(ink) == 0) return;
            View data = Names.find(v, "wifi_inout");
            Flow flow = visible(data)?HostIcons.flow(RadioModels.resource(data)):Flow.NONE;
            if (visible(Names.find(v, "wifi_noInternet")) || visible(data)
                    && (flow==Flow.NONE || Color.alpha(tint.image(data))==0)) {
                slots.draw(body,new Picture(state,ink,false,0),state.width(),16,c -> painter.wifi(c,state,ink));
                return;
            }
            strip.offer(body, new Picture(state, ink, false, 0), state.width(),
                    c -> painter.wifi(c, state, ink));
            if (flow != Flow.NONE) {
                Wifi badge = new Wifi(state.bars(), state.generation(), state.plus(), flow, false, state.metered());
                int arrow = tint.image(data);
                if (Color.alpha(arrow) == 0) return;
                strip.offer(data, new Picture(badge, arrow, false, 1), badge.width(),
                        c -> painter.wifiBadge(c, badge, arrow));
            }
        }
    }

    private void network(Object system) {
        Object cluster = Names.get(system, "mSignalClusterView");
        if (!(cluster instanceof View group) || !visible(group)) return;
        View plane = Names.find(group, "airplane");
        if (visible(plane)) {
            mark(plane, Mark.AIRPLANE, tint.image(plane));
            return;
        }
        Object hd = Names.get(system, "mHd");
        if (hd instanceof View parent && parent.isShown() && parent.getAlpha() > 0
                && RadioModels.is(hd, "com.android.systemui.operatorname.HwOperatorIconParentView")) {
            technologyBadge((View) Names.get(hd, "mOperatorHdIcon"));
            technologyBadge((View) Names.get(hd, "mOperatorHdIcon1"));
            technologyBadge((View) Names.get(hd, "mOperatorHdIcon2"));
        }
        ViewGroup none = (ViewGroup) Names.get(system, "mNoSim");
        ViewGroup separate = (ViewGroup) Names.get(system, "mMobileCombo");
        ViewGroup stack = (ViewGroup) Names.get(system, "mStackedMobileIcons");
        if (visible(none) && none.getChildCount() == 1 && visible(none.getChildAt(0))) {
            mark(none, Mark.NO_SIM, tint.image(none.getChildAt(0)));
        }
        boolean hasStack = visible(stack);
        if (hasStack == visible(separate)) return;
        ViewGroup target = hasStack ? stack : separate;
        Signal signal = hasStack ? RadioModels.dual(stack) : RadioModels.normal(separate, tint);
        if (signal == null) return;
        int ink = hasStack ? tint.stack(target) : tint.cells();
        if (Color.alpha(ink) == 0) return;
        float budget = target.getWidth() / density;
        // A dual-row native source carries no second technology label. Never infer one.
        Mobile mobile = signal.measure(hasStack ? 20 : signal.second() == null ? Float.MAX_VALUE : budget);
        strip.offer(target, new Picture(signal, ink, rtl, mobile.mode().ordinal()), mobile.width(),
                c -> painter.network(c, signal, mobile, ink, rtl));
    }

    private void technologyBadge(View target) {
        if (!visible(target)) return;
        Mark hd = HostIcons.mark(RadioModels.resource(target));
        if (hd != Mark.HD && hd != Mark.VOLTE_PLUS) return;
        int ink=tint.image(target);
        if (Color.alpha(ink)==0) return;
        if (target.getParent() instanceof ViewGroup parent) {
            for (int i=0;i<parent.getChildCount();i++) {
                View other=parent.getChildAt(i);
                if (other!=target && visible(other)) {
                    // A SIM number/superscript is positioned against this particular badge.
                    slots.draw(target,new Picture(hd,ink,rtl,0),hd.width,16,c -> painter.mark(c,hd,ink,rtl));
                    return;
                }
            }
        }
        mark(target,hd,ink);
    }

    private void more(ViewGroup container) {
        if (visible(container) && !Names.flag(container, "mIsInWidthAnim")
                && !Names.flag(container, "mIsInAlphaAnim")) systemIcons(container);
    }

    private void systemIcons(ViewGroup container) {
        if (!visible(container)) return;
        for (int i = 0; i < container.getChildCount(); ++i) {
            View v = container.getChildAt(i);
            if (!(v instanceof ImageView image) || !visible(v)
                    || !RadioModels.is(v, "com.android.systemui.statusbar.StatusBarIconView")
                    || Names.number(v, "mVisibleState") != 0 || image.getDrawable() == null
                    || Names.get(v, "mNotification") != null || Names.flag(v, "mBlocked")
                    || Names.get(v, "mNumberBackground") != null || Names.flag(v, "mShowsConversation")) continue;
            // Only resource icons from the SystemUI package, never notification icons or URI data.
            Object state = Names.get(v, "mIcon");
            if (state == null || state.getClass() == inaccessibleIcon) continue;
            Object raw;
            try { raw = Names.get(state, "icon"); }
            catch (RuntimeException inaccessible) {
                inaccessibleIcon = state.getClass();
                continue;
            }
            if (!(raw instanceof Icon icon) || icon.getType() != Icon.TYPE_RESOURCE
                    || !"com.android.systemui".equals(icon.getResPackage())) continue;
            String name = Names.drawable(v, icon.getResId());
            Mark mark = HostIcons.mark(name);
            int filtered = Names.number(v, "mCurrentSetColor");
            int ink = image.getColorFilter() != null && filtered != 0 ? filtered : tint.image(v);
            if (Color.alpha(ink) == 0) continue;
            if (mark != null) mark(v, mark, ink);
            else {
                Accessory device = HostIcons.accessory(name);
                if (device != null)
                    slots.draw(v, new Picture(device, ink, false, 0), device.width(), 16,
                            c -> painter.accessory(c, device, ink));
            }
        }
    }

    private void mark(View v, Mark mark, int tint) {
        if (Color.alpha(tint) == 0) return;
        strip.offer(v, new Picture(mark, tint, rtl, 0), mark.width, c -> painter.mark(c, mark, tint, rtl));
    }

    private void clearStyle() {
        Style old = style;
        style = null;
        carrier = null;
        try { strip.close(); }
        finally {
            try { releaseClock(); }
            finally {
                try { budget.close(); }
                finally { if (old!=null) old.close(); }
            }
        }
    }

    @Override public void close() {
        try { slots.close(); }
        finally { clearStyle(); }
    }
}
