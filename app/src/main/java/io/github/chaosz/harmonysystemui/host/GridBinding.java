package io.github.chaosz.harmonysystemui.host;

import android.animation.Animator;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import io.github.chaosz.harmonysystemui.core.CardPlacement;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Controls.*;
import io.github.chaosz.harmonysystemui.ui.Ui;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Keep the actual tile as the sole click, long-click and accessibility target. The host hit test
 * uses getLeft / getTop, so translations alone would let a different tile consume a tap.
 */
final class GridBinding implements Binding {
    static final String ITEM = "com.android.systemui.controllercenter.views.TileGridItemContainer";
    private final ViewGroup root;
    private final Order order;
    private final ArrayList<Tile> tiles = new ArrayList<>();
    private final AccessibilityManager accessibility;
    private int childCount = -1;
    private int fold, shown, lastWidth, lastHeight, direction;
    private boolean spoken;
    private boolean applied;
    private boolean editing, touching;
    private Object layout;
    private GridProjection projection;
    private Object attempted;
    private boolean internal;

    // Called before the first host consumer of a replacement grid, an edit or a teardown.
    Object releaseForHost(Object argument) {
        if (internal || projection == null || projection.calling()) return argument;
        Object nativeGrid = projection.nativeArgument(argument);
        close();
        return nativeGrid;
    }

    void pointer(boolean down) { touching = down; }

    GridBinding(ViewGroup root, Order order) {
        this.root = root;
        this.order = order;
        accessibility = root.getContext().getSystemService(AccessibilityManager.class);
    }

    @Override public void update() {
        boolean suspended = Names.flag(root, "isEditMode") || Names.flag(root, "isDragging")
                || Names.flag(root, "isResizing") || Names.flag(root, "isDraggingIndicator")
                || Names.flag(root, "isTransitioning") || Names.flag(root, "mIsSwapFadeRunning");
        if (suspended) {
            editing = true;
            if (childCount != -1 || projection != null) close();
            return;
        }
        boolean talkback = accessibility != null && accessibility.isTouchExplorationEnabled();
        if (projection != null && (talkback || !projection.current())) {
            close();
            return;
        }
        if (root.getAlpha() < 1 || root.isLayoutRequested()) {
            // A relayout can span multiple frames. Never keep an old success indication
            // while the host is already showing a rejected, locked, or pending state.
            for (int i = 0; i < tiles.size(); i++) {
                Tile tile = tiles.get(i);
                tile.feedback(tile.matches(root));
            }
            return;
        }
        if (!order.nativeOrder() && !talkback && !touching && projection == null
                && RadioModels.is(root,Surface.GRID.host)) {
            Object source = Names.get(root,"gridTilesResult");
            Object listener = Names.get(root,"mTileChangedListener");
            float expansion=Names.decimal(root,"mQsExpansion");
            if ((expansion<=0 || expansion>=1) && source != null && attempted != source && listener != null
                    && Names.flag(Names.get(listener,"this$0"),"mIsListening")) {
                attempted = source;
                internal = true;
                try {
                    clearTiles();
                    var page = new GridProjection(root,order);
                    if (page.open(source)) {
                        projection = page;
                        return;
                    }
                } finally { internal = false; }
            }
        }
        int boundary = Names.number(root, "dragLineIndicatorPosition");
        int displayed = Names.number(root, "dragLineDisplayLines");
        Object current = Names.get(root, "gridTilesResult");
        boolean changed = root.getChildCount() != childCount || editing;
        boolean geometry = current != layout || lastWidth != root.getWidth() || lastHeight != root.getHeight()
                || root.getLayoutDirection() != direction || fold != boundary || spoken != talkback || shown != displayed;
        boolean retain = applied && touching && !geometry && !changed;
        if (!changed) {
            for (int i = 0; i < tiles.size(); i++) {
                Tile t = tiles.get(i);
                if (!t.matches(root)) { changed = true; break; }
                if (!t.inPlace()) {
                    geometry = true;
                    retain &= t.atOrigin();
                }
            }
        }
        if (retain && geometry && !changed) {
            // Updating a label can lay out the entire grid during a press or a seek. The host
            // still delivers the stream to the original view, in its *new* local coordinates.
            // Keep the last hit map only if every displaced tile returned to its exact source
            // slot in the same layout. Never compute a new permutation under the pointer.
            for (int i = 0; i < tiles.size(); i++) {
                Tile t = tiles.get(i);
                t.put(t.x, t.y);
            }
            geometry = false;
        }
        if (changed) {
            clearTiles();
            childCount = root.getChildCount();
            geometry = true;
            editing = false;
            for (int i = 0; i < childCount; ++i) {
                View view = root.getChildAt(i);
                if (!RadioModels.is(view, ITEM)) continue;
                Tile tile = new Tile(view);
                tiles.add(tile);
                tile.install(projection != null);
            }
        }
        if (geometry) {
            // Relayout regularly puts every tile back in its original slot. Reusing the decoration
            // prevents a typeface change from starting another layout pass on every frame.
            for (int i = 0; i < tiles.size(); i++) tiles.get(i).rebase(root);
            fold = boundary;
            shown = displayed;
            lastWidth = root.getWidth();
            lastHeight = root.getHeight();
            layout = current;
            direction = root.getLayoutDirection();
            spoken = talkback;
            applied = false;
        }
        boolean settled = !spoken && !touching;
        for (int i = 0; i < tiles.size(); i++) {
            Tile tile = tiles.get(i);
            if (!tile.stable()) settled = false;
            tile.feedback(true);
        }
        if (projection == null && !applied && settled && !order.nativeOrder() && !root.isLayoutRequested()) place();
    }

