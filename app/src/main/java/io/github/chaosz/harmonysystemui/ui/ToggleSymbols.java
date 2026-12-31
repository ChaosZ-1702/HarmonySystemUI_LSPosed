package io.github.chaosz.harmonysystemui.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.Effects;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import java.util.zip.ZipFile;

/**
 * Private build only. Each track has a reusable final alpha mask. Timing is in the phone's
 * 60 fps timeline, independent of the panel refresh rate. The host uses final frames only.
 */
public final class ToggleSymbols {
    private static final int SIDE = 128, PIXELS = SIDE * SIDE, TRACKS = 24;
    private static final int LIMIT = 2 * 1024 * 1024;
    private static final RectF BOX = new RectF(-9, -9, 33, 33);
    private static volatile Clip[] table;
    private ToggleSymbols() {}

    public static int count() { return table == null ? 0 : TRACKS; }
    private static int index(Key key, boolean on, boolean dark) {
        return key.ordinal() * 4 + (on ? 1 : 0) + (dark ? 2 : 0);
    }

    static void load(ZipFile apk) {
        if (table != null) return;
        var entry = apk.getEntry("assets/toggles.bin");
        if (entry == null || entry.getSize() < 8 || entry.getSize() > LIMIT) return;
        try (var in = new DataInputStream(new BufferedInputStream(apk.getInputStream(entry)))) {
            if (in.readInt() != 0x48515431 || in.readUnsignedShort() != SIDE || in.readUnsignedShort() != TRACKS)
                return;
            Clip[] checked = new Clip[Key.values().length * 4];
            int remaining = LIMIT;
            int total = 0;
            try (Decoder decoder = new Decoder()) {
                for (int i = 0; i < TRACKS; i++) {
                    Key key = Key.valueOf(in.readUTF());
                    int flags = in.readUnsignedByte();
                    int length = in.readUnsignedShort();
                    if (flags > 3 || length < 1 || length > 60
                            || Math.round(length * (1000f / 60))
                            != Effects.feedbackMs(key, (flags & 1) != 0, (flags & 2) != 0)) return;
                    int id = key.ordinal() * 4 + flags;
                    if (checked[id] != null) return;
                    byte[][] data = new byte[length][];
                    for (int j = 0; j < length; j++) {
                        int size = in.readUnsignedShort();
                        if (size == 0 || size > PIXELS || (remaining -= size) < 0) return;
                        in.readFully(data[j] = new byte[size]);
                    }
                    Bitmap end = mask();
                    if (!decoder.read(data[length - 1], end)) return;
                    checked[id] = new Clip(data, end);
                    total += length;
                }
            }
            if (in.read() == -1 && total == 1060) table = checked;
        } catch (IOException | RuntimeException invalid) {
            // Ignore an incomplete private table. The bundled paths still work.
        }
    }

    static Clip clip(Key key, boolean on, boolean dark) {
        Clip[] current = table;
        if (key == null || current == null) return null;
        Clip result = current[index(key, on, dark)];
        return result == null && dark ? current[index(key,on,false)] : result;
    }

    static final class Clip {
        private final byte[][] data;
        private final Bitmap last;
        private Clip(byte[][] data, Bitmap last) { this.data = data; this.last = last; }
        int length() { return data.length; }
        void paint(Canvas c, Paint brush, Player moving) {
            Bitmap bitmap = moving != null && moving.clip == this && moving.valid ? moving.frame : last;
            brush.setStyle(Paint.Style.FILL);
            brush.setFilterBitmap(true);
            c.drawBitmap(bitmap, null, BOX, brush);
        }
    }

    /** At most one mutable mask and one inflater per running preview animation. */
    static final class Player implements AutoCloseable {
        final Clip clip;
        private final Decoder decoder = new Decoder();
        private final Bitmap frame = mask();
        private int index = -1;
        private boolean valid, closed;

        Player(Clip clip) { this.clip = clip; }

        boolean seek(float t) {
            if (closed) return false;
            int next = Math.min(clip.data.length - 1, (int)(Math.max(t, 0) * clip.data.length));
            if (next != index) {
                valid = decoder.read(clip.data[next], frame);
                index = next;
            }
            return valid;
        }

        @Override public void close() {
            if (!closed) {
                closed = true;
                valid = false;
                decoder.close();
            }
        }
    }

    private static Bitmap mask() { return Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ALPHA_8); }

    private static final class Decoder implements AutoCloseable {
        private final Inflater inflater = new Inflater();
        private final byte[] pixels = new byte[PIXELS];
        private final ByteBuffer buffer = ByteBuffer.wrap(pixels);

        boolean read(byte[] stream, Bitmap dst) {
            inflater.reset();
            inflater.setInput(stream);
            try {
                int bytes = 0;
                while (!inflater.finished() && bytes < PIXELS) {
                    int step = inflater.inflate(pixels, bytes, PIXELS - bytes);
                    if (step <= 0) return false;
                    bytes += step;
                }
                if (bytes != PIXELS || !inflater.finished() || inflater.getRemaining() != 0) return false;
                // Never hide an existing icon behind an empty mask.
                for (byte pixel : pixels) {
                    if (pixel == 0) continue;
                    buffer.rewind();
                    dst.copyPixelsFromBuffer(buffer);
                    return true;
                }
            } catch (DataFormatException corrupt) {
                return false;
            }
            return false;
        }

        @Override public void close() { inflater.end(); }
    }
}
