// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.content.Context;

/**
 * The firmware download connection count as the Settings and the guide's download step
 * show it: one preference, one name for each count.
 */
final class FirmwareConnectionChooser {
    /** Set once the stored count has been taken from the old default to this build's. */
    private static final String MIGRATED = "firmware-connections-migrated";

    private FirmwareConnectionChooser() { }

    static int get(Context c) {
        android.content.SharedPreferences prefs = c.getSharedPreferences("panel", Context.MODE_PRIVATE);
        int count = FirmwareConnections.sanitize(
                prefs.getInt(FirmwareConnections.KEY, FirmwareConnections.DEFAULT));
        // Six was what the app downloaded with before this build: a stored six is that old
        // default, not a choice, and is taken to the default there is now. Once only, so a six
        // chosen here afterwards stays six.
        if (count == 6 && !prefs.getBoolean(MIGRATED, false)) {
            count = FirmwareConnections.DEFAULT;
            prefs.edit().putInt(FirmwareConnections.KEY, count).putBoolean(MIGRATED, true).apply();
        }
        return count;
    }

    static String label(Context c, int count) {
        count = FirmwareConnections.sanitize(count);
        return count == 1 ? c.getString(R.string.settings_download_connections_one)
                : c.getString(R.string.settings_download_connections_many, count);
    }
}
