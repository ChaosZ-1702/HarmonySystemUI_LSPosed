package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Controls.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;
import static io.github.chaosz.harmonysystemui.ui.PanelUi.*;

/** Local-only drag (no clipboard payload) and an equivalent select / move / swap path. */
public final class OrderEditor extends LinearLayout {
    private final Context c;
    private final Edit edit;
    private final Runnable cancel;
    private final Consumer<Order> save;
    private final boolean demo;
    private final ScrollView scroll;
    private final LinearLayout body;
    private final View undo;
    private final TextView confirm, mode, status, group;
    private final ArrayList<Slot> slots = new ArrayList<>();
    private final int[] origin = new int[2], location = new int[2];
    private final Object local = new Object();
    private boolean cards, saving;
    private Key selected, moving;
    private LinearLayout commands;
    private int dragY, target = -1, scrollEdge;

    public OrderEditor(Context c, Order original, Order working, List<String> history, boolean cards, boolean demo,
                       Runnable cancel, Consumer<Order> save) {
        super(c);
        this.c = c;
        edit = new Edit(original, working, history);
        this.cancel = cancel;
        this.save = save;
        this.demo = demo;
        this.cards = cards;
        setOrientation(VERTICAL);
        setBackgroundColor(page(c));
        setClickable(true);
        setAccessibilityPaneTitle(tr(c,"编辑顺序","Edit order"));
        pad(this, 12, 6);
        LinearLayout tools = linear(c, false);
        tools.addView(iconAction(c, TileGlyph.Action.CLOSE, tr(c,"取消编辑","Cancel editing"), ink(c), 0, this::abort));
        boolean compact = reflow(c) && c.getResources().getConfiguration().screenWidthDp < 430;
        Runnable reverse = () -> { if (idle()) { edit.undo(); rebuild(); } };
        Runnable reset = () -> { if (idle()) { edit.reset(); rebuild(); } };
        String undoLabel = tr(c,"撤销","Undo"), resetLabel = tr(c,"重置","Reset");
        if (compact) {
            undo = iconAction(c,TileGlyph.Action.UNDO,undoLabel,accent(c),muted(c),reverse);
            tools.addView(undo);
            var restore = iconAction(c,TileGlyph.Action.RESET,resetLabel,accent(c),muted(c),reset);
            ((LinearLayout.LayoutParams)restore.getLayoutParams()).setMarginStart(dp(c,4));
            tools.addView(restore);
        } else {
            undo = action(c,undoLabel,false,reverse);
            undo.setContentDescription(undoLabel);
            tools.addView(undo, weight(c,4,WRAP));
            tools.addView(action(c,resetLabel,false,reset), weight(c,4,WRAP));
        }
        confirm = action(c,tr(c,"保存","Save"),true, this::commit);
        if (compact) pad(confirm,4,7);
        tools.addView(confirm, weight(c,4,WRAP));
        addView(tools, MATCH, WRAP);
        scroll = new ScrollView(c);
        addView(scroll, new LinearLayout.LayoutParams(MATCH,0,1));
        LinearLayout main = linear(c,true);
        scroll.addView(main, MATCH, WRAP);
        TextView title = heading(c, demo ? tr(c,"预览排序","Preview order") : tr(c,"控制中心排序","Control order"));
        main.addView(title,row(c,15));
        String explanation = demo ? tr(c,"只影响示例界面。长按拖动，或依次点选两项交换。","Only changes the preview. Hold and drag, or tap two items to swap.")
                : tr(c,"长按拖动，或依次点选两项交换。仅显示系统支持的选中项，其他厂商功能保留。长按控制中心的编辑键可返回本页。",
                    "Hold and drag, or tap two items to swap. Supported selections and other device controls appear together. Hold the system edit button to return.");
        main.addView(text(c,explanation,13,secondary(c),false), row(c,8));
        LinearLayout tabs = linear(c,false);
        group = action(c,"",false, () -> {
            if (!idle()) return;
            this.cards = !this.cards;
            rebuild();
        });
        mode = action(c,"",false, () -> {
            if (idle()) { edit.useSystem(!edit.value().nativeOrder()); rebuild(); }
        });
        tabs.addView(group, flex());
        tabs.addView(mode, weight(c,8,WRAP));
        main.addView(tabs,row(c,14));
        status = text(c,"",13,accent(c),true);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        main.addView(status, row(c,12));
        body = linear(c,true);
        main.addView(body, row(c,6));
        setOnDragListener((v,e) -> drag(e));
        rebuild();
    }

    public ArrayList<String> history() { return edit.history(); }
    public Order draft() { return edit.stableValue(); }
    public boolean editingCards() { return cards; }
    public boolean busy() { return saving; }
    private boolean idle() { return !saving && !edit.dragging(); }
    private List<Key> keys() { return cards ? edit.value().cards() : edit.value().keys(); }

