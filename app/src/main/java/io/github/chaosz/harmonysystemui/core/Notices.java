package io.github.chaosz.harmonysystemui.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/** Phone notification rules. Inputs are opaque numbers and flags, never app names or content. */
public final class Notices {
    private Notices() {}

    public static final int MAX_GROUP = 24, COLLAPSED = 3, AGGREGATE = 1, LOW_RAM = 5;
    public static final int PREPARED_PAGES = 4;
    public static final int RADIUS = 16, LIST_RADIUS = 20;
    public static final float SPEED = 750, MENU_START = 12, RIGHT_FRACTION = .5f;
    public enum Kind { NORMAL, LONG, IMAGE, MESSAGE, PROGRESS, MEDIA, CALL, ONGOING, CUSTOM, LIVE }
    public enum Category {
        EMERGENCY(10), LIVE(20), NEW_PRIORITY(25), SEEN_PRIORITY(26), PINNED(30),
        CAMPAIGN(35), NORMAL(40), MORE_PROMOTED(998), OTHER(999);
        public final int order;
        Category(int order) { this.order = order; }
    }
    public enum Live { RECORDER, CALL, DEFAULT, MEDIA, LONG_CONNECTION }
    public enum Visibility { SECRET, PRIVATE, PUBLIC }
    public enum Exposure { HIDDEN, MASK, FULL }
    public enum Swipe { RESET, MENU, REMOVE }
    public enum Action { VISIT, REPLY, CLEAR }
    public record Id(int user, long key) {}
    public record Key(int user, int owner, int group, Category category, Id unique) {}
    public record Item(Id id, long revision, int app, int channel, int group, int rank,
                       long time, Kind kind, Category category, Live live, Visibility visibility,
                       boolean filtered, boolean profileLocked, boolean appLocked, boolean ongoing,
                       boolean clearable, boolean reply) {
        public Key bucket() {
            Id unique = category == Category.LIVE || category == Category.EMERGENCY ? id : null;
            return new Key(id.user, app, group, category, unique);
        }

        public boolean more() { return category.order >= Category.MORE_PROMOTED.order; }

        public Exposure exposure(int user, boolean locked) {
            if (id.user != user || filtered) return Exposure.HIDDEN;
            if (profileLocked || appLocked || locked && visibility != Visibility.PUBLIC)
                return visibility == Visibility.SECRET ? Exposure.HIDDEN : Exposure.MASK;
            return Exposure.FULL;
        }

        public boolean permits(Action action, int user, boolean locked) {
            if (locked || exposure(user, false) != Exposure.FULL) return false;
            return switch (action) {
                case CLEAR -> removable(clearable, ongoing, category == Category.LIVE, false);
                case REPLY -> reply && kind == Kind.MESSAGE;
                case VISIT -> true;
            };
        }
    }
    public static boolean removable(boolean allowed, boolean ongoing, boolean live, boolean moreSummary) {
        return allowed && !ongoing && !live && !moreSummary;
    }

    // NotificationConfig 0x3fd2e is a per-group *expanded slice*. It is not the app/list quota.
    public static int expanded(double raw, boolean lowRam) {
        if (lowRam) return LOW_RAM;
        return !Double.isFinite(raw) ? MAX_GROUP : (int) Math.floor(Math.max(8, Math.min(MAX_GROUP, raw)));
    }

    public record Group(Key key, List<Item> items) {
        public Group { items = List.copyOf(items); }
        public List<Item> page(boolean open, boolean aggregate, double config, boolean lowRam, int page) {
            int n = open ? expanded(config, lowRam) : aggregate ? AGGREGATE : COLLAPSED;
            int start = open ? Math.min(Math.max(0, page), Math.max(0, items.size() - 1) / n) * n : 0;
            return items.subList(start, Math.min(items.size(), start + n));
        }
    }

