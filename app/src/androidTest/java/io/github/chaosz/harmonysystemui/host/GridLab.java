package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import com.android.systemui.controllercenter.views.TileGridItemContainer;
import io.github.chaosz.harmonysystemui.core.Controls;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

final class GridLab {
    static final class Container extends com.android.systemui.controllercenter.HnControlCenterContainer {
        boolean isEditMode, isDragging, isResizing, isDraggingIndicator, isTransitioning;
        boolean mIsSwapFadeRunning;
        int dragLineIndicatorPosition = 2, dragLineDisplayLines = 2;
        Object gridTilesResult;
        int mUnitWidth=200, mUnitHeight=220, mMarginBetweenCol=30, mMarginBetweenRow=40;
        Container(Context c) { super(c); }
    }
    final Activity activity;
    final LabRunner lab;
    GridLab(Activity activity, LabRunner lab) { this.activity=activity; this.lab=lab; }
    Container grid;
    TileGridItemContainer location, flash, extra, wifi;
    GridBinding binding;
    Typeface original;
    int passes;

    private int active() {
        return highContrast(activity)?0xff0e419c:dark(activity)?0xff317af7:Controls.ACTIVE;
    }
    void run() {
        lab.ui(() -> {
            grid = new Container(activity);
            grid.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            location = add("location",0,0);
            extra = add("untouched",0,1);
            flash = add("flashlight",1,0);
            wifi = add("wifi",1,1);
            var face=location.tileView;
            face.mActiveBg.setAlpha(0);
            face.mBigActiveBg = new View(activity);
            face.mBigActiveBg.setBackgroundColor(0xff393b39);
            face.addView(face.mBigActiveBg,0,new FrameLayout.LayoutParams(-1,-1));
            face.mNormalTextView = new android.widget.TextView(activity);
            face.mNormalTextView.setTextColor(0xff113366);
            face.addView(face.mNormalTextView,80,50);
            original = flash.tileView.mLabel.getTypeface();
            binding = new GridBinding(grid,Controls.DEFAULT);
            grid.getViewTreeObserver().addOnPreDrawListener(() -> { passes++; return true; });
            activity.setContentView(grid);
        });
        lab.frames();
        advance();
        advance();
        lab.ui(() -> {
            lab.check(flash.getTop() == 0 && location.getTop() == 260, "move matching slots only");
            lab.check(extra.getLeft() == 230 && extra.getTop() == 0, "unrecognized spec");
            lab.check(flash.tileView.mLabel.getTypeface() != original, "new face");
            lab.check(pixel() == active(), "only confirmed on receives blue");
            var icon = flash.tileView.mIcon;
            lab.check(icon.mIcon.getImageAlpha()==0 && whitePixels(icon.mIcon)>100, "white silhouette over blue");
            lab.check(wifi.tileView.mIcon.mIcon.getImageAlpha()==0 && whitePixels(wifi.tileView.mIcon.mIcon)>100,
                    "replace confirmed stationary Wi-Fi");
            icon.stateRecord.inAnim = true;
            binding.update();
            lab.check(icon.mIcon.getImageAlpha()==255 && pixel()==0xff532144,"keep native icon animation");
            icon.stateRecord.inAnim = false;
            icon.stateRecord.state = 1;
            binding.update();
            lab.check(pixel()==0xff532144,"stale icon record");
            flash.tileView.report(2).slash = new Object();
            binding.update();
            lab.check(pixel()==0xff532144, "slash override");
            flash.tileView.report(2).slash = null;
            flash.tileView.mIconFrame.setAlpha(.38f);
            binding.update();
            lab.check(pixel()==0xff532144, "lock gate");
            flash.tileView.mIconFrame.setAlpha(1);
            icon.stateRecord.spec = "wifi";
            binding.update();
            lab.check(pixel()==0xff532144, "stale icon identity");
            var filter = new android.graphics.PorterDuffColorFilter(0xff753900,android.graphics.PorterDuff.Mode.SRC_IN);
            wifi.tileView.mIcon.mIcon.setColorFilter(filter);
            flash.tileView.report(2);
            binding.update();
            lab.check(wifi.tileView.mIcon.mIcon.getColorFilter()==filter, "keep newer filter");
            lab.check(icon.mIcon.getImageAlpha()==0 && pixel()==active(),"recover normal pairing");
            var face=location.tileView;
            lab.check(face.mNormalTextView.getCurrentTextColor()==0xffffffff, "active label foreground");
            face.report(1);
            binding.update();
            lab.check(face.mNormalTextView.getCurrentTextColor()==0xff113366, "caption release");
            face.report(2);
            binding.update();
            face.mNormalTextView.setTextColor(0xff224466);
            face.report(0);
            binding.update();
            lab.check(face.mNormalTextView.getCurrentTextColor()==0xff224466,"preserve changed host color");
            face.report(2);
            face.mActiveBg.setAlpha(1);
            binding.update();
            lab.check(face.mIcon.mIcon.getImageAlpha()==255,"ambiguous active layer");
            face.mActiveBg.setAlpha(0);
            binding.update();
            tap(80,80);
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(location.clicked==0 && flash.clicked==1, "hit target follows physical tile");
            flash.tileView.performLongClick();
            lab.check(flash.held==1, "native hold once");
            flash.tileView.report(2).isTransient = true;
            binding.update();
            lab.check(pixel()==0xff532144, "pending state");
            flash.tileView.report(2).isTransient = false;
            flash.tileView.report(2).disabledByPolicy = true;
            binding.update();
            lab.check(pixel()==0xff532144, "policy state");
            flash.tileView.report(1).disabledByPolicy = false;
            binding.update();
            lab.check(pixel()==0xff532144, "rejected request");
            flash.tileView.mState = 2;
            binding.update();
            lab.check(pixel()==0xff532144, "stale view");
            flash.tileView.report(2);
            binding.update();
            lab.check(pixel()==active(), "confirmed");
            grid.requestLayout();
            flash.tileView.report(2).disabledByPolicy = true;
            binding.update();
            lab.check(pixel()==0xff532144,"policy wins during relayout");
            flash.tileView.report(2).disabledByPolicy = false;
            binding.update();
            lab.check(pixel()==active(),"restored feedback during relayout");
            grid.setAlpha(.35f);
            var prior = flash.spec;
            flash.spec = new TileGridItemContainer.Spec("other");
            binding.update();
            lab.check(pixel()==0xff532144,"never stale when rebound during fade");
            flash.spec = prior;
            grid.setAlpha(1);
        });
        lab.frames();
        advance();
        lab.ui(() -> {
            lab.check(flash.getTop()==0 && location.getTop()==260,"relayout");
            int before = passes;
            for(int i=0;i<300;i++) binding.update();
            lab.check(!grid.isLayoutRequested() && passes==before,"idle traversal");
            grid.isEditMode=true;
            binding.update();
            lab.check(flash.getTop()==260 && location.getTop()==0,"system edit restores order");
            lab.check(pixel()==0xff532144 && !flash.tileView.mActiveBg.getClipToOutline(),"restore background");
            lab.check(flash.tileView.mLabel.getTypeface()==original,"restore font");
            lab.check(flash.tileView.mIcon.mIcon.getImageAlpha()==255, "restore icon alpha");
            grid.isEditMode=false;
            binding.pointer(true);
        });
        lab.frames();
        advance();
        advance();
        lab.ui(() -> {
            lab.check(flash.getTop()==260,"do not reorder under pointer");
            binding.pointer(false);
            binding.update();
            lab.check(flash.getTop()==0,"pointer released");
            binding.pointer(true);
            flash.layout(0,260,200,480);
            location.layout(0,0,200,220);
            binding.update();
            lab.check(flash.getTop()==0 && location.getTop()==260,"retain press on equivalent relayout");
            flash.layout(0,261,200,481);
            binding.update();
            lab.check(flash.getTop()==261 && location.getTop()==0,"yield to changed native geometry");
            flash.layout(0,260,200,480);
            binding.pointer(false);
            binding.update();
            lab.check(flash.getTop()==0 && location.getTop()==260,"reacquire when settled");
            grid.dragLineDisplayLines=1;
            binding.update();
            lab.check(flash.getTop()==260,"fold boundary");
            grid.dragLineDisplayLines=2;
            binding.update();
            lab.check(flash.getTop()==0,"same zone");
            binding.close();
            binding.close();
            lab.check(flash.getTop()==260 && location.getTop()==0,"idempotent rollback");
        });
        lab.frames();
        lab.ui(() -> binding = new GridBinding(grid,Controls.DEFAULT.system(true)));
        advance();
        advance();
        lab.ui(() -> {
            lab.check(flash.getTop()==260,"native order");
            binding.close();
        });
    }

