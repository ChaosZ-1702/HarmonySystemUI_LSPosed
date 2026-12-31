package io.github.chaosz.harmonysystemui.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import io.github.chaosz.harmonysystemui.core.StatusRules.*;
import static io.github.chaosz.harmonysystemui.core.StatusRules.SIM_GAP;

/** Draws in local vp, in a box starting at (0,0) of height 16. Shared by the host and the lab. */
public final class StatusPainter {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private static final Typeface BOLD = Typeface.create(Typeface.SANS_SERIF, 700, false);
    private static final Typeface MEDIUM = Typeface.create(Typeface.SANS_SERIF, 550, false);

    public StatusPainter() {
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setTextAlign(Paint.Align.CENTER);
    }

    public static int opacity(int color, int alpha) {
        return (color & 0xffffff) | ((Color.alpha(color) * alpha + 127) / 255 << 24);
    }

    private Paint fill(int color) {
        ink.setColor(color);
        ink.setStyle(Paint.Style.FILL);
        return ink;
    }

    private Paint pen(int color, float width) {
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(width);
        ink.setColor(color);
        return ink;
    }

    private void polygon(Canvas c, int color, float stroke, float... p) {
        path.rewind();
        path.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        if (stroke == 0) path.close();
        c.drawPath(path, stroke == 0 ? fill(color) : pen(color, stroke));
    }

    private void text(Canvas c, String s, float x, float y, float size, float limit,
                      int color, boolean bold) {
        if (s.isEmpty() || limit <= 0) return;
        ink.setTypeface(bold ? BOLD : MEDIUM);
        ink.setTextSize(size);
        ink.setTextScaleX(1);
        float width = ink.measureText(s);
        if (width > limit) ink.setTextScaleX(limit / width);
        c.drawText(s, x, y - (ink.ascent() + ink.descent()) / 2, fill(color));
        ink.setTextScaleX(1);
    }

    private boolean glyph(Canvas c, String key, boolean rtl, float x, float w, int color, int mask) {
        return Glyphs.draw(c, ink, key, rtl, x, 0, w, 16, color, opacity(color, 0x4d), mask);
    }

    private static float logicalX(boolean rtl, float w, float x, float size) {
        return rtl ? w - x - size : x;
    }

    public void network(Canvas c, Signal state, Mobile mobile, int color, boolean rtl) {
        float width = mobile.width();
        switch (mobile.mode()) {
            case PLANE -> mark(c, Mark.AIRPLANE, color, rtl);
            case NO_SIM -> mark(c, Mark.NO_SIM, color, rtl);
            case SINGLE -> cell(c, state.first(), color, rtl);
            case SEPARATE -> {
                int save = c.save();
                c.translate(logicalX(rtl, width, 0, state.first().width()), 0);
                cell(c, state.first(), color, rtl);
                c.restoreToCount(save);
                save = c.save();
                c.translate(logicalX(rtl, width, state.first().width() + SIM_GAP, state.second().width()), 0);
                cell(c, state.second(), color, rtl);
                c.restoreToCount(save);
            }
            case STACK, FORCED -> {
                stack(c, state.first(), color, rtl, true, width);
                stack(c, state.second(), color, rtl, false, width);
            }
            default -> { }
        }
    }

