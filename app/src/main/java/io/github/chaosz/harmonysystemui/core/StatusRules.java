package io.github.chaosz.harmonysystemui.core;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * The phone policy is independent of Android. Widths are in vp until the final edge snap.
 * Indices and enums are also the diagnostic representation. No operator, time or app text.
 */
public final class StatusRules {
    private StatusRules() {}
    public static final float HEIGHT = 16, CLOCK_SQUEEZE = .78f, SIM_GAP = 2;
    public static final int ICON_LIMIT = 5;
    public static final int LEVEL_LOW = 0xffff9b1a, LEVEL_CRITICAL = 0xffff3320;

    public enum Radio {
        UNKNOWN("", 20), X("X", 26), H("H", 26), HP("H+", 29.43f),
        G2("2G", 30.86f), G3("3G", 30.86f), G4("4G", 30.86f), G4P("4G+", 34),
        G5("5G", 30.86f), G5A("5A", 30.86f);
        public final String label;
        public final float stack;
        Radio(String label, float stack) { this.label = label; this.stack = stack; }
        public String glyph() { return label.replace("+", "_plus"); }
    }
    public enum Flow {
        NONE, IDLE, IN, OUT, BOTH;
        public boolean down() { return this == IN || this == BOTH; }
        public boolean up() { return this == OUT || this == BOTH; }
        public int layerMask() { return (up() ? 1 : 0) | (down() ? 2 : 0); }
        public static Flow of(boolean show, boolean incoming, boolean outgoing) {
            if (!show) return NONE;
            if (incoming) return outgoing ? BOTH : IN;
            return outgoing ? OUT : IDLE;
        }
    }
    public record Sim(int bars, Radio network, boolean roaming, Flow flow, boolean suppress5g) {
        public Sim {
            if (bars < 0 || bars > 5 || network == null || flow == null)
                throw new IllegalArgumentException("invalid cellular icon");
        }
        public Radio radio() { return suppress5g && network == Radio.G5 ? Radio.UNKNOWN : network; }
        public float width() {
            return flow != Flow.NONE ? 26.86f : radio() == Radio.G4P ? 25.43f : 22.86f;
        }
        float reserved() { return 26.86f; }
    }
    public record Wifi(int bars, int generation, boolean plus, Flow flow, boolean unavailable,
                       boolean metered) {
        public Wifi {
            if (bars < 0 || bars > 4 || !(generation == 0 || generation == 6 || generation == 7)
                    || generation == 0 && plus || flow == null)
                throw new IllegalArgumentException("invalid Wi-Fi icon");
        }
        public float width() { return generation == 0 ? 18.25f : 20.67f; }
        public int layerMask() { return (1 << (bars + (metered ? 1 : 0))) - 1; }
        public String categoryBadge() {
            return generation == 0 ? "" : "badge_left_top_" + generation + (plus ? "_plus" : "");
        }
    }
    public enum Charge { NONE, NORMAL, QUICK, SUPER }
    public enum Label { OFF, INSIDE, BESIDE }
    public record Battery(int percent, Charge charge, boolean save, Label label, boolean wireless) {
        public Battery(int percent, Charge charge, boolean save, Label label) {
            this(percent, charge, save, label, false);
        }
        public Battery {
            if (percent < 0 || percent > 100 || charge == null || label == null || wireless && charge == Charge.NONE)
                throw new IllegalArgumentException("invalid battery state");
        }
        public int step() {
            return percent <= 5 ? 5 : percent > 95 ? 100 : percent > 90 ? 95 : ((percent + 9) / 10) * 10;
        }
        public boolean charging() { return charge != Charge.NONE; }
        public int paint(int foreground) {
            if (charging() || percent > 20) return foreground;
            return (foreground & 0xff000000) | ((percent > 10 ? LEVEL_LOW : LEVEL_CRITICAL) & 0xffffff);
        }
        public String badge() {
            if (!charging()) return save ? "battery_leaf_horizontal_fill" : "";
            // The extra underscore in the three wave entries is part of the source resource key.
            return wireless ? "battery__bolt_" + charge.ordinal() + "_wave_horizontal_fill"
                    : "battery_bolt_" + charge.ordinal() + "_horizontal_fill";
        }
        public String sideBadge() {
            if (!charging()) return save ? "battery_leaf_fill" : "";
            return "battery_bolt" + (charge == Charge.NORMAL ? "" : "_" + charge.ordinal())
                    + (wireless ? "_wave" : "") + "_fill";
        }
        public float width() {
            return 28 + (label == Label.BESIDE ? 32 : 0)
                    + (label == Label.INSIDE && (charging() || save) ? 9 : 0);
        }
    }

