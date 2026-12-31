package io.github.chaosz.harmonysystemui.host;

import android.content.res.ColorStateList;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.ui.Ui;

/** Keep the host header buttons, falsing manager, audio policy, media session and output routes. */
final class ControlBinding implements Binding {
    private final Surface surface;
    private final View root;
    private Style lease;
    private MediaIcons media;

    ControlBinding(Surface surface, View root) {
        this.surface = surface;
        this.root = root;
    }

    @Override public void update() {
        if (lease != null) {
            if (media != null) media.update();
            return;
        }
        var style = lease = new Style();
        int line = Ui.dark(root.getContext()) ? 0x39ffffff : 0x66ffffff;
        switch (surface) {
            case HEADER -> {
                font(style, root, 600, "mTitle", "mPluginText");
                ControlEditorLink.attach(style,root);
                for (String key : new String[]{"mSettingsButton", "mPowerButton", "mEditButton",
                        "mBtnAdd", "mBtnDone", "mBtnReset"}) {
                    View v = (View) Names.get(root, key);
                    Material.add(style, v, 24, false, 0, line);
                }
            }
            case MEDIA -> {
                media = new MediaIcons(root);
                style.restore(media::close);
                media.update();
                font(style, root, 600, "mFirstTitle", "mNotPlayingText");
                font(style, root, 450, "mSecondTitle");
                View bg = (View) Names.get(root, "mBackground");
                Material.add(style, bg, Controls.CARD_RADIUS, true, 0x1a6492ff, line);
                Material.add(style, (View) Names.get(root, "mMusicImage"), 12, true, 0, 0x22ffffff);
                if (Names.get(root, "mMediaProgressBar") instanceof SeekBar seek) {
                    ColorStateList old = seek.getProgressTintList();
                    ColorStateList accent = ColorStateList.valueOf(Ui.dark(root.getContext())
                            ? 0xff9bbdff : Controls.ACTIVE);
                    style.restore(() -> { if (seek.getProgressTintList() == accent) seek.setProgressTintList(old); });
                    seek.setProgressTintList(accent);
                }
            }
            default -> throw new IllegalArgumentException("wrong surface");
        }
    }

    static void font(Style style, Object source, int weight, String... keys) {
        for (String key : keys) {
            Object value = Names.get(source, key);
            if (value instanceof TextView label) style.font(label, weight, false);
        }
    }

    @Override public void close() {
        Style old = lease;
        lease = null;
        media = null;
        if (old != null) old.close();
    }
}