    private void cell(Canvas c, Sim sim, int color, boolean rtl) {
        boolean arrows = sim.flow() != Flow.NONE;
        boolean plus = sim.radio() == Radio.G4P;
        float w = sim.width();
        String key = "signal_" + (arrows ? "lang" : "short") + (sim.roaming() ? "_badge_R" : "")
                + (plus && !arrows ? "_4G_plus" : "");
        boolean body = glyph(c, key, rtl, 0, w, color, (1 << sim.bars()) - 1 | 32);
        if (!body) bars(c, sim, color, rtl, w, 14, 12);
        if (sim.radio() != Radio.UNKNOWN) {
            float badgeWidth = 22.86f;
            float x = logicalX(rtl, w, 0, badgeWidth);
            if (!glyph(c, "signal_left_top_" + sim.radio().glyph(), rtl, x, badgeWidth, color, -1)) {
                float room = plus ? 13 : 10;
                text(c, sim.radio().label, logicalX(rtl, w, 1, room) + room / 2, 4.8f, 8, room, color, true);
            }
        }
        if (arrows && !glyph(c, "signal_lang_left_bottom_data" + (plus ? "_4G_plus" : ""),
                rtl, 0, w, color, sim.flow().layerMask()))
            arrows(c, sim.flow(), logicalX(rtl, w, .6f, 6), 11.8f, color);
        if (sim.roaming() && !body) text(c, "R", logicalX(rtl, w, w - 4, 4) + 2, 12, 5, 4, color, true);
    }

    private void stack(Canvas c, Sim sim, int color, boolean rtl, boolean top, float w) {
        String row = top ? "top" : "bottom";
        float x = logicalX(rtl, w, w - 20, 20);
        String body = "signal_stack_" + row + (sim.roaming() ? "_badge_R" : "");
        if (!glyph(c, body, rtl, x, 20, color, (1 << sim.bars()) - 1 | 32)) {
            bars(c, sim, color, rtl, w, top ? 7.25f : 14, 5.7f);
            if (sim.roaming()) text(c, "R", logicalX(rtl, w, w - 4, 4) + 2,
                    top ? 6 : 12.8f, 4, 4, color, true);
        }
        if (sim.radio() != Radio.UNKNOWN) {
            String family = switch (sim.radio()) {
                case X, H -> "small_";
                case HP -> "medium_2_";
                case G4P -> "large_";
                default -> "medium_";
            };
            float size = sim.radio().stack;
            String label = "signal_stack_left_" + row + "_" + family + sim.radio().glyph();
            if (!glyph(c, label, rtl, logicalX(rtl, w, w - size, size), size, color, -1)) {
                float room = Math.max(w - 20, 5);
                text(c, sim.radio().label, logicalX(rtl, w, 0, room) + room / 2,
                        top ? 4.5f : 11.5f, 7, room, color, true);
            }
        }
        if (sim.flow() != Flow.NONE && !glyph(c, "signal_stack_left_" + row + "_data",
                rtl, x, 20, color, sim.flow().layerMask())) {
            arrows(c, sim.flow(), logicalX(rtl, w, w - 19, 6), top ? 3 : 9.5f, color);
        }
    }

    private void bars(Canvas c, Sim sim, int color, boolean rtl, float width, float bottom, float height) {
        for (int i = 0; i < 5; ++i) {
            float x = logicalX(rtl, width, width - 18.5f + i * 3.65f, 2.45f);
            float h = height * (.25f + .047f * i * i);
            float b = sim.roaming() && i == 4 ? bottom - height * .43f : bottom;
            c.drawRoundRect(x, bottom - h, x + 2.45f, b, .8f, .8f,
                    fill(i < sim.bars() ? color : opacity(color, 0x4d)));
        }
    }

    private void arrows(Canvas c, Flow flow, float x, float y, int color) {
        int dim = opacity(color, 0x4d);
        polygon(c, flow.up() ? color : dim, 0, x, y + 1.6f, x + 1.45f, y - 1.6f, x + 2.9f, y + 1.6f);
        polygon(c, flow.down() ? color : dim, 0, x + 3, y - 1.6f, x + 4.45f, y + 1.6f, x + 5.9f, y - 1.6f);
    }

