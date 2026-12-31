package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Icon;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import com.android.systemui.operatorname.HwOperatorIconParentView;
import com.android.systemui.statusbar.ResScalingDrawableWrapper;
import com.android.systemui.statusbar.HwSystemIconParentView;
import com.android.systemui.statusbar.HnMoreIconLayout;
import com.android.systemui.statusbar.SignalUnitNormalView;
import com.android.systemui.statusbar.StatusBarIconView;
import com.android.systemui.statusbar.phone.HwNotificationIconContainer;
import com.android.systemui.statusbar.pipeline.mobile.ui.HnSingleBindableStatusBarComposeIconView;
import com.android.systemui.statusbar.pipeline.mobile.ui.model.HnDualSim;
import com.android.systemui.statusbar.pipeline.mobile.ui.viewmodel.HnStackedMobileIconViewModelImpl;
import com.android.systemui.statusbar.pipeline.wifi.ui.model.HnWifiIcon$Visible;
import com.android.systemui.statusbar.pipeline.wifi.ui.view.HnModernStatusBarWifiView;
import io.github.chaosz.harmonysystemui.core.StatusRules.*;
import io.github.chaosz.harmonysystemui.ui.StatusPainter;
import static com.android.systemui.DrawingCatalog.id;
import static com.android.systemui.DrawingCatalog.synthetic;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** A private resource namespace and synthetic SystemUI view/model hierarchy. No radio or user data. */
final class RadioLab {
    private static final String PACKAGE = "com.android.systemui";
    static HwNotificationIconContainer strip(StatusLab.Bar bar) {
        Context ctx = synthetic(bar.getContext());
        FrameLayout zone = new FrameLayout(ctx), area = new FrameLayout(ctx);
        bar.mSystemIconUnstableArea = zone;
        bar.addView(zone,1,new LinearLayout.LayoutParams(dp(ctx,90),dp(ctx,26)));
        area.setId(id("notification_icon_area"));
        zone.addView(area,MATCH,MATCH);
        var icons = new HwNotificationIconContainer(ctx);
        icons.setId(id("notificationIcons"));
        icons.mIconWidth = dp(ctx,16);
        for (int i=0;i<8;i++) icons.addView(new View(ctx),icons.mIconWidth,icons.mIconWidth);
        area.addView(icons,MATCH,MATCH);
        return icons;
    }

    private record Resource(int res) {}
    private record Picture(Icon icon) {}
    private record WifiModel(Mutable hnWifiIcon) {}
    public static final class Mutable {
        Object value;
        public Object getValue() { return value; }
    }
    private static final class Cell {
        int level;
        boolean showExclamationMark, carrierNetworkChange;
        Cell(int value) { level=value; }
    }

    private final Activity activity;
    private final LabRunner lab;
    private StatusLab.Bar root;
    private Context c;
    private BarBinding lease;
    private LinearLayout mobile, stack;
    private ImageView signal, hd, wireless, badge, plane, data, traffic;
    private StatusBarIconView bt;
    private HwSystemIconParentView more;
    private final HnStackedMobileIconViewModelImpl holder = new HnStackedMobileIconViewModelImpl();
    private final Mutable wlan = new Mutable(), dual = new Mutable();
    private final Cell top = new Cell(2), bottom = new Cell(5);
    private HnModernStatusBarWifiView wifi;
    private HnSingleBindableStatusBarComposeIconView compose;
    private ImageView upper, lower;
    private final Mutable stackColor=new Mutable();

    RadioLab(Activity activity, LabRunner lab) { this.activity=activity; this.lab=lab; }

    private void add(FrameLayout owner, View child, int x, int width) {
        var lp=new FrameLayout.LayoutParams(dp(c,width),dp(c,18));
        lp.leftMargin=dp(c,x);
        owner.addView(child,lp);
    }

    private ImageView image(FrameLayout owner, String key, String drawable) {
        ImageView v = new ImageView(c);
        v.setId(id(key));
        v.setImageDrawable(new ResScalingDrawableWrapper(id(drawable)));
        owner.addView(v,MATCH,MATCH);
        return v;
    }