    private void place() {
        // onLayout consumes GridTilesResult.tiles. The gridRow/gridCol accessibility copy may
        // still describe the previous edit. Use matching node identities for a published grid.
        IdentityHashMap<View, Object> nodes = new IdentityHashMap<>();
        if (layout != null) {
            if (!(Names.get(layout, "tiles") instanceof List<?> source) || source.size()>256) return;
            for (Object entry : source) {
                if (!(Names.get(entry, "gridItemContainer") instanceof View item)
                        || nodes.put(item,entry)!=null) return;
            }
        }
        var grid = new CardPlacement.Grid(lastWidth,lastHeight,
                layout==null ? 0 : Names.number(layout, "maxColumns"),
                Names.number(root,"mUnitWidth"), Names.number(root,"mUnitHeight"),
                Names.number(root,"mMarginBetweenCol"), Names.number(root,"mMarginBetweenRow"),
                direction == View.LAYOUT_DIRECTION_RTL);
        var slots = new ArrayList<CardPlacement.Slot>(tiles.size());
        for (Tile tile : tiles) {
            Object node=nodes.get(tile.item);
            slots.add(tile.slot(fold,shown,lastWidth,lastHeight,node,layout!=null && node==null));
        }
        CardPlacement.Position[] placement = CardPlacement.plan(grid,slots,order);
        // Compute the complete placement before any physical movement. No re-parent or synthetic click.
        for (int i = 0; i < placement.length; i++) {
            var to = placement[i];
            tiles.get(i).put(to.left(), to.top());
        }
        applied = true;
    }

    @Override public void close() {
        attempted = null;
        internal = true;
        try { clearTiles(); }
        finally {
            GridProjection page = projection;
            projection = null;
            try { if (page != null) page.close(); }
            finally { internal = false; }
        }
    }

    private void clearTiles() {
        Throwable error = null;
        for (int i = tiles.size()-1; i >= 0; --i) {
            try { tiles.get(i).close(root); } catch (Throwable failure) { error = failure; }
        }
        tiles.clear();
        layout = null;
        childCount = -1;
        applied = false;
        if (error != null) throw new IllegalStateException(error);
    }

    private static final class Tile {
        final View item;
        final Object spec;
        final Key key;
        final View face;
        final int visibility;
        int row, column, left, top, width, height;
        final Style style = new Style();
        int x, y;
        State state;
        TileIcon icon;
        Object model;
        Material active, large, outer, off;
        int line;

        Tile(View view) {
            item = view;
            spec = Names.get(view, "spec");
            key = spec == null ? null : Controls.identify((String) Names.call(spec, "baseKey"));
            face = (View) Names.get(view, "tileView");
            visibility = view.getVisibility();
            capture();
        }

        private void capture() {
            row = Names.number(item, "gridRow");
            column = Names.number(item, "gridCol");
            left = x = item.getLeft();
            top = y = item.getTop();
            width = item.getWidth();
            height = item.getHeight();
        }

        void rebase(ViewGroup root) {
            restorePosition(root);
            capture();
        }

        boolean stable() {
            return visibility != View.VISIBLE || (item.getAlpha() == 1 && !item.isPressed()
                    && !item.hasTransientState() && item.getTranslationX() == 0 && item.getTranslationY() == 0
                    && !Names.flag(item, "isEditing") && !Names.flag(item, "isResizing")
                    && !Names.flag(item, "mIsTileDragging") && !Names.flag(item, "mIsAnimatingSnap"));
        }

        boolean matches(ViewGroup parent) {
            return item.getParent() == parent && item.getVisibility() == visibility
                    && Names.get(item, "spec") == spec && Names.get(item, "tileView") == face;
        }