    public void wifi(Canvas c, Wifi state, int color) {
        boolean numbered = state.generation() != 0;
        float w = state.width();
        String body = (state.metered() ? "wifi_badge_wifi" : "wifi")
                + (!numbered ? "_part" : state.plus() ? "_gap_plus_part" : "_gap_part");
        if (!glyph(c, body, false, 0, w, color, state.layerMask())) {
            float x = w / 2 + (numbered ? 1.15f : 0);
            int dim = opacity(color, 0x4d);
            int save = c.save();
            if (numbered) c.clipOutRect(0, 0, state.plus() ? 8 : 6, 8);
            c.drawCircle(x, 12.5f, 1.6f, fill(state.bars() > 0 ? color : dim));
            for (int i = 1; i <= 3; ++i) {
                float r = 3.55f * i;
                c.drawArc(x - r, 13 - r, x + r, 13 + r, 227, 86, false,
                        pen(state.bars() > i ? color : dim, 2.25f));
            }
            c.restoreToCount(save);
            if (state.metered()) text(c, "$", 3.5f, 12, 6, 5, color, true);
        }
        if (numbered && !glyph(c, state.categoryBadge(),
                false, 0, w, color, -1)) {
            text(c, state.generation() + (state.plus() ? "+" : ""), state.plus() ? 4 : 3,
                    4.8f, 7.5f, state.plus() ? 8 : 5, color, true);
        }
        wifiBadge(c, state, color);
    }

    public void wifiBadge(Canvas c, Wifi state, int color) {
        float w = state.width();
        String suffix = state.generation() != 0 ? "_lang" : "";
        if (state.unavailable()) {
            if (!glyph(c, "badge_right_bottom_exclamationmark" + suffix, false, 0, w, color, -1))
                text(c, "!", w - 2, 11.5f, 9, 3, color, true);
        } else if (state.flow() != Flow.NONE
                && !glyph(c, "badge_right_bottom_data" + suffix, false, 0, w, color, state.flow().layerMask())) {
            arrows(c, state.flow(), w - 6, 13, color);
        }
    }

    public void battery(Canvas c, Battery b, int color, boolean rtl) {
        battery(c, b, color, rtl, true);
    }

    public void battery(Canvas c, Battery b, int color, boolean rtl, boolean includeBadge) {
        float w = includeBadge ? b.width() : 28;
        int active = b.paint(color);
        int inactive = opacity(color, 0x72);
        int save = c.save();
        if (b.label() == Label.BESIDE) {
            text(c, b.percent() + "%", logicalX(rtl, w, 0, 30) + 15, 8, 12, 30, color, false);
        }
        float start = b.label() == Label.BESIDE ? 32 : 0;
        c.translate(logicalX(rtl, w, start, 28), 0);
        float ratio = b.step() / 100f;
        if (!Glyphs.draw(c, ink, "battery_" + b.step() + "percent", rtl, 0, 0, 28, 16, active, inactive, 1)) {
            int clipped = c.save();
            if (rtl) { c.translate(28, 0); c.scale(-1, 1); }
            path.rewind();
            path.addRoundRect(1, 2, 25, 14, 3.5f, 3.5f, Path.Direction.CW);
            path.addRoundRect(25.5f, 5.7f, 27, 10.3f, .9f, .9f, Path.Direction.CW);
            c.clipPath(path);
            c.drawRect(0, 0, 1 + ratio * 24, 16, fill(active));
            c.drawRect(1 + ratio * 24, 0, 28, 16, fill(ratio == 1 ? active : inactive));
            c.restoreToCount(clipped);
        }
        int on = Color.luminance(color) > .45f ? 0xff10141c : Color.WHITE;
        String badge = includeBadge ? b.badge() : "";
        if (b.label() == Label.INSIDE) {
            String number = String.valueOf(b.percent());
            float x = rtl ? 15 : 13;
            text(c, number, x, 7.6f, 10.8f, 20, on, true);
            if (b.step() < 100) {
                int clip = c.save();
                float split = 1.6f + 22 * ratio;
                c.clipRect(rtl ? 0 : split, 0, rtl ? 28 - split : 28, 16);
                text(c, number, x, 7.6f, 10.8f, 20, color, true);
                c.restoreToCount(clip);
            }
            if (!badge.isEmpty()) {
                c.translate(rtl ? -9 : 29, 0);
                sideBadge(c, b, color, rtl);
            }
        } else if (!badge.isEmpty() && !glyph(c, badge, rtl, 0, 28, on, -1)) {
            bolt(c, b, on);
        }
        c.restoreToCount(save);
    }

