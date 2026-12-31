package io.github.chaosz.harmonysystemui.ui;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.animation.PathInterpolator;
import io.github.chaosz.harmonysystemui.core.Effects;

/** The preview uses a color fade instead of sampling a second copy of scrolling content. */
final class ScrollShade {
    private final View owner;
    private final GradientDrawable fade;
    private final int depth;
    private ValueAnimator entrance;
    private boolean visible;

    ScrollShade(View view) {
        owner=view;
        int surface = Ui.page(view.getContext());
        depth=Ui.dp(view.getContext(),Effects.HEAD_RADIUS);
        fade=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{surface, surface & 0xffffff});
        fade.setAlpha(0);
    }

    void update(boolean scrolled) {
        boolean show=scrolled && owner.isShown() && !Ui.highContrast(owner.getContext());
        if (visible==show) return;
        visible=show;
        if (entrance!=null) entrance.cancel();
        entrance=null;
        if (!show || !ValueAnimator.areAnimatorsEnabled()) {
            alpha(show ? 145 : 0);
            return;
        }
        entrance=ValueAnimator.ofInt(0,145);
        entrance.setDuration(Effects.HEAD_MS);
        entrance.setInterpolator(new PathInterpolator(.2f,0,.2f,1));
        entrance.addUpdateListener(a -> alpha((int)a.getAnimatedValue()));
        entrance.start();
    }

    private void alpha(int value) {
        fade.setAlpha(value);
        owner.invalidate();
    }

    void draw(Canvas c) {
        if (!visible) return;
        fade.setBounds(0,0,owner.getWidth(),Math.min(depth, owner.getHeight()/8));
        fade.draw(c);
    }
}