        boolean inPlace() {
            return at(x,y);
        }

        boolean atOrigin() { return at(left,top); }

        private boolean at(int x, int y) {
            return item.getLeft() == x && item.getTop() == y
                    && item.getWidth() == width && item.getHeight() == height
                    && Names.number(item, "gridRow") == row && Names.number(item, "gridCol") == column;
        }

        void install(boolean projected) {
            if (key == null || face == null || visibility != View.VISIBLE || Names.flag(face, "mIsCustomTile"))
                return;
            ControlBinding.font(style, face, 500, "mLabel", "mLargeTextView", "mNormalTextView");
            ControlBinding.font(style, face, 400, "mSubLabel", "mNormalSubLabel", "mLargeSubLabel");
            if (projected) GridLabels.apply(style,face,item);
            line = Ui.dark(face.getContext()) ? 0x36ffffff : 0x52ffffff;
            View small = (View) Names.get(face, "mActiveBg");
            View big = (View) Names.get(face, "mBigActiveBg");
            icon = new TileIcon(face,key,small,big);
            style.restore(icon::close);
            active = Material.add(style, small, 48, true, 0, 0);
            large = Material.add(style, big, Controls.CARD_RADIUS, true, 0, 0);
            outer = Material.add(style, (View) Names.get(face, "mTileBlurBg"), Controls.CARD_RADIUS, true, 0, 0);
            off = Material.add(style, (View) Names.get(face, "mBlurBg"), 48, true, 0, 0);
        }

        void feedback(boolean current) {
            if (active == null && large == null && outer == null && off == null) return;
            State now = icon.apply(current ? reported() : State.NATIVE, model);
            if (now == state) return;
            state = now;
            boolean on = now == State.ON;
            boolean idle = now == State.OFF;
            int blue = !on ? 0 : Ui.highContrast(face.getContext()) ? 0xff0e419c
                    : Ui.dark(face.getContext()) ? io.github.chaosz.harmonysystemui.core.Effects.TOGGLE_ON_NIGHT
                    : Controls.ACTIVE;
            if (active != null) active.tint(blue, on ? 0x44ffffff : 0);
            if (large != null) large.tint(blue, on ? 0x44ffffff : 0);
            int glass = idle ? 0x18ffffff : 0;
            if (outer != null) outer.tint(glass, idle ? line : 0);
            if (off != null) off.tint(glass, idle ? line : 0);
        }

        private State reported() {
            if (face.isPressed() || Names.flag(face, "mIsDownPress")) return State.NATIVE;
            if (Names.get(face, "mTransitionAnimator") instanceof Animator a && a.isStarted())
                return State.PENDING;
            // QSTileCardView.mState is an int. Its superclass has a different field with the same name.
            try {
                Object source = model = Names.field(face.getClass().getSuperclass(), "mState").get(face);
                if (source == null) return State.NATIVE;
                int result = Names.number(face, "mState");
                if (result != Names.number(source, "state")) return State.PENDING;
                return Controls.state(result, Names.flag(source, "isTransient"), Names.flag(source, "disabledByPolicy"));
            } catch (IllegalAccessException missing) { return State.NATIVE; }
        }

        CardPlacement.Slot slot(int fold, int displayed, int w, int h, Object node, boolean missing) {
            int r=node==null ? row : Names.number(node,"row");
            int c=node==null ? column : Names.number(node,"col");
            Object span=Names.get(item,"span");
            int rows=span==null ? 1 : Names.number(span,"rowSpan");
            int columns=span==null ? 1 : Names.number(span,"colSpan");
            boolean fixed = missing || visibility != View.VISIBLE || left < 0 || top < 0
                    || left + width > w || top + height > h || rows < 1 || columns < 1
                    || r < fold && r+rows > fold || r < displayed && r+rows > displayed;
            int zone = fixed ? -1 : (fold > 0 && r >= fold ? 1 : 0)
                    | (displayed > 0 && r >= displayed ? 2 : 0);
            Cell cell=new Cell(key, r, c, visibility==View.GONE ? 0 : width, height, zone);
            return new CardPlacement.Slot(cell,left,top,columns,rows);
        }

        void put(int newX, int newY) {
            int dx = newX - item.getLeft(), dy = newY - item.getTop();
            if (dx != 0) { item.offsetLeftAndRight(dx); x = newX; }
            if (dy != 0) { item.offsetTopAndBottom(dy); y = newY; }
        }

        void restorePosition(ViewGroup parent) {
            if (item.getParent() == parent && inPlace()) put(left, top);
        }

        void close(ViewGroup parent) {
            try { restorePosition(parent); }
            finally { style.close(); }
        }
    }
}
