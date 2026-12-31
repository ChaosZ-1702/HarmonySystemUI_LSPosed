package io.github.chaosz.harmonysystemui.host;

import android.app.KeyguardManager;
import android.view.View;
import android.view.ViewGroup;
import io.github.chaosz.harmonysystemui.core.ControlGrid;
import io.github.chaosz.harmonysystemui.core.ControlGrid.Section;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.Controls.Order;
import io.github.chaosz.harmonysystemui.ui.Ui;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Only HnControlCenterContainer receives this short-lived grid. HnPluginFragment retains the
 * unedited model. Before host edits, replacement or destruction the ordinary children and grid
 * are returned together. In particular an omitted tile must not reach the host's stale-view reaper.
 */
final class GridProjection implements AutoCloseable {
    private final ViewGroup root;
    private final Order order;
    private final Style resources = new Style(), changes = new Style();
    private final ArrayList<View> views = new ArrayList<>();
    private final ArrayList<ControlGrid.Item> items = new ArrayList<>();
    private final KeyguardManager lock;
    private PanelTiles factory;
    private Object original, published;
    private int width;
    private boolean applied, calling;

    GridProjection(ViewGroup root, Order order) {
        this.root = root;
        this.order = order;
        lock = root.getContext().getSystemService(KeyguardManager.class);
    }

    boolean current() {
        return applied && root.getWidth() == width && factory.active()
                && lock != null && !lock.isKeyguardLocked()
                && Names.get(root,"gridTilesResult") == published;
    }

    boolean calling() { return calling; }
    Object nativeArgument(Object argument) { return argument == published ? original : argument; }

    boolean open(Object grid) {
        boolean success = false;
        try {
            if (grid == null || order.nativeOrder() || lock == null || lock.isKeyguardLocked()
                    || Names.number(grid,"maxColumns") != Controls.COLUMNS) return false;
            Object listener = Names.get(root,"mTileChangedListener");
            if (listener == null || Names.get(root,"qsPanelViewModel") == null) return false;
            factory = new PanelTiles(root,listener,resources);
            if (!factory.normal()) return false;
            List<?> nodes = (List<?>) Names.get(grid,"tiles");
            if (nodes.isEmpty() || nodes.size() > 192) return false;
            var originalViews = new IdentityHashMap<View,Boolean>();
            var recognized = new EnumMap<Key,View>(Key.class);
            var duplicates = EnumSet.noneOf(Key.class);
            for (Object node : nodes) {
                View v = (View) Names.get(node,"gridItemContainer");
                if (!RadioModels.is(v,GridBinding.ITEM) || v.getParent()!=root
                        || originalViews.put(v,true)!=null || v.isPressed() || v.hasTransientState()
                        || Names.flag(v,"isEditing") || Names.flag(v,"isResizing")
                        || Names.flag(v,"mIsTileDragging") || Names.flag(v,"mIsAnimatingSnap")) return false;
                String id = (String) Names.call(Names.get(v,"spec"),"baseKey");
                if (id.startsWith("hnempty")) continue;
                Key key = Controls.identify(id);
                if (key == null) include(v,null,Section.HOST);
                else if (recognized.putIfAbsent(key,v)!=null) duplicates.add(key);
            }
            // Let the host resolve partially published and duplicated identities first.
            if (!duplicates.isEmpty()) return false;
            for (int i=0;i<root.getChildCount();i++) {
                View child=root.getChildAt(i);
                if (RadioModels.is(child,GridBinding.ITEM) && !originalViews.containsKey(child)) return false;
            }
            for (Key key : order.cards()) {
                View view = recognized.get(key);
                // Some devices have a physical large focus tile. Never create two actions for it.
                if (key == Key.DND && (view == null || hasSize(view,0))) continue;
                int size = switch (key) {
                    case MEDIA -> 4;
                    case BRIGHTNESS, VOLUME -> 3;
                    default -> 1;
                };
                select(key,view,Section.TOP,size);
            }
            for (Key key : order.keys()) {
                View view = recognized.get(key);
                if (key == Key.DND && view!=null && !hasSize(view,0)) continue;
                select(key,view,Section.TOGGLE,0);
            }
            var plan = ControlGrid.plan(order,items);
            if (plan.rows()==0 || !factory.normal() || Names.get(root,"gridTilesResult")!=grid) return false;
            var output = new ArrayList<Object>(views.size());
            var kept = new IdentityHashMap<View,Boolean>();
            for (var p : plan.positions()) {
                View v = views.get(p.item().id());
                if (kept.put(v,true)!=null) return false;
                output.add(factory.position(v,p.row(),p.column()));
            }
            Object target = factory.page(plan.rows(),output);
            width = root.getWidth();
            original = grid;
            calling = true;
            dimensions();
            for (int i=root.getChildCount()-1;i>=0;i--) {
                View v=root.getChildAt(i);
                if (!originalViews.containsKey(v) || kept.containsKey(v)) continue;
                int index=i;
                // removeView only pauses listening. removeChildViews would destroy a borrowed tile.
                changes.restore(() -> {
                    if (v.getParent()==null) root.addView(v,Math.min(index,root.getChildCount()));
                });
                root.removeView(v);
            }
            for (var p : plan.positions()) {
                View v = views.get(p.item().id());
                if (v.getParent()==null) {
                    changes.restore(() -> { if (v.getParent()==root) root.removeView(v); });
                    root.addView(v);
                } else remember(v);
                number(v,"gridRow",p.row());
                number(v,"gridCol",p.column());
            }
            applied = true;
            display(target);
            published = Names.get(root,"gridTilesResult");
            if (published == null || published == original || !firstLayout()) return false;
            root.requestLayout();
            success = true;
            return true;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("panel factory",e);
        } finally {
            calling = false;
            if (!success) close();
        }
    }

