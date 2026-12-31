package io.github.chaosz.harmonysystemui.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipFile;

/** Optional, versioned, local-only symbol layers. No resource resolution against the host APK. */
public final class Glyphs {
    private Glyphs() {}
    private record Glyph(int advance, Path[] layers) {}
    private static volatile Map<String, Glyph> catalog = Map.of();

    public static int size() { return catalog.size(); }

    public static void load(String modulePath) {
        if (modulePath == null || !catalog.isEmpty()) return;
        try (ZipFile apk = new ZipFile(modulePath)) {
            ToggleSymbols.load(apk);
            var asset = apk.getEntry("assets/status.bin");
            if (asset == null || asset.getSize() < 10 || asset.getSize() > 512 * 1024) return;
            try (InputStream in = apk.getInputStream(asset)) { catalog = read(in); }
        } catch (IOException | RuntimeException badTable) {
            // The built-in vector renderer is always available.
        }
    }

    private static Map<String, Glyph> read(InputStream input) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(input));
        if (in.readInt() != 0x48534c32) throw new IOException();
        int count = in.readUnsignedShort();
        if (count != 223 || in.readUnsignedShort() != 1000 || in.readShort() != 880)
            throw new IOException();
        Map<String, Glyph> table = new HashMap<>(count * 2);
        for (int i = 0; i < count; ++i) {
            String key = in.readUTF();
            int advance = in.readUnsignedShort();
            Path[] paths = new Path[in.readUnsignedByte()];
            if (key.length() > 80 || advance > 4000 || advance < 1 || paths.length > 8)
                throw new IOException();
            for (int j = 0; j < paths.length; ++j) {
                Path path = paths[j] = new Path();
                for (int opcode; (opcode = in.readUnsignedByte()) != 0;) {
                    switch (opcode) {
                        case 1 -> path.moveTo(p(in), p(in));
                        case 2 -> path.lineTo(p(in), p(in));
                        case 3 -> path.quadTo(p(in), p(in), p(in), p(in));
                        case 4 -> path.cubicTo(p(in), p(in), p(in), p(in), p(in), p(in));
                        case 5 -> path.close();
                        default -> throw new IOException();
                    }
                }
            }
            if (table.put(key, new Glyph(advance, paths)) != null) throw new IOException();
        }
        if (in.read() != -1) throw new IOException();
        return Map.copyOf(table);
    }

    private static float p(DataInputStream in) throws IOException {
        float v = in.readFloat();
        if (Math.abs(v) <= 8000) return v;
        throw new IOException();
    }

    /** The symbol coordinate system is y-up. Some empty container glyphs carry only an advance. */
    static boolean draw(Canvas c, Paint brush, String name, boolean rtl, float x, float y,
                        float width, float height, int active, int inactive, int mask) {
        Map<String, Glyph> glyphs = catalog;
        if (glyphs.isEmpty()) return false;
        Glyph g = rtl ? glyphs.get("rtl/" + name) : null;
        if (g == null) g = glyphs.get(name);
        if (g == null || width <= 0 || height <= 0) return false;
        int save = c.save();
        c.translate(x, y + .88f * height);
        c.scale(width / g.advance, -height / 1000f);
        brush.setStyle(Paint.Style.FILL);
        for (int i = 0; i < g.layers.length; ++i) {
            brush.setColor((mask & (1 << i)) != 0 ? active : inactive);
            c.drawPath(g.layers[i], brush);
        }
        c.restoreToCount(save);
        return true;
    }
}