    private void mount() {
        c = synthetic(activity);
        root = new StatusLab.Bar(c);
        root.mClockArea.setFontFeatureSettings("ss02");
        var sys = root.mSystemIconArea;
        sys.getLayoutParams().width=dp(c,192);
        FrameLayout cluster = new FrameLayout(c);
        sys.mSignalClusterView=cluster;
        add(sys,cluster,32,112);
        plane=image(cluster,"airplane","flight");
        plane.setVisibility(View.INVISIBLE);
        wifi=new HnModernStatusBarWifiView(c);
        sys.mWifiCombo=wifi;
        add(cluster,wifi,0,22);
        wireless=image(wifi,"wifi_signal","stat_sys_wifi7_plus_signal_2");
        traffic=image(wifi,"wifi_inout","stat_sys_wifi_inout");
        badge=image(wifi,"wifi_noInternet","stat_sys_wifi_no_internet");
        badge.getLayoutParams().width=dp(c,4);
        wifi.hnWifiViewModel=new WifiModel(wlan);
        wifi(2);
        mobile=new LinearLayout(c);
        sys.mMobileCombo=mobile;
        add(cluster,mobile,23,58);
        for(int i=0;i<2;i++){
            var item=new SignalUnitNormalView(c);
            mobile.addView(item,dp(c,29),dp(c,18));
            var bars=image(item,"mobile_signal","stat_sys_signal_five_"+(3+i));
            image(item,"mobile_type",i==0?"stat_sys_data_connected_5ga":"stat_sys_data_fully_connected_4gplus");
            if(i==0){
                signal=bars;
                data=image(item,"mobile_inout","stat_sys_signal_inout");
            } else image(item,"mobile_roam","stat_sys_data_connected_roam");
        }
        stack=new LinearLayout(c);
        sys.mStackedMobileIcons=stack;
        add(cluster,stack,23,23);
        stack.setVisibility(View.INVISIBLE);
        compose = new HnSingleBindableStatusBarComposeIconView(c);
        compose.binding.$iconTint=stackColor;
        stackColor.value=0xff212121;
        upper=image(compose.composeView,"iv_primary_signal","upper");
        lower=image(compose.composeView,"iv_secondary_signal","lower");
        stack.addView(compose,MATCH,MATCH);
        dual.value=new HnDualSim(top,bottom);
        holder.dualSim$delegate=dual;
        RadioModels.remember(compose,holder);
        var operator = new HwOperatorIconParentView(c);
        operator.setAlpha(.9f);
        sys.mHd=operator;
        add(cluster,operator,84,20);
        var row = new FrameLayout(c);
        operator.addView(row,MATCH,MATCH);
        hd=operator.mOperatorHdIcon=image(row,"operator_icon","ic_statusbar_hd_plus");
        image(row,"superscript","double").getLayoutParams().width=dp(c,3);
        var icons=new FrameLayout(c);
        sys.mStatusIcons=icons;
        more=new HwSystemIconParentView(c);
        root.addView(more,1,new LinearLayout.LayoutParams(dp(c,64),dp(c,18)));
        root.mSystemIconUnstableArea=more;
        sys.mNetIcons=new FrameLayout(c);
        add(sys,sys.mNetIcons,148,32);
        add(sys,icons,148,32);
        bt=new StatusBarIconView(c);
        bt.setImageDrawable(new ColorDrawable(Color.RED));
        icons.addView(bt,MATCH,MATCH);
        device(PACKAGE,"ic_hnstatusbar_bluetooth_battery30");
        activity.setContentView(root);
        lease=new BarBinding(root);
    }

    private void wifi(int bars) {
        wlan.value=new HnWifiIcon$Visible(new Resource(id("stat_sys_wifi7_plus_signal_"+bars)));
    }
    private void device(String pkg, String key) { bt.mIcon=new Picture(Icon.createWithResource(pkg,id(key))); }

