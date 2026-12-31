package io.github.chaosz.harmonysystemui.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.animation.PathInterpolator;
import io.github.chaosz.harmonysystemui.core.Effects;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.NoticeReplay;
import io.github.chaosz.harmonysystemui.core.NoticeMetrics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;
import static io.github.chaosz.harmonysystemui.core.Notices.*;
import static io.github.chaosz.harmonysystemui.ui.NoticeExamples.*;
import static io.github.chaosz.harmonysystemui.ui.PanelUi.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Standalone synthetic scenarios. No listener permission, app data, or cross-process action. */
public final class NoticePane extends PagePane {
    public static final class State {
        final NoticeReplay model = new NoticeReplay();
        final HashMap<Key,Integer> pages = new HashMap<>();
        final HashSet<Id> expanded = new HashSet<>(), sent = new HashSet<>();
        Scene scene = Scene.DAILY;
        boolean more, playing;
        public State() { load(model,scene); }
    }

    private final State state;
    private final NoticeReplay model;
    private final Runnable collapse,controls,banner;
    private final Consumer<Boolean> lock;
    private final Runnable expire = this::commit;
    private final ArrayList<NoticeCard> cards = new ArrayList<>();
    private TextView clear,undo;
    private boolean visible;
    private Key changedGroup;
    private View groupMotion;

    private void endGroupMotion() {
        if (groupMotion == null) return;
        groupMotion.animate().cancel();
        groupMotion.setAlpha(1f);
        groupMotion.setTranslationY(0);
        groupMotion = null;
    }

    public NoticePane(Context c,Runnable collapse,Runnable controls,Runnable banner,Consumer<Boolean> lock,State s) {
        super(c,420);
        this.collapse=collapse;
        this.controls=controls;
        this.banner=banner;
        this.lock=lock;
        state=s;
        model=s.model;
        render();
    }

    public void locked(boolean value) {
        if (value==model.locked()) return;
        closeSheet();
        hideUndo();
        model.switchTo(model.user(),value);
        state.pages.clear();
        state.expanded.clear();
        render();
    }

    public void activeSample() { choose(Scene.ACTIVE); }

    private void choose(Scene scene) {
        closeSheet();
        hideUndo();
        state.pages.clear();
        state.expanded.clear();
        state.sent.clear();
        state.more=false;
        state.playing=false;
        state.scene=scene;
        load(model,scene);
        render();
        scroll.scrollTo(0,0);
    }

    private void options() {
        var list=sheet(tr(c,"通知示例","Notification samples"),null);
        if (!model.locked()) choice(list,tr(c,"播放横幅与胶囊","Play banner and capsule"),() -> {
            closeSheet();
            banner.run();
        });
        choice(list,model.locked()?tr(c,"退出锁屏示例","Leave lock-screen sample")
                :tr(c,"模拟锁屏","Simulate lock screen"),() -> {
            closeSheet();
            lock.accept(!model.locked());
        });
        choice(list,tr(c,"切换示例用户","Switch sample user"),() -> {
            model.switchTo(1-model.user(),model.locked());
            choose(state.scene);
        });
        for (Scene scene:Scene.values()) choice(list,label(c,scene),() -> choose(scene));
    }

