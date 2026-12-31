package io.github.chaosz.harmonysystemui.core;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static io.github.chaosz.harmonysystemui.core.Notices.*;

/**
 * Single-threaded fixture for revision races. It holds no input text or Android objects.
 * The real phone keeps its own collection, executor, undo policy and RemoteInput view.
 */
public final class NoticeReplay {
    public record Operation(long number, Id id, long revision, Action action) {}
    private final Map<Id,Item> entries = new LinkedHashMap<>();
    private final Map<Id,Long> revisions = new HashMap<>();
    private final Map<Id,Operation> running = new HashMap<>();
    private final Map<Id,Item> staged = new LinkedHashMap<>();
    private final Map<Id,EnumSet<Action>> delivered = new HashMap<>();
    private long sequence;
    private int user;
    private boolean locked;
    private Id replying;

    public int user() { return user; }
    public boolean locked() { return locked; }
    public Id replying() { return replying; }
    public int pending() { return staged.size(); }

    public void switchTo(int nextUser, boolean lock) {
        if (nextUser == user && lock == locked) return;
        if (nextUser != user) {
            entries.clear();
            revisions.clear();
            delivered.clear();
        } else {
            // An already sent action may have reached the service before locking.
            for (Operation op : running.values()) delivered(op);
        }
        running.clear();
        staged.clear();
        replying = null;
        user = nextUser;
        locked = lock;
    }

    public void reset() {
        running.clear();
        staged.clear();
        delivered.clear();
        entries.clear();
        revisions.clear();
        replying = null;
    }

    public boolean update(Item next) {
        Id id = next.id();
        if (id.user() != user || next.revision() <= revisions.getOrDefault(id, -1L)) return false;
        var old = entries.put(id, next);
        revisions.put(id, next.revision());
        running.remove(id);
        staged.remove(id);
        delivered.remove(id);
        if (id.equals(replying) && (old == null || old.app() != next.app()
                || old.channel() != next.channel() || !next.permits(Action.REPLY,user,locked)))
            replying = null;
        return true;
    }

    public boolean remove(Id id, long revision) {
        if (id.user() != user || revision < revisions.getOrDefault(id,-1L)) return false;
        revisions.put(id,revision);
        running.remove(id);
        staged.remove(id);
        delivered.remove(id);
        if (id.equals(replying)) replying = null;
        return entries.remove(id) != null;
    }

    public boolean current(Item item) {
        return item != null && entries.get(item.id()) == item && !staged.containsKey(item.id())
                && item.exposure(user, locked) != Exposure.HIDDEN;
    }

    public List<Group> visible() {
        var permitted = new ArrayList<Item>();
        for (var n : entries.values()) if (current(n)) permitted.add(n);
        return groups(permitted);
    }

    public boolean can(Item item, Action action) {
        return current(item) && !running.containsKey(item.id())
                && (!delivered.containsKey(item.id()) || !delivered.get(item.id()).contains(action)) && item.permits(action,user,locked);
    }

    public boolean beginReply(Item item) {
        if (!can(item,Action.REPLY)) return false;
        replying = item.id();
        return true;
    }
    public void cancelReply() { replying = null; }

    public Operation dispatch(Item item, Action action) {
        if (action == Action.CLEAR || !can(item,action)
                || action == Action.REPLY && !item.id().equals(replying)) return null;
        if (action == Action.REPLY) replying = null;
        return issue(item,action);
    }
    private Operation issue(Item item, Action action) {
        Operation op = new Operation(++sequence, item.id(), item.revision(), action);
        running.put(item.id(), op);
        return op;
    }

    private void delivered(Operation op) {
        delivered.computeIfAbsent(op.id, k -> EnumSet.noneOf(Action.class)).add(op.action);
    }

    public boolean receipt(Operation op, boolean accepted) {
        if (op == null || running.get(op.id) != op) return false;
        running.remove(op.id);
        if (!accepted) return true;
        if (op.action == Action.CLEAR) remove(op.id, op.revision);
        else delivered(op);
        return true;
    }

    /** Undo before simulation of submission. Recheck every member, even in a collapsed group. */
    public int stage(List<Item> targets) {
        for (Item item : targets) if (can(item,Action.CLEAR)) {
            if (item.id().equals(replying)) replying = null;
            staged.put(item.id(),item);
        }
        return pending();
    }
    public int stageAll() { return stage(new ArrayList<>(entries.values())); }
    public void undo() { staged.clear(); }

    public List<Operation> commit() {
        var snapshot = new ArrayList<>(staged.values());
        staged.clear();
        var issued = new ArrayList<Operation>();
        for (Item item : snapshot) if (can(item,Action.CLEAR))
            issued.add(issue(item, Action.CLEAR));
        return issued;
    }
}
