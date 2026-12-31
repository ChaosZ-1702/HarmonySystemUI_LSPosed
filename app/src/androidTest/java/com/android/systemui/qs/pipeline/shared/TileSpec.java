package com.android.systemui.qs.pipeline.shared;

public class TileSpec {
    private final String spec;
    public TileSpec(String value) { spec=value; }
    public String baseKey() { return spec.split("#_#")[0]; }
    public int size() { return spec.contains("#_#") ? Integer.parseInt(spec.split("#_#")[1]) : 0; }
    public static final class Companion {
        public static TileSpec create(String spec) { return new TileSpec(spec); }
    }
}
