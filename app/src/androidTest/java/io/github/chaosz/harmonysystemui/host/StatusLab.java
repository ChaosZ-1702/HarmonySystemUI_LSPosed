package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Samples;
import io.github.chaosz.harmonysystemui.ui.Glyphs;
import io.github.chaosz.harmonysystemui.ui.SampleBar;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

final class StatusLab {
    private final Activity activity;
    private final LabRunner lab;
    private int clicks, frames;
    private FrameLayout parent;
    private View source;
    private ImageView signal;
    private final OverlaySlot visual = new OverlaySlot();
    private int left, top;
    private Bar root;
    private BarBinding binding;

    StatusLab(Activity activity, LabRunner lab) { this.activity = activity; this.lab = lab; }

    void run() throws Exception {
        lab.ui(() -> {
            parent = new FrameLayout(activity);
            source = new View(activity);
            source.setBackgroundColor(Color.RED);
            source.setContentDescription("synthetic icon");
            source.setOnClickListener(v -> clicks++);
            parent.addView(source, 140, 140);
            parent.setPadding(48, 180, 48, 48);
            activity.setContentView(parent);
        });
        lab.frames();
        lab.ui(() -> {
            int[] where = new int[2];
            source.getLocationInWindow(where);
            left = where[0];
            top = where[1];
            lab.check(source.getTransitionAlpha() == 1 && source.isAttachedToWindow(), "original");
            try {
                visual.show(source, 0, 16, 16, c -> { throw new IllegalStateException("paint"); });
                throw new AssertionError("missing synthetic failure");
            } catch (IllegalStateException expected) {
                lab.check(source.getTransitionAlpha() == 1, "no handoff on raster failure");
            }
            for (int i = 0; i < 60; ++i) visual.show(source, 1, 16, 16, c -> {
                frames++;
                c.drawColor(Color.BLUE);
            });
            lab.check(source.getTransitionAlpha() == 0 && source.getAlpha() == 1, "no double rendering");
            lab.check(source.isClickable() && "synthetic icon".contentEquals(source.getContentDescription()),
                    "semantics unchanged");
            lab.check(frames == 1, "unchanged frame cache");
            tap(MotionEvent.ACTION_DOWN);
            tap(MotionEvent.ACTION_UP);
        });
        lab.frames();
        lab.check(clicks == 1, "single native input");
        lab.check(pixel(left + 20, top + 20) == Color.BLUE, "rendered in same window");
        lab.ui(() -> { visual.close(); visual.close(); });
        lab.frames();
        lab.check(pixel(left + 20, top + 20) == Color.RED, "native pixels restored");
        leafOrder();
        lab.ui(() -> {
            source.setTransitionAlpha(.4f);
            visual.show(source, 2, 16, 16, c -> { throw new AssertionError("suppressed"); });
            lab.check(source.getTransitionAlpha() == .4f, "external animation wins");
            source.setTransitionAlpha(1);
            root = new Bar(activity);
            activity.setContentView(root);
        });
        lab.frames();
        lab.ui(() -> {
            binding = (BarBinding) Ports.create(Surface.BAR, root);
            binding.update();
            lab.check(root.battery().getTransitionAlpha() == 0, "battery handoff");
            root.mSystemIconArea.mBatteryView.mLevel = 9;
            binding.update();
            root.mHasCapsuleShown = true;
            binding.update();
            lab.check(root.battery().getTransitionAlpha() == 1, "capsule transfer");
            root.mHasCapsuleShown = false;
            root.mHasAndShowCapsule = true;
            binding.update();
            lab.check(root.battery().getTransitionAlpha()==1,"phone handoff before layout change");
            root.mHasAndShowCapsule=false;
            root.mIsInWidthAnim=true;
            binding.update();
            lab.check(root.battery().getTransitionAlpha()==1,"width animation yields");
            root.mIsInWidthAnim=false;
            binding.update();
            lab.check(root.battery().getTransitionAlpha() == 0, "normal bar returns");
            root.mSystemIconArea.mBatteryView.mLevel = -1;
            binding.update();
            lab.check(root.battery().getTransitionAlpha() == 1, "unknown native state");
            binding.close();
            lab.check(root.mClockArea.getFontFeatureSettings() == null, "clock style restore");
            samplePixels();
        });
        for (boolean rtl : new boolean[]{false,true}) stableCapsule(rtl);
    }

