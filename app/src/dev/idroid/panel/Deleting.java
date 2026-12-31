// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel;

import android.content.Context;

/**
 * The deleted system's files, being freed. Kernel.deleteSystem moves them aside under
 * files/deleting; this empties that in the background and says so while it does, so the pages
 * that show the room a deletion gives back (the setup guide, the home) can wait for it.
 */
final class Deleting {
    /** True while files/deleting is being emptied. */
    static volatile boolean ongoing;

    private Deleting() {}

    /** Empties what a deletion left, including one the app was ended in the middle of. */
    static void resume(Context c) {
        if (ongoing || !Kernel.trash(c).exists()) return;
        ongoing = true;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                Kernel.finishDeleting(app);
            } finally {
                ongoing = false;
            }
        }, "deleting").start();
    }
}
