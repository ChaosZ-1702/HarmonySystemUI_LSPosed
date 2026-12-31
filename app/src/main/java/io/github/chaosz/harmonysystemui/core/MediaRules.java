package io.github.chaosz.harmonysystemui.core;

/**
 * Phone MediaCardComponent. This maps the source's common three controls in the companion.
 * SystemUI keeps its own command set, active session, call handling and unlock policy.
 */
public record MediaRules(boolean inCall, boolean hasMedia, boolean canColdStart, boolean playing,
                         boolean play, boolean pause, boolean previous, boolean next) {
    public enum Action { IGNORE, PREVIOUS, NEXT, START_DEFAULT, PLAY, PAUSE }

    public boolean showPlayButton() { return hasMedia ? play && pause : canColdStart; }
    public boolean showPauseIcon() { return playing && !inCall; }

    public Action command(int button) {
        if (inCall) return Action.IGNORE;
        if (button < 0) return previous ? Action.PREVIOUS : Action.IGNORE;
        if (button > 0) return next ? Action.NEXT : Action.IGNORE;
        if (!showPlayButton()) return Action.IGNORE;
        if (!hasMedia) return Action.START_DEFAULT;
        return playing ? Action.PAUSE : Action.PLAY;
    }
}
