package io.github.chaosz.harmonysystemui.core;

/** Persisted only in the host's private storage. Never counts an ordinary rotation as a crash. */
public final class Safety {
    public static final long HEALTHY_AFTER_MS = 60_000;
    public static final int MAX_STARTS = 2;
    public record Marker(long revision, int boot, long startedAt, int starts, boolean blocked) {
        public static final Marker EMPTY = new Marker(0, -1, 0, 0, false);
    }

    private Safety() {}

    public static Marker start(Marker previous, long revision, int boot, long now) {
        if (revision <= 0) throw new IllegalArgumentException("activation");
        boolean same = previous.revision() == revision;
        if (same && previous.blocked()) return previous;
        boolean consecutive = same && boot == previous.boot() && now >= previous.startedAt()
                && now - previous.startedAt() < HEALTHY_AFTER_MS;
        int count = consecutive ? Math.min(MAX_STARTS + 1, previous.starts() + 1) : 1;
        return new Marker(revision, boot, now, count, count > MAX_STARTS);
    }

    /** Generation check for asynchronous events. Synchronization only on configuration changes. */
    public static final class Session {
        // Publish the generation and permission bits together, including to other display loopers.
        private record State(long generation, Settings settings, boolean visible, boolean owner) {
            boolean allows(Settings.Part part) { return visible && owner && settings.enabled(part); }
        }
        private volatile State state = new State(0, Settings.OFF, true, true);

        public synchronized long reset(Settings next) {
            State old = state;
            state = new State(old.generation + 1, next, old.visible, old.owner);
            return state.generation;
        }

        public synchronized long environment(boolean screenOn, boolean originalUser) {
            state = new State(state.generation + 1, state.settings, screenOn, originalUser);
            return state.generation;
        }

        /** Invalidate actions and leases without changing permissions or waking a hidden session. */
        public synchronized long refresh() {
            return reset(state.settings);
        }

        public synchronized long revoke() {
            return reset(Settings.OFF);
        }

        public long generation() { return state.generation; }
        public boolean same(Settings next) { return state.settings.same(next); }
        public boolean allows(Settings.Part part) { return state.allows(part); }
        public boolean current(long token, Settings.Part part) {
            State s = state;
            return token == s.generation && s.allows(part);
        }
    }
}
