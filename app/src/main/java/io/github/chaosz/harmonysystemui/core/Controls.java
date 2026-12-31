package io.github.chaosz.harmonysystemui.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Phone presets, bounded edits and safe placement. No SystemUI settings are written. */
public final class Controls {
    private Controls() {}

    public static final String EDIT_ACTION = "io.github.chaosz.harmonysystemui.EDIT_CONTROLS";
    public static final String PREF = "control_order_v1";
    // SceneBoard Constants.static_initializer 0x1742d0 reads cc.toggles.count.{min,max}.
    // The resource strings toggle_min/max (8 and 16) do not drive the editing comparisons.
    public static final int MIN = 4, MAX = 20, COLUMNS = 4, TOP_ROWS = 3;
    public static final int ACTIVE = Effects.TOGGLE_ON;
    public static final int CARD_RADIUS = 24, SIDE = 16, ROW_HEIGHT = 84;
    public enum Key {
        WIFI("wifi_ui_extension", "wifi"), BLUETOOTH("bluetooth_ui_extension", "bt", "bluetooth"),
        MEDIA("mediaCard", "hncard(media)"), DEVICE("super_device", "hncard(superdevice)"),
        BRIGHTNESS("brightness", "hncard(brightness)"), VOLUME("sound", "hncard(volume)"),
        FLASH("flashlight", "flashlight"), RING("ring_mode", "sound"), ROTATE("auto_rotate", "rotation"),
        SCAN("toggle_scanner", "qr_code_scanner"), SHARE("huawei_share", "hishare"), AIRPLANE("air_plane", "airplane"),
        DATA("mobile_data", "data"), HOTSPOT("hotspot", "hotspot"), SCREENSHOT("toggle_screenshot", "screenshot"),
        RECORD("toggle_screen_recorder", "recorder"), CAST("HuaweiCastToggle", "airsharing"),
        LOCATION("location", "location"), NFC("nfc", "nfc"), EYE("eye_comfort", "eyecomfort"),
        DARK("dark_mode", "dark"), SAVE("power_save", "lowpower"), DND("focus_mode", "busy"),
        READING("ebook", "ebook"),
        TIMER("clock_timer", "custom(com.hihonor.deskclock/com.android.deskclock.timer.QuickSettingService)"),
        CALCULATOR("calculator", "custom(com.hihonor.calculator/.quicksetting.QuickSettingService)"),
        MEMO("sound_recorder", "custom(com.hihonor.soundrecorder/.QuickSettingService)");

        public final String source;
        private final String[] aliases;
        Key(String source, String... aliases) { this.source = source; this.aliases = aliases; }
        public boolean small() { return ordinal() >= FLASH.ordinal(); }
        public String spec() { return aliases.length == 0 ? "" : aliases[0]; }
    }

    private static final Map<String, Key> HOST = new HashMap<>();
    private static final Map<String, Key> SOURCE = new HashMap<>();
    static {
        for (Key key : Key.values()) {
            SOURCE.put(key.source, key);
            for (String alias : key.aliases) HOST.put(alias, key);
        }
    }
    public static Key identify(String spec) {
        if (spec == null) return null;
        int at = spec.indexOf("#_#");
        return HOST.get(at < 0 ? spec : spec.substring(0, at));
    }

    /** SceneBoard entry 2382364927, reached through getDefaultQuickToggleString 0x177a2e. */
    public static final String PRESET = "flashlight,ring_mode,auto_rotate,toggle_scanner,huawei_share,"
            + "air_plane,mobile_data,hotspot,toggle_screenshot,toggle_screen_recorder,HuaweiCastToggle,location";
    public static final List<Key> CARDS = List.of(Key.MEDIA, Key.WIFI, Key.BLUETOOTH, Key.DEVICE,
            Key.BRIGHTNESS, Key.DND, Key.VOLUME);