    public void sideBadge(Canvas c, Battery b, int color, boolean rtl) {
        if (b.sideBadge().isEmpty() || glyph(c, b.sideBadge(), rtl, 0, 8, color, -1)) return;
        int save = c.save();
        c.translate(4, 0);
        c.scale(.52f, 1);
        c.translate(-13, 0);
        bolt(c, b, color);
        c.restoreToCount(save);
    }

    private void bolt(Canvas c, Battery b, int color) {
        if (b.charging()) {
            int n = b.charge().ordinal();
            int save = c.save();
            if (b.wireless()) {
                c.drawArc(6, 1.7f, 21, 14.3f, 140, 80, false, pen(color, 1.2f));
                c.drawArc(6, 1.7f, 21, 14.3f, -40, 80, false, pen(color, 1.2f));
                c.scale(.74f, .9f, 13.5f, 8);
            }
            c.translate(13.5f - (n - 1) * 2, 0);
            c.scale(n == 1 ? 1 : .65f, 1);
            for (int j = 0; j < n; ++j) {
                polygon(c, color, 0, 2, 3, -4, 9, -1, 9, -2, 13, 4, 7, 1, 7);
                c.translate(6, 0);
            }
            c.restoreToCount(save);
        } else {
            path.rewind();
            path.moveTo(18, 4);
            path.cubicTo(5, 4, 7, 13, 12, 11);
            path.quadTo(17, 12, 18, 4);
            c.drawPath(path, fill(color));
            c.drawLine(8, 12, 14, 8, pen(color, 1.1f));
        }
    }

    /** StatusBarIconItemBluetoothComponent forces a left-to-right device/battery pair. */
    public void accessory(Canvas c, Accessory state, int color) {
        float x = state.symbolWidth();
        if (state.headset()) mark(c, Mark.HEADSET, color, false);
        else if (!glyph(c, "device_bluetooth_arrowtriangle_1_inward", false, 0, x, color, -1)) {
            polygon(c, color, 1.6f, 2.2f, 4, 9, 11.3f, 5.4f, 14.6f, 5.4f, 1.4f, 9, 4.7f, 2.2f, 12);
            polygon(c, color, 0, .6f, 6.6f, 3, 8, .6f, 9.4f);
        }
        Battery b = state.power();
        int active = b.paint(color), dim = opacity(color, 0x72);
        if (Glyphs.draw(c, ink, "device_battery_vertical_" + b.step() + "percent", false,
                x, 0, 7.33f, 16, active, dim, 1)) return;
        int save = c.save();
        path.rewind();
        path.addRoundRect(x + .6f, 3.5f, x + 6.6f, 14, 1.65f, 1.65f, Path.Direction.CW);
        path.addRoundRect(x + 2.4f, 2, x + 4.8f, 3.2f, .6f, .6f, Path.Direction.CW);
        c.clipPath(path);
        float edge = b.step() == 100 ? 0 : 14 - 10.5f * b.step() / 100;
        c.drawRect(x, 0, x + 7.33f, edge, fill(dim));
        c.drawRect(x, edge, x + 7.33f, 16, fill(active));
        c.restoreToCount(save);
    }

