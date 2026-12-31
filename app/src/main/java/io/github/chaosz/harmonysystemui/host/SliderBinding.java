package io.github.chaosz.harmonysystemui.host;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.view.ViewParent;
import android.widget.SeekBar;
import io.github.chaosz.harmonysystemui.core.SliderRules;
import io.github.chaosz.harmonysystemui.ui.Ui;

/**
 * Honor tracks are vertical. Keep the existing thumb model, icon animation, blur, hit
 * test, vibration, mirroring and policy. Radius is a drawing property on the verified
 * HnCentralSlider. Never replace its progress drawable or write a level.
 */
final class SliderBinding implements Binding {
    private static final Class<?>[] RADIUS = {int.class};
    private final View root;
    private Style lease;
    private SeekBar bar;
    private View frame;
    private int width, height;

    SliderBinding(View root) { this.root = root; }

    @Override public void update() {
        if (!OverlaySlot.visible(root) || Names.flag(root,"isSliderViewFromDialog")
                || !(Names.get(root,"mSlider") instanceof SeekBar slider)
                || !(Names.get(root,"mSliderFrame") instanceof View container)
                || slider.getParent() != container || !OverlaySlot.visible(container) || !OverlaySlot.visible(slider)
                || !slider.isEnabled() || slider.getMax() <= slider.getMin()
                || Names.get(slider,"mEnforcedAdmin") != null || !Names.flag(slider,"mIsVertical")
                || Names.flag(slider,"mIsGradient") || Names.flag(slider,"mShowBar") || Names.flag(slider,"mShowText")
                || Boolean.TRUE.equals(Names.call(root,"isMirrorView")) || !inGrid()) {
            close();
            return;
        }
        int w = slider.getWidth(), h = slider.getHeight();
        if (slider == bar && container == frame && w == width && h == height) return;
        close();
        if (slider.isPressed() || slider.isLayoutRequested() || w > h) return;
        int target = Math.min(Ui.dp(root.getContext(),SliderRules.RADIUS),w/2);
        if (target <= 0) return;
        bar = slider;
        frame = container;
        width = w;
        height = h;
        Style style = lease = new Style();
        int old = Names.number(bar,"mOriRadius");
        if (old != target) {
            style.restore(() -> {
                if (Names.number(slider,"mOriRadius") == target)
                    Names.call(slider,"setProgressRadius",RADIUS,old);
            });
            Names.call(bar,"setProgressRadius",RADIUS,target);
        }
        ColorStateList previous = bar.getProgressTintList();
        if (neutral(previous)) {
            ColorStateList ink = new ColorStateList(new int[][]{new int[0]}, new int[]{Color.WHITE});
            style.restore(() -> {
                if (slider.getProgressTintList() == ink) slider.setProgressTintList(previous);
            });
            slider.setProgressTintList(ink);
        }
        int line = Ui.dark(root.getContext()) ? 0x39ffffff : 0x66ffffff;
        Material.add(style,frame,SliderRules.RADIUS,false,0,line);
    }

    private static boolean neutral(ColorStateList tint) {
        if (tint == null || tint.isStateful()) return false;
        int color = tint.getDefaultColor();
        return color != Color.WHITE && Color.alpha(color) >= 160 && Color.red(color) >= 224
                && Color.green(color) == Color.red(color) && Color.blue(color) == Color.red(color);
    }

    private boolean inGrid() {
        ViewParent p = root.getParent();
        for (int i = 0; i < 10 && p != null; i++, p = p.getParent()) {
            if (RadioModels.is(p,Surface.GRID.host)) return !Names.flag(p,"isEditMode");
        }
        return false;
    }

    @Override public void close() {
        Style old = lease;
        lease = null;
        frame = null;
        bar = null;
        if (old != null) old.close();
    }
}
