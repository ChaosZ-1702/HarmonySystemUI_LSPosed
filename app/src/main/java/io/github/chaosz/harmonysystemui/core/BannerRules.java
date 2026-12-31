package io.github.chaosz.harmonysystemui.core;

/** Distinct phone branches. An upward release hides a banner, never its notification. */
public final class BannerRules {
    private BannerRules() {}

    public static final int LIVE_MS = 5000, INSTANT_DEFAULT_MS = 3500;
    public static final int MORPH_MS = 700, Y_DELAY_MS = 14, REPLACE_MS = 190;
    public static final int REBOUND_K = 80, REBOUND_C = 14, REBOUND_MS = 800;
    public static final int SPRING_K = 200, SPRING_C = 21;

    public static int radius(boolean landscape) { return landscape ? 12 : 18; }

    public static boolean hide(float deltaY, boolean immersive) {
        return Float.isFinite(deltaY) && deltaY < -(immersive ? 10 : 40);
    }

    public static boolean foldLive(float deltaY) {
        // The side card is released at >=25. The heads-up itself only hides past 25.
        return Float.isFinite(deltaY) && deltaY < -25;
    }

    public static float dragLive(float deltaY, float startSpeed) {
        if (!Float.isFinite(deltaY) || !Float.isFinite(startSpeed)) return 0;
        return deltaY * (deltaY >= 0 ? .15f : startSpeed > 300 ? .25f : .5f);
    }

    /** Geometry follows liveviewext's mass-one spring. No input or system timer is owned here. */
    public static float morph(float progress) {
        return spring(progress, MORPH_MS, SPRING_K, SPRING_C);
    }

    public static float rebound(float progress) {
        return spring(progress, REBOUND_MS, REBOUND_K, REBOUND_C);
    }

    private static float spring(float progress, int ms, int stiffness, int damping) {
        if (!Float.isFinite(progress) || progress <= 0) return 0;
        if (progress >= 1) return 1;
        double elapsed = progress * ms / 1000d;
        double decay = damping * .5;
        double frequency = Math.sqrt(stiffness - decay*decay);
        double phase = frequency * elapsed;
        return (float)(1 - Math.exp(-decay*elapsed)
                * (Math.cos(phase) + decay/frequency * Math.sin(phase)));
    }
}