    private void stableCapsule(boolean rtl) throws InterruptedException {
        lab.ui(() -> {
            root.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            root.mSystemIconArea.mBatteryView.mLevel = 88;
            root.mHasCapsuleShown = root.mHasAndShowCapsule = root.mSystemIconArea.mIsCapsuleShown = true;
        });
        lab.frames();
        lab.ui(() -> {
            var system = root.mSystemIconArea;
            int center = root.mNotchMiddle = root.getWidth() / 2;
            int gap = (int)Math.ceil(4 * root.getResources().getDisplayMetrics().density);
            int[] xy = new int[2];
            root.battery().getLocationOnScreen(xy);
            int left = xy[0], right = left + root.battery().getWidth();
            lab.check(rtl ? left > center : right < center, "symmetric capsule input");
            int a = root.mCapsuleLeft = system.mCapsuleLeft = rtl ? center - 20 : right + gap;
            int b = root.mCapsuleRight = system.mCapsuleRight = rtl ? left - gap : center + 20;
            root.mCapsuleGap = 0;
            covered(true,"touching gap fits");
            covered(true,"stable admission on second pass");
            if (rtl) root.mCapsuleRight = system.mCapsuleRight = b + 1;
            else root.mCapsuleLeft = system.mCapsuleLeft = a - 1;
            covered(false,"one pixel into activity gap");
            root.mCapsuleLeft=a;
            root.mCapsuleRight=b;
            covered(false,"stale system edges");
            system.mCapsuleLeft=a;
            system.mCapsuleRight=b;
            root.mCapsuleGap=gap+1;
            covered(false,"larger host gap wins");
            root.mCapsuleGap=gap;
            covered(true,"corrected geometry");
            system.setTranslationX(rtl?-2:2);
            covered(false,"parent translation");
            system.setTranslationX(0);
            system.setScaleX(.98f);
            covered(false,"parent scale");
            system.setScaleX(1);
            system.setAlpha(.5f);
            covered(false,"parent alpha");
            system.setAlpha(1);
            root.mIsKeyGuard=true;
            covered(false,"keyguard");
            root.mIsKeyGuard=false;
            root.mIsCollapsed=true;
            covered(false,"collapsed");
            root.mIsCollapsed=false;
            root.mIsLeftCornerNotch=true;
            covered(false,"corner notch");
            root.mIsLeftCornerNotch=false;
            system.mIsInAlphaAnim=true;
            covered(false,"reverse fade");
            system.mIsInAlphaAnim=false;
            system.mIsColoredCapsuleShown=true;
            covered(false,"color");
            system.mIsColoredCapsuleShown=false;
            system.mIsOverlay=true;
            covered(false,"overlay bar");
            system.mIsOverlay=false;
            covered(true,"first safe frame");
            root.mHasCapsuleShown=root.mHasAndShowCapsule=false;
            covered(false,"reverse handoff");
            system.mIsCapsuleShown=false;
            covered(true,"activity gone");
            binding.close();
            lab.check(root.battery().getTransitionAlpha()==1,"no activity residue");
        });
    }

    private void covered(boolean applied, String condition) {
        binding.update();
        lab.check(root.battery().getTransitionAlpha()==(applied ? 0 : 1), "activity " + condition);
        if (root.mHasCapsuleShown) lab.check(root.mClockArea.getFontFeatureSettings()==null,
                "clock spacing left to system");
    }

