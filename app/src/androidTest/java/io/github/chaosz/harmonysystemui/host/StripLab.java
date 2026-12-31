package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.android.systemui.statusbar.ResScalingDrawableWrapper;
import com.android.systemui.statusbar.SignalUnitNormalView;
import com.android.systemui.statusbar.phone.HwNotificationIconContainer;
import com.android.systemui.statusbar.pipeline.wifi.ui.model.HnWifiIcon$Visible;
import com.android.systemui.statusbar.pipeline.wifi.ui.view.HnModernStatusBarWifiView;
import io.github.chaosz.harmonysystemui.core.StatusRules.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static com.android.systemui.DrawingCatalog.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.dp;

/** Real Android layout and window pixels. All host identities and inputs are synthetic. */
final class StripLab {
    private final LabRunner lab;
    private final Activity activity;
    private StatusLab.Bar bar;
    private BarBinding binding;
    private HwNotificationIconContainer apps;
    private TextView name;
    private ViewGroup mobile;
    private View wifi, privacy;
    private float density;
    private final int[] origin=new int[2];
    private record Resource(int res) {}
    private record WifiModel(RadioLab.Mutable hnWifiIcon) {}

    StripLab(Activity a, LabRunner l) { activity=a; lab=l; }

    private void layer(FrameLayout parent, String key, String resource) {
        var image=new ImageView(parent.getContext());
        image.setId(id(key));
        image.setImageDrawable(new ResScalingDrawableWrapper(id(resource)));
        parent.addView(image,-1,-1);
    }

    private void mount(boolean rtl) {
        Context c=synthetic(activity);
        density=c.getResources().getDisplayMetrics().density;
        bar=new StatusLab.Bar(c);
        bar.setBackgroundColor(Color.WHITE);
        bar.setPadding(0,0,0,0);
        bar.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        bar.mClockArea.getLayoutParams().width=dp(c,51);
        apps=RadioLab.strip(bar);
        apps.mMaxIcons=8;
        bar.mSystemIconUnstableArea.setLayoutParams(new LinearLayout.LayoutParams(0,dp(c,28),1));
        name=new TextView(c);
        name.setText("Operator");
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bar.mOperatorNameArea=name;
        bar.addView(name,0,new LinearLayout.LayoutParams(dp(c,36),dp(c,24)));
        var right=bar.mSystemIconArea;
        right.getLayoutParams().width=dp(c,104);
        bar.battery().setBackgroundColor(Color.RED);
        privacy=new ImageView(c);
        privacy.setId(id("privacy_dot"));
        privacy.setBackgroundColor(Color.GREEN);
        var dot=new FrameLayout.LayoutParams(dp(c,10),dp(c,10),android.view.Gravity.END);
        dot.setMarginEnd(dp(c,18));
        right.addView(privacy,dot);
        privacy.setVisibility(View.INVISIBLE);
        var cluster=new LinearLayout(c);
        right.mSignalClusterView=cluster;
        right.addView(cluster,dp(c,80),dp(c,20));
        mobile=right.mMobileCombo=new LinearLayout(c);
        cluster.addView(mobile,dp(c,56),dp(c,18));
        for (int i=0;i<2;i++) {
            var unit=new SignalUnitNormalView(c);
            mobile.addView(unit,dp(c,28),dp(c,18));
            layer(unit,"mobile_signal","stat_sys_signal_five_"+(3+i));
            layer(unit,"mobile_type",i==0?"stat_sys_data_connected_5ga":"stat_sys_data_fully_connected_4gplus");
        }
        var combo=new HnModernStatusBarWifiView(c);
        wifi=right.mWifiCombo=combo;
        cluster.addView(wifi,dp(c,22),dp(c,18));
        String resource="stat_sys_wifi7_plus_signal_2";
        layer(combo,"wifi_signal",resource);
        var state=new RadioLab.Mutable();
        state.value=new HnWifiIcon$Visible(new Resource(id(resource)));
        combo.hnWifiViewModel=new WifiModel(state);
        FrameLayout window=new FrameLayout(activity);
        window.addView(bar,-1,dp(c,40));
        activity.setContentView(window);
        binding=new BarBinding(bar);
    }

    private Plan frame(String stage) {
        binding.update();
        Plan plan=binding.positions();
        lab.check(plan!=null,"shared bar plan "+stage);
        int[] xy=new int[2];
        bar.getLocationInWindow(origin);
        bar.mClockArea.getLocationInWindow(xy);
        lab.check(Math.abs(xy[0]-origin[0]-plan.first(Slot.CLOCK).left(density))<=1,"clock position "+stage);
        name.getLocationInWindow(xy);
        lab.check(Math.abs(xy[0]-origin[0]-plan.first(Slot.OPERATOR).left(density))<=1,"carrier position "+stage);
        lab.check(bar.battery().getTransitionAlpha()==0 && mobile.getTransitionAlpha()==0,
                "only composed pixels "+stage);
        for (Box box:plan.boxes()) {
            if (!box.visible()) continue;
            lab.check(box.left(density)>=0 && box.right(density)<=bar.getWidth(),"bar edge "+stage);
            for (Box other:plan.boxes()) if (other!=box && other.visible())
                lab.check(box.right(density)<=other.left(density) || other.right(density)<=box.left(density),
                        "no overlap "+stage+" "+box+" "+other);
        }
        return plan;
    }