    public void abort() {
        if (saving) return;
        if (moving != null) { finishDrag(false); return; }
        edit.discard();
        cancel.run();
    }

    public void failed() {
        saving = false;
        rebuild();
        status.setText(tr(c,"保存未获确认，草稿仍可编辑。","Save was not confirmed. Your draft is still here."));
    }

    private void commit() {
        if (!idle()) return;
        saving = true;
        refresh();
        status.setText(tr(c,"正在保存…","Saving…"));
        save.accept(edit.value());
    }

    private void rebuild() {
        selected = null;
        slots.clear();
        body.removeAllViews();
        List<Key> items = keys();
        commands = linear(c, reflow(c));
        commands.setVisibility(GONE);
        body.addView(commands, row(c, 2));
        LinearLayout grid = linear(c, true);
        grid.setBackground(round(c, 24, card(c)));
        pad(grid, 3, 5);
        body.addView(grid,row(c,8));
        cells(grid, items, true);
        if (!cards && !edit.available().isEmpty()) {
            TextView more = text(c, tr(c, "点按加入", "Tap to add"), 14, secondary(c), true);
            more.setAccessibilityHeading(true);
            body.addView(more,row(c,16));
            cells(body, edit.available(), false);
        }
        String extra;
        if (cards) extra = tr(c,"媒体占两行。设备协同、免打扰等项目按系统实际支持显示。", "Media spans two rows. Devices and focus controls depend on availability.");
        else extra = tr(c,"可选 " + Controls.MIN + " 至 " + Controls.MAX + " 项。应用提供的开关需先通过系统编辑添加。", "Choose " + Controls.MIN + "–" + Controls.MAX + " tiles. Add app tiles in the system editor first.");
        TextView note = text(c,extra,12,secondary(c),false);
        pad(note, 4, 12);
        body.addView(note, row(c,4));
        refresh();
    }

    private void cells(LinearLayout parent, List<Key> list, boolean active) {
        int count = cards || reflow(c) ? 2 : Controls.COLUMNS;
        LinearLayout row = null;
        for (int i=0; i < ((list.size()+count-1)/count)*count; i++) {
            if (i%count == 0) {
                row = linear(c,false);
                row.setGravity(Gravity.TOP);
                parent.addView(row, row(c,4));
            }
            if (i >= list.size()) { row.addView(new View(c), flex()); continue; }
            Key key = list.get(i);
            Slot cell = new Slot(i, key, active);
            if (active) slots.add(cell);
            // An incomplete row has WRAP_CONTENT spacers. MATCH_PARENT siblings would be
            // remeasured against a zero-height spacer by LinearLayout, hiding the last card.
            row.addView(cell, weight(c, i%count == 0 ? 0 : 2, WRAP));
        }
    }

    private void refresh() {
        enable(undo, edit.canUndo() && idle());
        enable(confirm, idle());
        group.setText(cards ? tr(c,"编辑小开关","Edit tiles") : tr(c,"编辑大卡","Edit cards"));
        mode.setText(edit.value().nativeOrder() ? tr(c,"使用自定义","Use custom")
                : demo ? tr(c,"示例原序","Sample order") : tr(c,"沿用系统","Use system"));
        status.setText(edit.value().nativeOrder() ? tr(c,"沿用原序 · 编辑后自动切回自定义","Original order · edits enable custom order")
                : (cards ? tr(c,"大卡顺序","Card order") : tr(c,"小开关","Tiles") + "    " + keys().size() + " / " + Controls.MAX));
        for (int i = 0; i < slots.size(); i++) slots.get(i).bind(keys().get(i));
    }

    private void outcome(Outcome result) {
        if (result == Outcome.APPLIED) rebuild();
        else if (result == Outcome.MINIMUM) status.setText(tr(c,"至少保留 " + Controls.MIN + " 项","Keep at least " + Controls.MIN + " tiles"));
        else if (result == Outcome.MAXIMUM) status.setText(tr(c,"最多选择 " + Controls.MAX + " 项","Select up to " + Controls.MAX + " tiles"));
    }