    /** Only a quantized level is exposed by the host. Never derive an exact user-facing percentage. */
    public record Accessory(boolean headset, int level) {
        public Accessory {
            if (level < 10 || level > 100 || level % 10 != 0)
                throw new IllegalArgumentException("unknown accessory step");
        }
        public float symbolWidth() { return headset ? Mark.HEADSET.width : 10; }
        public float width() { return symbolWidth() + 7.33f; }
        public Battery power() { return new Battery(level, Charge.NONE, false, Label.OFF); }
    }

    public enum Mode { NONE, NO_SIM, PLANE, SINGLE, SEPARATE, STACK, FORCED, HIDDEN }
    public record Signal(Sim first, Sim second, boolean noSim, boolean airplane, boolean force) {
        public Signal {
            if (first == null && second != null || noSim && first != null)
                throw new IllegalArgumentException("inconsistent slot state");
        }
        public Mobile measure(float available) {
            if (airplane) return fit(Mode.PLANE, 15.75f, available);
            if (noSim) return fit(Mode.NO_SIM, 13.43f, available);
            if (first == null) return new Mobile(Mode.NONE, 0);
            if (second == null) return fit(Mode.SINGLE, first.width(), available);
            float minimum = Math.max(first.radio().stack, second.radio().stack);
            float reserved = first.reserved() + SIM_GAP + second.reserved();
            float used = first.width() + SIM_GAP + second.width();
            // signalIcon 0x4331d0. At equality only the normal / forced stack paths are eligible.
            if (!(available >= minimum)) return new Mobile(Mode.HIDDEN, 0);
            if (!force && available > reserved)
                return new Mobile(Mode.SEPARATE, used);
            return new Mobile(force ? Mode.FORCED : Mode.STACK, minimum);
        }
        private static Mobile fit(Mode mode, float width, float available) {
            return available >= width ? new Mobile(mode, width) : new Mobile(Mode.HIDDEN, 0);
        }
    }
    public record Mobile(Mode mode, float width) {
        public boolean stacked() { return mode == Mode.STACK || mode == Mode.FORCED; }
    }

    // StatusBarIconConfig 0x4906b in visual order. The right group consumes space from its end.
    public enum Mark {
        HEADSET("earphone", 15), SCREEN("rectangle_portrait_wave_2", 18),
        NFC("nfc_fill", 15.3f), ALARM("alarm_fill", 15.3f),
        BLUETOOTH("bluetooth", 10.7f), PAIRED("bluetooth_arrowtriangle_2_inward", 11.33f),
        NEARLINK("nearlink", 14.66f), LOCATION("local_fill", 14),
        MUTE("bell_slash_fill", 14), VIBRATE("phone_badge_waveform_3_fill", 16),
        VPN("vpn_fill", 22.67f), HOTSPOT("hotspot", 16.5f), HD("hd_square_fill", 18),
        VOLTE_PLUS("hd_plus_rectangle_fill", 19.33f), SATELLITE("satellite_fill", 15.33f),
        NO_SIM("exclamationmark_simcard_fill", 13.43f), AIRPLANE("airplane_fill", 15.75f),
        OVERFLOW("ellipsis_code", 14), PRIVACY("", 10);
        public final String glyph;
        public final float width;
        Mark(String glyph, float width) { this.glyph = glyph; this.width = width; }
    }
    public enum Slot { CLOCK, OPERATOR, CAPSULE, APP, MORE, MARK, WIFI, SIGNAL, BATTERY, PRIVACY }
    public enum Why { FITS, RESERVED, COMPRESSED, ELLIPSIZED, LIMIT, SPACE, FULLSCREEN, POLICY, CAPSULE }
    public record Box(Slot slot, int index, float x, float y, float w, float h, Why reason) {
        public boolean visible() { return w > 0 && h > 0; }
        public float end() { return x + w; }
        public int left(float density) { return Math.round(x * density); }
        public int right(float density) { return Math.round(end() * density); }
    }
    public record Frame(float width, float height, float density, float insetLeft, float insetRight,
                        float holeLeft, float holeRight, boolean rtl, boolean keyguard, boolean immersive) {
        public Frame {
            if (!Float.isFinite(width + height + density + insetLeft + insetRight + holeLeft + holeRight)
                    || width <= 0 || height <= 0 || density <= 0 || insetLeft < 0 || insetRight < 0
                    || holeLeft < 0 || holeRight < holeLeft || holeRight > width)
                throw new IllegalArgumentException("invalid frame");
        }
    }
    public record Content(float clockWidth, float operatorWidth, float capsuleWidth, int notifications,
                          boolean privacy, List<Mark> icons, Signal cellular, Wifi wifi, Battery battery) {
        public Content {
            icons = List.copyOf(icons);
            if (notifications < 0 || !Float.isFinite(clockWidth + operatorWidth + capsuleWidth)
                    || clockWidth < 0 || operatorWidth < 0 || capsuleWidth < 0)
                throw new IllegalArgumentException("invalid content");
        }
    }
    public record Plan(List<Box> boxes, Mobile mobile, int shown, int overflow) {
        public Plan { boxes = List.copyOf(boxes); }
        public Box first(Slot slot) {
            for (Box box : boxes) if (box.slot == slot) return box;
            return null;
        }
    }