    private void migrate() {
        var sys=root.mSystemIconArea;
        lab.ui(()->{
            lease.update();
            lab.check(bt.getImageAlpha()==0,"status region");
            bt.mIcon=new Object();
            lease.update();
            lease.update();
            lab.check(bt.getImageAlpha()==255,"unrecognised icon metadata");
            device(PACKAGE,"ic_hnstatusbar_bluetooth_battery30");
            lease.update();
            lab.check(bt.getImageAlpha()==0,"known metadata after unknown icon");
        });
        for (ViewGroup zone : new ViewGroup[]{more.mIconAreaMore,sys.mStatusIcons,sys.mNetIcons,
                more.mNetWorkAreaMore,sys.mNetIcons,sys.mStatusIcons}) {
            lab.ui(()->{
                ((ViewGroup)bt.getParent()).removeView(bt);
                zone.addView(bt,MATCH,MATCH);
            });
            lab.frames();
            lab.ui(()->{
                lease.update();
                lab.check(bt.getParent()==zone && bt.getImageAlpha()==0,"stable destination");
                bt.setTranslationX(-dp(c,2));
                lease.update();
                lab.check(bt.getImageAlpha()==255,"partly clipped overspill");
                bt.setTranslationX(0);
                bt.mNotification=new Object();
                lease.update();
                lab.check(bt.getImageAlpha()==255,"notification in auxiliary area");
                bt.mNotification=null;
                bt.mVisibleState=1;
                lease.update();
                lab.check(bt.getImageAlpha()==255,"overflow dots remain native");
                bt.mVisibleState=0;
                if (zone instanceof HnMoreIconLayout tray) {
                    tray.mIsInWidthAnim=true;
                    lease.update();
                    lab.check(bt.getImageAlpha()==255,"width animation");
                    tray.mIsInWidthAnim=false;
                    tray.mIsInAlphaAnim=true;
                    lease.update();
                    lab.check(bt.getImageAlpha()==255,"opacity animation");
                    tray.mIsInAlphaAnim=false;
                    more.setAlpha(.5f);
                    lease.update();
                    lab.check(bt.getImageAlpha()==255,"auxiliary area fading");
                    more.setAlpha(1);
                }
                lease.update();
                lab.check(bt.getImageAlpha()==0,"returned stable to destination");
            });
        }
    }

    private int count(View v, int argb) {
        Bitmap b=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        int n=0;
        for (int y=0;y<b.getHeight();y++) for (int x=0;x<b.getWidth();x++)
            if (b.getPixel(x,y)==argb) n++;
        b.recycle();
        return n;
    }

    private void splitTint() {
        Rect area = root.mTintArea;
        lab.check(BarTint.inside(area,500,10),"full status tint");
        area.set(10,0,30,150);
        lab.check(BarTint.inside(area,10,0) && BarTint.inside(area,30,0) && !BarTint.inside(area,31,0),
                "host zero width boundary");
        lab.check(!BarTint.inside(area,0,20) && BarTint.inside(area,1,20)
                && BarTint.inside(area,19,20) && !BarTint.inside(area,20,20),"strict majority");
        area.top=1;
        lab.check(!BarTint.inside(area,10,12),"tint below status bar");
        lease.update();
        lab.check(wireless.getImageAlpha()==255 && mobile.getTransitionAlpha()==1 && bt.getImageAlpha()==255,
                "outside without observed tint");
        ColorStateList bright=ColorStateList.valueOf(Color.WHITE);
        ColorStateList transparent=ColorStateList.valueOf(Color.TRANSPARENT);
        wireless.setImageTintList(new ColorStateList(new int[][]{{android.R.attr.state_selected},{}},
                new int[]{Color.GREEN,Color.WHITE}));
        bt.setImageTintList(bright);
        lease.update();
        lab.check(bt.getImageAlpha()==0 && wireless.getImageAlpha()==0 && count(wireless,Color.WHITE)>0,
                "use leaf color over bar");
        wireless.setSelected(true);
        lease.update();
        lab.check(count(wireless,Color.GREEN)>0 && count(wireless,Color.WHITE)==0,"tint state invalidates pixels");
        wireless.setImageTintList(transparent);
        bt.setImageTintList(transparent);
        lease.update();
        lab.check(wireless.getImageAlpha()==255 && bt.getImageAlpha()==255,"no opaque replacements during fade");
        area.setEmpty();
        wireless.setSelected(false);
        wireless.setImageTintList(null);
        bt.setImageTintList(null);
        signal.setImageTintList(bright);
        lease.update();
        lab.check(mobile.getTransitionAlpha()==1,"native while SIM layers disagree");
        signal.setImageTintList(null);
        lease.update();
        lab.check(mobile.getTransitionAlpha()==0,"use shared tint on convergence");
    }

