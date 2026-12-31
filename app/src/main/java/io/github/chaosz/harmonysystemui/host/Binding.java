package io.github.chaosz.harmonysystemui.host;

/** A surface is owned by its original View thread throughout its lifetime. */
interface Binding extends AutoCloseable {
    /** Called only for a visible view, on an already scheduled frame. Must not drive a frame loop. */
    void update();
    /** Release all temporary changes immediately, including on partial construction. */
    @Override void close();
}