    void advance() { lab.ui(binding::update); lab.frames(); }

    TileGridItemContainer add(String key,int row,int col) {
        var item = new TileGridItemContainer(activity,key,row,col);
        var params = new FrameLayout.LayoutParams(200,220);
        params.topMargin=row*260;
        params.leftMargin=col*230;
        grid.addView(item,params);
        return item;
    }

    void tap(float x,float y) {
        long t=SystemClock.uptimeMillis();
        for(int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            var event=MotionEvent.obtain(t,t+a*48,a,x,y,0);
            grid.dispatchTouchEvent(event);
            event.recycle();
        }
    }

    private static int whitePixels(View v) {
        Bitmap bitmap=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bitmap));
        int count=0;
        for(int x=0;x<v.getWidth();x++) for(int y=0;y<v.getHeight();y++)
            if(bitmap.getPixel(x,y)==0xffffffff) count++;
        bitmap.recycle();
        return count;
    }

    int pixel() {
        View bg=flash.tileView.mActiveBg;
        Bitmap bitmap=Bitmap.createBitmap(bg.getWidth(),bg.getHeight(),Bitmap.Config.ARGB_8888);
        bg.draw(new Canvas(bitmap));
        int color=bitmap.getPixel(bg.getWidth()/2,bg.getHeight()/2);
        bitmap.recycle();
        return color;
    }
}
