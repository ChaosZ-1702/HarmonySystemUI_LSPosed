import io.github.chaosz.harmonysystemui.core.*;
import java.util.*;

public final class LifecycleTest extends Checks {
    public static void main(String[] args) {
        String pkg = Compatibility.PACKAGE, model = Compatibility.MODEL;
        yes(Compatibility.target(pkg, pkg, true, 37, model));
        yes(!Compatibility.target(pkg, pkg + ":sub", true, 37, model));
        yes(!Compatibility.target("android", pkg, true, 37, model));
        yes(!Compatibility.target(pkg, pkg, false, 37, model));
        yes(!Compatibility.target(pkg, pkg, true, 36, model));
        yes(!Compatibility.target(pkg, pkg, true, 37, "sdk_gphone_x86_64"));
        yes(Compatibility.verified(1700000001L, "17.0.0.1", Compatibility.APK_SHA256));
        yes(!Compatibility.verified(1700000001L, "17.0.0.1", "unknown"));
        yes(!Compatibility.verified(1700000002L, "17.0.0.1", Compatibility.APK_SHA256));
        yes(!Compatibility.verified(1700000001L, "17.0.0.2", Compatibility.APK_SHA256));
        String display = "PTP-AN10 11.0.0.125(C00E125R102P1)";
        String inc = "11DLDLD125C00E125";
        yes(Compatibility.release(display, null, "a"));
        yes(Compatibility.release("", inc, "a"));
        yes(Compatibility.release("abc", null, "x/" + inc + ":user/release-keys"));
        yes(!Compatibility.release(null, null, null));
        yes(!Compatibility.release("11.0.0.125", null, "unknown"));
        yes(!Compatibility.release("11.0.0.125(C00E125R102P2)", inc, "x"));
        yes(!Compatibility.release(display, inc + "0", "x"));
        yes(!Compatibility.release("111.0.0.125(C00E125R102P1)", "", "x"));
        yes(!Compatibility.release("", "1" + inc, "x"));
        yes(!Compatibility.release("", inc + "fake", "x"));
        String oldStamp = Compatibility.stamp(display, inc, "v1", "patch");
        eq(64,oldStamp.length());
        eq("",Compatibility.stamp(display, inc, "unknown", ""));
        var saved = Map.of(Settings.MASTER,true, Settings.REVISION,52L, Settings.Part.PULL.key,true,
                Settings.BUILD,oldStamp);
        yes(Settings.forBuild(saved,oldStamp).active());
        for (String changed : new String[]{null, "", oldStamp+"0", Compatibility.stamp(display,inc,"v2","patch"),
                Compatibility.stamp(display,inc,"v1","new"), Compatibility.stamp("",null,"v1","patch")}) {
            yes(!Settings.forBuild(saved,changed).master);
        }
        yes(!Settings.forBuild(Map.of(Settings.MASTER,true,Settings.REVISION,52L),oldStamp).master);
        var marker = Safety.Marker.EMPTY;
        marker = Safety.start(marker, 1, 12, 2000);
        yes(!marker.blocked());
        marker = Safety.start(marker, 1, 12, 5000);
        yes(!marker.blocked());
        var blocked = Safety.start(marker, 1, 12, 9500);
        yes(blocked.blocked());
        yes(Safety.start(blocked, 1, 13, 500000).blocked());
        yes(!Safety.start(blocked, 2, 13, 500000).blocked());
        eq(1, Safety.start(marker, 1, 12, 65000).starts());
        eq(1, Safety.start(marker, 1, 13, 100).starts());
        eq(1, Safety.start(marker, 1, 12, 20).starts());

        var status = Settings.Part.STATUS;
        var cfg = Map.of(Settings.MASTER, true, Settings.REVISION, 5L, status.key, true);
        var session = new Safety.Session();
        yes(!session.allows(status));
        yes(!Settings.read(Map.of(Settings.MASTER, true, status.key, true)).active());
        yes(!Settings.read(Map.of(Settings.MASTER, true, Settings.REVISION, 5L)).active());
        long first = session.reset(Settings.read(cfg));
        yes(session.current(first, status));
        yes(!session.allows(Settings.Part.CONTROL));
        session.environment(false, true);
        session.refresh();
        yes(!session.allows(status));
        yes(!session.current(first, status));
        session.environment(true, false);
        session.refresh();
        yes(!session.allows(status));
        long now = session.environment(true, true);
        yes(session.current(now, status));
        long refreshed = session.refresh();
        yes(!session.current(now, status));
        yes(session.current(refreshed, status));
        yes(!session.current(first, status));
        session.revoke();
        yes(!session.current(session.refresh(), status));
        yes(!session.current(now, status));
        for (int mask = 0; mask < 16; mask++) {
            Map<String, Object> prefs = new HashMap<>();
            prefs.put(Settings.REVISION, 42L);
            prefs.put(Settings.MASTER, true);
            for (var p : Settings.Part.values()) prefs.put(p.key, (mask & 1 << p.ordinal()) != 0);
            session.reset(Settings.read(prefs));
            for (var p : Settings.Part.values()) eq(prefs.get(p.key), session.allows(p));
            prefs.put(Settings.MASTER, false);
            session.reset(Settings.read(prefs));
            for (var p : Settings.Part.values()) yes(!session.allows(p));
        }
        List<String> trace = new ArrayList<>();
        var undo = new Undo(e -> trace.add("error"));
        undo.add(() -> trace.add("restore"));
        undo.add(() -> { throw new RuntimeException("simulated"); });
        undo.add(() -> trace.add("detach"));
        undo.close();
        undo.close();
        eq(List.of("detach","error","restore"), trace);
        done("P1 lifecycle, crash guard, scope and rollback");
    }
}
