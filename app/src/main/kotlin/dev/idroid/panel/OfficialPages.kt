// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-01.

package dev.idroid.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.idroid.panel.ui.Guide
import dev.idroid.panel.ui.GuideAction
import dev.idroid.panel.ui.GuidePage
import dev.idroid.panel.ui.IdroidTheme
import dev.idroid.panel.ui.Overlay
import dev.idroid.panel.ui.RowItem
import dev.idroid.panel.ui.Section
import dev.idroid.panel.ui.Sign
import dev.idroid.panel.ui.Signs
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
 * The firmware page, laid out as the official one: the ring at the top, the three parts of the
 * wait in the middle, and the one thing to do next at the bottom. The card of the three, the
 * button and the way back are the home's own glass, as everything else of the home is.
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
    val fraction = if (wait.whole > 0) (wait.done.toFloat() / wait.whole).coerceIn(0f, 1f) else 0f
    val percent = (fraction * 100).roundToInt()
    val started = wait.downloaded || wait.installing || wait.ready
    // What the wait is at now, of its three parts: the firmware, its unpacking, and the volumes.
    val downloads = if (started) At.DONE else if (wait.running) At.NOW else At.LATER
    val unpacks = when {
        wait.ready -> At.DONE
        wait.installing && wait.installStep < 0 -> At.NOW
        wait.installing -> At.DONE
        else -> At.LATER
    }
    val volumes = when {
        wait.ready -> At.DONE
        wait.installing && wait.installStep >= 0 -> At.NOW
        else -> At.LATER
    }
    val shape = remember { RoundedCornerShape(22.dp) }
    val capsule = remember { RoundedCornerShape(27.dp) }
    val ink = MiuixTheme.colorScheme.onBackground
    val second = MiuixTheme.colorScheme.onBackgroundVariant
    val tint = MiuixTheme.colorScheme.primary
    val metered = wait.metered && !started
    val note = when {
        wait.running || wait.installing -> context.getString(R.string.install_leave)
        metered -> context.getString(R.string.firmware_metered, Setup.bytes(wait.whole))
        else -> null
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 6.dp)) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).glassCard(CircleShape).clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        MiuixIcons.Basic.ArrowRight,
                        contentDescription = context.getString(R.string.back),
                        modifier = Modifier.size(18.dp).rotate(180f),
                        tint = ink,
                    )
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier.size(196.dp).drawBehind {
                        val line = 14.dp.toPx()
                        val at = Offset(line / 2, line / 2)
                        val around = Size(size.width - line, size.height - line)
                        drawArc(second.copy(alpha = 0.18f), 0f, 360f, false, at, around, style = Stroke(line))
                        if (fraction > 0f) drawArc(
                            tint, -90f, 360f * fraction, false, at, around,
                            style = Stroke(line, cap = StrokeCap.Round),
                        )
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$percent%", style = MiuixTheme.textStyles.title1, color = ink)
                        // What is left of the firmware while it comes down; its size says nothing
                        // once the volumes are being laid down.
                        if (!wait.installing) Text(
                            Setup.bytes(wait.done) + " / " + Setup.bytes(wait.whole),
                            style = MiuixTheme.textStyles.footnote1, color = second,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    context.getString(R.string.firmware_title),
                    style = MiuixTheme.textStyles.title2,
                    color = ink,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        wait.installing -> wait.step.ifEmpty {
                            context.getString(R.string.notification_title_install)
                        } + " · $percent%"
                        wait.whole > 0 -> context.getString(
                            R.string.firmware_progress, Setup.bytes(wait.done), Setup.bytes(wait.whole),
                        )
                        else -> installSystem(install)
                    },
                    style = MiuixTheme.textStyles.body2,
                    color = second,
                    textAlign = TextAlign.Center,
                )
                if (wait.detail.isNotEmpty() && wait.tone > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        wait.detail,
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (wait.tone == 1) Color(0xFFF5A623) else Color(0xFFFF453A),
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(22.dp))
                Column(
                    Modifier.fillMaxWidth().clip(shape).glassCard(shape)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    StageRow(downloads, context.getString(R.string.firmware_download))
                    StageRow(unpacks, context.getString(R.string.stage_unpack))
                    StageRow(volumes, context.getString(R.string.install_data))
                }
                Spacer(Modifier.height(15.dp))
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            note?.let {
                Text(
                    it,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (metered) Color(0xFFF5A623) else second,
                    textAlign = TextAlign.Center,
                )
            }
            if (!wait.installing) {
                val label = when {
                    wait.downloaded -> context.getString(R.string.install_start)
                    wait.running -> context.getString(R.string.firmware_pause)
                    wait.have > 0 -> context.getString(R.string.firmware_resume)
                    else -> context.getString(R.string.firmware_download)
                }
                val quiet = wait.running
                Box(
                    Modifier.fillMaxWidth().height(54.dp).clip(capsule).glassCard(capsule)
                        .clickable { if (quiet) onPause() else if (wait.downloaded) onUnpack() else onStart() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MiuixTheme.textStyles.body1,
                        color = if (quiet) ink else tint,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** How far one of the three parts of the wait is. */
private enum class At { DONE, NOW, LATER }

@Composable
private fun StageRow(at: At, label: String) {
    val tint = MiuixTheme.colorScheme.primary
    val second = MiuixTheme.colorScheme.onBackgroundVariant
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            when (at) {
                At.DONE -> Sign(Signs.Check, 20.dp, tint)
                At.NOW -> {
                    Box(Modifier.size(20.dp).border(2.dp, tint, CircleShape))
                    Box(Modifier.size(8.dp).background(tint, CircleShape))
                }
                At.LATER -> Box(Modifier.size(18.dp).border(1.5.dp, second.copy(alpha = 0.4f), CircleShape))
            }
        }
        Text(
            label,
            style = if (at == At.LATER) MiuixTheme.textStyles.body2 else MiuixTheme.textStyles.body1,
            color = if (at == At.LATER) second else MiuixTheme.colorScheme.onBackground,
        )
    }
}
