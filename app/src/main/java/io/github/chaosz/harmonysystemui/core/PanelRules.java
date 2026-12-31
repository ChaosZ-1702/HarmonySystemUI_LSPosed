package io.github.chaosz.harmonysystemui.core;

/** Source phone branch from DropDownPanelManager. All distances here are vp. */
public final class PanelRules {
    public enum Page { CLOSED, NOTICES, CONTROLS }
    public enum Owner { NONE, TRACKING, VERTICAL, HORIZONTAL, CHILD, CANCELLED }

    public static final float SLOP = 5f;
    public static final float SHOW_DISTANCE = 95f;
    public static final float SWITCH_DISTANCE = 200f;
    public static final float SWITCH_SPEED = 30f;
    public static final float FLING_SPEED = 250f;
    public static final float TOP_SWITCH = 100f, REVERSE_SPEED = -1000f;
    public static final float STIFFNESS = 228f, DAMPING = 28f;
    public static final int HORIZONTAL_MS = 550;
    public static final float FINGER_BEHAVIOR_K = -1.848f;
    public static final int SETTLE_MS = 350, FAST_MS = 100;

    private PanelRules() {}

    public static float split(float width, float centerHole, boolean portrait, boolean closedPocket) {
        if (!Float.isFinite(width) || width <= 0 || !Float.isFinite(centerHole)
                || centerHole < 0 || centerHole >= width) throw new IllegalArgumentException("geometry");
        return ((portrait && centerHole > 0f) || closedPocket)
                ? (width + centerHole) * .5f : width * (2f / 3f);
    }

    public static Page start(float x, float split, boolean qsEnabled) {
        return qsEnabled && x > split ? Page.CONTROLS : Page.NOTICES;
    }

    public static boolean switchPage(float dx, long elapsedMs) {
        return Float.isFinite(dx) && (Math.abs(dx) > SWITCH_DISTANCE
                || elapsedMs > 0 && Math.abs(dx) * 100f / elapsedMs > SWITCH_SPEED);
    }

    /** SCBPanelDropDownVM.handleDropdownGestureEnd uses the launcher's success signal. */
    public static boolean desktop(boolean accepted,float peak,float last) {
        return accepted && Float.isFinite(peak) && Float.isFinite(last) && peak-last<=SLOP;
    }

    // 0x2b0e5 biases the visual displacement toward the next panel by the touch slop.
    public static float travelX(Page from, float dx) {
        return from == Page.CLOSED ? 0 : dx + (from == Page.NOTICES ? -SLOP : SLOP);
    }

    public static float fade(float travel) { return Math.min(1, Math.abs(travel) / SWITCH_DISTANCE); }
    public static float retreat(float travel) {
        return (float)(80d * -Math.expm1(-.0125 * Math.abs(travel)));
    }

    /** The current and incoming phone panels share a drag. All positions here are in vp. */
    public record Slide(float sourceX, float sourceOpacity, float sourceScale,
                        float incomingX, float incomingOpacity, boolean forward) {}

    public static Slide slide(Page from, float dx, float span) {
        if (from != Page.NOTICES && from != Page.CONTROLS || !Float.isFinite(dx)
                || !(span > 0) || !Float.isFinite(span)) throw new IllegalArgumentException("panel slide");
        float sign = from == Page.NOTICES ? 1 : -1;
        float travel = travelX(from,dx);
        if (travel * sign >= 0)
            return new Slide(sign*retreat(travel),1,1,sign*span,0,false);
        float t=fade(travel);
        // S 0x32ac12 positions the incoming panel from its offscreen resting edge.
        // Stop at the aligned position when a pointer exceeds the current window.
        return new Slide(0,1-t,1-t/10,sign*Math.max(0,span-Math.abs(travel)),1,true);
    }

    // 0x2af13 writes speedX into the animation model separately from the threshold decision.
    public static float springSpeed(float dx, long ms) {
        float speed = ms > 0 && Float.isFinite(dx) ? Math.abs(dx) * 100 / ms : 0;
        return Math.max(100, Math.min(125, speed)) / 5;
    }

    // SceneBoard 0x32aa5f. Analytic spring from zero to one with mass 1.
    public static float horizontal(float t, float initial) {
        if (!Float.isFinite(t) || t <= 0) return 0;
        if (t >= 1) return 1;
        double seconds = t * (HORIZONTAL_MS / 1000d);
        double half = DAMPING / 2d, omega = Math.sqrt(STIFFNESS - half * half);
        double phase = omega * seconds;
        return (float)(1 - Math.exp(-half * seconds)
                * (Math.cos(phase) + (half - initial) / omega * Math.sin(phase)));
    }

    public static boolean expand(float distance, float velocityY) {
        return expand(distance,velocityY,Math.abs(velocityY));
    }

    public static boolean expand(float distance, float velocityY, float speed) {
        return Float.isFinite(distance) && Float.isFinite(velocityY) && Float.isFinite(speed)
                && (distance >= SLOP + SHOW_DISTANCE || distance >= SLOP && velocityY > 0 && speed > FLING_SPEED);
    }