    private void composeStates() {
        compose.binding.stackable=false;
        lease.update();
        lab.check(stack.getTransitionAlpha()==1,"stack model hides before child");
        compose.binding.stackable=true;
        compose.composeView.setVisibility(View.INVISIBLE);
        lease.update();
        lab.check(stack.getTransitionAlpha()==1,"stack child has not appeared");
        compose.composeView.setVisibility(View.VISIBLE);
        lower.setVisibility(View.INVISIBLE);
        lease.update();
        lab.check(stack.getTransitionAlpha()==1,"one stack row is hidden");
        lower.setVisibility(View.VISIBLE);
        lower.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        lease.update();
        lab.check(stack.getTransitionAlpha()==1,"stack coloring underway");
        upper.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        lease.update();
        lab.check(stack.getTransitionAlpha()==0 && new BarTint().stack(stack)==Color.WHITE,
                "matching rows override content color");
        lower.setId(View.NO_ID);
        upper.setId(View.NO_ID);
        stackColor.value=Color.TRANSPARENT;
        lease.update();
        lab.check(stack.getTransitionAlpha()==1,"transparent Compose flow");
        stackColor.value=Color.CYAN;
        lease.update();
        lab.check(stack.getTransitionAlpha()==0 && new BarTint().stack(stack)==Color.CYAN,
                "separate Compose namespace uses its content color");
        lower.setId(id("iv_secondary_signal"));
        upper.setId(id("iv_primary_signal"));
    }

    private void changes() {
        Signal state=RadioModels.normal(mobile);
        lab.check(state!=null && state.first().radio()==Radio.G5A && state.first().flow()==Flow.BOTH
                && state.second().radio()==Radio.G4P && state.second().roaming(),"applied two-SIM layers "+state);
        lease.update();
        lab.check(root.mClockArea.getFontFeatureSettings().contains("ss02")
                && root.mClockArea.getFontFeatureSettings().contains("tnum"),"numeric features compose");
        lab.check(mobile.getTransitionAlpha()==0 && hd.getImageAlpha()==0 && bt.getImageAlpha()==0,
                "network, HD and accessory drawn");
        lab.check(wireless.getImageAlpha()==0 && badge.getImageAlpha()==255
                && traffic.getImageAlpha()==255,"WLAN and independent warning");
        badge.setVisibility(View.INVISIBLE);
        for(String suffix:new String[]{"none","in","out","inout"}){
            traffic.setImageDrawable(new ResScalingDrawableWrapper(id("stat_sys_wifi_"+suffix)));
            lease.update();
            lab.check(traffic.getImageAlpha()==0,"WLAN activity "+suffix);
        }
        traffic.setImageDrawable(new ResScalingDrawableWrapper(id("unknown_activity")));
        lease.update();
        lab.check(traffic.getImageAlpha()==255,"retain unknown traffic badge");
        wifi(4);
        signal.setImageDrawable(new ResScalingDrawableWrapper(id("stat_sys_signal_five_null")));
        hd.setImageDrawable(new ResScalingDrawableWrapper(id("ic_statusbar_hd_warning")));
        device("another.package","ic_hnstatusbar_bluetooth_battery30");
        lease.update();
        lab.check(mobile.getTransitionAlpha()==1 && hd.getImageAlpha()==255
                && wireless.getImageAlpha()==255 && bt.getImageAlpha()==255,"stale and special resources yield");
        wireless.setImageDrawable(new ResScalingDrawableWrapper(id("stat_sys_wifi7_plus_signal_4")));
        signal.setImageDrawable(new ResScalingDrawableWrapper(id("stat_sys_signal_five_0")));
        device(PACKAGE,"ic_hnstatusbar_earphone_battery10");
        lease.update();
        lab.check(mobile.getTransitionAlpha()==0 && wireless.getImageAlpha()==0 && bt.getImageAlpha()==0,
                "recovered zero bars, WLAN and earphones");
        data.setImageDrawable(new ColorDrawable(Color.RED));
        bt.mNumberBackground=new ColorDrawable(Color.YELLOW);
        lease.update();
        lab.check(mobile.getTransitionAlpha()==1 && bt.getImageAlpha()==255,"unknown flow and number badge preserved");
        bt.mNumberBackground=null;
        bt.mNotification=new Object();
        mobile.setVisibility(View.INVISIBLE);
        stack.setVisibility(View.VISIBLE);
        Signal forced=RadioModels.dual(stack);
        lab.check(forced!=null && forced.force() && forced.first().bars()==2 && forced.second().bars()==5,
                "stack reads live primary and secondary values");
        lease.update();
        lab.check(stack.getTransitionAlpha()==0 && bt.getImageAlpha()==255,"stack active, notification untouched");
        composeStates();
        dual.value=new HnDualSim(bottom,top);
        wlan.value=null;
        lease.update();
        lab.check(RadioModels.dual(stack).first().bars()==5 && wireless.getImageAlpha()==255,
                "primary switch plus WLAN loss");
        top.showExclamationMark=true;
        lease.update();
        lab.check(stack.getTransitionAlpha()==1,"warning overrides stack");
        top.showExclamationMark=false;
        top.carrierNetworkChange=true;
        lease.update();
        lab.check(stack.getTransitionAlpha()==1,"carrier animation");
        top.carrierNetworkChange=false;
        plane.setVisibility(View.VISIBLE);
        lease.update();
        lab.check(stack.getTransitionAlpha()==1 && plane.getImageAlpha()==0,"flight mode precedes cellular");
        root.mHasCapsuleShown=true;
        lease.update();
        lab.check(plane.getImageAlpha()==255 && "ss02".equals(root.mClockArea.getFontFeatureSettings()),
                "capsule yields all layers");
        root.mHasCapsuleShown=false;
        lease.update();
        root.mClockArea.setFontFeatureSettings("'pnum'");
        lease.close();
        lab.check("'pnum'".equals(root.mClockArea.getFontFeatureSettings()) && plane.getImageAlpha()==255,
                "restore keeps an external clock change");
    }

