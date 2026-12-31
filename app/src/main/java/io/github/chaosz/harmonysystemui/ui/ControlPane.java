package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.EnumMap;
import java.util.List;
import io.github.chaosz.harmonysystemui.core.ControlReplay;
import io.github.chaosz.harmonysystemui.core.ControlReplay.*;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Controls.*;
import static io.github.chaosz.harmonysystemui.core.Controls.Key.*;
import static io.github.chaosz.harmonysystemui.ui.PanelUi.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;
import static io.github.chaosz.harmonysystemui.ui.TileGlyph.Action.*;
import static io.github.chaosz.harmonysystemui.ui.TileGlyph.label;

/** An offline exercise of phone layout, ordering, and service results. No live service access. */
public final class ControlPane extends PagePane {
    private final ControlReplay state;
    private final RowMotion animation = new RowMotion();
    private final ScrollShade edge;
    private final Runnable edit, collapse, notices;
    private final EnumMap<Key,Tile> tiles = new EnumMap<>(Key.class);
    private final EnumMap<Key,Runnable> outstanding = new EnumMap<>(Key.class);
    private Order order;
    private TextView alert, mediaName, subtitle;
    private LinearLayout transport;
    private SeekBar position, light, level;
    private boolean current, seeking;

    public ControlPane(Context c, Order order, ControlReplay state, Runnable edit, Runnable collapse, Runnable notices) {
        super(c, wide(c) ? 640 : 304);
        edge = new ScrollShade(this);
        scroll.setOnScrollChangeListener((view,x,y,oldX,oldY) -> edge.update(current && y>0));
        this.edit = edit;
        this.collapse = collapse;
        this.notices = notices;
        this.state = state;
        this.order = order;
        render();
    }

    private static boolean wide(Context c) {
        var cfg = c.getResources().getConfiguration();
        return cfg.screenWidthDp >= 672 && cfg.screenWidthDp > cfg.screenHeightDp;
    }

    public void setOrder(Order value) {
        if (order.equals(value)) { update(); return; }
        order = value;
        closeSheet();
        render();
    }

    public void locked(boolean locked) {
        if (locked != state.locked()) {
            dismiss();
            state.lock(locked);
            alert.setText(hint());
        }
        update();
    }

    private void render() {
        animation.clear();
        tiles.clear();
        content.removeAllViews();
        View pencil = iconAction(c,EDIT,tr(c,"编辑顺序","Edit order"),ink(c),0,edit);
        content.addView(bar(tr(c,"控制中心","Control Center"),pencil,collapse), row(c,0));
        alert = text(c,hint(),12,secondary(c),false);
        alert.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        pad(alert,0,3);
        content.addView(alert,row(c,1));
        LinearLayout panel = linear(c,!wide(c));
        panel.setGravity(Gravity.TOP);
        content.addView(panel,row(c,11));

        var slots = Controls.topLayout(List.of(MEDIA,WIFI,BLUETOOTH,BRIGHTNESS,VOLUME), order);
        CardGrid cards = new CardGrid(c,slots);
        int nextLine=0;
        for (var slot : slots) {
            Key key = slot.key();
            View view = switch (key) {
                case MEDIA -> mediaCard();
                case BRIGHTNESS, VOLUME -> slider(key);
                default -> tile(key,true);
            };
            cards.addView(view, MATCH,WRAP);
            animation.add(view,slot.row());
            nextLine=Math.max(nextLine,slot.row()+slot.rows());
        }
        LinearLayout rows = linear(c,true);
        if (wide(c)) {
            panel.addView(cards, flex());
            panel.addView(rows,weight(c, 24, WRAP));
        } else {
            panel.addView(cards,row(c,0));
            panel.addView(rows,row(c,13));
        }

        int count = reflow(c) ? 2 : Controls.COLUMNS;
        List<Key> keys = order.nativeOrder() ? List.of(HOTSPOT, SCREENSHOT, FLASH, RING,
                ROTATE, SHARE, AIRPLANE, DATA, LOCATION, RECORD, EYE, DARK) : order.keys();
        LinearLayout line = null;
        for (int i=0; i<(keys.size()+count-1)/count*count; i++) {
            if (i%count == 0) {
                line = linear(c,false);
                line.setGravity(Gravity.TOP);
                line.setMinimumHeight(dp(c,Controls.ROW_HEIGHT));
                rows.addView(line,row(c,0));
                animation.add(line,nextLine++);
            }
            line.addView(i<keys.size() ? tile(keys.get(i),false) : new View(c),flex());
        }
        LinearLayout nav = linear(c,false);
        nav.addView(action(c,tr(c,"通知中心","Notifications"),false,notices),flex());
        nav.addView(action(c,tr(c,"设备与输出","Devices"),false,this::routes),weight(c,10,WRAP));
        content.addView(nav,row(c,12));
        update();
    }