    private void leafOrder() throws InterruptedException {
        int[] badgePoint = new int[2], signalPoint = new int[2];
        lab.ui(() -> {
            signal = new ImageView(activity);
            signal.setImageDrawable(new android.graphics.drawable.ColorDrawable(Color.RED));
            parent.addView(signal,140,140);
            View badge = new View(activity);
            badge.setBackgroundColor(Color.GREEN);
            parent.addView(badge,40,40);
            badge.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
                // A START-aligned badge hugs the opposite edge of the signal in RTL.
                v.getLocationInWindow(badgePoint);
                badgePoint[0] += v.getWidth()/2;
                badgePoint[1] += v.getHeight()/2;
            });
        });
        lab.frames();
        lab.ui(() -> {
            signal.getLocationInWindow(signalPoint);
            int x = badgePoint[0] - signalPoint[0], y = badgePoint[1] - signalPoint[1];
            lab.check(x >= 0 && x < signal.getWidth() && y >= 0 && y < 40, "badge overlaps signal");
            signalPoint[0] += signal.getWidth()/2;
            signalPoint[1] += signal.getHeight()/2;
            visual.show(signal,1,16,16,c -> c.drawColor(Color.BLUE));
            lab.check(signal.getTransitionAlpha()==1 && signal.getImageAlpha()==0,"leaf handoff");
        });
        lab.frames();
        lab.check(pixel(badgePoint[0],badgePoint[1])==Color.GREEN &&
                pixel(signalPoint[0],signalPoint[1])==Color.BLUE,
                "no-internet sibling remains above the new signal");
        lab.ui(visual::close);
        lab.frames();
        lab.check(pixel(badgePoint[0],badgePoint[1])==Color.GREEN &&
                pixel(signalPoint[0],signalPoint[1])==Color.RED,
                "leaf and badge both restored");
        lab.ui(() -> {
            visual.show(signal,2,16,16,c -> c.drawColor(Color.BLUE));
            signal.setImageAlpha(143);
            visual.show(signal,3,16,16,c -> {throw new AssertionError("image animation");});
            lab.check(signal.getImageAlpha()==143,"host alpha update wins");
        });
    }

    private void samplePixels() {
        Bitmap frame = Bitmap.createBitmap(1280, 150, Bitmap.Config.ARGB_8888);
        boolean symbols;
        try (var input = activity.getAssets().open("status.bin")) { symbols = input.read() != -1; }
        catch (java.io.IOException expected) { symbols = false; }
        lab.check(Glyphs.size() == (symbols ? 223 : 0), "glyph table loaded");
        for (boolean rtl : new boolean[]{false, true}) {
            for (Samples sample : Samples.values()) {
                SampleBar v = new SampleBar(activity, sample, Color.BLACK, true);
                v.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                v.layout(0, 0, 1280, 150);
                frame.eraseColor(Color.WHITE);
                v.draw(new Canvas(frame));
                int painted = 0, edge = 0, green = 0;
                for (int y = 0; y < 150; y += 2) for (int x = 0; x < 1280; x += 2) {
                    int p = frame.getPixel(x,y);
                    if (p == 0xff32cc84) green++;
                    if (p == Color.WHITE) continue;
                    if (x < 12 || x > 1268) edge++;
                    if (Math.abs(x - 640) > 32) painted++;
                }
                lab.check(painted > 10 && edge == 0, "visible and inset " + sample);
                if (sample == Samples.LOCKED || sample == Samples.IMMERSIVE || sample == Samples.CAPSULE)
                    lab.check(green > 0, "privacy " + sample);
            }
        }
    }

    private int pixel(int x, int y) throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        Bitmap pixel = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        int[] status = {-1};
        lab.ui(() -> PixelCopy.request(activity.getWindow(), new Rect(x, y, x + 1, y + 1), pixel,
                result -> { status[0] = result; done.countDown(); }, new Handler(Looper.getMainLooper())));
        if (!done.await(3, TimeUnit.SECONDS) || status[0] != PixelCopy.SUCCESS)
            throw new AssertionError("window copy " + status[0]);
        return pixel.getPixel(0,0);
    }

    private void tap(int action) {
        long t = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(t,t,action,source.getX() + 25,source.getY() + 25,0);
        try { parent.dispatchTouchEvent(event); } finally { event.recycle(); }
    }

    static final class Bar extends com.android.systemui.statusbar.HwStatusbarContents {
        int mCapsuleLeft, mCapsuleRight, mNotchMiddle, mCapsuleGap;
        boolean mIsCollapsed;
        boolean mHasCapsuleShown, mHasColoredCapsuleShown, mIsLargeCapsule, mIsKeyGuard, mIsLeftCornerNotch;
        boolean mHasAndShowCapsule, mIsInScaleAnim, mIsInAlphaAnim, mIsInWidthAnim, mIsInWidthAnimButNoScale;
        final Bar mPhoneStatusBarAnimController=this, mIconAvoidCapsuleAnimController=this;
        public boolean isScaleOrBatteryAnimRunning() { return false; }
        final Icons mSystemIconArea;
        final TextView mClockArea;
        final android.graphics.Rect mTintArea = new android.graphics.Rect();
        final int mIconTint = 0xff1a1a1a;
        View mSystemIconUnstableArea, mOperatorNameArea;
        Bar(Context c) { this(c, new TextView(c)); }
        Bar(Context c, TextView time) {
            super(c);
            setPadding(0, 150, 0, 0);
            mClockArea = time;
            mClockArea.setText("10:08");
            addView(mClockArea, dp(c, 60), dp(c, 24));
            mSystemIconArea = new Icons(c);
            addView(mSystemIconArea, dp(c, 50), dp(c, 40));
        }
        View battery() { return mSystemIconArea.mBatteryView.mBatteryContainer; }
    }

    static final class Icons extends FrameLayout {
        boolean mIsCapsuleShown, mIsColoredCapsuleShown, mIsOverlay;
        boolean mIsInAlphaAnim, mIsInScaleAnim, mIsInWidthAnim;
        int mCapsuleLeft, mCapsuleRight;
        View mWifiCombo, mSignalClusterView;
        ViewGroup mStatusIcons, mNetIcons, mHd, mNoSim, mMobileCombo, mStackedMobileIcons;
        final Power mBatteryView;
        Icons(Context c) { super(c); addView(mBatteryView = new Power(c), MATCH, MATCH); }
    }

    static final class Power extends FrameLayout {
        boolean mIsInManufacturingState, mIsCapsuleExtremeStatus, mIsShowLargeCapsule;
        boolean mIsCharging, mIsSuperQuickStatus, mIsQuickStatus, mIsPowerSave, mIsPlugged;
        final Charger mBatteryNewStyleImageManager=new Charger(), mHwBatteryImageSourceManager=new Charger();
        long mBatteryStateFlags;
        int mLastLevel=57;
        int mLevel = 57, mTintColor = 0xff242424;
        View mInsideChargeView, mInsideSaveView, mOutsideChargeView, mOutsideSaveView;
        final FrameLayout mBatteryContainer;
        final TextView mInsidePercentView;
        Power(Context c) {
            super(c);
            addView(mBatteryContainer = new FrameLayout(c), dp(c, 30), dp(c, 16));
            mBatteryContainer.addView(mInsidePercentView = new TextView(c), MATCH, MATCH);
            mInsidePercentView.setText("57");
        }
    }

    static final class Charger {
        boolean mIsWirelessCharge, mIsQuickWirelessStatus, mIsSuperWirelessStatus;
    }
}