    /** The live item publishes its occupied bounds, including a status gap, to StatusBarLayoutVm.
     * The independent 6vp pixel-rounded cap only limits a free-standing item, not a middle hole. */
    public static final class Capsule {
        private Capsule() {}
        public static final int HEIGHT = 28, MIN_TEXT = 12, TEXT = 14, RADIUS = 16;

        public static int gap(boolean middle, boolean before) {
            return middle ? 4 : before ? 8 : 6;
        }

        public static float rightLimit(float width, float rightPadding, float battery,
                float density, boolean middle, float holeEnd, boolean title) {
            float free = width - rightPadding - battery;
            if (middle) return Math.max(free, holeEnd + 57);
            if (title) return (width - 48) / 2 - 8;
            return free - (float) Math.floor(6 * density) / density;
        }

        /** Stable single line, HBN 14 to 12 fp. Never expand past the measured usable slot. */
        public static float scale(float text, float used, float line, float width, float height, float density) {
            if (!Float.isFinite(text+used+line+width+height+density) || density<=0 || line<=0
                    || used<=0 || text<10*density || text>18*density || width<=0 || height<=0) return 1;
            float target=Math.min(TEXT*density/text,Math.min(width/used,height/line));
            return target*text<MIN_TEXT*density || Math.abs(target-1)<.015f ? 1 : Math.min(target,1.2f);
        }

        public static float circlePadding(float holeRadius) { return HEIGHT / 2f - holeRadius; }

        public static boolean overlap(float iconStart, float edge, boolean exists, boolean middle,
                boolean inVisibleSet, boolean dropdown, boolean movedDown) {
            return iconStart < edge && exists && (middle || inVisibleSet) && !(dropdown && movedDown);
        }

        /** Use the unmirrored, physical frame from the phone. Equality at the padded edge fits. */
        public static boolean outside(int x, int w, int left, int right) {
            return x >= 0 && w > 0 && (x <= left - w
                    || !overlap(x, right, true, true, true, false, false));
        }
    }

