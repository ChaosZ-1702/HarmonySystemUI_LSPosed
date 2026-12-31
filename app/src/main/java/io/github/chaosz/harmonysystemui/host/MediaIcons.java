package io.github.chaosz.harmonysystemui.host;

import android.annotation.SuppressLint;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageButton;
import io.github.chaosz.harmonysystemui.ui.TileGlyph.Action;
import io.github.chaosz.harmonysystemui.ui.TileShape;
import java.util.Arrays;

/**
 * Decorate only the four stock transport shapes the host has already committed. Do not query
 * a session, infer state from a click, inspect artwork, or interpret localized app descriptions.
 * No callback is replaced. In particular a semantic action in a transport slot can be custom.
 */
final class MediaIcons implements AutoCloseable {
    private static final String VENDOR = "com.hihonor.android.widget.HnIconVectorDrawable";
    private static final String HOST = "com.android.systemui";
    private static final int SIDE = 48;
    private static final Action[] COMMANDS = {Action.PREV, Action.PLAY, Action.PAUSE, Action.NEXT};
    private static final String[] IDS = {"ic_media_prev","ic_media_play","ic_media_pause","ic_media_next"};
    private final View root;
    private final Button[] buttons;
    private final byte[][] stock = new byte[COMMANDS.length][];
    private final int[] pixels = new int[SIDE * SIDE];
    private int colorId, color, mode;
    private boolean loaded, unavailable;

    MediaIcons(View root) {
        this.root = root;
        buttons = new Button[]{new Button("mActionPrev",Action.PREV),
                new Button("mActionPlayPause",Action.PLAY),new Button("mActionNext",Action.NEXT)};
    }

    void update() {
        if (unavailable) return;
        try {
            for (Button b : buttons) b.update();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            // Vendor public vector cloning is optional. No fallback to hidden fields.
            unavailable = true;
            close();
        }
    }

    @SuppressLint("DiscouragedApi")
    private boolean ready() throws ReflectiveOperationException {
        Resources r = root.getResources();
        if (!loaded) {
            loaded = true;
            for (int i = 0; i < IDS.length; i++) {
                int id = r.getIdentifier(IDS[i],"drawable",HOST);
                if (id == 0 || (stock[i] = mask(root.getContext().getDrawable(id))) == null) return false;
                for (int j = 0; j < i; j++) if (Arrays.equals(stock[i],stock[j])) return false;
            }
            colorId = r.getIdentifier("media_btn_color_control_center","color",HOST);
        }
        if (colorId == 0) return false;
        int now = r.getConfiguration().uiMode;
        if (now != mode || color == 0) {
            mode = now;
            color = root.getContext().getColor(colorId);
        }
        return (color >>> 24) != 0;
    }

    // The public getConstantState() on this build always returns null. getHnConstantState()
    // supplies the underlying vector state. Draw only a new isolated, untinted LTR copy.
    private byte[] mask(Drawable d) throws ReflectiveOperationException {
        if (d == null || !VENDOR.equals(d.getClass().getName())) return null;
        Object metadata = d.getClass().getMethod("getHnConstantState").invoke(d);
        if (!(metadata instanceof Drawable.ConstantState state)) return null;
        Drawable copy = state.newDrawable(root.getResources());
        if (copy == null || copy == d || copy.getCallback() != null) return null;
        copy = copy.mutate();
        if (copy == d || copy.getCallback() != null) return null;
        copy.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        copy.setAutoMirrored(false);
        copy.setTint(0xffffffff);
        copy.setAlpha(255);
        copy.setBounds(0,0,SIDE,SIDE);
        Bitmap alpha = Bitmap.createBitmap(SIDE,SIDE,Bitmap.Config.ARGB_8888);
        try {
            copy.draw(new Canvas(alpha));
            alpha.getPixels(pixels,0,SIDE,0,0,SIDE,SIDE);
        } finally { alpha.recycle(); }
        byte[] result = new byte[pixels.length];
        int opaque = 0;
        for (int i = 0; i < pixels.length; i++) {
            int value = pixels[i] >>> 24;
            result[i] = (byte) value;
            if (value > 127) opaque++;
        }
        return opaque > 40 && opaque < pixels.length * 3 / 4 ? result : null;
    }

    @Override public void close() {
        try { buttons[0].release(); }
        finally {
            try { buttons[1].release(); }
            finally { buttons[2].release(); }
        }
    }

    private final class Button implements OverlaySlot.Renderer {
        private final String field;
        private final Action position;
        private final OverlaySlot slot = new OverlaySlot();
        private Drawable last;
        private TileShape shape;
        private boolean mirror;
        private int ink;

        Button(String field, Action position) { this.field = field; this.position = position; }

        void update() throws ReflectiveOperationException {
            if (!(Names.get(root,field) instanceof ImageButton v) || !OverlaySlot.visible(v)
                    || !v.isEnabled() || !v.isClickable() || !v.hasOnClickListeners()
                    || v.getColorFilter() != null || v.getImageTintList() != null
                    || v.getDrawable() == null || !VENDOR.equals(v.getDrawable().getClass().getName())
                    || !ready()) {
                release();
                return;
            }
            Drawable d = v.getDrawable();
            if (d != last) {
                byte[] current = mask(d);
                last = d;
                shape = null;
                for (int i = 0; i < COMMANDS.length; i++) {
                    Action action = COMMANDS[i];
                    if ((action == position || (position == Action.PLAY && action == Action.PAUSE))
                            && Arrays.equals(stock[i],current)) {
                        shape = new TileShape(action);
                        break;
                    }
                }
            }
            if (shape == null) { slot.close(); return; }
            boolean rtl = d.isAutoMirrored() && v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            if (color != ink || rtl != mirror) {
                slot.close();
                ink = color;
                mirror = rtl;
            }
            slot.show(v,shape,24,24,this);
        }

        @Override public void paint(Canvas canvas) {
            if (mirror) canvas.scale(-1,1,12,12);
            shape.draw(canvas,ink,false,false);
        }

        void release() {
            slot.close();
            last = null;
            shape = null;
        }
    }
}
