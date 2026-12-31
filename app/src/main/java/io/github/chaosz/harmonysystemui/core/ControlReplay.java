package io.github.chaosz.harmonysystemui.core;

import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.Controls.State;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

/**
 * Companion-only synthetic service. It never sends commands. The live adapter observes actual
 * QSTile state instead. A result can update only its own outstanding request and current user.
 */
public final class ControlReplay {
    public enum Response { ACK, DENIED, FAILED }
    public enum Route { PHONE, HEADSET, OFFLINE }
    public enum Session { MUSIC, TALK, NONE }
    public record Request(long id, Key key, boolean wanted) {}
    public record Playback(long id, Session session, MediaRules.Action command) {}
    private final EnumSet<Key> enabled = EnumSet.of(Key.WIFI, Key.BLUETOOTH, Key.DATA,
            Key.ROTATE, Key.RING, Key.LOCATION, Key.BRIGHTNESS, Key.VOLUME);
    private final EnumSet<Key> blocked = EnumSet.noneOf(Key.class);
    private final Map<Key, Request> inflight = new EnumMap<>(Key.class);
    private long id;
    private boolean locked, auto = true, safe, playing;
    private int brightness = 65, volume = 44, wanted = -1;
    private final int[] tracks = {0, 0};
    private final int[] positions = {41, 8};
    private Route route = Route.PHONE;
    private Session session = Session.MUSIC;
    private Playback queued;
    public static final int SAFE = 70;

    public void lock(boolean lock) {
        if (locked != lock) { locked = lock; cancel(); }
    }
    public boolean locked() { return locked; }

    public void policy(Key key, boolean restricted) {
        if (restricted) { blocked.add(key); inflight.remove(key); }
        else blocked.remove(key);
    }

    public static boolean singleAction(Key key) {
        return switch (key) {
            case CAST, SCAN, SCREENSHOT, TIMER, CALCULATOR, MEMO -> true;
            default -> false;
        };
    }

    public State state(Key key) {
        if (key == Key.DEVICE || (key == Key.DATA || key == Key.HOTSPOT) && enabled.contains(Key.AIRPLANE))
            return State.UNAVAILABLE;
        return Controls.state(enabled.contains(key) ? 2 : 1, inflight.containsKey(key),
                blocked.contains(key) || locked);
    }

    public Request begin(Key key) {
        State current = state(key);
        if (key == Key.MEDIA || key == Key.BRIGHTNESS || key == Key.VOLUME
                || current != State.ON && current != State.OFF) return null;
        Request r = new Request(++id, key, current != State.ON);
        inflight.put(key, r);
        return r;
    }

    public boolean finish(Request request, Response response) {
        if (request == null || !inflight.remove(request.key, request)) return false;
        if (response != Response.ACK || locked || blocked.contains(request.key)) return false;
        if (singleAction(request.key)) return true;
        if (request.wanted) enabled.add(request.key);
        else enabled.remove(request.key);
        if (request.key == Key.AIRPLANE && request.wanted) {
            inflight.remove(Key.DATA);
            inflight.remove(Key.HOTSPOT);
            enabled.remove(Key.HOTSPOT);
        }
        if (request.key == Key.BLUETOOTH && !request.wanted && route == Route.HEADSET)
            route(Route.PHONE);
        return true;
    }

    public void cancel() { inflight.clear(); queued = null; wanted = -1; }
    public boolean pending() { return !inflight.isEmpty() || queued != null; }
    public int brightness() { return brightness; }
    public boolean auto() { return auto; }
    public void auto(boolean enabled) { if (!locked) auto = enabled; }
    public void brightness(int value) { if (!locked) brightness = percent(value); }

    public int volume() { return volume; }
    public boolean warning() { return wanted >= 0; }
    public boolean volume(int value) {
        if (locked) return false;
        int target = percent(value);
        if (route == Route.HEADSET && !safe && target > SAFE) {
            wanted = target;
            return false;
        }
        wanted = -1;
        volume = target;
        return true;
    }

    public void confirm(boolean accept) {
        if (accept && !locked && warning() && route == Route.HEADSET) {
            safe = true;
            volume = wanted;
        }
        wanted = -1;
    }

    public Route route() { return route; }
    public boolean route(Route target) {
        if (locked || target == Route.OFFLINE || target == Route.HEADSET && state(Key.BLUETOOTH) != State.ON)
            return false;
        if (target != route) {
            wanted = -1;
            safe = false;
            if (target == Route.HEADSET) volume = Math.min(volume, SAFE);
            route = target;
        }
        return true;
    }

    public Session session() { return session; }
    public void session(Session value) {
        if (locked || session == value) return;
        queued = null;
        session = value;
        playing = false;
    }
    public boolean playing() { return playing; }
    public int track() { return session == Session.NONE ? 0 : tracks[session.ordinal()]; }
    public int progress() { return session == Session.NONE ? 0 : positions[session.ordinal()]; }
    public void progress(int point) {
        if (session != Session.NONE && !locked) positions[session.ordinal()] = percent(point);
    }
    public MediaRules media() {
        boolean active = session != Session.NONE;
        return new MediaRules(false,active,false,playing,active,active,active,active);
    }
    public boolean canTransport(int button) {
        return !locked && queued == null && media().command(button) != MediaRules.Action.IGNORE;
    }
    public Playback requestTransport(int button) {
        if (!canTransport(button)) return null;
        queued = new Playback(++id, session, media().command(button));
        return queued;
    }
    public boolean receive(Playback request, Response response) {
        if (request == null || request != queued || request.session() != session || locked) return false;
        queued = null;
        if (response != Response.ACK) return false;
        switch (request.command()) {
            case PLAY -> playing = true;
            case PAUSE -> playing = false;
            case PREVIOUS, NEXT -> {
                tracks[session.ordinal()] = Math.floorMod(track() + (request.command() == MediaRules.Action.NEXT ? 1 : -1),3);
                progress(0);
            }
            default -> { return false; }
        }
        return true;
    }
    public void transport(int delta) {
        receive(requestTransport(delta),Response.ACK);
    }
    public void tick() {
        if (!playing || locked || queued != null || session == Session.NONE) return;
        if (progress() >= 100) transport(1);
        else progress(progress()+1);
    }
    private static int percent(int value) { return Math.max(0,Math.min(value,100)); }
}
