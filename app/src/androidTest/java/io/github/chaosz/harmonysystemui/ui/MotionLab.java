package io.github.chaosz.harmonysystemui.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import io.github.chaosz.harmonysystemui.core.Effects;
import io.github.chaosz.harmonysystemui.core.Samples;
import java.util.function.BiConsumer;

/** Step the same Android animators deterministically on the application's main thread. */
public final class MotionLab {
    private static <T> T field(Object owner,String key,Class<T> type) {
        try {
            var field=owner.getClass().getDeclaredField(key);
            field.setAccessible(true);
            return type.cast(field.get(owner));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    public static void run(Activity ctx,BiConsumer<Boolean,String> check) {
        FrameLayout root=new FrameLayout(ctx);
        SampleBar bar=new SampleBar(ctx,Samples.NORMAL,0xffffffff,true);
        View first=new View(ctx), last=new View(ctx);
        root.addView(first,32,32);
        root.addView(last,32,32);
        root.addView(bar,1440,140);
        ctx.setContentView(root);
        root.layout(0,0,1440,512);
        bar.layout(0,0,1440,140);
        check.accept(bar.isAttachedToWindow() && bar.isShown(),"attached timeline");
        boolean contrast=Ui.highContrast(ctx);
        boolean enabled=ValueAnimator.areAnimatorsEnabled() && !contrast
                && !ctx.getSystemService(AccessibilityManager.class).isTouchExplorationEnabled();
        RowMotion rows=new RowMotion();
        rows.add(first,0);
        rows.add(last,4);
        rows.play(true,root);
        if (enabled) {
            ValueAnimator entering=field(rows,"motion",ValueAnimator.class);
            check.accept(entering!=null && entering.getDuration()==378,"row span");
            entering.setCurrentPlayTime(70);
            check.accept(first.getAlpha()>0 && last.getAlpha()==0 && first.getScaleY()>Effects.ROW_SCALE
                    && last.getScaleX()==Effects.ROW_SCALE,"row opacity and scale are staggered");
            check.accept(first.getTranslationY()==last.getTranslationY() && first.getTranslationY()<0
                    && first.getTranslationY()>-150,"row translations start together");
            float before=first.getAlpha();
            rows.play(false,root);
            ValueAnimator exit=field(rows,"motion",ValueAnimator.class);
            check.accept(exit!=null && !entering.isStarted() && exit.getDuration()==250
                    && Math.abs(first.getAlpha()-before)<.005f,"reverse from current pose");
            exit.setCurrentPlayTime(60);
            check.accept(first.getAlpha()<before && last.getAlpha()==0,"exit runs once");
            check.accept(rows.stop() && !exit.isStarted(),"interrupted");
            rows.play(true,root);
            field(rows,"motion",ValueAnimator.class).end();
        }
        check.accept(!rows.stop() && first.getAlpha()==1 && last.getScaleY()==1 && last.getTranslationY()==0,
                "neutral rows after finish or disabled animation");
        rows.clear();

        Bitmap bitmap=Bitmap.createBitmap(1440,160,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);
        ScrollShade shade=new ScrollShade(root);
        shade.update(true);
        ValueAnimator fade=field(shade,"entrance",ValueAnimator.class);
        if (fade!=null) {
            check.accept(fade.getDuration()==300,"scroll fade duration");
            fade.setCurrentPlayTime(200);
        }
        shade.draw(canvas);
        check.accept((bitmap.getPixel(700,1)!=0)==!contrast,"header gradient follows contrast");
        shade.update(false);
        bitmap.eraseColor(0);
        shade.draw(canvas);
        check.accept(bitmap.getPixel(700,1)==0 && (fade==null || !fade.isStarted()),"no leftover header");

        IconMotion icons=field(bar,"icons",IconMotion.class);
        bar.draw(canvas);
        bar.setSample(Samples.SWAP);
        if (enabled) {
            ValueAnimator insert=field(icons,"motion",ValueAnimator.class);
            check.accept(insert!=null && insert.getDuration()==200,"insert");
            insert.setCurrentPlayTime(80);
            bar.draw(canvas);
            bar.setSample(Samples.SAVE);
            check.accept(!insert.isStarted() && icons.count()>0,"new transition replaces old one");
            ValueAnimator remove=field(icons,"motion",ValueAnimator.class);
            remove.setCurrentPlayTime(50);
            check.accept(icons.remaining()>0 && icons.remaining()<1,"outgoing fades");
            bar.draw(canvas);
            remove.setCurrentPlayTime(100);
            check.accept(icons.remaining()==0,"100ms remove");
        } else check.accept(!icons.stop(),"no motion allowed");
        for (Samples sensitive:new Samples[]{Samples.CAPSULE,Samples.LOCKED,Samples.IMMERSIVE}) {
            bar.setSample(sensitive);
            bar.draw(canvas);
            check.accept(icons.count()==0 && !icons.stop(),"sensitive scene resets immediately");
            bar.setSample(Samples.NORMAL);
            check.accept(!icons.stop(),"no animation from sensitive scene");
            bar.setSample(Samples.SWAP);
        }
        bar.setCutout(670,750);
        check.accept(!icons.stop(),"cutout change");
        bar.draw(canvas);
        bar.setSample(Samples.SAVE);
        root.removeView(bar);
        check.accept(!icons.stop(),"detached icons");
        bitmap.recycle();
    }
}
