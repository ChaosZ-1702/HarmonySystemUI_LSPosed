package io.github.chaosz.harmonysystemui.core;

import java.util.ArrayDeque;
import java.util.function.Consumer;

/** Small LIFO rollback for UI changes. Each lease belongs to one View generation. */
public final class Undo implements AutoCloseable {
    private final ArrayDeque<Runnable> stack = new ArrayDeque<>();
    private final Consumer<Throwable> failure;
    private boolean closed;

    public Undo(Consumer<Throwable> onError) { failure = onError; }

    public void add(Runnable action) {
        if (closed) throw new IllegalStateException("closed");
        stack.push(action);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        while (!stack.isEmpty()) {
            try { stack.pop().run(); }
            catch (Throwable e) { failure.accept(e); }
        }
    }
}