    private void charging() {
        StatusLab.Power power=root.mSystemIconArea.mBatteryView;
        power.mIsPowerSave=true;
        lab.check(BarBinding.power(power,57,true).save(),"saving on battery");
        power.mIsCharging=power.mIsPlugged=true;
        power.mBatteryStateFlags=-1;
        lab.check(BarBinding.power(power,57,true)==null,"waiting for published charge flags");
        for(boolean newStyle:new boolean[]{false,true}) for(boolean wireless:new boolean[]{false,true})
        for(Charge speed:new Charge[]{Charge.NORMAL,Charge.QUICK,Charge.SUPER}){
            var m=newStyle ? power.mBatteryNewStyleImageManager : power.mHwBatteryImageSourceManager;
            power.mIsQuickStatus=!wireless && speed==Charge.QUICK;
            power.mIsSuperQuickStatus=!wireless && speed==Charge.SUPER;
            m.mIsWirelessCharge=wireless;
            m.mIsQuickWirelessStatus=wireless && speed==Charge.QUICK;
            m.mIsSuperWirelessStatus=wireless && speed==Charge.SUPER;
            power.mBatteryStateFlags=3|(newStyle?512:0)|(m.mIsQuickWirelessStatus?8192:0)
                    |(m.mIsSuperWirelessStatus?16384:0);
            var battery=BarBinding.power(power,57,true);
            lab.check(battery!=null && battery.charge()==speed && battery.wireless()==wireless && !battery.save(),
                    "old/new flags and charging priority");
            m.mIsQuickWirelessStatus=!m.mIsQuickWirelessStatus;
            lab.check(BarBinding.power(power,57,true)==null,"no mixed charge state");
        }
    }

