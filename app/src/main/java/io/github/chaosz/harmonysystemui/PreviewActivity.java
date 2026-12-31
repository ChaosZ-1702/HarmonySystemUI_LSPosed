package io.github.chaosz.harmonysystemui;

import android.animation.ArgbEvaluator;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.window.OnBackInvokedDispatcher;
import io.github.chaosz.harmonysystemui.core.ControlReplay;
import io.github.chaosz.harmonysystemui.core.PanelRules.Page;
import io.github.chaosz.harmonysystemui.core.Samples;
import io.github.chaosz.harmonysystemui.ui.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** An ordinary application window. The mock controls never affect OS state. */
public final class PreviewActivity extends Activity {
    private final ArgbEvaluator colors = new ArgbEvaluator();
    private FrameLayout stage,safe;
    private LiveBanner banner;
    private PreviewHome home;
    private SampleBar status;
    private ClockPress clock;
    private PanelDeck deck;
    private NoticePane notices;
    private ControlPane controls;
    private StatusGallery gallery;
    private Samples sample = Samples.NORMAL;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        stage = new FrameLayout(this);
        Horizon horizon = new Horizon(this);
        stage.addView(horizon,MATCH,MATCH);
        safe = new FrameLayout(this);
        stage.addView(safe,MATCH,MATCH);
        status = new SampleBar(this,sample,0xffffffff,true);
        home = new PreviewHome(this,this::finish,this::gallery,this::notices,this::controls);
        retained = getLastNonConfigurationInstance() instanceof Panels previous
                ? previous : new Panels(new ControlReplay(),new NoticePane.State());
        notices = new NoticePane(this,this::collapse,this::controls,this::banner,
                locked -> choose(locked?Samples.LOCKED:Samples.NORMAL),retained.notices());
        controls = new ControlPane(this, OrderActivity.sample(this),retained.controls(),
                () -> startActivity(new Intent(this, OrderActivity.class).putExtra(OrderActivity.PREVIEW,true)),
                this::collapse,this::notices);
        deck = new PanelDeck(this,home,notices,controls,(fraction,page) -> {
            if (fraction>0 && banner!=null) stopBanner();
            if (fraction>0 && clock!=null) clock.close();
            horizon.progress(fraction);
            int bg=dark(this)?0xff111826:0xffe9effa;
            status.tint((int) colors.evaluate(fraction,0xffffffff,ink(this)));
            status.setBackgroundColor(Math.round(fraction*240)<<24 | bg & 0xffffff);
        });
        clock=status.enableClock(() -> gallery==null && banner==null && deck.current()==Page.CLOSED, home::minute);
        deck.centerHole(dp(this,20));
        int top=dp(this,38);
        deck.setPadding(0,top,0,0);
        safe.addView(deck,MATCH,MATCH);
        safe.addView(status,MATCH,top);
        safe.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets area=insets.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime() | WindowInsets.Type.captionBar());
            v.setPadding(area.left,area.top,area.right,area.bottom);
            return insets;
        });
        setContentView(stage);
        getWindow().getInsetsController().hide(WindowInsets.Type.statusBars());
        getWindow().getInsetsController().setSystemBarsBehavior(
                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
                    if (banner!=null) stopBanner();
                    else if (gallery!=null) closeGallery();
                    else if (!deck.back()) finish();
                });
        choose(state == null ? Samples.NORMAL : Samples.valueOf(state.getString("sample", Samples.NORMAL.name())));
        if (state != null) {
            deck.show(Page.valueOf(state.getString("page", Page.CLOSED.name())),false);
            if (state.getBoolean("gallery")) gallery();
        }
    }

    private record Panels(ControlReplay controls,NoticePane.State notices) {}
    private Panels retained;

    private void stopBanner() {
        if (banner==null) return;
        banner.stop();
        banner=null;
    }

    private void banner() {
        clock.close();
        deck.show(Page.CLOSED,false);
        choose(Samples.NORMAL);
        notices.activeSample();
        banner=new LiveBanner(this,status,() -> {
            choose(Samples.CAPSULE);
            notices();
        },() -> choose(Samples.CAPSULE));
        banner.showIn(safe);
    }
    @Override public Object onRetainNonConfigurationInstance() { return retained; }

    private void gallery() {
        clock.close();
        status.stopIcons();
        stopBanner();
        if (gallery!=null) return;
        gallery = new StatusGallery(this,this::choose,this::closeGallery);
        stage.getChildAt(1).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        stage.addView(gallery,MATCH,MATCH);
    }

    private void closeGallery() {
        if (gallery==null) return;
        stage.removeView(gallery);
        gallery=null;
        stage.getChildAt(1).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    private void choose(Samples s) {
        clock.close();
        closeGallery();
        stopBanner();
        sample = s;
        status.setOnClickListener(s==Samples.CAPSULE?v -> notices():null);
        status.setClickable(s==Samples.CAPSULE);
        status.setSample(s);
        home.scenario(SampleBar.label(this,s));
        notices.locked(s==Samples.LOCKED);
        controls.locked(s==Samples.LOCKED);
    }

    private void notices() { deck.show(Page.NOTICES,true); }
    private void controls() { deck.show(Page.CONTROLS,true); }
    private void collapse() { deck.show(Page.CLOSED,true); }

    @Override protected void onResume() {
        super.onResume();
        controls.setOrder(OrderActivity.sample(this));
        controls.visible(deck.current()==Page.CONTROLS);
        notices.visible(deck.current()==Page.NOTICES);
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        boolean handled = super.dispatchTouchEvent(event);
        if (clock != null) clock.observe(event, handled);
        return handled;
    }

    @Override protected void onPause() {
        clock.close();
        status.stopIcons();
        stopBanner();
        deck.interrupt();
        controls.visible(false);
        notices.visible(false);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("sample",sample.name());
        state.putString("page",deck.current().name());
        state.putBoolean("gallery",gallery!=null);
        super.onSaveInstanceState(state);
    }
}