    // SCBStatusBarView 0x1727115 takes the slop out of raw travel *before* dividing by 95.
    public static float progress(float distance) {
        return Float.isFinite(distance) ? Math.max(0, Math.min(1, (distance - SLOP) / SHOW_DISTANCE)) : 0;
    }

    public static float overscroll(float distance) {
        return Float.isFinite(distance) ? Math.max(0, distance - SLOP - SHOW_DISTANCE) : 0;
    }

    public static boolean showsTarget(float distance) {
        return Float.isFinite(distance) && distance - SLOP > SHOW_DISTANCE / 2;
    }

    // Open panel, starting from its opposite status-bar region. 0x32c145 and 0x32b72b.
    public static boolean topSwitch(float distance, float velocityY) {
        return Float.isFinite(distance) && Float.isFinite(velocityY) && distance >= SLOP
                && (distance > TOP_SWITCH ? velocityY >= REVERSE_SPEED : velocityY > FLING_SPEED);
    }

    /** SCBStatusBarView 0x3b7b85. Incremental resistance after full progress, in vp. */
    public static float stretch(float moveY, float delta, float height) {
        if (moveY <= 0 || height <= 0 || !Float.isFinite(moveY + delta + height)) return 0;
        return (float) (Math.exp(FINGER_BEHAVIOR_K * moveY / height) * delta * .3);
    }

    public static Owner direction(float dx, float dy) {
        float x = Math.abs(dx), y = Math.abs(dy);
        if (x == y || Math.max(x, y) < SLOP) return Owner.TRACKING;
        return x > y ? Owner.HORIZONTAL : Owner.VERTICAL;
    }

    /** One owner per pointer stream. A child can never donate a partial drag to a panel. */
    public static final class Drag {
        private Page origin = Page.CLOSED, page = Page.CLOSED;
        private Owner owner = Owner.NONE;
        private float x, y, dx, dy;
        private long started;
        private int id = -1;
        private boolean qs, header;
        private Page zone = Page.CLOSED;
        private float peak;
        public Owner owner() { return owner; }
        public Page page() { return page; }
        public float dx() { return dx; }
        public float dy() { return dy; }
        public long elapsed(long now) { return Math.max(0, now - started); }
        public float peak() { return peak; }
        public boolean tracking() { return id != -1; }

        public void down(Page from, int pointer, float x, float y, long ms, float divider,
                         boolean qsEnabled, boolean child) {
            down(from,pointer,x,y,ms,divider,qsEnabled,child,false);
        }

        public void down(Page from, int pointer, float x, float y, long ms, float divider,
                         boolean qsEnabled, boolean child, boolean header) {
            cancel();
            if (pointer < 0 || !Float.isFinite(x + y + divider)) return;
            this.origin = from;
            this.page = from;
            this.x = x;
            this.y = y;
            this.qs = qsEnabled;
            this.header = header;
            this.zone = start(x,divider,qsEnabled);
            this.id = pointer;
            this.started = ms;
            if (child) {
                owner = Owner.CHILD;
            } else {
                owner = Owner.TRACKING;
                if (from == Page.CLOSED) page = zone;
            }
        }

        public void move(int pointer, float x, float y) {
            if (!tracking() || owner == Owner.CHILD) return;
            if (pointer != id || !Float.isFinite(x) || !Float.isFinite(y)) { cancel(); return; }
            dx = x - this.x;
            dy = y - this.y;
            peak = Math.max(peak, dy);
            if (owner == Owner.TRACKING) {
                owner = direction(dx, dy);
                if (owner == Owner.HORIZONTAL && origin == Page.CLOSED) owner = Owner.CHILD;
            }
        }

        public boolean switchingFromTop() {
            return header && owner == Owner.VERTICAL && dy > 0 && origin != Page.CLOSED && zone != origin;
        }

        public Page up(int pointer, long ms) {
            return up(pointer, ms, 0);
        }

        public Page up(int pointer, long ms, float velocityY) {
            return up(pointer,ms,velocityY,Math.abs(velocityY));
        }

        public Page up(int pointer, long ms, float velocityY, float speed) {
            if (!tracking()) return page;
            if (pointer != id || ms < started) return cancel();
            Page result = origin;
            if (owner == Owner.VERTICAL) {
                if (origin == Page.CLOSED && (header || desktop(true,peak,dy)) && expand(dy, velocityY, speed)) result = page;
                if (switchingFromTop() && topSwitch(dy, velocityY)) result = zone;
                if (origin != Page.CLOSED && expand(-dy, -velocityY)) result = Page.CLOSED;
            } else if (owner == Owner.HORIZONTAL && switchPage(dx, ms - started)) {
                if (dx < 0 && qs) result = Page.CONTROLS;
                if (dx > 0) result = Page.NOTICES;
            }
            return finish(result, Owner.NONE);
        }

        public Page cancel() {
            return finish(tracking() ? origin : page, Owner.CANCELLED);
        }

        private Page finish(Page next, Owner terminal) {
            id = -1;
            started = 0;
            dx = dy = x = y = peak = 0f;
            header = false;
            zone = Page.CLOSED;
            page = origin = next;
            owner = terminal;
            return page;
        }
    }
}
