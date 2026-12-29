// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel;

import android.content.Context;
import android.os.Build;
import android.text.TextUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * The text the settings' pages show: what this device and app are (for the log and the share
 * request), and a licence read back into paragraphs. It used to live in the settings activity;
 * that screen is gone, this is not.
 */
final class SettingsText {
    private SettingsText() {}

    /** What a bug report should say about the device before anything else. */
    static String device(Context c) {
        StringBuilder s = new StringBuilder();
        s.append("- iDroid: ").append(UpdateCheck.currentVersion(c)).append('\n');
        try (BufferedReader in = new BufferedReader(new InputStreamReader(c.getAssets().open("revision.txt"), "UTF-8"))) {
            String revision = in.readLine();
            if (!TextUtils.isEmpty(revision)) s.append("- APK source revision: ").append(revision).append('\n');
        } catch (IOException ignored) {
            // Source archives can be built without Git history.
        }
        s.append("- Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" (").append(Build.DEVICE).append(")\n");
        if (Build.VERSION.SDK_INT >= 31) {
            s.append("- SoC: ").append(Build.SOC_MANUFACTURER).append(' ').append(Build.SOC_MODEL).append('\n');
        } else {
            s.append("- Hardware: ").append(Build.HARDWARE).append('\n');
        }
        s.append("- Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        s.append("- ROM: ").append(Build.DISPLAY).append('\n');
        s.append("- Kernel: ").append(Setup.kernelRelease()).append('\n');
        s.append("- Memory: ").append(Setup.bytes(Setup.totalMemory(c))).append('\n');
        Setup.CpuCheck cpu = Setup.checkCpu();
        String missing = cpu.missingRequired;
        s.append("- CPU: ").append(missing == null ? "ok" : missing.isEmpty() ? "not arm64" : "missing " + missing)
                .append(cpu.emulated == null ? "" : ", in software: " + cpu.emulated).append('\n');
        s.append("- Setup: ").append(Setup.needed(c) ? "not done" : "done")
                .append(", firmware ").append(Kernel.hasFirmware(c) ? "installed" : "not installed").append('\n');
        if (Build.VERSION.SDK_INT >= 31) {
            s.append("- Child process limit: ").append(Setup.phantomSummary(c)).append('\n');
        }
        return s.toString();
    }

    /** A hard-wrapped licence read as flowing paragraphs, keeping its headings and lists. */
    static String reflow(String text) {
        StringBuilder out = new StringBuilder();
        String before = "";
        for (String line : text.replace("\r\n", "\n").split("\n", -1)) {
            boolean joins = !before.trim().isEmpty() && !line.trim().isEmpty() && !line.startsWith(" ")
                    && !line.startsWith("\t") && !line.startsWith("==") && !before.startsWith("==");
            if (joins) out.append(' ').append(line.trim());
            else out.append(out.length() > 0 ? "\n" : "").append(line.trim());
            before = line;
        }
        return out.toString();
    }
}