    public static int notificationBudget(float width, int requested) {
        if (width < 14 || requested < 1) return 0;
        return Math.min(Math.min(ICON_LIMIT, requested), (int) ((width + 2) / 16));
    }
    public static int capacity(int pixels, float density, int nativeStep) {
        if (pixels <= 0 || !(density > 0) || nativeStep <= 1) return 0;
        return Math.min(pixels / nativeStep, notificationBudget(pixels / density, ICON_LIMIT));
    }
    public static int nativeLimit(int ceiling, int count, int cells) {
        // HwNotificationIconContainer allocates one extra cell at the overflow index.
        return count <= cells || cells < 1 ? ceiling : Math.min(ceiling, cells - 1);
    }
    /** An already occupied part of the bar. Coordinates are physical, in vp, not mirrored.
     * No text, icon contents or notification keys are copied into a layout decision. */
    public record Fixed(Slot slot, float x, float end) {
        public Fixed {
            if (slot != Slot.CAPSULE && slot != Slot.PRIVACY && slot != Slot.MARK
                    || x < 0 || !(end > x) || !Float.isFinite(end)) throw new IllegalArgumentException("fixed slot");
        }
    }
    /** The OS can already own the live capsule, privacy chip and notification shelf.
     * Constrain the same allocator to their measured edges. A zero step means no native shelf. */
    public record Rails(List<Fixed> occupied, float appLeft, float appRight, float step, int ceiling,
                        boolean movable) {
        public Rails(List<Fixed> fixed,float lo,float hi,float step,int ceiling) {
            this(fixed,lo,hi,step,ceiling,false);
        }
        public Rails {
            occupied = List.copyOf(occupied);
            if (!Float.isFinite(appLeft + appRight + step) || appLeft < 0 || appRight < appLeft
                    || step < 0 || ceiling < 0) throw new IllegalArgumentException("icon rail");
        }
        public static final Rails FREE = new Rails(List.of(),0,0,0,ICON_LIMIT);
    }

    public static Plan layout(Frame frame, Content content) { return layout(frame,content,Rails.FREE); }
    public static Plan layout(Frame frame, Content content, Rails rails) {
        return new Layout(frame, content, rails).place();
    }

    private static final class Layout {
        final Frame f;
        final Content c;
        final ArrayList<Box> out = new ArrayList<>();
        final float gap;
        float start, end, leftBound, rightBound, middleEdge;
        int shown;
        Mobile mobile = new Mobile(Mode.NONE, 0);

        final Rails rails;
        final ArrayList<Fixed> guards = new ArrayList<>();

        Layout(Frame f, Content c, Rails rails) {
            this.rails = rails;
            this.f = f;
            this.c = c;
            gap = (float) Math.floor(2 * f.density) / f.density;
            for (Fixed p:rails.occupied) {
                if (p.end > f.width) throw new IllegalArgumentException("outside bar");
                guards.add(f.rtl ? new Fixed(p.slot,f.width-p.end,f.width-p.x) : p);
            }
            guards.sort(java.util.Comparator.comparingDouble(Fixed::x));
            start = Math.max(23, f.rtl ? f.insetRight : f.insetLeft);
            end = f.width - Math.max(f.keyguard ? 26 : 12, f.rtl ? f.insetLeft : f.insetRight);
            float a = f.rtl ? f.width - f.holeRight : f.holeLeft;
            float b = f.rtl ? f.width - f.holeLeft : f.holeRight;
            if (a < b && b > start && a < end) {
                // For a corner cutout keep both groups on its larger side.
                if (a - start < 24) start = Math.max(start, b + gap);
                else if (end - b < 24) end = Math.min(end, a - gap);
                else {
                    leftBound = a - gap;
                    rightBound = b + gap;
                    if (c.capsuleWidth > 0 && !f.immersive) {
                        // Simulate one TOP item on the logical start side. Keep the actual
                        // sensor clear even for rectangular cutouts wider than a circle.
                        float pad = Math.max(0, Capsule.circlePadding((b - a) / 2));
                        middleEdge = a - pad - Capsule.gap(true, true);
                        rightBound = b + pad + Capsule.gap(true, false);
                    }
                    return;
                }
            }
            leftBound = end;
            rightBound = start;
        }

        private void leftRail() {
            for (Fixed g:guards) {
                if (g.end + gap <= start) continue;
                if (g.x - gap <= start) start = g.end + gap;
                else { leftBound = Math.min(leftBound,g.x - gap); break; }
            }
        }

        private float freeEnd(float required) {
            float e = end;
            for (int i=guards.size()-1;i>=0;--i) {
                Fixed p = guards.get(i);
                if (p.x - gap >= e) continue;
                if (p.end + gap <= e - required) break;
                e = p.x - gap;
            }
            return e;
        }

