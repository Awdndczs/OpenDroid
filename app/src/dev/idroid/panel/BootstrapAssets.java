package dev.idroid.panel;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * The Procursus rootless bootstrap and Irisin this build carries, put where PackageBootstrap reads
 * them: {@code package-download}, the directory PackageDownload would have fetched them into.
 *
 * <p>They are in the APK — one package of about 26 MB — so that a system can be set up offline.
 * The guest could not reach GitHub at all (NSURLErrorDomain -1001 on an SE3), and the phone at the
 * other end of a cable is not always where the download can happen either. They are the same files,
 * with the sizes and SHA-256 that {@code fwprep bootstrap list} names.
 */
final class BootstrapAssets {

    private static final String TAG = "BootstrapAssets";

    /** Where they sit in the APK; PackageBootstrap's inputs keep these names. */
    static final String PREFIX = "assets/bootstrap/";

    static final String[] FILES = {
        "bootstrap-iphoneos-arm64.tar.zst",
        "wiki.qaq.irisin_5.2.2_iphoneos-arm64.deb",
    };

    private BootstrapAssets() {}

    /**
     * Copies what the APK carries into {@code dir}, replacing anything there: the two files and
     * the marker that says they are whole. Returns null when they are all in place, or what went
     * wrong — a disk that is full says so, and the panel shows it rather than "cannot write".
     */
    static String stage(Context c, File dir) {
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            return "cannot create " + dir;
        }
        byte[] buf = new byte[65536];
        for (String name : FILES) {
            File to = new File(dir, name);
            File part = new File(dir, name + ".part");
            try (InputStream in = c.getAssets().open(PREFIX + name);
                 OutputStream out = new java.io.FileOutputStream(part)) {
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            } catch (IOException e) {
                Log.w(TAG, "cannot stage " + name, e);
                return name + ": " + e.getMessage();
            }
            if (!to.delete() && to.exists()) return "cannot replace " + name;
            if (!part.renameTo(to)) return "cannot put " + name + " in place";
        }
        File ready = new File(dir, "ready");
        if (!ready.exists()) {
            try {
                if (!ready.createNewFile()) return "cannot mark the downloads ready";
            } catch (IOException e) {
                return "cannot mark the downloads ready: " + e.getMessage();
            }
        }
        return null;
    }

    /** Whether the app carries them at all — a build without the assets makes no claim to. */
    static boolean present(Context c) {
        for (String name : FILES) {
            try (InputStream in = c.getAssets().open(PREFIX + name)) {
                if (in.read() < 0) return false;
            } catch (IOException e) {
                return false;
            }
        }
        return true;
    }
}