    private void render() {
        endGroupMotion();
        cards.clear();
        content.removeAllViews();
        var menu=iconAction(c,TileGlyph.Action.MORE,tr(c,"通知示例","Notification samples"),ink(c),0,this::options);
        var top=bar(tr(c,"通知中心","Notifications"),menu,collapse);
        content.addView(top,row(c,0));
        LinearLayout hint=linear(c,false);
        String mode = model.locked()?tr(c,"锁屏示例","Lock-screen sample")
                : model.user()==0?tr(c,"示例 · 左滑管理，长按查看","Sample · Swipe left or hold")
                :tr(c,"访客示例","Guest sample");
        hint.addView(text(c,mode,13,secondary(c),false),flex());
        List<Group> groups=model.visible();
        int total=0;
        boolean allowed=false;
        for (Group g:groups) for (Item n:g.items()) {
            total++;
            if (model.can(n,Action.CLEAR)) allowed=true;
        }
        clear=action(c,tr(c,"清除","Clear"),false,() -> {
            if (model.stageAll()>0) staged();
        });
        clear.setContentDescription(tr(c,"清除可移除的通知","Clear dismissible notifications"));
        clear.setVisibility(total==0?GONE:VISIBLE);
        enable(clear,allowed);
        hint.addView(clear,WRAP,WRAP);
        content.addView(hint,row(c,3));

        if (total==0) empty();
        int more=0;
        for (Group group:groups) {
            if (group.items().get(0).more()) { more+=group.items().size(); continue; }
            group(group,false);
        }
        if (more>0) {
            var extra=action(c,tr(c,"更多通知","More notifications")+"  ·  "+more,false,() -> {
                state.more=!state.more;
                render();
            });
            extra.setStateDescription(state.more?tr(c,"已展开","Expanded"):tr(c,"已收起","Collapsed"));
            content.addView(extra,row(c,14));
            if (state.more) for (Group g:groups) if (g.items().get(0).more()) group(g,true);
        }

        LinearLayout footer=linear(c,reflow(c));
        var reset=action(c,tr(c,"更换示例","Change sample"),false,this::options);
        var control=action(c,tr(c,"控制中心","Controls"),false,controls);
        footer.addView(reset,reflow(c)?row(c,0):flex());
        footer.addView(control,reflow(c)?row(c,8):weight(c,10,WRAP));
        content.addView(footer,row(c,18));
        if (model.pending()>0) content.addView(new View(c),MATCH,dp(c,88));
    }

    private void empty() {
        var blank = linear(c,true);
        blank.setGravity(Gravity.CENTER);
        pad(blank,20,68);
        blank.addView(new TileGlyph(c,TileGlyph.Action.CHECK,36,accent(c)),dp(c,70),dp(c,70));
        TextView label=text(c,tr(c,"暂无通知","No notifications"),18,secondary(c),true);
        label.setGravity(Gravity.CENTER);
        blank.addView(label);
        content.addView(blank,row(c,10));
    }

    private void group(Group group,boolean aggregate) {
        var items=group.items();
        Item first=items.get(0);
        if (items.size()==1) {
            content.addView(cardFor(first),row(c,10));
            return;
        }
        boolean open=state.pages.containsKey(group.key());
        int page=Math.min((items.size()-1)/MAX_GROUP,Math.max(0,state.pages.getOrDefault(group.key(),0)));
        List<Item> slice=group.page(open,aggregate,MAX_GROUP,false,page);
        var wrap=linear(c,true);
        wrap.setBackground(round(c,LIST_RADIUS,open?0x4c829bd0:noticeFill(c)));
        pad(wrap,open?4:10,4);
        var title=linear(c,false);
        String name=first.exposure(model.user(),model.locked())==Exposure.FULL?origin(c,first)
                :tr(c,"通知","Notifications");
        var heading=text(c,name+"  ·  "+items.size(),14,ink(c),true);
        heading.setAccessibilityHeading(true);
        pad(heading,6,0);
        title.addView(heading,flex());
        String toggle=open?tr(c,"收起分组","Collapse group"):tr(c,"展开分组","Expand group");
        Runnable flip=() -> {
            if (open) state.pages.remove(group.key()); else state.pages.put(group.key(),0);
            changedGroup = group.key();
            try { render(); } finally { changedGroup = null; }
        };
        title.addView(iconAction(c,open?TileGlyph.Action.UP:TileGlyph.Action.DOWN,toggle,ink(c),0,flip));
        clickable(title,v -> flip.run());
        title.setStateDescription(toggle);
        if (!model.locked()) title.setOnLongClickListener(v -> {
            var s=sheet(name,null);
            explain(s,tr(c,"仅清除这组中允许移除的通知。","Only dismissible items in this group will be cleared."));
            choice(s,tr(c,"清除分组","Clear group"),() -> { closeSheet(); stage(items); });
            return true;
        });
        wrap.addView(title,row(c,0));
        if (open) {
            for (Item n:slice) wrap.addView(cardFor(n),row(c,4));
            if (items.size()>MAX_GROUP) {
                int next = page==(items.size()-1)/MAX_GROUP ? 0 : page+1;
                int remaining = items.size() - MAX_GROUP * (page+1);
                var after=action(c,next==0?tr(c,"回到第一页","First page")
                        :tr(c,"其余 ","Next ")+remaining+tr(c," 条",remaining==1?" item":" items"),
                        false,() -> { state.pages.put(group.key(),next); render(); scroll.scrollTo(0,0); });
                wrap.addView(after,row(c,5));
            }
        } else {
            for(Item n:slice) {
                String preview=n.exposure(model.user(),model.locked())==Exposure.FULL
                        ?title(c,n)+"   "+body(c,n):masked(c,n);
                var summary=caption(c,preview,14,secondary(c),false,1);
                pad(summary,6,4);
                wrap.addView(summary,row(c,0));
            }
            var spacer=new View(c);
            wrap.addView(spacer,MATCH,dp(c,6));
            clickable(wrap,v -> flip.run());
        }
        content.addView(wrap,row(c,10));
        if (group.key().equals(changedGroup) && visible && ValueAnimator.areAnimatorsEnabled()) {
            groupMotion = wrap;
            wrap.setAlpha(.74f);
            wrap.setTranslationY(dp(c,open ? -10 : 5));
            wrap.animate().alpha(1f).translationY(0).setDuration(Effects.GROUP_MS)
                    .setInterpolator(new PathInterpolator(.2f,0,.2f,1))
                    .withEndAction(() -> { if (groupMotion == wrap) groupMotion = null; }).start();
        }
    }

