package io.github.chaosz.harmonysystemui.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.Pattern;

/** The UI is specific to the verified phone build. Unknown versions keep all stock behavior. */
public final class Compatibility {
    public static final String PACKAGE = "com.android.systemui";
    public static final String MODEL = "PTP-AN10";
    public static final int SDK = 37;
    public static final String VERSION_NAME = "17.0.0.1";
    public static final long VERSION_CODE = 1700000001L;
    public static final String APK_SHA256 = "9f235925af40bd5024e40cf2cdd29db82334fb8002e76a3b9c603e4e9c4fdbf4";

    public static final String RELEASE = "11.0.0.125(C00E125R102P1)";
    public static final String BUILD_CODE = "11DLDLD125C00E125";
    private static final Pattern HONOR_RELEASE = Pattern.compile(
            "(?<![0-9.])[0-9]+[.][0-9]+[.][0-9]+[.][0-9]+[(]C[0-9A-Z]+[)]");
    private static final Pattern HONOR_CODE = Pattern.compile("(?<![A-Za-z0-9])[0-9]+DLDLD[0-9]+C[0-9]+E[0-9]+(?![A-Za-z0-9])");

    private Compatibility() {}

    /** These are two different representations in the snapshot reports. Never guess a build by prefix. */
    public static boolean release(String display, String incremental, String fingerprint) {
        boolean known = false;
        for (String value : new String[]{display, incremental, fingerprint}) {
            if (value == null) continue;
            var release = HONOR_RELEASE.matcher(value);
            while (release.find()) {
                if (!RELEASE.equals(release.group())) return false;
                known = true;
            }
            var code = HONOR_CODE.matcher(value);
            while (code.find()) {
                if (!BUILD_CODE.equals(code.group())) return false;
                known = true;
            }
        }
        return known;
    }

    /** Bind opt-in to this OS version. Uses public build metadata, never device or personal IDs. */
    public static String stamp(String display, String incremental, String fingerprint, String patch) {
        if (!release(display, incremental, fingerprint) || fingerprint == null || fingerprint.isBlank()
                || "unknown".equalsIgnoreCase(fingerprint)) return "";
        try {
            String data = display + "\n" + incremental + "\n" + fingerprint + "\n" + patch + "\n" + APK_SHA256;
            return hex(MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) { return ""; }
    }

    public static String hex(byte[] digest) {
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            hex.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        }
        return hex.toString();
    }

    public static boolean target(String pkg, String proc, boolean first, int sdk, String model) {
        return first && PACKAGE.equals(pkg) && PACKAGE.equals(proc) && sdk == SDK && MODEL.equals(model);
    }

    public static boolean verified(long code, String version, String hash) {
        return code == VERSION_CODE && VERSION_NAME.equals(version) && APK_SHA256.equals(hash);
    }
}