    private String hint() {
        return state.locked() ? tr(c,"模拟锁屏 · 返回后可切换场景","Locked sample · change scenario to unlock")
                : tr(c,"预览 · 长按开关查看更多","Preview · hold a tile for options");
    }

    private Tile tile(Key key, boolean large) {
        Tile tile = new Tile(key,large);
        tiles.put(key,tile);
        return tile;
    }

    private final class Tile extends LinearLayout {
        final Key key;
        final TileGlyph glyph;
        final TextView title, extra;
        final boolean large;
        State last;

        Tile(Key k, boolean big) {
            super(ControlPane.this.c);
            this.key=k;
            large=big;
            setOrientation(big ? HORIZONTAL : VERTICAL);
            setGravity(big ? Gravity.CENTER_VERTICAL : Gravity.CENTER_HORIZONTAL);
            setMinimumHeight(dp(c,big ? 64 : Controls.ROW_HEIGHT));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setContentDescription(label(c,key));
            glyph = new TileGlyph(c,k,big ? 23 : 25,ink(c));
            title = caption(c,label(c,k),big ? 14 : 12,ink(c),big,reflow(c)?3:2);
            title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (big) {
                pad(this,8,5);
                addView(glyph, dp(c,32),dp(c,44));
                LinearLayout info = linear(c,true);
                info.addView(title,row(c,0));
                extra = caption(c,"",11,secondary(c),false,1);
                extra.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                info.addView(extra,row(c,2));
                addView(info,weight(c,4,WRAP));
            } else {
                extra=null;
                title.setGravity(Gravity.CENTER);
                pad(this,1,3);
                addView(glyph,dp(c,53),dp(c,53));
                addView(title,row(c,4));
            }
            clickable(this, v -> tap(key));
            setOnLongClickListener(v -> { details(key); return true; });
        }

        void sync() {
            State now = state.state(key);
            if (last == now) return;
            last=now;
            boolean on = now == State.ON;
            boolean pending = now == State.PENDING;
            boolean blocked = now == State.POLICY || now == State.UNAVAILABLE;
            String description = switch(now) {
                case POLICY -> tr(c,"已限制","Restricted");
                case UNAVAILABLE -> tr(c,"不可用","Unavailable");
                case PENDING -> tr(c,"等待确认","Waiting");
                case ON -> tr(c,"已开启","On");
                default -> ControlReplay.singleAction(key) ? tr(c,"操作","Action") : tr(c,"已关闭","Off");
            };
            setStateDescription(description);
            setAlpha(blocked ? .62f : 1f);
            int color = on ? active(c) : pending ? muted(c) : fill(c);
            if (!pending) glyph.state(on);
            else glyph.stopMotion();
            glyph.tint(on ? 0xffffffff : blocked ? secondary(c) : ink(c));
            if (large) {
                setBackground(button(c,color,32));
                title.setTextColor(on ? 0xffffffff : ink(c));
                extra.setTextColor(on ? 0xfff3f7ff : secondary(c));
                extra.setText(on ? key==WIFI ? "Studio 5G" : tr(c,"已连接","Connected") : description);
            } else {
                glyph.setBackground(round(c,28,color));
                setBackground(button(c,0,20));
                title.setTextColor(pending ? accent(c) : ink(c));
                title.setText(pending ? description : label(c,key));
            }
        }
    }

    private void tap(Key key) {
        if (state.state(key) == State.PENDING) return;
        if (state.state(key) == State.UNAVAILABLE || state.state(key) == State.POLICY
                || key == RECORD && state.state(key) == State.OFF || key == CAST) {
            details(key);
            return;
        }
        submit(key,Response.ACK);
    }

