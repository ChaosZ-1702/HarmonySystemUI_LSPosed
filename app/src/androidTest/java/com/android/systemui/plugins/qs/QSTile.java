package com.android.systemui.plugins.qs;

/** Simulated action endpoint, with no Android privileges or hardware dependencies. */
public class QSTile {
    public boolean available=true;
    public String id;
    public int disposed, clicks, longClicks;
    public QSTile(String name) { id=name; }
    public void setTileSpec(String spec) { id=spec; }
    public boolean isAvailable() { return available; }
    public void destroy() { disposed++; }
}
