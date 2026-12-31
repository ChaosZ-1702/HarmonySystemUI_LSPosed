package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RenderNode;
import android.view.View;
import android.widget.FrameLayout;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;
import com.android.systemui.statusbar.notification.row.NotificationBackgroundView;
import io.github.chaosz.harmonysystemui.core.Effects;
import io.github.chaosz.harmonysystemui.ui.Horizon;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Pixel and lifecycle checks on our own samples, without reading any other window. */
final class EffectsLab {
    final Activity app;
    final LabRunner lab;
    private HnExpandableNotificationRow row;
    private NotificationBackgroundView bg;
    private Horizon art;
    private Binding binding;
    private Bitmap bitmap;

    EffectsLab(Activity app,LabRunner lab) { this.app=app; this.lab=lab; }
    private boolean visible() {
        bitmap.eraseColor(Color.TRANSPARENT);
        bg.draw(new Canvas(bitmap));
        int x=bg.getWidth()/2;
        for(int y=0;y<8;y++) if(Color.alpha(bitmap.getPixel(x,y))!=0) return true;
        return false;
    }
    private void check(boolean expected, String message) {
        binding.update();
        lab.check(visible()==(expected && !highContrast(app)),message);
    }
    private void glass() {
        Style lease = new Style();
        Material visual = Material.add(lease,bg,24,true,0,0);
        lab.check(!visible() && Names.get(visual,"glass")==null && bg.getClipToOutline(),
                "clip-only cost independent of fill");
        for (int i=0;i<6;i++) {
            visual.tint(0xff237fc0,0x22ffffff);
            lab.check(visible() && Names.flag(visual,"painted"),"restore filled decoration");
            visual.tint(0,0);
            lab.check(!visible() && !Names.flag(visual,"painted"),"clear empty layer");
        }
        visual.tint(0,0x65ffffff);
        lab.check(visible() && Color.alpha(bitmap.getPixel(160,100))==0,"border only");
        lease.close();
        visual.tint(Color.BLACK,0);
        lab.check(!visible() && !bg.getClipToOutline(),"no decoration after owner release");
    }
    void run() {
        lab.ui(() -> {
            FrameLayout canvas = new FrameLayout(app);
            art = new Horizon(app);
            canvas.addView(art,MATCH,MATCH);
            row = new HnExpandableNotificationRow(app);
            row.mBackgroundNormal = bg = new NotificationBackgroundView(app);
            row.addView(bg,320,240);
            canvas.addView(row,320,240);
            bitmap = Bitmap.createBitmap(320,240,Bitmap.Config.ARGB_8888);
            app.setContentView(canvas);
            binding = Ports.create(Surface.ROW,row);
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(!visible(),"bare decoration");
            glass();
            for(int i=0;i<120;i++) binding.update();
            check(true,"edge");
            lab.check(!bg.isClickable() && !bg.isFocusable() && bg.getBackground()==null,"no interaction");
            lab.check(bitmap.getPixel(0,0)==0,"round corner");
            bg.mClipTopAmount=1; check(false,"clip top");
            bg.mClipTopAmount=0; bg.mBottomOverlap=2; check(false,"overlap");
            bg.mBottomOverlap=0; bg.mActualHeight=30; check(false,"shorter than radii");
            bg.mActualHeight=160; check(true,"eligible again");
            lab.check(bitmap.getPixel(160,170)==0,"bottom outside measured bounds");
            bg.mActualWidth=240; check(false,"narrow");
            bg.mActualWidth=-1; bg.mHwDrawableAlpha=.95f; check(false,"partially hidden");
            bg.mHwDrawableAlpha=1; bg.mPressed=true; check(false,"no feedback while pressed");
            bg.mPressed=false; bg.mBgIsColorized=true; check(false,"colored");
            bg.mBgIsColorized=false; row.mIsHeadsUp=true; check(false,"banner handoff");
            bg.mIsHeadsUpShowing=true;
            bg.mIsFromNotificationCenter=false;
            check(true,"single stable heads-up");
            boolean wide=app.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            lab.check(row.maxRadius==dp(app,wide?12:18),"phone heads-up corner");
            row.panel=true; check(false,"panel overlap");
            row.panel=false; row.pinned=false; check(false,"unpin hands back");
            row.pinned=true; row.animatingAway=true; check(false,"leaving banner");
            row.animatingAway=false; row.transition=true; check(false,"floating transition");
            row.transition=false; row.mEntry.mIsDynamicCard=true; check(false,"native live banner");
            row.mEntry.mIsDynamicCard=false; row.appLock=true; check(false,"masked banner");
            row.appLock=false; row.mEntry.mRemoteEditImeVisible=true; check(false,"replying banner");
            row.mEntry.mRemoteEditImeVisible=false; check(true,"stable return");
            row.mIsHeadsUp=false; check(false,"old banner background");
            bg.mIsHeadsUpShowing=false; bg.mIsFromNotificationCenter=true;
            check(true,"back to list");
            row.guts=true; check(false,"menu");
            row.guts=false; row.appLock=true; check(false,"app lock");
            row.appLock=false; row.mOnKeyguard=true; check(false,"lock screen");
            row.mOnKeyguard=false; check(true,"unlocked");
            binding.close();
            lab.check(!visible(),"no decoration after close");
            bitmap.recycle();
            art.progress(.6f);
        });
        lab.frames();
        final RenderNode[] saved = {null};
        lab.ui(() -> {
            if(Names.number(art,"step")>0) {
                saved[0] = (RenderNode)Names.get(art,"backdrop");
                lab.check(saved[0]!=null && saved[0].hasDisplayList(),"blur recorded");
                lab.check(Math.max(saved[0].getWidth(),saved[0].getHeight())<=Effects.MAX_BLUR_SIDE_PX,"bound blur");
            } else lab.check(Names.get(art,"backdrop")==null,"limited mode");
            art.progress(1);
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(Names.get(art,"backdrop")==saved[0],"sample reused");
            art.progress(0);
            lab.check(Names.get(art,"backdrop")==null && Names.number(art,"step")==0,"released on collapse");
            if(saved[0]!=null) lab.check(!saved[0].hasDisplayList(),"recording discarded");
        });
    }
}
