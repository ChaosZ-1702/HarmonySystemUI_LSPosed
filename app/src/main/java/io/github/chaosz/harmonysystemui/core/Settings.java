package io.github.chaosz.harmonysystemui.core;

import java.util.EnumSet;
import java.util.Map;

/** The only data shared across processes. No identifiers, events or text. */
public final class Settings {
    public static final String GROUP = "harmony_ui_v1";
    public static final String BUILD = "build";
    public static final String MASTER = "enabled";
    public static final String REVISION = "activation";
    public static final Settings OFF = new Settings(false, 0, EnumSet.noneOf(Part.class));

    public enum Part {
        STATUS("status"), PULL("pull"), CONTROL("control"), NOTICE("notice");
        public final String key;
        Part(String key) { this.key = key; }
    }

    public final boolean master;
    public final long revision;
    private final EnumSet<Part> parts;

    private Settings(boolean master, long revision, EnumSet<Part> parts) {
        this.master = master;
        this.revision = revision;
        this.parts = parts;
    }

    public static Settings read(Map<String, ?> prefs) {
        Object stamp = prefs.get(REVISION);
        if (!Boolean.TRUE.equals(prefs.get(MASTER)) || !(stamp instanceof Long rev) || rev <= 0) {
            return OFF;
        }
        EnumSet<Part> set = EnumSet.noneOf(Part.class);
        for (Part p : Part.values()) {
            if (Boolean.TRUE.equals(prefs.get(p.key))) set.add(p);
        }
        return new Settings(true, rev, set);
    }

    public static Settings forBuild(Map<String, ?> prefs, String current) {
        return current != null && current.length() == 64 && current.equals(prefs.get(BUILD)) ? read(prefs) : OFF;
    }

    public boolean enabled(Part p) { return master && parts.contains(p); }
    public boolean active() { return master && !parts.isEmpty(); }
    boolean same(Settings other) {
        return master == other.master && revision == other.revision && parts.equals(other.parts);
    }
}
