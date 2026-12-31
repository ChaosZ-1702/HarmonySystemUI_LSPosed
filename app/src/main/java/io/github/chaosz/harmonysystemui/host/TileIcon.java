package io.github.chaosz.harmonysystemui.host;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.Controls.State;
import io.github.chaosz.harmonysystemui.ui.TileShape;
import io.github.chaosz.harmonysystemui.ui.Ui;

/**
 * A blue surface and its foreground must change together. Three reports have to agree:
 * the host's model, the card's integer state and the actual icon currently bound to the card.
 * A lock, transition, policy tint, unknown icon or other owner's change keeps native contrast.
 */
final class TileIcon implements AutoCloseable, OverlaySlot.Renderer {
    private final Key key;
    private final View face, small, large;
    private final OverlaySlot leaf = new OverlaySlot(true);
    private final TileShape shape;
    private final boolean night;
    private final TileReceipt receipt;
    private final Caption[] captions;
    private boolean on;

    TileIcon(View face, Key key, View small, View large) {
        this.face = face;
        this.key = key;
        this.small = small;
        this.large = large;
        night = Ui.dark(face.getContext());
        receipt = new TileReceipt(key);
        shape = new TileShape(key);
        captions = new Caption[] {new Caption(face,"mNormalTextView"), new Caption(face,"mLargeTextView"),
                new Caption(face,"mNormalSubLabel"), new Caption(face,"mLargeSubLabel")};
    }

    State apply(State state, Object model) {
        if ((state == State.ON || state == State.OFF) && model != null && present(state,model)) return state;
        close();
        return State.NATIVE;
    }

    private boolean present(State state, Object model) {
        on = state == State.ON;
        boolean full = OverlaySlot.visible(large);
        if (on ? (full == OverlaySlot.visible(small) || lit(full ? small : large))
                : lit(large) || lit(small)) return false;
        if (Names.flag(face,"mIsCustomTile") || !OverlaySlot.visible((View)Names.get(face,"mIconFrame"))
                || Names.get(model,"slash") != null || Names.get(model,"sideViewCustomDrawable") != null
                || !(Names.get(model,"spec") instanceof String spec) || Controls.identify(spec) != key) return false;
        Object holder = Names.get(face,"mIcon");
        if (!(holder instanceof View view) || !OverlaySlot.visible(view)
                || !(Names.get(holder,"mIcon") instanceof ImageView image) || !OverlaySlot.visible(image)) return false;
        Object record = Names.get(holder,"stateRecord");
        if (record == null || Names.flag(record,"inAnim") || !spec.equals(Names.get(record,"spec"))
                || Names.number(record,"state") != (on ? 2 : 1)) return false;
        if (image.getColorFilter() != null || !receipt.confirms(image,model,on)) return false;
        leaf.show(image,state,24,24,this);
        if (!leaf.covers(image)) return false;
        // The small resident caption sits below the square. Only the two larger variants put
        // their title and subtitle inside mBigActiveBg.
        for (Caption c : captions) c.sync(on && full);
        return true;
    }

    private static boolean lit(View layer) {
        return layer != null && layer.isShown() && layer.getAlpha() > 0;
    }

    @Override public void paint(Canvas canvas) {
        shape.draw(canvas, on ? 0xffffffff : 0xe6ffffff, on, night);
    }

    @Override public void close() {
        try { leaf.close(); }
        finally { for (Caption c : captions) c.sync(false); }
    }

    private static final class Caption {
        final TextView text;
        // Distinct object lets us recognize a later native write of an identical color.
        private final ColorStateList ours = new ColorStateList(new int[][]{new int[0]},new int[]{0xffffffff});
        private ColorStateList before;
        Caption(View face, String field) { text = (TextView)Names.get(face,field); }

        void sync(boolean enable) {
            if (text == null) return;
            ColorStateList current = text.getTextColors();
            if (enable && text.isShown()) {
                if (current != ours) { before = current; text.setTextColor(ours); }
            } else {
                if (before != null && current == ours) text.setTextColor(before);
                before = null;
            }
        }
    }
}
