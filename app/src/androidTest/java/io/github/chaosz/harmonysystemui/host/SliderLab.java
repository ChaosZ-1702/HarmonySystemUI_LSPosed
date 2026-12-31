package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import com.android.systemui.controllercenter.HnControlCenterContainer;
import io.github.chaosz.harmonysystemui.core.SliderRules;
import static io.github.chaosz.harmonysystemui.ui.Ui.dp;

/** Silent in-process brightness/volume fixtures. Never use display settings or device audio. */
final class SliderLab {
    private static final class Track extends SeekBar {
        boolean mIsVertical=true,mShowBar,mShowText,mIsGradient;
        Object mEnforcedAdmin;
        int mOriRadius=34, writes, changes;
        Track(Context c) {
            super(c);
            setMax(100);
            setProgress(42);
            setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
            setContentDescription("Sample volume");
            setOnSeekBarChangeListener(new OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar slider,int value,boolean fromUser) { changes++; }
                public void onStartTrackingTouch(SeekBar slider) {}
                public void onStopTrackingTouch(SeekBar slider) {}
            });
        }
        public void setProgressRadius(int radius) { mOriRadius=radius; writes++; }
    }

    private static final class SurfaceView extends FrameLayout {
        boolean isSliderViewFromDialog, mirror, auto=true;
        final FrameLayout mSliderFrame;
        final Track mSlider;
        final View icon;
        int actions;
        SurfaceView(Context c) {
            super(c);
            mSliderFrame=new FrameLayout(c);
            addView(mSliderFrame);
            mSlider=new Track(c);
            mSliderFrame.addView(mSlider);
            icon=new View(c);
            icon.setOnClickListener(v -> { actions++; auto=!auto; });
            mSliderFrame.addView(icon,100,100);
        }
        public boolean isMirrorView() { return mirror; }
    }
    private final Activity activity;
    private final LabRunner lab;
    private HnControlCenterContainer grid;
    private SurfaceView root;
    private Binding skin;
    private Track bar;
    private ColorStateList before;
    private Drawable drawable;

    SliderLab(Activity a, LabRunner lab) { this.activity=a; this.lab=lab; }

    private void mount() {
        grid=new HnControlCenterContainer(activity);
        root=new SurfaceView(activity);
        bar=root.mSlider;
        before=ColorStateList.valueOf(0xe8f9f9f9);
        bar.setProgressTintList(before);
        drawable=bar.getProgressDrawable();
        grid.addView(root,240,480);
        activity.setContentView(grid);
        skin=Ports.create(Surface.SLIDER,root);
    }

    private void checkStyled() {
        skin.update();
        int want=Math.min(dp(activity,SliderRules.RADIUS),bar.getWidth()/2);
        lab.check(bar.mOriRadius==want && bar.getProgressTintList().getDefaultColor()==Color.WHITE,
                "in-grid vertical track "+bar.mOriRadius+" wanted "+want);
    }

    private void checkStock(String reason) {
        skin.update();
        lab.check(bar.mOriRadius==34 && bar.getProgressTintList()==before && !root.mSliderFrame.getClipToOutline(),
                "stock track during "+reason);
    }

    private void events() {
        checkStyled();
        int writes=bar.writes;
        for(int i=0;i<60;i++) skin.update();
        lab.check(bar.writes==writes && bar.changes==0 && bar.getProgress()==42,"no idle or level writes");
        lab.check(root.icon.performClick() && root.actions==1 && !root.auto,"one auto action");
        checkStyled();
        lab.check(root.icon.performClick() && root.actions==2 && root.auto,"one manual action");
        bar.setProgress(37);
        checkStyled();
        lab.check(bar.changes==1 && bar.getProgress()==37 && bar.getProgressDrawable()==drawable,
                "keep newer native level and drawable");
        lab.check(bar.getAccessibilityLiveRegion()==View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
                && "Sample volume".contentEquals(bar.getContentDescription()),"accessibility preserved");
        lab.check(bar.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,null)
                && bar.getProgress()>37 && bar.changes==2,"one platform keyboard/accessibility change");
        bar.mIsGradient=true; checkStock("safety gradient");
        bar.mIsGradient=false; checkStyled();
        bar.mShowText=true; checkStock("large volume tip");
        bar.mShowText=false; checkStyled();
        bar.mShowBar=true; checkStock("alternate thumb");
        bar.mShowBar=false; checkStyled();
        bar.setEnabled(false); checkStock("blocked");
        bar.setEnabled(true); checkStyled();
        bar.mEnforcedAdmin=new Object(); checkStock("admin policy");
        bar.mEnforcedAdmin=null; checkStyled();
        bar.mIsVertical=false; checkStock("unsupported track");
        bar.mIsVertical=true; checkStyled();
        root.mirror=true; checkStock("mirror");
        root.mirror=false; checkStyled();
        root.isSliderViewFromDialog=true; checkStock("dialog");
        root.isSliderViewFromDialog=false; checkStyled();
        grid.isEditMode=true; checkStock("reorder");
        grid.isEditMode=false; checkStyled();
        bar.setProgressRadius(71);
        ColorStateList newColor=ColorStateList.valueOf(0xffd36000);
        bar.setProgressTintList(newColor);
        skin.update(); skin.close(); skin.close();
        lab.check(bar.mOriRadius==71 && bar.getProgressTintList()==newColor,"newer style wins");
        skin.update();
        lab.check(bar.getProgressTintList()==newColor,"non-neutral color respected");
        skin.close();
        lab.check(bar.mOriRadius==71 && bar.changes==2,"no redundant change while reverting");
    }

    void run() {
        lab.ui(this::mount);
        lab.frames();
        try { lab.ui(this::events); }
        finally { lab.ui(skin::close); }
    }
}