    public void mark(Canvas c, Mark mark, int color, boolean rtl) {
        if (mark == Mark.PRIVACY) {
            c.drawCircle(5, 8, 3.6f, fill(0xff32cc84));
            return;
        }
        if (glyph(c, mark.glyph, rtl, 0, mark.width, color, -1)) return;
        int save = c.save();
        c.scale(mark.width / 16, 1);
        switch (mark) {
            case BLUETOOTH, PAIRED -> {
                polygon(c, color, 1.95f, 3, 4, 13, 11.4f, 8, 15, 8, 1, 13, 4.6f, 3, 12);
                if (mark == Mark.PAIRED) {
                    polygon(c, color, 0, 0, 6.5f, 3, 8, 0, 9.5f);
                    polygon(c, color, 0, 16, 6.5f, 13, 8, 16, 9.5f);
                }
            }
            case AIRPLANE -> {
                if (rtl) { c.translate(16, 0); c.scale(-1, 1); }
                polygon(c, color, 0, 1, 9, 2, 8, 5, 9, 8, 6, 2, 3, 3.5f, 2, 10, 4, 13, 1.3f,
                        15.5f, 1, 15, 3.2f, 12.1f, 6, 14, 12.7f, 13, 14, 10, 8, 7, 11, 8, 14, 7, 15);
            }
            case MUTE -> {
                c.drawRoundRect(4, 2, 12, 11, 4, 4, fill(color));
                c.drawRoundRect(2, 10, 14, 12.2f, 1, 1, ink);
                c.drawCircle(8, 13.5f, 1.4f, ink);
                c.drawLine(1, 1.7f, 15, 14, pen(color, 1.7f));
            }
            case SCREEN -> {
                polygon(c, color, 1.65f, 1.5f, 6, 1.5f, 2.75f, 14.5f, 2.75f, 14.5f, 12.75f, 9.6f, 12.75f);
                c.drawCircle(2, 13, 1.05f, fill(color));
                for (int i = 1; i <= 2; ++i) {
                    float r = i * 2.8f;
                    c.drawArc(2-r, 13-r, 2+r, 13+r, -90, 90, false, pen(color, 1.3f));
                }
            }
            case VIBRATE -> {
                c.drawRoundRect(5, 2, 11, 14, 1, 1, pen(color, 1.6f));
                c.drawLine(1.6f, 5, 1.6f, 11, ink);
                c.drawLine(14.4f, 5, 14.4f, 11, ink);
            }
            case NO_SIM -> {
                polygon(c, color, 1.55f, 3, 1.5f, 9, 1.5f, 13, 5.5f, 13, 14.5f, 3, 14.5f, 3, 1.5f);
                text(c, "!", 8, 8.2f, 10, 6, color, true);
            }
            case OVERFLOW -> {
                for (int i = 0; i < 3; ++i) c.drawCircle(3 + i * 5, 8, 1.55f, fill(color));
            }
            case LOCATION -> polygon(c, color, 0, 1, 7, 15, 1, 9, 15, 7, 9);
            case HOTSPOT, SATELLITE -> {
                c.drawCircle(8, 8, 2.3f, fill(color));
                for (int j = 0; j < 2; j++) {
                    c.drawArc(1.5f, 1.5f, 14.5f, 14.5f, -55 + j * 180, 110, false, pen(color, 1.8f));
                    c.drawArc(3.8f, 3.8f, 12.2f, 12.2f, -43 + j * 180, 86, false, pen(color, 1.1f));
                }
            }
            case HEADSET -> {
                c.drawArc(2, 2, 14, 14, 180, 180, false, pen(color, 2));
                c.drawRoundRect(1, 7, 5, 14, 1.5f, 1.5f, fill(color));
                c.drawRoundRect(11, 7, 15, 14, 1.5f, 1.5f, fill(color));
            }
            case ALARM -> {
                c.drawCircle(8, 9, 5.6f, pen(color, 1.65f));
                polygon(c, color, 1.5f, 8, 5.7f, 8, 9, 10.4f, 10.5f);
                c.drawLine(1.4f, 4, 4, 1.5f, ink);
                c.drawLine(12, 1.5f, 14.6f, 4, ink);
            }
            case NFC, VPN, HD, VOLTE_PLUS, NEARLINK -> {
                c.drawRoundRect(.8f, 2.5f, 15.2f, 13.5f, 3, 3, pen(color, 1.4f));
                String label = switch (mark) {
                    case NFC -> "N";
                    case HD -> "HD";
                    case VOLTE_PLUS -> "HD+";
                    case VPN -> "VPN";
                    default -> "S";
                };
                text(c, label, 8, 8, 8.2f, 12, color, true);
            }
            default -> { }
        }
        c.restoreToCount(save);
    }
}
