package io.github.chaosz.harmonysystemui.host;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import io.github.chaosz.harmonysystemui.core.Safety;

/** Persistent crash-loop brake. Called only on our worker, never in a touch or draw path. */
final class BootGuard {
    private final Context context;
    private final SharedPreferences prefs;
    private long startedRevision;

    BootGuard(Context context) {
        this.context = context;
        prefs = context.createDeviceProtectedStorageContext()
                .getSharedPreferences("io.github.chaosz.harmony_guard_v1", Context.MODE_PRIVATE);
    }

    boolean enter(long revision) {
        if (revision == startedRevision && revision > 0) return true;
        Safety.Marker old = new Safety.Marker(prefs.getLong("revision", 0), prefs.getInt("boot", -1),
                prefs.getLong("elapsed", 0), prefs.getInt("starts", 0), prefs.getBoolean("blocked", false));
        int boot = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        Safety.Marker next = Safety.start(old, revision, boot, SystemClock.elapsedRealtime());
        if (old.blocked() && old.revision() == revision) return false;
        if (!prefs.edit().putLong("revision", revision).putInt("boot", boot)
                .putLong("elapsed", next.startedAt()).putInt("starts", next.starts())
                .putBoolean("blocked", next.blocked()).commit()) return false;
        if (next.blocked()) return false;
        startedRevision = revision;
        return true;
    }
}