    /** Only the companion's supported priorities can be persisted. Vendor and app specs never leave the host. */
    public record Order(List<Key> keys, boolean nativeOrder, List<Key> cards) {
        public Order(List<Key> keys, boolean nativeOrder) { this(keys, nativeOrder, CARDS); }
        public Order {
            keys = List.copyOf(keys);
            cards = List.copyOf(cards);
            if (cards.size() != CARDS.size() || !cards.containsAll(CARDS))
                throw new IllegalArgumentException("invalid card order");
            EnumSet<Key> unique = EnumSet.noneOf(Key.class);
            for (Key key : keys) {
                if (!key.small() || key.spec().isEmpty() || !unique.add(key))
                    throw new IllegalArgumentException("invalid quick setting");
            }
            if (keys.size() < MIN || keys.size() > MAX) throw new IllegalArgumentException("out of range");
        }
        public String encode() {
            var result = new StringBuilder(nativeOrder ? "1:system:" : "1:custom:");
            append(result, keys);
            append(result.append('|'), cards);
            return result.toString();
        }
        private static void append(StringBuilder result, List<Key> list) {
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) result.append(',');
                result.append(list.get(i).source);
            }
        }
        public Order system(boolean system) { return new Order(keys, system, cards); }

        public static Order read(Object value) {
            if (value == null) return DEFAULT;
            if (!(value instanceof String s) || s.length() > 512 || !(s.startsWith("1:custom:")
                    || s.startsWith("1:system:"))) return DEFAULT.system(true);
            try {
                int at = s.indexOf('|');
                List<Key> keys = parse(s.substring(9, at == -1 ? s.length() : at));
                List<Key> cards = at == -1 ? CARDS : parse(s.substring(at + 1));
                return new Order(keys, s.startsWith("1:system:"), cards);
            } catch (IllegalArgumentException broken) { return DEFAULT.system(true); }
        }

        private static List<Key> parse(String encoded) {
            ArrayList<Key> result = new ArrayList<>();
            for (String id : encoded.split(",", -1)) {
                Key key = SOURCE.get(id);
                if (key == null) throw new IllegalArgumentException("unknown priority");
                result.add(key);
            }
            return result;
        }

        /** Candidates take priority. All available native actions still have a place. */
        public List<Key> resolve(List<Key> available) {
            EnumSet<Key> allowed = EnumSet.noneOf(Key.class);
            allowed.addAll(available);
            ArrayList<Key> out = new ArrayList<>();
            if (!nativeOrder) for (Key k : keys) if (allowed.remove(k)) out.add(k);
            for (Key k : available) if (allowed.remove(k)) out.add(k);
            return List.copyOf(out);
        }
    }

    public static final List<Key> LIBRARY;
    public static final Order DEFAULT;
    static {
        ArrayList<Key> all = new ArrayList<>(), defaults = new ArrayList<>();
        for (Key key : Key.values()) if (key.small() && !key.spec().isEmpty()) all.add(key);
        LIBRARY = List.copyOf(all);
        for (String id : PRESET.split(",")) {
            Key k = SOURCE.get(id);
            if (k != null && all.contains(k)) defaults.add(k);
        }
        DEFAULT = new Order(defaults, false);
    }

    public enum Outcome { APPLIED, NO_CHANGE, MINIMUM, MAXIMUM, UNAVAILABLE }

    /** A drag updates only the draft. Cancellation restores the complete pre-drag snapshot. */
    public static final class Edit {
        private final Order original;
        private final ArrayDeque<Order> undo = new ArrayDeque<>();
        private Order draft, beforeDrag;
        public Edit(Order original) { this(original, original); }
        public Edit(Order original, Order restored) { this(original,restored,null); }
        public Edit(Order original, Order restored, List<String> saved) {
            this.original = original;
            draft = restored;
            if (saved != null && saved.size() <= 32) {
                for (String value : saved) {
                    Order prior = Order.read(value);
                    if (!prior.encode().equals(value)) { undo.clear(); break; }
                    undo.addLast(prior);
                }
            }
            if (undo.isEmpty() && changed()) record(original);
        }
        /** A rotation keeps committed edits. A drag which did not receive DROP stays cancelled. */
        public ArrayList<String> history() {
            ArrayList<String> states = new ArrayList<>(undo.size());
            for (Order entry : undo) states.add(entry.encode());
            return states;
        }
        public Order stableValue() { return dragging() ? beforeDrag : draft; }
        public Order value() { return draft; }
        public boolean canUndo() { return beforeDrag != null || !undo.isEmpty(); }
        public boolean dragging() { return beforeDrag != null; }
        public boolean changed() { return !original.equals(draft); }
        public List<Key> available() {
            ArrayList<Key> next = new ArrayList<>(LIBRARY);
            next.removeAll(draft.keys);
            return List.copyOf(next);
        }

        private void record(Order snapshot) {
            if (undo.size() >= 32) undo.removeLast();
            undo.push(snapshot);
        }
        private Outcome apply(Order next) {
            if (next.equals(draft)) return Outcome.NO_CHANGE;
            if (!dragging()) record(draft);
            draft = next;
            return Outcome.APPLIED;
        }
        public void startDrag() { if (!dragging()) beforeDrag = draft; }
        public void endDrag(boolean accept) {
            if (!dragging()) return;
            if (!accept) draft = beforeDrag;
            else if (!beforeDrag.equals(draft)) record(beforeDrag);
            beforeDrag = null;
        }
        public Outcome moveCard(Key key, int index, boolean exchange) {
            ArrayList<Key> next = new ArrayList<>(draft.cards);
            int from = next.indexOf(key);
            if (from < 0 || index < 0 || index >= next.size()) return Outcome.UNAVAILABLE;
            if (from == index) return Outcome.NO_CHANGE;
            if (exchange) java.util.Collections.swap(next, from, index);
            else { next.remove(from); next.add(index, key); }
            return apply(new Order(draft.keys, false, next));
        }
        public Outcome move(Key key, int index) {
            int from = draft.keys.indexOf(key);
            if (from < 0 || index < 0 || index >= draft.keys.size()) return Outcome.UNAVAILABLE;
            if (index == from) return Outcome.NO_CHANGE;
            ArrayList<Key> next = new ArrayList<>(draft.keys);
            next.remove(from);
            next.add(index, key);
            return apply(new Order(next, false, draft.cards));
        }
        public Outcome swap(int a, int b) {
            if (Math.min(a,b) < 0 || Math.max(a,b) >= draft.keys.size()) return Outcome.UNAVAILABLE;
            if (a == b) return Outcome.NO_CHANGE;
            ArrayList<Key> next = new ArrayList<>(draft.keys);
            java.util.Collections.swap(next, a, b);
            return apply(new Order(next, false, draft.cards));
        }
        public Outcome add(Key key) {
            if (!LIBRARY.contains(key) || draft.keys.contains(key)) return Outcome.UNAVAILABLE;
            if (draft.keys.size() >= MAX) return Outcome.MAXIMUM;
            ArrayList<Key> next = new ArrayList<>(draft.keys);
            next.add(key);
            return apply(new Order(next, false, draft.cards));
        }
        public Outcome remove(Key key) {
            if (!draft.keys.contains(key)) return Outcome.UNAVAILABLE;
            if (draft.keys.size() <= MIN) return Outcome.MINIMUM;
            ArrayList<Key> next = new ArrayList<>(draft.keys);
            next.remove(key);
            return apply(new Order(next, false, draft.cards));
        }
        public void undo() {
            if (dragging()) endDrag(false);
            else if (!undo.isEmpty()) draft = undo.pop();
        }
        public void reset() { endDrag(false); apply(DEFAULT); }
        public void useSystem(boolean enabled) { endDrag(false); apply(draft.system(enabled)); }
        public Order discard() { beforeDrag = null; undo.clear(); return draft = original; }
    }

    /** Column is the half-panel index. The media tile also occupies the cell immediately below. */
    public record CardSlot(Key key, int row, int column, int rows) {}
    public static List<CardSlot> topLayout(List<Key> available, Order order) {
        ArrayList<CardSlot> out = new ArrayList<>();
        // TopToggleEditViewModel.occupyAvailableSpaces 0x18e06f scans an occupancy matrix.
        // Existing controls that outrun the source default remain reachable by scrolling.
        boolean[][] cells = new boolean[CARDS.size() + 1][2];
        for (Key key : order.nativeOrder ? CARDS : order.cards) {
            if (!available.contains(key)) continue;
            int height = key == Key.MEDIA ? 2 : 1;
            place: for (int row = 0; row + height <= cells.length; row++) {
                for (int col = 0; col < 2; col++) {
                    if (cells[row][col] || cells[row + height - 1][col]) continue;
                    cells[row][col] = cells[row + height - 1][col] = true;
                    out.add(new CardSlot(key, row, col, height));
                    break place;
                }
            }
        }
        return List.copyOf(out);
    }

    /** Physical slots available to the currently visible host grid, with hidden zones kept separate. */
    public record Cell(Key key, int row, int column, int width, int height, int zone) {}
    private record Group(int width, int height, int zone, boolean small) {}

    /** Returns the target index of each original view. A permutation preserves every occupied rectangle. */
    public static int[] arrange(List<Cell> cells, Order order) {
        int[] destinations = new int[cells.size()];
        Map<Group, ArrayList<Integer>> groups = new HashMap<>();
        EnumSet<Key> duplicates = EnumSet.noneOf(Key.class);
        EnumSet<Key> seen = EnumSet.noneOf(Key.class);
        for (Cell c : cells) if (c.key != null && !seen.add(c.key)) duplicates.add(c.key);
        for (int i = 0; i < destinations.length; i++) {
            destinations[i] = i;
            Cell c = cells.get(i);
            if (order.nativeOrder || c.key == null || duplicates.contains(c.key) || c.zone < 0
                    || c.row < 0 || c.column < 0 || c.width <= 0 || c.height <= 0) continue;
            Group group = new Group(c.width, c.height, c.zone, c.key.small());
            groups.computeIfAbsent(group, ignored -> new ArrayList<>()).add(i);
        }
        for (var entry : groups.entrySet()) {
            ArrayList<Integer> slots = entry.getValue();
            if (slots.size() < 2) continue;
            slots.sort(Comparator.comparingInt((Integer i) -> cells.get(i).row)
                    .thenComparingInt(i -> cells.get(i).column));
            List<Key> preference = entry.getKey().small ? order.keys : order.cards;
            ArrayList<Integer> sorted = new ArrayList<>(slots);
            sorted.sort(Comparator.comparingInt(i -> {
                int rank = preference.indexOf(cells.get(i).key);
                return rank < 0 ? Integer.MAX_VALUE : rank;
            }));
            for (int i = 0; i < slots.size(); i++) destinations[sorted.get(i)] = slots.get(i);
        }
        return destinations;
    }

    /** Native disabled or transient visuals win over a stale 'on' result. */
    public enum State { UNAVAILABLE, OFF, ON, PENDING, POLICY, NATIVE }
    public static State state(int reported, boolean pending, boolean restricted) {
        if (restricted) return State.POLICY;
        if (pending) return State.PENDING;
        return switch (reported) {
            case 0 -> State.UNAVAILABLE;
            case 1 -> State.OFF;
            case 2 -> State.ON;
            default -> State.NATIVE;
        };
    }
}
