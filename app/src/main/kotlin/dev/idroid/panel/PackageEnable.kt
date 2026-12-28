// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import android.app.Activity
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Turning Sileo on means having its bootstrap and its package files first, and neither is in
 * the APK: they are fetched from their projects. The settings page asks for this from its own
 * switch, so the download happens there instead of a page of the old settings.
 */
internal object PackageEnable {

    /** Fetches what Sileo needs; `done` gets null on success, or why it failed. */
    fun download(activity: Activity, home: File, progress: (Int) -> Unit, done: (String?) -> Unit) {
        val fwprep = File(activity.applicationInfo.nativeLibraryDir, "libfwprep.so")
        val agent = "iDroid/" + UpdateCheck.currentVersion(activity)
        Thread({
            var failure: String? = null
            try {
                val shown = intArrayOf(-1)
                PackageDownload.fetch(
                    PackageDownload.items(fwprep),
                    PackageDownload.dir(home),
                    PackageDownload.https(agent),
                    { got, total ->
                        if (total <= 0) return@fetch
                        val percent = (got * 100 / total).toInt()
                        if (percent == shown[0]) return@fetch
                        shown[0] = percent
                        activity.runOnUiThread { progress(percent) }
                    },
                    AtomicBoolean(),
                )
            } catch (e: IOException) {
                failure = e.message ?: e.toString()
            }
            val why = failure
            activity.runOnUiThread { done(why) }
        }, "sileo-download").start()
    }
}