    private boolean firstLayout() {
        // This change is prepared at pre-draw. Resolve the new hit targets in the same UI turn.
        // Leave the parent's actual bounds alone until its regular scroll/extent pass.
        if (root.isInLayout() || width<=0 || root.getHeight()<=0) return false;
        root.forceLayout();
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(root.getHeight(),View.MeasureSpec.EXACTLY));
        root.layout(root.getLeft(),root.getTop(),root.getRight(),root.getBottom());
        int visible=0;
        for (View v:views) {
            if (v.getParent()!=root) return false;
            if (v.getVisibility()!=View.VISIBLE || v.getAlpha()<=0) continue;
            if (v.getWidth()<=0 || v.getHeight()<=0 || v.getLeft()<0 || v.getRight()>width) return false;
            visible++;
        }
        return visible>0;
    }

    private void select(Key key, View original, Section section, int size) throws ReflectiveOperationException {
        View v = original != null && hasSize(original,size) ? original : factory.create(key,original,size);
        if (v != null) include(v,key,section);
        else if (original != null) include(original,null,Section.HOST);
    }

    private void include(View view, Key key, Section section) {
        Object span=Names.get(view,"span");
        items.add(new ControlGrid.Item(views.size(),key,section,
                Names.number(span,"colSpan"),Names.number(span,"rowSpan")));
        views.add(view);
    }

    static boolean hasSize(View view, int size) {
        Object span=Names.get(view,"span");
        int x=Names.number(span,"colSpan"), y=Names.number(span,"rowSpan");
        return switch (size) {
            case 0 -> x==1 && y==1;
            case 1 -> x==2 && y==1;
            case 3 -> x==1 && y==2;
            case 4 -> x==2 && y==2;
            default -> false;
        };
    }

    private void dimensions() throws IllegalAccessException {
        // Keep the host's side insets and the vertical travel required by its two slider controllers.
        var context=root.getContext();
        int available = Math.min(width,4*Names.number(root,"mUnitWidth")+3*Names.number(root,"mMarginBetweenCol"));
        int gap = Math.min(Ui.dp(context,16),(available-4*Ui.dp(context,56))/3);
        if (gap > 0) {
            number(root,"mUnitWidth",(available-3*gap)/4);
            number(root,"mMarginBetweenCol",gap);
        }
        int plain=Math.max(Ui.dp(context,64), Names.number(root,"mUnitHeight"));
        int captions=Math.max(Ui.dp(context,Controls.ROW_HEIGHT),plain+Ui.dp(context,28));
        number(root,"mUnitHeight",plain);
        number(root,"mUnitHeightWidthLabel",Math.max(captions,Names.number(root,"mUnitHeightWidthLabel")));
        number(root,"mMarginBetweenRow",Ui.dp(context,12));
        number(root,"mMarginBetweenRowWidthLabel",Ui.dp(context,8));
    }

    private void number(View view,String name,int value) throws IllegalAccessException {
        var field=Names.field(view.getClass(),name);
        int old=field.getInt(view);
        if (old == value) return;
        changes.restore(() -> {
            try { if (field.getInt(view)==value) field.setInt(view,old); }
            catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        });
        field.setInt(view,value);
    }

    private void remember(View view) {
        int x=view.getLeft(), y=view.getTop(), w=view.getWidth(), h=view.getHeight();
        float alpha=view.getAlpha();
        int visibility=view.getVisibility();
        changes.restore(() -> {
            if (view.getParent()!=root) return;
            view.setAlpha(alpha);
            view.setVisibility(visibility);
            if (w>0 && h>0) {
                view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
                view.layout(x,y,x+w,y+h);
            }
        });
    }

    private void display(Object grid) {
        Names.call(root,"updateGridResult",new Class<?>[]{grid.getClass()},grid);
    }

    @Override public void close() {
        calling = true;
        try {
            try { changes.close(); }
            finally {
                if (applied && (published == null || Names.get(root,"gridTilesResult")==published)) {
                    display(original);
                    root.requestLayout();
                }
            }
        } finally {
            applied = false;
            try { resources.close(); } finally { calling = false; }
        }
    }
}
