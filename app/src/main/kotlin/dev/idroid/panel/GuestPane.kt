// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import android.app.Activity
import android.os.Handler
import android.os.Looper

/**
 * A system's screen, drawn by the home's own window instead of an activity of its own: the same
 * PanelView, the same link, the boot on a thread of its own. One pane per boot, and the home
 * keeps it when the player goes back to the devices, so coming back does not start a second
 * system and does not stop the one that runs.
 */
internal class GuestPane(internal val activity: Activity, val installId: String) {

    enum class Phase { STARTING, RUNNING, SETUP, NO_FIRMWARE, FAILED, ENDED }

    val panel = PanelView(activity)
    private val gamepad = Gamepad(Handler(Looper.getMainLooper()))
    private val link = PanelLink(panel, activity, gamepad)
    private var sound: AudioLink? = null
    private var asked = false

    /** Told on the main thread. */
    var onPhase: ((Phase) -> Unit)? = null

    /** iOS asked for a restart: this pane's link is spent, the home makes a new one. */
    var onRestart: (() -> Unit)? = null

    private val end = object : Kernel.EndListener {
        override fun asksFirst(): Boolean = false

        override fun onEnd(restart: Boolean) {
            if (restart) {
                up = null
                activity.runOnUiThread { onRestart?.invoke() }
            } else {
                up = null
                report(Phase.ENDED)
            }
        }

        override fun onFailure(ran: Boolean, phantom: Boolean, why: String?) {
            up = null
            report(Phase.ENDED)
        }
    }

    init {
        panel.setLink(link)
        Kernel.onEnd = end
    }

    /** Boots this install's system unless this very system is already the one running. */
    fun start() {
        if (asked) return
        asked = true
        val app = activity.applicationContext
        Thread({
            // Another install's system, or one this pane did not start: it ends first, because
            // two of them do not run at once and its root is not this one. Picking the install
            // that is already the one here boots over it: boot reattaches to a system that runs.
            val before = up ?: Instances.active(app)?.id
            if (before != null && before != installId) Kernel.restart(app)
            up = installId
            Instances.activate(app, installId)
            if (Setup.needed(app)) {
                report(Phase.SETUP)
                return@Thread
            }
            val state = Kernel.boot(app)
            if (state == Kernel.State.NO_FIRMWARE) {
                report(Phase.NO_FIRMWARE)
                return@Thread
            }
            if (state != Kernel.State.RUNNING) {
                BackgroundService.stop()
                report(Phase.FAILED)
                return@Thread
            }
            BackgroundService.start(app)
            panel.clearFailure(true)
            panel.observe(link, Kernel.stats, true)
            link.start(PanelLink.socketPath(app))
            sound = AudioLink().also { it.start(app, AudioLink.socketPath(app)) }
            report(Phase.RUNNING)
        }, "guest-boot").start()
    }

    private fun report(phase: Phase) {
        activity.runOnUiThread { onPhase?.invoke(phase) }
    }

    companion object {
        /** The install whose system is up (or starting) here, or null when none is. */
        @Volatile
        var up: String? = null

        private var kept: GuestPane? = null

        /**
         * The pane for that install: the one already made while it is the same window, so going
         * back to the devices and opening the same one again does not make a second screen.
         */
        fun of(activity: Activity, installId: String, fresh: Boolean = false): GuestPane {
            val here = kept
            if (!fresh && here != null && here.installId == installId && here.activity === activity) return here
            return GuestPane(activity, installId).also { kept = it }
        }
    }
}