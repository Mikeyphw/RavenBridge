package io.github.mikeyphw.ravenbridge;

import android.content.pm.ApplicationInfo;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Exact single-APK IG459 review; splits and modified APKs fail closed. Run off the UI thread. */
public final class ReviewedInstagram {
    public static final String SHA256 = "373badf9a5c4c21968778a233ba590c5e2d240389c97c56de0ae563bc9c44846";
    public static final long SIZE = 258786583L;
    private ReviewedInstagram() { }
    public static boolean matches(ApplicationInfo info) {
        if (info == null || !ChatRequest.TARGET.equals(info.packageName) || !info.enabled || info.sourceDir == null
                || (info.splitSourceDirs != null && info.splitSourceDirs.length != 0)) return false;
        File file = new File(info.sourceDir);
        long modified = file.lastModified();
        if (!file.isFile() || file.length() != SIZE) return false;
        try (FileInputStream input = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536]; long total = 0;
            for (int n; (n = input.read(buf)) != -1;) {
                if (Thread.currentThread().isInterrupted() || (total += n) > SIZE) return false;
                digest.update(buf, 0, n);
            }
            StringBuilder hex = new StringBuilder(64);
            for (byte value : digest.digest()) { hex.append(Character.forDigit((value >> 4) & 15, 16)); hex.append(Character.forDigit(value & 15, 16)); }
            return total == SIZE && file.length() == SIZE && file.lastModified() == modified && SHA256.contentEquals(hex);
        } catch (IOException | NoSuchAlgorithmException | RuntimeException e) { return false; }
    }
}
