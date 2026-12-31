package io.github.chaosz.harmonysystemui.host;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import io.github.chaosz.harmonysystemui.core.Compatibility;
import java.io.BufferedInputStream;
import java.io.FileInputStream;
import java.security.MessageDigest;

/** Both the settings app and the injected process validate independently, off the UI thread. */
public final class Target {
    private Target() {}

    public static String currentBuild() {
        return Compatibility.stamp(Build.DISPLAY, Build.VERSION.INCREMENTAL, Build.FINGERPRINT, Build.VERSION.SECURITY_PATCH);
    }

    public static boolean matches(Context context) {
        if (Build.VERSION.SDK_INT != Compatibility.SDK || !Compatibility.MODEL.equals(Build.MODEL)
                || currentBuild().isEmpty()) {
            return false;
        }
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(Compatibility.PACKAGE, 0);
            if (info.applicationInfo == null || info.getLongVersionCode() != Compatibility.VERSION_CODE
                    || !Compatibility.VERSION_NAME.equals(info.versionName)) return false;
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (var input = new BufferedInputStream(new FileInputStream(info.applicationInfo.sourceDir))) {
                byte[] buf = new byte[131072];
                for (int n; (n = input.read(buf)) != -1;) sha.update(buf, 0, n);
            }
            return Compatibility.verified(info.getLongVersionCode(), info.versionName, Compatibility.hex(sha.digest()));
        } catch (Exception unavailable) {
            return false;
        }
    }
}