    private void submit(Key key, Response reply) {
        Request request = state.begin(key);
        if (request == null) return;
        note(label(c,key) + tr(c," · 等待示例结果…"," · waiting for sample response…"));
        update();
        Runnable result = () -> {
            outstanding.remove(key);
            boolean ok = state.finish(request,reply);
            if (ok && current && tiles.containsKey(key) && !ControlReplay.singleAction(key)) {
                boolean enabled = state.state(key) == State.ON;
                var tile = tiles.get(key);
                tile.glyph.acknowledge(key,enabled);
                if (android.os.Build.VERSION.SDK_INT >= 34 && tile.isShown()) {
                    tile.performHapticFeedback(enabled ? android.view.HapticFeedbackConstants.TOGGLE_ON
                            : android.view.HapticFeedbackConstants.TOGGLE_OFF);
                }
            }
            note(label(c,key) + (ok ? tr(c," · 示例已确认"," · sample confirmed")
                    : reply == Response.DENIED ? tr(c," · 未授权"," · denied")
                    : tr(c," · 无法完成，已保留原状态"," · failed, no change")));
            update();
        };
        outstanding.put(key,result);
        postDelayed(result,520);
    }

    private void details(Key key) {
        LinearLayout box=sheet(label(c,key),null);
        if (state.locked()) {
            explain(box,tr(c,"当前模拟锁屏，操作需要先解锁。","Unlock before changing controls in this sample."));
            return;
        }
        if (state.state(key) == State.UNAVAILABLE) {
            explain(box,tr(c,"飞行模式下不可用。","Unavailable in airplane mode."));
            return;
        }
        if (state.state(key) == State.PENDING) { explain(box,tr(c,"等待结果","Waiting for response")); return; }
        if (state.state(key) == State.POLICY) {
            explain(box,tr(c,"策略限制，无法操作。","Disabled by policy."));
            choice(box,tr(c,"解除示例限制","Remove sample restriction"),() -> {
                state.policy(key,false); closeSheet(); update();
            });
            return;
        }
        switch(key) {
            case RECORD -> explain(box,tr(c,"录屏需要系统确认。预览不会录制屏幕。","Screen recording needs system confirmation. This sample never records."));
            case WIFI -> explain(box,tr(c,"示例网络  ·  Studio 5G","Sample network  ·  Studio 5G"));
            case BLUETOOTH -> explain(box,tr(c,"示例设备  ·  无线耳机","Sample device  ·  Headphones"));
            case CAST -> explain(box,tr(c,"投屏需连接目标屏幕。示例中没有可用设备。","Casting needs a display. No displays are available in this sample."));
            default -> explain(box,tr(c,"在此试验系统回执。设备设置不会改变。","Try a service response. Device settings are unaffected."));
        }
        boolean on = state.state(key)==State.ON;
        String label = ControlReplay.singleAction(key) ? tr(c,"模拟执行","Run sample")
                : on ? tr(c,"模拟关闭","Simulate off") : tr(c,"模拟开启","Simulate on");
        if (key!=CAST) choice(box,label,() -> { closeSheet(); submit(key,Response.ACK); });
        choice(box,tr(c,"模拟拒绝授权","Simulate denial"),() -> { closeSheet(); submit(key,Response.DENIED); });
        choice(box,tr(c,"模拟连接失败","Simulate failure"),() -> { closeSheet(); submit(key,Response.FAILED); });
        choice(box,tr(c,"模拟策略限制","Apply sample restriction"), () -> {
            state.policy(key,true); closeSheet(); update();
        });
    }

    private void note(String value) {
        alert.setText(value);
        removeCallbacks(clear);
        postDelayed(clear,3500);
    }
    private final Runnable clear = () -> alert.setText(hint());

    private View slider(Key key) {
        if (key == BRIGHTNESS) {
            light = new PillSlider(c,key,state.brightness(),v -> {
                state.brightness(v);
                light.setProgress(state.brightness());
                describeLight();
            }, () -> {},this::brightnessSheet);
            return light;
        }
        level = new PillSlider(c,key,state.volume(),v -> {
            state.volume(v);
            level.setProgress(state.volume());
        }, () -> { if (state.warning() && !inDetail()) safeVolume(); }, this::routes);
        return level;
    }

    private void describeLight() {
        light.setStateDescription((state.auto()?tr(c,"自动 ","Auto "):tr(c,"手动 ","Manual "))+state.brightness()+"%");
    }

