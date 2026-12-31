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
}