    private void choose(Key key) {
        if (!idle()) return;
        int index = keys().indexOf(key);
        if (selected != null && selected != key) {
            outcome(cards ? edit.moveCard(selected,index,true) : edit.swap(keys().indexOf(selected),index));
            return;
        }
        selected = selected == key ? null : key;
        commands.removeAllViews();
        commands.setVisibility(selected == null ? GONE : VISIBLE);
        refresh();
        if (selected == null) return;
        status.setText(TileGlyph.label(c, key) + tr(c," · 点另一项交换", " · tap another to swap"));
        for (int step : new int[]{-1,1}) {
            TextView b = action(c, step < 0 ? tr(c,"前移","Earlier") : tr(c,"后移","Later"), false,
                    () -> { if (idle()) outcome(cards ? edit.moveCard(key, index + step, false) : edit.move(key, index + step)); });
            commands.addView(b,reflow(c)?row(c,4):weight(c,4,WRAP));
            enable(b, index + step >= 0 && index + step < keys().size());
        }
        if (!cards) commands.addView(action(c,tr(c,"移出","Remove"), false, () -> {
            if (idle()) outcome(edit.remove(key));
        }), reflow(c)?row(c,4):weight(c,4,WRAP));
    }

    private final class Slot extends LinearLayout {
        final TileGlyph picture;
        final TextView title;
        final int pos;
        final boolean active;
        Key key;
        Slot(int index, Key value, boolean active) {
            super(OrderEditor.this.c);
            this.pos = index;
            this.active = active;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            pad(this,2,6);
            setMinimumHeight(dp(c, Controls.ROW_HEIGHT));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            picture = new TileGlyph(c, value, 21, accent(c));
            addView(picture,dp(c,40),dp(c,40));
            title = text(c,"",12,ink(c),false);
            title.setGravity(Gravity.CENTER);
            title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(title,row(c,4));
            bind(value);
            clickable(this,v -> {
                if (active) choose(key);
                else if (idle()) outcome(edit.add(key));
            });
            if (active) setOnLongClickListener(v -> {
                if (!idle()) return false;
                selected = null;
                edit.startDrag();
                moving = key;
                boolean ok = startDragAndDrop(null, new DragShadowBuilder(this), local, 0);
                if (!ok) { moving = null; edit.endDrag(false); }
                refresh();
                return ok;
            });
        }
        void bind(Key value) {
            key = value;
            boolean chosen = active && (key == selected || key == moving);
            String label = TileGlyph.label(c,key);
            picture.set(key);
            picture.tint(active ? 0xffffffff : accent(c));
            picture.setBackground(round(c, 20, active ? Controls.ACTIVE : muted(c)));
            title.setText(label);
            setSelected(chosen);
            setContentDescription((active ? (pos+1) + "  " : tr(c,"添加 ","Add ")) + label);
            setBackground(button(c, chosen ? muted(c) : 0, 18));
        }
    }

    private boolean drag(DragEvent e) {
        if (e.getLocalState() != local || moving == null) return false;
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED -> { return true; }
            case DragEvent.ACTION_DRAG_LOCATION, DragEvent.ACTION_DROP -> {
                dragY = (int)e.getY();
                locate((int)e.getX(), dragY);
                if (e.getAction() == DragEvent.ACTION_DROP) return target >= 0;
                int edge = dp(c,32);
                int boundary = dragY - scroll.getTop();
                int step = boundary < edge ? -1 : boundary > scroll.getHeight()-edge ? 1 : 0;
                if (step != scrollEdge) {
                    scrollEdge = step;
                    removeCallbacks(pan);
                    if (step != 0) postOnAnimation(pan);
                }
            }
            case DragEvent.ACTION_DRAG_EXITED -> {
                scrollEdge = 0;
                target = -1;
                removeCallbacks(pan);
            }
            case DragEvent.ACTION_DRAG_ENDED -> finishDrag(e.getResult() && target >= 0);
            default -> {}
        }
        return true;
    }

    private int dragX;
    private final Runnable pan = new Runnable() {
        public void run() {
            if (moving == null || scrollEdge == 0 || !isAttachedToWindow()) return;
            if (scroll.canScrollVertically(scrollEdge)) {
                scroll.scrollBy(0, dp(c, 6) * scrollEdge);
                locate(dragX,dragY);
                postOnAnimation(this);
            }
        }
    };

    private void locate(int x, int y) {
        dragX = x;
        target = -1;
        if (y < scroll.getTop() || y >= scroll.getBottom()) return;
        getLocationInWindow(origin);
        int px = x + origin[0], py = y + origin[1];
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            s.getLocationInWindow(location);
            if (px >= location[0] && px < location[0] + s.getWidth() && py >= location[1] && py < location[1]+s.getHeight()) {
                target = i;
                if ((cards ? edit.moveCard(moving, i, false) : edit.move(moving, i)) == Outcome.APPLIED) refresh();
                break;
            }
        }
    }

    private void finishDrag(boolean accept) {
        removeCallbacks(pan);
        scrollEdge = 0;
        moving = null;
        target = -1;
        edit.endDrag(accept);
        rebuild();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(pan);
        if (edit.dragging()) { edit.endDrag(false); moving = null; }
        super.onDetachedFromWindow();
    }
}
