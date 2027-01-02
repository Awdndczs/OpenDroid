// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * How the app opens. By default the home is the first screen and a system is opened from it; with
 * {@link #openLast} set, the system that was open last time opens by itself, and the home is what
 * Back returns to.
 */
final class LaunchPrefs {
    private static final String PREFS = "panel";
    private static final String OPEN_LAST = "open-last";
    /** The welcome was shown once. After that a home with nothing on it stays the home. */
    private static final String WELCOME = "welcome-shown";

    private LaunchPrefs() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean openLast(Context c) {
        return prefs(c).getBoolean(OPEN_LAST, false);
    }

    static void setOpenLast(Context c, boolean on) {
        prefs(c).edit().putBoolean(OPEN_LAST, on).apply();
    }

    /**
     * Whether the guide's welcome has been seen. It is the first screen of a first run, not a
     * place the app returns to when the last system is deleted: an empty home is that home.
     */
    static boolean welcomeShown(Context c) {
        return prefs(c).getBoolean(WELCOME, false);
    }

    static void setWelcomeShown(Context c) {
        prefs(c).edit().putBoolean(WELCOME, true).apply();
    }
}
