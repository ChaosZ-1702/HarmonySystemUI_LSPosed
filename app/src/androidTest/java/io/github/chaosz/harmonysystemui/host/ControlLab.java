package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.view.View;

final class ControlLab {
    final Activity a;
    final LabRunner lab;
    ControlLab(Activity a,LabRunner lab) { this.a=a; this.lab=lab; }

    static final class Media extends FrameLayout {
        TextView mFirstTitle,mSecondTitle,mNotPlayingText;
        SeekBar mMediaProgressBar;
        android.widget.ImageButton mActionPrev,mActionPlayPause,mActionNext;
        View mBackground,mMusicImage;
        Media(Context c) {
            super(c);
            mFirstTitle=new TextView(c);
            mSecondTitle=new TextView(c);
            mNotPlayingText=new TextView(c);
            mMediaProgressBar=new SeekBar(c);
            mBackground=new View(c);
            mMusicImage=new View(c);
            addView(mBackground,480,480);
            addView(mMusicImage,130,130);
            addView(mFirstTitle,440,140);
            addView(mSecondTitle,440,100);
            addView(mNotPlayingText,400,160);
            addView(mMediaProgressBar,480,120);
        }
    }

    static final class Header extends FrameLayout {
        TextView mTitle,mPluginText;
        View mSettingsButton, mPowerButton,mEditButton,mBtnAdd,mBtnDone,mBtnReset;
        Header(Context c) {
            super(c);
            mTitle=new TextView(c);
            mPluginText=new TextView(c);
            mEditButton=new View(c);
            addView(mTitle);
            addView(mPluginText);
            addView(mEditButton);
        }
    }

    static final class Slider extends FrameLayout {
        boolean isSliderViewFromDialog;
        View mSliderFrame;
        Slider(Context c,boolean dialog) {
            super(c);
            isSliderViewFromDialog=dialog;
            mSliderFrame=new View(c);
            addView(mSliderFrame);
        }
    }

    void run() {
        lab.ui(() -> {
            Media media=new Media(a);
            Typeface original=media.mFirstTitle.getTypeface();
            ColorStateList tint=media.mMediaProgressBar.getProgressTintList();
            int[] clicks={0};
            media.mMusicImage.setOnClickListener(v -> clicks[0]++);
            media.mMediaProgressBar.setProgress(63);
            Binding live=Ports.create(Surface.MEDIA,media);
            live.update(); live.update();
            lab.check(media.mFirstTitle.getTypeface()!=original,"media font");
            lab.check(media.mBackground.getClipToOutline(),"clip decorative background");
            lab.check(media.mMediaProgressBar.getProgress()==63,"no progress write");
            lab.check(media.mMusicImage.performClick() && clicks[0]==1,"media route single action");
            media.mMediaProgressBar.setProgress(44);
            Typeface recent=Typeface.MONOSPACE;
            media.mSecondTitle.setTypeface(recent);
            live.close(); live.close();
            lab.check(media.mFirstTitle.getTypeface()==original && media.mSecondTitle.getTypeface()==recent,
                    "restore unless overwritten");
            lab.check(media.mMediaProgressBar.getProgressTintList()==tint && media.mMediaProgressBar.getProgress()==44,
                    "preserve newer seek and original tint");
            lab.check(!media.mBackground.getClipToOutline(),"remove clip");

            Header header=new Header(a);
            Typeface before=header.mTitle.getTypeface();
            header.mEditButton.setOnClickListener(v-> clicks[0]++);
            Binding heading=Ports.create(Surface.HEADER,header);
            heading.update();
            lab.check(header.mTitle.getTypeface()!=before,"recognized header");
            lab.check(header.mEditButton.performClick() && clicks[0]==2,"native edit reachable once");
            heading.close();
            lab.check(header.mTitle.getTypeface()==before,"restore header");
            Slider slider=new Slider(a,false);
            var grid=new com.android.systemui.controllercenter.HnControlCenterContainer(a);
            grid.addView(slider);
            int[] colors={0};
            slider.mSliderFrame.setOnClickListener(v -> colors[0]++);
            Binding bar=Ports.create(Surface.SLIDER,slider);
            bar.update(); bar.update();
            slider.mSliderFrame.performClick();
            lab.check(colors[0]==1 && !slider.mSliderFrame.getClipToOutline(),"slider controls unchanged");
            bar.close();
            for(boolean fromDialog:new boolean[]{true,false}) {
                Slider detached=new Slider(a,fromDialog);
                Binding ignored=Ports.create(Surface.SLIDER,detached);
                ignored.update(); ignored.close();
                lab.check(!detached.mSliderFrame.getClipToOutline(),"no out-of-grid styling");
            }
        });
    }
}