    private interface Changed { void move(SeekBar bar,int value); }
    private SeekBar seek(String name, int initial, Changed change) {
        SeekBar bar = new SeekBar(c);
        bar.setMax(100);
        bar.setProgress(initial);
        bar.setContentDescription(name);
        bar.setProgressTintList(ColorStateList.valueOf(accent(c)));
        bar.setThumbTintList(ColorStateList.valueOf(accent(c)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar which,int v,boolean user) {
                if (user) change.move(which,v);
            }
            public void onStartTrackingTouch(SeekBar which) { if (which == position) seeking = true; }
            public void onStopTrackingTouch(SeekBar which) { if (which == position) seeking = false; }
        });
        return bar;
    }

    private void brightnessSheet() {
        LinearLayout box=sheet(label(c,BRIGHTNESS),null);
        if (state.locked()) { explain(box,tr(c,"请先解锁","Unlock first")); return; }
        explain(box,state.auto()?tr(c,"自动调节","Auto brightness"):tr(c,"手动调节","Manual brightness"));
        choice(box,state.auto()?tr(c,"切换为手动","Use manual"):tr(c,"切换为自动","Use auto"),() -> {
            state.auto(!state.auto()); closeSheet(); update();
        });
    }

    private void safeVolume() {
        LinearLayout box=sheet(tr(c,"音量提醒","Volume warning"), () -> state.confirm(false));
        explain(box,tr(c,"正在使用示例耳机。是否继续提高示例音量？","Raise the sample headphone level? No audio is played."));
        choice(box,tr(c,"保持当前音量","Keep current level"),this::closeSheet);
        choice(box,tr(c,"继续调高","Raise level"),() -> { state.confirm(true); closeSheet(); update(); });
    }

    private void routes() {
        LinearLayout box=sheet(tr(c,"输出设备","Audio output"),null);
        if (state.locked()) { explain(box,tr(c,"请先解锁","Unlock first")); return; }
        for (Route target : Route.values()) {
            String label = switch (target) {
                case PHONE -> tr(c,"本机","This phone");
                case HEADSET -> tr(c,"蓝牙耳机","Headphones");
                case OFFLINE -> tr(c,"音箱 · 离线","Speaker · offline");
            };
            choice(box,(state.route()==target?"✓  ":"")+label, () -> {
                boolean ok = state.route(target);
                closeSheet();
                if (!ok) note(tr(c,"设备不可用，已保留原输出。","Unavailable. Output is unchanged."));
                update();
            });
        }
        explain(box,tr(c,"此页只演示输出选择。未连接设备协同服务。","Example routes only. Cross-device services are not connected."));
    }

    private View mediaCard() {
        LinearLayout tile = linear(c,true);
        tile.setMinimumHeight(dp(c,144));
        var bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                dark(c) ? new int[]{0xff373b58,0xff243744} : new int[]{0xfff8f7ff,0xffe4f7ff});
        bg.setCornerRadius(dp(c,Controls.CARD_RADIUS));
        tile.setBackground(bg);
        LinearLayout top=linear(c,false);
        TileGlyph cover = new TileGlyph(c,MEDIA,20,0xffffffff);
        var art = new GradientDrawable(GradientDrawable.Orientation.BL_TR,new int[]{0xff483db0,0xff40aecf,0xff91dcff});
        art.setCornerRadius(dp(c,11));
        cover.setBackground(art);
        var lp = new LinearLayout.LayoutParams(dp(c,36),dp(c,36));
        lp.setMarginStart(dp(c,12));
        top.addView(cover,lp);
        top.addView(new View(c),weight(c,0,1));
        top.addView(iconAction(c, ROUTE, tr(c,"切换输出","Change output"), ink(c),0,this::routes));
        tile.addView(top,row(c,4));

        LinearLayout info=linear(c,true);
        pad(info,13,1);
        info.setBackground(button(c,0,16));
        info.setMinimumHeight(dp(c,48));
        mediaName=caption(c,"",14,ink(c),true,1);
        subtitle=caption(c,"",12,secondary(c),false,1);
        info.addView(mediaName,row(c,0));
        info.addView(subtitle,row(c,2));
        clickable(info,v -> mediaSheet());
        tile.addView(info,row(c,0));

        transport=linear(c,false);
        tile.addView(transport,row(c,0));
        tile.setOnLongClickListener(v -> { mediaSheet(); return true; });
        return tile;
    }

    private String trackName() {
        if (state.session()==Session.NONE) return tr(c,"暂无媒体","No media");
        if (state.session()==Session.TALK) return tr(c,"旅行随记 ","Field notes ") + (state.track()+1);
        return switch(state.track()) {
            case 0 -> tr(c,"松间","Pine Trail");
            case 1 -> tr(c,"湛蓝","Azure");
            default -> tr(c,"初雪","First Snow");
        };
    }

    private void mediaSheet() {
        LinearLayout box=sheet(tr(c,"媒体会话","Media sessions"),() -> { position=null; seeking=false; });
        if (state.locked()) { explain(box,tr(c,"请先解锁","Unlock first")); return; }
        explain(box,tr(c,"仅演示进度与会话，无音频。","Simulated playback with no audio."));
        position=seek(tr(c,"播放进度","Playback position"),state.progress(),(bar,v) -> state.progress(v));
        position.setEnabled(state.session()!=Session.NONE);
        box.addView(position,MATCH,dp(c,48));
        for (Session s : Session.values()) {
            String label = switch(s) {
                case MUSIC -> tr(c,"音乐","Music");
                case TALK -> tr(c,"播客","Podcast");
                case NONE -> tr(c,"结束会话","End session");
            };
            choice(box,(s==state.session()?"✓  ":"")+label, () -> {
                if (s != state.session()) {
                    Runnable previous = outstanding.remove(MEDIA);
                    if (previous != null) removeCallbacks(previous);
                }
                state.session(s);
                closeSheet();
                update();
            });
        }
        if (state.canTransport(0)) {
            choice(box,tr(c,"模拟播放控制失败","Simulate playback failure"), () -> {
                closeSheet();
                submitTransport(0,Response.FAILED);
            });
        }
    }

    private void submitTransport(int command, Response result) {
        Playback request=state.requestTransport(command);
        if (request==null) return;
        Runnable feedback=() -> {
            outstanding.remove(MEDIA);
            if (!state.receive(request,result))
                note(tr(c,"播放控制失败，已保留原状态","Playback failed, keeping the last state"));
            update();
        };
        outstanding.put(MEDIA,feedback);
        update();
        postDelayed(feedback,320);
    }

    private void buttonRow(TileGlyph.Action icon,String desc,int command) {
        View v=iconAction(c,icon,desc,ink(c),0,() -> submitTransport(command,Response.ACK));
        enable(v,state.canTransport(command));
        transport.addView(v,weight(c,0,48));
    }

    private final Runnable tick=new Runnable() {
        public void run() {
            if (!current || !state.playing() || state.locked() || !isShown()) return;
            if (!seeking) state.tick();
            if (position!=null && !seeking) position.setProgress(state.progress());
            if (state.progress()==0) mediaName.setText(trackName());
            postDelayed(this, 1400);
        }
    };

    private void update() {
        for (Tile tile:tiles.values()) tile.sync();
        boolean lock=state.locked();
        mediaName.setText(lock ? tr(c,"已锁定","Locked") : trackName());
        subtitle.setText(lock || state.session()==Session.NONE ? tr(c,"选择会话","Choose media")
                : state.route()==Route.PHONE ? tr(c,"本机 · 示例","Phone · sample") : tr(c,"耳机 · 示例","Buds · sample"));
        transport.removeAllViews();
        buttonRow(PREV,tr(c,"上一首","Previous"),-1);
        boolean pause=state.media().showPauseIcon();
        buttonRow(pause?PAUSE:PLAY,pause?tr(c,"暂停","Pause"):tr(c,"播放","Play"),0);
        buttonRow(NEXT,tr(c,"下一首","Next"),1);
        light.setProgress(state.brightness());
        describeLight();
        level.setProgress(state.volume());
        light.setEnabled(!lock);
        level.setEnabled(!lock);
        removeCallbacks(tick);
        if (current && state.playing() && !lock) postDelayed(tick,1400);
    }

    @Override public void onDrawForeground(android.graphics.Canvas canvas) {
        super.onDrawForeground(canvas);
        if (!inDetail()) edge.draw(canvas);
    }

    @Override void rows(boolean enter) {
        if (enter) scroll.scrollTo(0,0);
        animation.play(enter,this);
    }

    @Override boolean stopRows() { return animation.stop(); }

    @Override public void visible(boolean now) {
        current=now;
        edge.update(now && scroll.getScrollY()>0);
        if (now) update();
        else {
            stopRows();
            removeCallbacks(tick);
            for (Tile tile : tiles.values()) tile.glyph.stopMotion();
        }
    }

    @Override public void dismiss() {
        super.dismiss();
        visible(false);
        for (Runnable callback : outstanding.values()) removeCallbacks(callback);
        outstanding.clear();
        state.cancel();
        removeCallbacks(clear);
        alert.setText(hint());
        seeking=false;
    }

    @Override protected void onDetachedFromWindow() {
        dismiss();
        super.onDetachedFromWindow();
    }
}