        Plan place() {
            int protectedIndex = -1;
            for (Fixed g:guards) add(g.slot, protectedIndex--,g.x,g.end-g.x,
                    g.slot == Slot.CAPSULE ? Why.CAPSULE : Why.RESERVED);
            leftRail();
            // The privacy slot belongs to the OS and must never be hidden by immersive apps.
            if (c.privacy) {
                if (middleEdge > 0 && end - Mark.PRIVACY.width < rightBound) {
                    // Restore the ordinary cutout allowance before ceding the live item.
                    middleEdge = 0;
                    rightBound = (f.rtl ? f.width - f.holeLeft : f.holeRight) + gap;
                }
                right(Slot.PRIVACY, 0, Mark.PRIVACY.width, Why.RESERVED);
            }
            leftBound = Math.min(leftBound, end);
            float maxLive = Capsule.rightLimit(f.width, f.width - end, c.battery == null ? 0 : c.battery.width(),
                    f.density, middleEdge > 0, rightBound, false);
            if (middleEdge > 0) {
                float available = middleEdge - start - Capsule.gap(true, true);
                float w = Math.min(c.capsuleWidth, available);
                if (w >= 28) {
                    add(Slot.CAPSULE, 0, middleEdge - w, w, w < c.capsuleWidth ? Why.ELLIPSIZED : Why.CAPSULE);
                    leftBound = Math.min(leftBound, middleEdge - w - Capsule.gap(true, true));
                } else hide(Slot.CAPSULE, 0, Why.SPACE);
            }
            if (c.clockWidth > 0) {
                float room = leftBound - start;
                float w = room >= c.clockWidth ? c.clockWidth : c.clockWidth * CLOCK_SQUEEZE;
                left(Slot.CLOCK, 0, w, w == c.clockWidth ? Why.FITS : Why.COMPRESSED);
            }
            rightBound = Math.max(rightBound, start);
            if (c.battery != null) right(Slot.BATTERY, 0, c.battery.width(), Why.FITS);
            if (c.cellular != null) {
                float budget = end - rightBound - (c.wifi == null ? 0 : gap + c.wifi.width());
                mobile = c.cellular.measure(budget);
                // An immovable sibling can split the right lane in two. Try the real compact
                // branch before displacing the wireless icon or giving the lane back.
                if (!guards.isEmpty() && mobile.mode == Mode.SEPARATE) {
                    float need = mobile.width + (c.wifi == null ? 0 : gap + c.wifi.width());
                    if (freeEnd(need)-rightBound < need) {
                        float min = Math.max(c.cellular.first.radio().stack,c.cellular.second.radio().stack);
                        if (freeEnd(min)-rightBound >= min) mobile = c.cellular.measure(min);
                    }
                }
                if (mobile.mode == Mode.HIDDEN && c.wifi != null)
                    mobile = c.cellular.measure(end - rightBound);
                if (mobile.mode != Mode.NONE) right(Slot.SIGNAL, 0, mobile.width,
                        mobile.stacked() ? Why.COMPRESSED : Why.FITS);
            }
            if (c.wifi != null) right(Slot.WIFI, 0, c.wifi.width(), Why.FITS);
            Mark[] priority = Mark.values();
            EnumSet<Mark> present = EnumSet.noneOf(Mark.class);
            present.addAll(c.icons);
            if (present.contains(Mark.PAIRED) && present.remove(Mark.BLUETOOTH))
                hide(Slot.MARK,Mark.BLUETOOTH.ordinal(),Why.POLICY);
            if (present.contains(Mark.VOLTE_PLUS) && present.remove(Mark.HD))
                hide(Slot.MARK,Mark.HD.ordinal(),Why.POLICY);
            for (int i = priority.length - 1; i >= 0; --i) {
                Mark mark = priority[i];
                if (!present.contains(mark) || mark == Mark.PRIVACY || mark == Mark.OVERFLOW) continue;
                right(Slot.MARK, i, mark.width, Why.FITS);
            }
            leftBound = Math.min(leftBound, end);
            if (c.capsuleWidth > 0 && middleEdge == 0) {
                float a = start + Capsule.gap(false, true) - (c.clockWidth > 0 ? gap : 0);
                float w = Math.min(c.capsuleWidth,
                        Math.min(maxLive, leftBound - Capsule.gap(false, false) + gap) - a);
                if (w >= 28 && !f.immersive) {
                    add(Slot.CAPSULE, 0, a, w, w < c.capsuleWidth ? Why.ELLIPSIZED : Why.CAPSULE);
                    start = a + w + Capsule.gap(false, false);
                } else hide(Slot.CAPSULE, 0, Why.SPACE);
            }
            if (c.operatorWidth > 0) {
                float available=leftBound-start;
                if (rails.step>0 && c.notifications>0) {
                    // A live status shelf needs at least its real overflow cell. Let the host
                    // remeasure the operator before using that space on the next traversal.
                    float reserved=Math.max(4,gap)+Math.max(rails.step,14);
                    if (available>=14+reserved) available-=reserved;
                }
                float w = Math.min(c.operatorWidth, available);
                left(Slot.OPERATOR, 0, w >= 14 ? w : 0, w < c.operatorWidth ? Why.ELLIPSIZED : Why.FITS);
            }
            if (c.capsuleWidth == 0 || middleEdge > 0 || c.operatorWidth > 0)
                start += Math.max(0, 4 - gap);
            int count = c.notifications;
            if (rails.step > 0 && count > 0) {
                // Android owns the launch/overflow targets and may have larger cells than Ark.
                // The rail is the actual remaining parent space, never a previously capped child.
                float a = f.rtl ? f.width-rails.appRight : rails.appLeft;
                float b = f.rtl ? f.width-rails.appLeft : rails.appRight;
                // A dedicated lane may move with the clock. It keeps its measured capacity,
                // never expands past the nearest fixed region, cutout or right-hand glyph.
                if (rails.movable) b=Math.min(f.width,Math.max(start,a)+(b-a));
                start = Math.max(start,a);
                leftBound = Math.min(leftBound,b);
                int cells = Math.max(0,Math.min(notificationBudget(leftBound-start,count),
                        (int)Math.floor((leftBound-start+.001f)/rails.step)));
                if (f.immersive) cells = 0;
                shown = Math.min(rails.ceiling, count>cells ? Math.max(0,cells-1) : cells);
                float icon = Math.min(14,rails.step);
                float off = (rails.step-icon)*.5f;
                for (int i=0;i<shown;i++) add(Slot.APP,i,start+i*rails.step+off,icon,Why.FITS);
                if (shown<count) {
                    if (cells>shown) add(Slot.MORE,count-shown,start+shown*rails.step+off,icon,Why.LIMIT);
                    else hide(Slot.MORE,count-shown,Why.SPACE);
                    hide(Slot.APP,shown,shown==rails.ceiling || count>ICON_LIMIT ? Why.LIMIT : Why.SPACE);
                }
                return new Plan(out,mobile,shown,count-shown);
            }
            int budget = notificationBudget(leftBound - start, count);
            int normal = count > budget ? Math.max(0, budget - 1) : budget;
            if (f.immersive) normal = 0;
            for (; shown < normal; ++shown) left(Slot.APP, shown, 14, Why.FITS);
            if (count > shown) {
                left(Slot.MORE, count - shown, budget > 0 ? 14 : 0, Why.LIMIT);
                hide(Slot.APP, shown, count > ICON_LIMIT ? Why.LIMIT : Why.SPACE);
            }
            return new Plan(out, mobile, shown, count - shown);
        }
        void hide(Slot s, int i, Why reason) {
            out.add(new Box(s, i, 0, 0, 0, 0, f.immersive && s != Slot.PRIVACY ? Why.FULLSCREEN : reason));
        }
        void left(Slot s, int i, float w, Why reason) {
            if (w <= 0 || start + w > leftBound || f.immersive) { hide(s, i, Why.SPACE); return; }
            add(s, i, start, w, reason);
            start += w + gap;
        }
        void right(Slot s, int i, float w, Why reason) {
            float edge = freeEnd(w);
            if (w <= 0 || edge - w < rightBound || f.immersive && s != Slot.PRIVACY) {
                hide(s, i, Why.SPACE);
                return;
            }
            end = edge;
            add(s, i, end - w, w, reason);
            end -= w + gap;
        }
        void add(Slot s, int i, float x, float w, Why reason) {
            float h = Math.min(f.height, s == Slot.CAPSULE ? Capsule.HEIGHT
                    : s == Slot.CLOCK || s == Slot.OPERATOR ? 20 : HEIGHT);
            out.add(new Box(s, i, f.rtl ? f.width - x - w : x, (f.height - h) / 2, w, h, reason));
        }
    }
}