    private View cardFor(Item n) {
        var face=linear(c,true);
        var surface = round(c,RADIUS,noticeFill(c));
        if (!highContrast(c)) surface.setStroke(Math.max(1,dp(c,.6f)),
                dark(c) ? Effects.NOTICE_EDGE_NIGHT : Effects.NOTICE_EDGE);
        face.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x2880aaff),surface,null));
        pad(face,NoticeMetrics.PADDING,12);
        var header=linear(c,false);
        face.addView(header,row(c,0));
        if (n.exposure(model.user(),model.locked())!=Exposure.FULL) {
            header.addView(new TileGlyph(c,TileGlyph.Action.LOCK,18,secondary(c)),dp(c,30),dp(c,44));
            header.addView(text(c,masked(c,n),14,secondary(c),true),weight(c,6,WRAP));
            return face;
        }
        boolean open=state.expanded.contains(n.id());
        boolean large=n.kind()==Kind.LONG || n.kind()==Kind.IMAGE;
        boolean compact=reflow(c) || c.getResources().getConfiguration().screenWidthDp<345;
        header.setGravity(Gravity.TOP);
        int app=dp(c,NoticeMetrics.APP);
        var at=new LinearLayout.LayoutParams(app,app);
        at.topMargin=dp(c,4);
        header.addView(new NoticeBadge(c,n),at);
        var column=linear(c,true);
        header.addView(column,weight(c,12,WRAP));
        var headline=linear(c,false);
        column.addView(headline,row(c,0));
        boolean live=n.kind()==Kind.LIVE;
        var title=caption(c,title(c,n),live?26:NoticeMetrics.TEXT,ink(c),true,compact?3:1);
        if (live) title.setFontFeatureSettings("'tnum'");
        else measureLine(title,NoticeMetrics.TITLE_WEIGHT);
        headline.addView(title,flex());
        if(!compact) {
            var time=text(c,n.kind()==Kind.CALL?tr(c,"响铃中","Ringing"):n.ongoing()?tr(c,"进行中","Ongoing"):
                    n.revision()>1?tr(c,"刚刚","Now"):"10:0"+Math.max(0,8-n.rank()%8),
                    NoticeMetrics.TIME,secondary(c),false);
            time.setFontFeatureSettings("'tnum'");
            var right=new LinearLayout.LayoutParams(WRAP,WRAP);
            right.setMarginStart(dp(c,8));
            headline.addView(time,right);
        }
        var message=linear(c,false);
        column.addView(message,row(c,0));
        var body=caption(c,body(c,n),NoticeMetrics.TEXT,secondary(c),false,
                open?Integer.MAX_VALUE:NoticeMetrics.MAX_LINES);
        measureLine(body,NoticeMetrics.BODY_WEIGHT);
        message.addView(body,flex());
        if(n.kind()==Kind.IMAGE && !open && !compact) {
            int side=dp(c,NoticeMetrics.THUMB);
            var size=new LinearLayout.LayoutParams(side,side);
            size.setMarginStart(dp(c,6));
            var photo=new NoticeArt(c);
            photo.setBackground(round(c,NoticeMetrics.RADIUS,0xffffffff));
            message.addView(photo,size);
        }
        if (large) {
            Runnable expand=() -> {
                if(!state.expanded.add(n.id())) state.expanded.remove(n.id());
                render();
            };
            String label=open?tr(c,"收起内容","Show less"):tr(c,"展开内容","Show more");
            if (compact) face.addView(action(c,label,false,expand),row(c,8));
            else header.addView(iconAction(c,open?TileGlyph.Action.UP:TileGlyph.Action.DOWN,label,secondary(c),0,expand));
        }
        if(n.kind()==Kind.IMAGE && open) {
            var photo=new NoticeArt(c);
            var params=new LinearLayout.LayoutParams(MATCH,dp(c,182));
            params.topMargin=dp(c,9);
            face.addView(photo,params);
        }
        if(n.kind()==Kind.PROGRESS || n.kind()==Kind.LIVE) {
            var track=new FrameLayout(c);
            track.setBackground(round(c,4,muted(c)));
            var bar=new View(c);
            bar.setBackground(round(c,4,n.kind()==Kind.PROGRESS?accent(c):0xff36ae87));
            var progress=linear(c,false);
            progress.addView(bar,new LinearLayout.LayoutParams(0,MATCH,n.kind()==Kind.PROGRESS?68:43));
            progress.addView(new View(c),new LinearLayout.LayoutParams(0,MATCH,n.kind()==Kind.PROGRESS?32:57));
            track.addView(progress,MATCH,MATCH);
            var lp=new LinearLayout.LayoutParams(MATCH,dp(c,5));
            lp.topMargin=dp(c,12);
            lp.bottomMargin=dp(c,4);
            face.addView(track,lp);
        }
        if(model.locked()) return face;
        if (model.can(n,Action.REPLY)) face.addView(action(c,tr(c,"回复","Reply"),false,() -> reply(n)),row(c,11));
        else if (state.sent.contains(n.id())) face.addView(text(c,tr(c,"已模拟回复","Reply simulated"),13,accent(c),true),row(c,8));
        if(n.kind()==Kind.CALL) {
            var call=linear(c,reflow(c));
            var take=action(c,tr(c,"接听","Answer"),true,() -> call(n,true));
            var stop=action(c,tr(c,"拒接","Decline"),false,() -> call(n,false));
            call.addView(stop,reflow(c)?row(c,0):flex());
            call.addView(take,reflow(c)?row(c,8):weight(c,8,WRAP));
            face.addView(call,row(c,12));
        }
        if(n.kind()==Kind.MEDIA) face.addView(action(c,state.playing?tr(c,"暂停示例","Pause sample"):
                tr(c,"播放示例","Play sample"),false,() -> { state.playing=!state.playing; render(); }),row(c,9));
        clickable(face,v -> visit(n));
        face.setOnLongClickListener(v -> { menu(n); return true; });
        Runnable discard=model.can(n,Action.CLEAR)?() -> stage(List.of(n)):null;
        NoticeCard card=new NoticeCard(c,face,() -> menu(n),discard);
        cards.add(card);
        return card;
    }

    private static void measureLine(TextView text, int weight) {
        var metrics=text.getResources().getDisplayMetrics();
        int height=Math.round(android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP,NoticeMetrics.LINE,metrics));
        text.setTypeface(android.graphics.Typeface.create(text.getTypeface(),weight,false));
        text.setLineHeight(Math.max(text.getLineHeight(),height));
        text.setFontFeatureSettings("'ss08' on");
    }

    private void call(Item item,boolean accept) {
        if (!model.can(item,Action.VISIT)) return;
        model.remove(item.id(),item.revision());
        render();
        var result=sheet(accept?tr(c,"模拟接听","Simulated answer"):tr(c,"模拟拒接","Simulated decline"),null);
        explain(result,tr(c,"仅更新示例来电。","Only the sample call has changed."));
    }

    private void visit(Item n) {
        if (!model.current(n) || model.locked()) return;
        var op=model.dispatch(n,Action.VISIT);
        if (op!=null) model.receipt(op,true);
        var detail=sheet(origin(c,n),null);
        explain(detail,title(c,n));
        explain(detail,body(c,n));
        if(n.kind()==Kind.IMAGE) detail.addView(new NoticeArt(c),MATCH,dp(c,180));
        explain(detail,tr(c,"通知预览 · 未打开外部应用","Sample only · no app opened"));
        if(model.can(n,Action.REPLY)) choice(detail,tr(c,"回复","Reply"),() -> reply(n));
    }

    private void menu(Item n) {
        if(!model.current(n)||model.locked()) return;
        var options=sheet(origin(c,n),null);
        choice(options,tr(c,"查看通知","Show notification"),() -> visit(n));
        if(model.can(n,Action.REPLY)) choice(options,tr(c,"回复","Reply"),() -> reply(n));
        if(model.can(n,Action.CLEAR)) choice(options,tr(c,"清除这条通知","Clear notification"),
                () -> { closeSheet(); stage(List.of(n)); });
        else explain(options,tr(c,"此通知正在进行，无法清除。","Ongoing notifications stay visible."));
        choice(options,tr(c,"模拟应用更新","Simulate update"),() -> {
            closeSheet();
            if(model.update(NoticeExamples.update(n))) render();
        });
    }

    private void reply(Item item) {
        closeSheet();
        if(!model.beginReply(item)) return;
        var input=new EditText(c);
        input.setSaveEnabled(false);
        input.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setHint(tr(c,"模拟回复，不会发出","Sample reply, never sent"));
        input.setTextColor(ink(c));
        input.setHintTextColor(secondary(c));
        input.setMinimumHeight(dp(c,52));
        var reply=sheet(tr(c,"回复","Reply"),() -> {
            model.cancelReply();
            input.setText("");
            input.clearFocus();
            var system=getWindowInsetsController();
            if(system!=null) system.hide(android.view.WindowInsets.Type.ime());
        });
        final Item[] target = {item};
        TextView context=text(c,body(c,item),15,ink(c),false);
        reply.addView(context,row(c,7));
        reply.addView(input,row(c,8));
        Runnable send=() -> {
            if (input.getText().toString().isBlank()) {
                input.setError(tr(c,"请先输入示例文字","Enter a sample reply"));
                return;
            }
            var op=model.dispatch(target[0],Action.REPLY);
            if (op==null) return;
            if (model.receipt(op,true)) state.sent.add(item.id());
            closeSheet();
            render();
        };
        input.setOnEditorActionListener((v,a,e) -> {
            if (a!=EditorInfo.IME_ACTION_SEND) return false;
            send.run();
            return true;
        });
        reply.addView(action(c,tr(c,"模拟发送","Simulate send"),true,send),row(c,10));
        choice(reply,tr(c,"模拟收到新消息","Simulate new message"),() -> {
            Item next=NoticeExamples.update(target[0]);
            if (!model.update(next) || !item.id().equals(model.replying())) { closeSheet(); return; }
            target[0]=next;
            context.setText(body(c,next));
            render();
            input.requestFocus();
        });
        input.requestFocus();
        input.post(() -> {
            if(input.isAttachedToWindow() && input.hasFocus() && input.getWindowInsetsController()!=null)
                input.getWindowInsetsController().show(android.view.WindowInsets.Type.ime());
        });
    }

    private void stage(List<Item> targets) {
        if (model.stage(targets)>0) staged();
    }

    private void staged() {
        hideUndo();
        render();
        String count=String.valueOf(model.pending());
        undo=action(c,tr(c,"已移除 "+count+" 条    ·    撤销",count+" removed    ·    Undo"),
                true,() -> { model.undo(); hideUndo(); render(); });
        undo.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        var lp=new LayoutParams(WRAP,WRAP,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin=dp(c,16);
        addView(undo,lp);
        AccessibilityManager a=c.getSystemService(AccessibilityManager.class);
        int delay=a==null?4000:a.getRecommendedTimeoutMillis(4000,
                AccessibilityManager.FLAG_CONTENT_CONTROLS|AccessibilityManager.FLAG_CONTENT_TEXT);
        postDelayed(expire,delay);
    }

    private void hideUndo() {
        removeCallbacks(expire);
        if (undo!=null) { removeView(undo); undo=null; }
    }
    private void commit() {
        hideUndo();
        if(model.pending()==0) return;
        for(var operation:model.commit()) model.receipt(operation,true);
        render();
    }

    @Override public void dismiss() {
        super.dismiss();
        endGroupMotion();
        for (NoticeCard card:cards) card.cancel();
        if (model.pending() != 0) {
            hideUndo();
            model.undo();
            render();
        }
    }
    @Override public void visible(boolean current) {
        if (!current && visible) dismiss();
        visible=current;
    }
    @Override protected void onDetachedFromWindow() {
        dismiss();
        super.onDetachedFromWindow();
    }
}