    private void carrier() {
        var variants=new LinearLayout(c);
        var ct=new com.android.systemui.statusbar.SignalUnitTelecomView(c);
        var uct=new com.android.systemui.statusbar.SignalUnitUCTView(c);
        variants.addView(ct,dp(c,30),dp(c,18));
        variants.addView(uct,dp(c,30),dp(c,18));
        image(ct,"mobile_signal","stat_sys_signal_4");
        var main=image(ct,"mobile_signal_type","stat_sys_signal_type_2g");
        var dataBadge=image(ct,"mobile_type","stat_sys_data_connected_3g");
        dataBadge.setVisibility(View.INVISIBLE);
        image(ct,"mobile_inout","stat_sys_signal_out");
        image(uct,"mobile_signal","stat_sys_signal_five_2");
        var network=image(uct,"mobile_signal_type","stat_sys_signal_roam_type_4g");
        var roaming=image(uct,"uct_mobile_type_roam","stat_sys_signal_roam_type_4g");
        roaming.setVisibility(View.INVISIBLE);
        root.addView(variants);
        int w=View.MeasureSpec.makeMeasureSpec(dp(c,60),View.MeasureSpec.EXACTLY);
        int h=View.MeasureSpec.makeMeasureSpec(dp(c,18),View.MeasureSpec.EXACTLY);
        variants.measure(w,h);
        variants.layout(0,0,dp(c,60),dp(c,18));
        Signal s=RadioModels.normal(variants);
        lab.check(s!=null && s.first().radio()==Radio.G2 && s.first().flow()==Flow.OUT
                && !s.second().roaming() && s.second().radio()==Radio.G4,"master 4G does not imply roaming");
        network.setImageDrawable(new ResScalingDrawableWrapper(id("stat_sys_signal_type_roam")));
        lab.check(RadioModels.normal(variants)==null,"wait for roaming type");
        roaming.setVisibility(View.VISIBLE);
        for(String tech:new String[]{"2g","4g","h"}) {
            roaming.setImageDrawable(new ResScalingDrawableWrapper(id("stat_sys_signal_roam_type_"+tech)));
            s=RadioModels.normal(variants);
            var expected=switch(tech) { case "2g" -> Radio.G2; case "4g" -> Radio.G4; default -> Radio.H; };
            lab.check(s!=null && s.second().roaming() && s.second().radio()==expected,"UCT companion "+tech);
        }
        roaming.setImageAlpha(123);
        lab.check(RadioModels.normal(variants)==null,"host fade");
        roaming.setImageAlpha(255);
        dataBadge.setVisibility(View.VISIBLE);
        lab.check(RadioModels.normal(variants)==null,"preserve two distinct network labels");
        main.setVisibility(View.INVISIBLE);
        lab.check(RadioModels.normal(variants).first().radio()==Radio.G3,"data label only");
        dataBadge.setImageDrawable(new ResScalingDrawableWrapper(id("stat_sys_signal_type_waiting")));
        lab.check(RadioModels.normal(variants)==null,"waiting badge");
        root.removeView(variants);
    }

    private void pixels() {
        Bitmap b=Bitmap.createBitmap(250,160,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);
        canvas.scale(10,10);
        StatusPainter p=new StatusPainter();
        for(boolean headset:new boolean[]{false,true}) for(int tint:new int[]{Color.BLACK,Color.WHITE}){
            int last=0;
            for(int level=10;level<=100;level+=10){
                Accessory a=new Accessory(headset,level);
                b.eraseColor(0);
                p.accessory(canvas,a,tint);
                int front=a.power().paint(tint), filled=0, device=0, outside=0;
                for(int y=0;y<b.getHeight();y++) for(int x=0;x<b.getWidth();x++){
                    int color=b.getPixel(x,y);
                    if(x<a.symbolWidth()*10 && color==tint) device++;
                    if(x>=a.symbolWidth()*10 && color==front) filled++;
                    if(x>Math.ceil(a.width()*10) && color!=0) outside++;
                }
                lab.check(outside==0 && device>0 && filled>last,"device level, colors and bounds "+level);
                last=filled;
            }
        }
    }

    void run() {
        lab.ui(this::mount);
        lab.frames();
        migrate();
        lab.ui(this::splitTint);
        lab.ui(this::changes);
        lab.ui(this::carrier);
        lab.ui(this::charging);
        pixels();
    }
}