    private void pixels(Box box) throws InterruptedException {
        int left=box.left(density), width=box.right(density)-left;
        Bitmap bitmap=Bitmap.createBitmap(width,bar.getHeight(),Bitmap.Config.ARGB_8888);
        CountDownLatch latch=new CountDownLatch(1);
        int[] result={-1};
        lab.ui(() -> PixelCopy.request(activity.getWindow(),new Rect(origin[0]+left,origin[1],
                origin[0]+left+width,origin[1]+bar.getHeight()),bitmap,
                r->{result[0]=r;latch.countDown();},new Handler(Looper.getMainLooper())));
        lab.check(latch.await(3,TimeUnit.SECONDS) && result[0]==PixelCopy.SUCCESS,"status projection window");
        int ink=0,red=0;
        for (int x=0;x<width;x++) for (int y=0;y<bitmap.getHeight();y++) {
            int c=bitmap.getPixel(x,y);
            if (Color.red(c)<150) ink++;
            if (c==Color.RED) red++;
        }
        lab.check(ink>width && red==0,"projected glyph at measured position "+box.slot());
    }

    private void capsule(boolean active) {
        var r=bar.mSystemIconArea;
        bar.mCapsuleLeft=r.mCapsuleLeft=dp(bar.getContext(),148);
        bar.mCapsuleRight=r.mCapsuleRight=bar.getWidth()-dp(bar.getContext(),118);
        if (bar.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL) {
            bar.mCapsuleLeft=r.mCapsuleLeft=dp(bar.getContext(),118);
            bar.mCapsuleRight=r.mCapsuleRight=bar.getWidth()-dp(bar.getContext(),148);
        }
        bar.mNotchMiddle=bar.getWidth()/2;
        bar.mHasCapsuleShown=bar.mHasAndShowCapsule=r.mIsCapsuleShown=active;
    }

    void run() throws InterruptedException {
        for (boolean rtl:new boolean[]{false,true}) {
            lab.ui(()->mount(rtl));
            lab.frames();
            lab.ui(()->{
                Plan p=frame("settled");
                lab.check(p.mobile().mode()==Mode.SEPARATE && p.first(Slot.WIFI)!=null,"two radios and wifi");
                lab.check(p.shown()==4 && p.overflow()==4,"phone overflow");
                try (var ignored=BarBudget.enter(apps)) {
                    lab.check(apps.mMaxIcons==4,"budget consumed by native host");
                } catch (Exception e) { throw new AssertionError(e); }
                lab.check(apps.mMaxIcons==8,"host limit restored");
                lab.check(frame("reuse")==p,"stable plan reused");
            });
            lab.frames();
            pixels(binding.positions().first(Slot.BATTERY));
            pixels(binding.positions().first(Slot.SIGNAL));
            lab.ui(()->{
                capsule(true);
                Plan p=frame("live");
                lab.check(p.first(Slot.CAPSULE).reason()==Why.CAPSULE && p.mobile().stacked(),"capsule forces stack");
                lab.check(p.shown()<4 && p.overflow()>4,"overflow expanded");
                wifi.setVisibility(View.INVISIBLE);
            });
            lab.frames();
            lab.ui(()->{
                Plan p=frame("handoff");
                lab.check(p.first(Slot.WIFI)==null && p.mobile().mode()==Mode.SEPARATE,"wireless loss frees space");
                wifi.setVisibility(View.VISIBLE);
                name.setText("Long synthetic operator");
                name.setLayoutParams(new LinearLayout.LayoutParams(dp(name.getContext(),125),dp(name.getContext(),24)));
            });
            lab.frames();
            lab.ui(()->{
                Plan p=frame("long");
                lab.check(p.first(Slot.OPERATOR).reason()==Why.ELLIPSIZED,"carrier receives physical budget");
                lab.check(p.mobile().stacked() && apps.getChildCount()==8 && apps.getTransitionAlpha()==0,
                        "simultaneous long name, notch, two SIMs and pending notice budget");
            });
            lab.frames();
            lab.ui(()->{
                Plan p=frame("remeasured");
                Box b=p.first(Slot.OPERATOR);
                lab.check(name.getWidth()==b.right(density)-b.left(density) &&
                        name.getLayout().getEllipsisCount(0)>0,"host ellipsis at planned width");
                lab.check(p.first(Slot.MORE).visible() && apps.getTransitionAlpha()==1,"overflow dot recovers after label fit");
                capsule(false);
                privacy.setVisibility(View.VISIBLE);
                p=frame("privacy");
                lab.check(p.first(Slot.PRIVACY).reason()==Why.RESERVED && privacy.getTransitionAlpha()==1,
                        "native privacy dot untouched");
                privacy.setVisibility(View.INVISIBLE);
                bar.mIsKeyGuard=true;
                p=frame("lock");
                Box power=p.first(Slot.BATTERY);
                lab.check((rtl ? power.left(density) : bar.getWidth()-power.right(density))>=dp(name.getContext(),26)-1,
                        "locked padding preserved");
                bar.mIsInWidthAnim=true;
                binding.update();
                lab.check(binding.positions()==null && name.getTranslationX()==0 && bar.mClockArea.getTranslationX()==0
                        && name.getLayoutParams().width==dp(name.getContext(),125)
                        && bar.battery().getTransitionAlpha()==1,"animation restores real host");
                binding.close();
            });
        }
    }
}