    /**
     * Only for the host's expanded group. Keep at least the original eight children in a final
     * window so its native header, focus handling and minimum expanded height remain valid.
     * Consecutive windows can overlap, but no row is duplicated within a window.
     */
    public record Window(int page, int first, int length, boolean next) {
        public static Window of(int ready, int requested) {
            int n = Math.min(Math.max(0, ready), MAX_GROUP * PREPARED_PAGES);
            int page = Math.min(Math.max(0, requested), Math.max(0, n - 1) / MAX_GROUP);
            int first = Math.min(page * MAX_GROUP, Math.max(0, n - 8));
            int length = Math.min(n-first, MAX_GROUP);
            return new Window(page, first, length, first + length < n);
        }
        public static int bindLimit(int page) {
            return MAX_GROUP * (Math.min(PREPARED_PAGES - 1, Math.max(0, page)) + 1) + 1;
        }
    }

    /** Stable fallback to the input ranking for equal delivery times. No items are cancelled here. */
    public record Rank(Category category, Live live, long time, int rank) implements Comparable<Rank> {
        @Override public int compareTo(Rank other) {
            int c = Integer.compare(category.order,other.category.order);
            if (c==0 && category==Category.LIVE) c=live.compareTo(other.live);
            if (c==0) c=Long.compare(other.time,time);
            return c!=0?c:Integer.compare(rank,other.rank);
        }
    }
    public static final Comparator<Item> ORDER = Comparator.comparing(
            n -> new Rank(n.category,n.live,n.time,n.rank));

    public static List<Group> groups(List<Item> permitted) {
        var ordered = new ArrayList<>(permitted);
        ordered.sort(ORDER);
        var map = new LinkedHashMap<Key,List<Item>>();
        for (var n : ordered) map.computeIfAbsent(n.bucket(), key -> new ArrayList<>()).add(n);
        var result = new ArrayList<Group>(map.size());
        map.forEach((k, list) -> result.add(new Group(k, list)));
        return result;
    }

    /** Limiter 0x2c82d7. Rank excess separately for replay, never trim the Android pipeline. */
    public static List<Item> overflow(List<Item> scope, int quota) {
        if (scope.size() <= quota) return List.of();
        var ordered = new ArrayList<>(scope);
        ordered.sort(Comparator.comparing(Item::clearable)
                .thenComparing(Item::ongoing, Comparator.reverseOrder())
                .thenComparing(n -> n.category != Category.PINNED)
                .thenComparing(Comparator.comparingLong(Item::time).reversed())
                .thenComparingInt(Item::rank));
        return List.copyOf(ordered.subList(Math.max(0,quota),ordered.size()));
    }

    public static int leftDistance(boolean landscape) { return landscape ? 220 : 100; }

    /** Logical vp from the resting position. Finger velocity is signed along the logical axis. */
    /** One threshold cue per crossing. A cue is never permission to remove a row. */
    public static final class DragFeedback {
        private boolean armed = true;

        public boolean move(float offset, float menu, boolean landscape, boolean canRemove, boolean banner) {
            if (banner || !Float.isFinite(offset) || !Float.isFinite(menu) || menu < 0) return false;
            if (-offset - menu < leftDistance(landscape)) {
                armed = true;
                return false;
            }
            if (!armed || !canRemove) return false;
            armed = false;
            return true;
        }

        public void reset() { armed = true; }
    }

    public static Swipe swipe(float offset, float speed, float width, float menu, boolean opened,
                              boolean landscape, boolean canRemove, boolean cancelled) {
        if (cancelled || !Float.isFinite(offset + speed + width + menu) || width <= 0 || menu < 0)
            return Swipe.RESET;
        boolean fast = Math.abs(speed) >= SPEED && Math.signum(speed) == Math.signum(offset);
        if (offset > 0) {
            if (canRemove && (offset >= RIGHT_FRACTION * width || fast && (!opened || menu == 0)))
                return Swipe.REMOVE;
            return Swipe.RESET;
        }
        if (canRemove && (-offset >= menu + leftDistance(landscape) || fast && (opened || menu == 0)))
            return Swipe.REMOVE;
        if (menu > 0 && -offset >= (opened ? menu : MENU_START)) return Swipe.MENU;
        return Swipe.RESET;
    }

    public static int exitDuration(float distance, float speed) {
        if (!Float.isFinite(distance + speed)) return 0;
        // getRemoveDuration compares its actual argument. Fast swipes pass velocityX (signed).
        float ms = speed >= SPEED ? Math.abs(distance) * 1000f / speed : Math.abs(distance);
        return Math.round(Math.min(400, ms));
    }
}
