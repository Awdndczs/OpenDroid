// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-01.

package dev.idroid.panel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import dev.idroid.panel.ui.CustomItem
import dev.idroid.panel.ui.Guide
import dev.idroid.panel.ui.GuideAction
import dev.idroid.panel.ui.GuidePage
import dev.idroid.panel.ui.HeroTile
import dev.idroid.panel.ui.Hue
import dev.idroid.panel.ui.IdroidTheme
import dev.idroid.panel.ui.LocalPalette
import dev.idroid.panel.ui.Mark
import dev.idroid.panel.ui.NoteItem
import dev.idroid.panel.ui.Overlay
import dev.idroid.panel.ui.Ring
import dev.idroid.panel.ui.RowItem
import dev.idroid.panel.ui.Section
import dev.idroid.panel.ui.Signs
import dev.idroid.panel.ui.Stage
import dev.idroid.panel.ui.Stages
import dev.idroid.panel.ui.Text
import dev.idroid.panel.ui.Type

/**
 * The welcome the official app shows the first time it opens, in its own pages: the device drawn
 * above, the systems it can run below. It then hands over to our own pages, which is where the
 * device and the firmware are chosen for this install.
 */
@Composable
internal fun WelcomePage(dark: Boolean, onPick: (Device) -> Unit) {
    val context = LocalContext.current
    var picked by remember { mutableStateOf(KINDS.first()) }
    val overlay = remember { Overlay() }
    val rows = KINDS.map { d ->
        RowItem(
            "${d.system} ${d.version}",
            "${d.name} · " + Setup.bytes(d.downloadTotal()),
            icon = d.tile(), selected = d == picked,
        ) { if (d != picked) picked = d }
    }
    IdroidTheme(dark) {
        Guide(
            GuidePage(
                0,
                context.getString(R.string.welcome_title),
                context.getString(R.string.welcome_choose),
                listOf(Section(rows, footer = context.getString(R.string.welcome_note))),
                GuideAction(context.getString(R.string.welcome_start)) { onPick(picked) },
                picture = { DevicePicture(picked) },
            ),
            context.getString(R.string.back),
            overlay,
        )
    }
}

/**
 * The official firmware page, for one install: the ring while the firmware comes down and while it
 * is unpacked, the two stages under it, and the one thing to do next at the bottom.
 */
@Composable
internal fun DownloadScreen(
    install: Instances.Instance,
    dark: Boolean,
    wait: Wait,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onUnpack: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val overlay = remember { Overlay() }
    val fraction = if (wait.whole > 0) (wait.done.toFloat() / wait.whole).coerceIn(0f, 1f) else 0f
    val percent = (fraction * 100).toInt()
    val started = wait.downloaded || wait.installing || wait.ready
    val stages = listOf(
        Stage(
            context.getString(R.string.firmware_download),
            when {
                started -> Stage.At.DONE
                wait.running -> Stage.At.NOW
                else -> Stage.At.LATER
            },
        ),
        Stage(
            context.getString(R.string.notification_title_install),
            when {
                wait.ready -> Stage.At.DONE
                wait.installing -> Stage.At.NOW
                else -> Stage.At.LATER
            },
        ),
    )
    val trouble = wait.detail.takeIf { wait.tone > 0 }?.let {
        NoteItem(it, mark = if (wait.tone == 2) Mark.FAILED else Mark.WARNING)
    }
    val action = when {
        wait.installing -> null
        wait.downloaded -> GuideAction(context.getString(R.string.install_start)) { onUnpack() }
        wait.running -> GuideAction(context.getString(R.string.firmware_pause), quiet = true) { onPause() }
        else -> GuideAction(context.getString(R.string.firmware_download)) { onStart() }
    }
    IdroidTheme(dark) {
        Guide(
            GuidePage(
                0,
                context.getString(
                    if (wait.installing) R.string.notification_title_install else R.string.firmware_title,
                ),
                when {
                    wait.installing -> wait.step.ifEmpty { context.getString(R.string.notification_title_install) } +
                            " · $percent%"
                    wait.whole > 0 -> context.getString(
                        R.string.firmware_progress, Setup.bytes(wait.done), Setup.bytes(wait.whole),
                    )
                    else -> installSystem(install)
                },
                listOfNotNull(
                    trouble?.let { Section(listOf(it)) },
                    Section(listOf(CustomItem("") { Stages(stages) })),
                ),
                action,
                note = context.getString(R.string.install_leave).takeIf { wait.running || wait.installing },
                onBack = onBack,
                picture = {
                    if (started) {
                        Ring(fraction) {
                            Text("$percent%", style = Type.largeTitle.copy(fontSize = 46.sp, lineHeight = 54.sp))
                            Text(
                                Setup.bytes(wait.done) + " / " + Setup.bytes(wait.whole),
                                style = Type.footnote, color = LocalPalette.current.secondary,
                            )
                        }
                    } else HeroTile(Signs.Download, Hue.Blue)
                },
            ),
            context.getString(R.string.back),
            overlay,
        )
    }
}
