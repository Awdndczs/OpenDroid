// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.Display
import android.util.DisplayMetrics
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The Mac device's own page of the settings: the desktop it shows on a computer, the checks that
 * say whether this phone can do it, and the command the computer runs. It was the last page of
 * the old settings that still opened a second screen of its own; here it is a page like the rest.
 */
@Composable
internal fun MacPage(context: Context, sheets: Sheets, changed: () -> Unit) {
    val app = context.applicationContext
    val cfg = remember { MacDesktopPrefs.load(context) }
    val metrics = remember { Device.macTargetDisplayMetrics(context) }
    val external = remember { ExternalDisplay.pickDisplay(context) }
    val codecs = remember(cfg.mode) {
        if (cfg.mode.usesScrcpy()) MacDesktopPrefs.availableVideoCodecs()
        else emptySet<MacDesktop.VideoCodec>()
    }
    val scope = rememberCoroutineScope()
    val secondary = MiuixTheme.colorScheme.onSurfaceSecondary
    val green = Color(0xFF34C759)
    val amber = Color(0xFFF5A623)

    var starting by remember { mutableStateOf(false) }
    // The spec the running panel was started with, and the one wanted now: a restart is the only
    // way from one to the other, so the page asks instead of doing it.
    var restart by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showSetup by remember { mutableStateOf(!cfg.setupDone) }

    fun save() {
        MacDesktopPrefs.save(context, cfg)
        changed()
    }

    fun startDesktop() {
        if (starting) return
        cfg.enabled = true
        MacDesktopPrefs.save(context, cfg)
        starting = true
        val desired = Kernel.effectiveMacPanelSpec(app)
        scope.launch {
            val running = withContext(Dispatchers.IO) { Kernel.probeRunningMacPanelSpec(app) }
            starting = false
            if (!BootStats.macDesktopRestartNeeded(running, desired)) openMainScreen(app)
            else restart = running to desired
        }
    }

    // ---- what this phone can do ----

    Group(s(R.string.mac_desktop_status_heading)) {
        val devOn = Setup.developerOptions(context)
        val adbOn = MacDesktopPrefs.isUsbDebuggingEnabled(context)
        val (androidDetail, androidColor) = when {
            Build.VERSION.SDK_INT >= 35 ->
                s(R.string.mac_desktop_check_android_uhid, Build.VERSION.RELEASE, Build.VERSION.SDK_INT) to green
            Build.VERSION.SDK_INT >= 30 ->
                s(R.string.mac_desktop_check_android_mirror, Build.VERSION.RELEASE, Build.VERSION.SDK_INT) to amber
            MacDesktop.Mode.supportsVirtualDisplay(Build.VERSION.SDK_INT) ->
                s(R.string.mac_desktop_check_android_sdk, Build.VERSION.RELEASE, Build.VERSION.SDK_INT) to amber
            else ->
                s(R.string.mac_desktop_check_android_mirror_sdk, Build.VERSION.RELEASE, Build.VERSION.SDK_INT) to amber
        }
        CheckLine(s(R.string.mac_desktop_check_android), androidDetail, androidColor)
        CheckLine(
            s(R.string.mac_desktop_check_dev),
            s(if (devOn) R.string.mac_desktop_check_dev_on else R.string.mac_desktop_check_dev_off),
            if (devOn) green else amber,
        )
        if (!devOn) SettingRow(s(R.string.phantom_open_about)) {
            openSystemSettings(context, android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)
        }
        CheckLine(
            s(R.string.mac_desktop_check_adb),
            s(if (adbOn) R.string.mac_desktop_check_adb_on else R.string.mac_desktop_check_adb_off),
            if (adbOn) green else amber,
        )
        if (devOn && !adbOn) SettingRow(s(R.string.phantom_open_devoptions)) {
            openSystemSettings(context, android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        }
        if (external != null) CheckLine(
            s(R.string.mac_desktop_check_display),
            s(R.string.mac_desktop_check_display_found, describeDisplay(external)),
            green,
        ) else CheckLine(
            s(R.string.mac_desktop_check_display),
            s(R.string.mac_desktop_check_display_none),
            secondary,
        )
    }

    // ---- the computer's side: install scrcpy, then run this command ----

    if (!cfg.setupDone || showSetup) {
        Group(s(R.string.mac_desktop_setup_heading)) {
            Note(s(R.string.mac_desktop_setup_body))
            CodeBlock(
                label = s(R.string.mac_desktop_setup_install_label),
                command = cfg.hostOs.installCommand(),
                cfg = cfg,
                onOs = {
                    cfg.hostOs = it
                    save()
                },
            )
            if (cfg.hostOs == MacDesktop.HostOs.LINUX) Note(s(R.string.mac_desktop_setup_linux_note))
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
                Button(
                    onClick = { UpdateCheck.open(context, MacDesktop.SCRCPY_RELEASES_URL) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(),
                ) { Text(s(R.string.mac_desktop_setup_releases)) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 14.dp)) {
                Button(
                    onClick = {
                        cfg.setupDone = true
                        showSetup = false
                        save()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text(s(R.string.mac_desktop_setup_done)) }
            }
        }
    } else {
        Group {
            SettingRow(s(R.string.mac_desktop_setup_reopen), summary = s(R.string.mac_desktop_setup_reopen_detail)) {
                showSetup = true
            }
        }
    }

    Group(s(R.string.mac_desktop_launch_heading)) {
        if (cfg.mode.usesScrcpy()) {
            CodeBlock(
                label = s(R.string.mac_desktop_launch_cmd_label),
                command = MacDesktop.buildCommand(cfg, metrics[0], metrics[1], metrics[2], Build.VERSION.SDK_INT, codecs),
                cfg = cfg,
                onOs = {
                    cfg.hostOs = it
                    save()
                },
            )
            Note(s(if (cfg.hostOs == MacDesktop.HostOs.MACOS) R.string.mac_desktop_launch_tip_macos
            else R.string.mac_desktop_launch_tip_pc))
        } else {
            Note(s(R.string.mac_desktop_launch_external_note))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
            Button(
                onClick = { startDesktop() },
                enabled = !starting,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(s(if (starting) R.string.mac_desktop_restarting else R.string.mac_desktop_start))
            }
        }
        Spacer(Modifier.height(6.dp))
    }

    // ---- how it looks and feels ----

    Group(s(R.string.mac_desktop_options_heading)) {
        ToggleRow(
            s(R.string.mac_desktop_enable),
            summary = s(if (cfg.enabled) R.string.mac_desktop_enable_on else R.string.mac_desktop_enable_off),
            checked = cfg.enabled,
        ) {
            cfg.enabled = it
            save()
        }
        SettingRow(s(R.string.mac_desktop_resolution), value = presetDetail(cfg, metrics)) {
            val presets = MacDesktop.Preset.values()
            val options = presets.map { preset ->
                when (preset) {
                    MacDesktop.Preset.AUTO -> {
                        val auto = MacDesktop.Config()
                        auto.preset = MacDesktop.Preset.AUTO
                        s(R.string.mac_desktop_resolution_auto_detail,
                            MacDesktop.resolutionSummary(auto, metrics[0], metrics[1], metrics[2]))
                    }
                    MacDesktop.Preset.CUSTOM ->
                        s(R.string.mac_desktop_resolution_custom_detail, cfg.customWidth.toString() + "×" + cfg.customHeight)
                    else -> preset.label
                }
            }
            sheets.choose(s(R.string.mac_desktop_resolution), options, cfg.preset.ordinal) { which ->
                val picked = presets[which]
                if (picked == MacDesktop.Preset.CUSTOM) {
                    sheets.ask(
                        s(R.string.mac_desktop_custom_title),
                        cfg.customWidth.toString() + "x" + cfg.customHeight,
                        s(R.string.mac_desktop_custom_hint),
                    ) { text ->
                        val parts = text.lowercase().replace('×', 'x').replace(" ", "").split("x")
                        val w = parts.getOrNull(0)?.toIntOrNull() ?: cfg.customWidth
                        val h = parts.getOrNull(1)?.toIntOrNull() ?: cfg.customHeight
                        cfg.preset = MacDesktop.Preset.CUSTOM
                        cfg.customWidth = MacDesktop.clampWidth(maxOf(w, h))
                        cfg.customHeight = MacDesktop.clampHeight(minOf(w, h))
                        save()
                    }
                } else {
                    cfg.preset = picked
                    save()
                }
            }
        }
        SettingRow(s(R.string.mac_desktop_mode), value = modeLabel(cfg.mode)) {
            val modes = MacDesktop.Mode.supportedModesForApi(Build.VERSION.SDK_INT)
            sheets.choose(
                s(R.string.mac_desktop_mode),
                modes.map { modeLabel(it) + " — " + modeDetail(it) },
                modes.indexOfFirst { it == cfg.mode }.coerceAtLeast(0),
            ) { which ->
                cfg.mode = modes[which]
                save()
            }
        }
        if (cfg.mode.usesScrcpy()) {
            SettingRow(s(R.string.mac_desktop_video_codec), value = videoCodecLabel(cfg.videoCodec, codecs)) {
                val list = MacDesktop.VideoCodec.supportedCodecs(codecs)
                val current = MacDesktop.VideoCodec.resolve(cfg.videoCodec, codecs)
                sheets.choose(
                    s(R.string.mac_desktop_video_codec),
                    list.map { videoCodecLabel(it, codecs) + " — " + videoCodecDetail(it) },
                    list.indexOfFirst { it == current }.coerceAtLeast(0),
                ) { which ->
                    cfg.videoCodec = list[which]
                    save()
                }
            }
            SettingRow(s(R.string.mac_desktop_video_bitrate), value = videoBitRateLabel(cfg.videoBitRate)) {
                val rates = MacDesktop.VideoBitRate.values()
                sheets.choose(
                    s(R.string.mac_desktop_video_bitrate),
                    rates.map { videoBitRateLabel(it) + " — " + videoBitRateDetail(it) },
                    rates.indexOfFirst { it == cfg.videoBitRate }.coerceAtLeast(0),
                ) { which ->
                    cfg.videoBitRate = rates[which]
                    save()
                }
            }
            ToggleRow(
                s(R.string.mac_desktop_full_range_color),
                summary = s(if (cfg.fullRangeColor) R.string.mac_desktop_full_range_color_on
                else R.string.mac_desktop_full_range_color_off),
                checked = cfg.fullRangeColor,
            ) {
                cfg.fullRangeColor = it
                save()
            }
        }
        ToggleRow(
            s(R.string.mac_desktop_swap_alt_cmd),
            summary = s(if (MacDesktopPrefs.swapAltCmd(context)) R.string.mac_desktop_swap_alt_cmd_on
            else R.string.mac_desktop_swap_alt_cmd_off),
            checked = MacDesktopPrefs.swapAltCmd(context),
        ) {
            MacDesktopPrefs.setSwapAltCmd(context, it)
            changed()
        }
        ToggleRow(
            s(R.string.mac_desktop_natural_scroll),
            summary = s(if (cfg.naturalScroll) R.string.mac_desktop_natural_scroll_on
            else R.string.mac_desktop_natural_scroll_off),
            checked = cfg.naturalScroll,
        ) {
            cfg.naturalScroll = it
            save()
        }
        ToggleRow(
            s(R.string.mac_desktop_hide_overlay),
            summary = s(if (cfg.hideOverlay) R.string.mac_desktop_hide_overlay_on
            else R.string.mac_desktop_hide_overlay_off),
            checked = cfg.hideOverlay,
        ) {
            cfg.hideOverlay = it
            save()
        }
        if (cfg.mode.usesScrcpy() && MacDesktop.Mode.supportsAudioForward(Build.VERSION.SDK_INT)) {
            ToggleRow(
                s(R.string.mac_desktop_forward_audio),
                summary = s(if (cfg.forwardAudio) R.string.mac_desktop_forward_audio_on
                else R.string.mac_desktop_forward_audio_off),
                checked = cfg.forwardAudio,
            ) {
                cfg.forwardAudio = it
                save()
            }
        }
        if (cfg.mode.usesMirror()) {
            ToggleRow(
                s(R.string.mac_desktop_turn_screen_off),
                summary = s(if (cfg.turnScreenOff) R.string.mac_desktop_turn_screen_off_on
                else R.string.mac_desktop_turn_screen_off_off),
                checked = cfg.turnScreenOff,
            ) {
                cfg.turnScreenOff = it
                save()
            }
        }
        Note(s(R.string.mac_desktop_footer))
    }

    restart?.let { (runningSpec, desiredSpec) ->
        Dialog(onDismissRequest = { restart = null }) {
            DialogCard {
                Text(
                    s(R.string.mac_desktop_restart_title, desiredSpec),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    style = MiuixTheme.textStyles.subtitle,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    if (runningSpec.isEmpty()) s(R.string.mac_desktop_restart_body_unknown, desiredSpec)
                    else s(R.string.mac_desktop_restart_body, runningSpec),
                    modifier = Modifier.padding(horizontal = 20.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = secondary,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                    Spacer(Modifier.weight(1f))
                    TextButton(text = s(R.string.mac_desktop_open_without_restart), onClick = {
                        restart = null
                        openMainScreen(app)
                    })
                    TextButton(
                        text = s(R.string.mac_desktop_restart_now),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            restart = null
                            starting = true
                            scope.launch {
                                withContext(Dispatchers.IO) { Kernel.restartMac(app) }
                                starting = false
                                reopenMainScreen(app)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckLine(title: String, detail: String, detailColor: Color) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Text(title, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
        Text(detail, style = MiuixTheme.textStyles.footnote1, color = detailColor)
    }
}

/** A command to run on the computer, with the three systems to read it in and a copy button. */
@Composable
private fun CodeBlock(
    label: String,
    command: String,
    cfg: MacDesktop.Config,
    onOs: (MacDesktop.HostOs) -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
            )
            MacDesktop.HostOs.values().forEach { os ->
                val on = cfg.hostOs == os
                Text(
                    os.label,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (on) MiuixTheme.colorScheme.primary else Color.Transparent)
                        .clickable { onOs(os) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MiuixTheme.textStyles.footnote2,
                    color = if (on) Color.White else MiuixTheme.colorScheme.onSurfaceSecondary,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            command,
            modifier = Modifier.fillMaxWidth(),
            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
            color = MiuixTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        TextButton(text = s(R.string.mac_desktop_copy), onClick = {
            val clip = context.getSystemService(ClipboardManager::class.java)
            clip?.setPrimaryClip(ClipData.newPlainText(label, command))
            Toast.makeText(context, R.string.mac_desktop_copied, Toast.LENGTH_SHORT).show()
        })
    }
}

// ---- the labels these enums do not carry ----

private fun presetDetail(cfg: MacDesktop.Config, metrics: IntArray): String = when (cfg.preset) {
    MacDesktop.Preset.AUTO -> s(R.string.mac_desktop_resolution_auto_detail,
        MacDesktop.resolutionSummary(cfg, metrics[0], metrics[1], metrics[2]))
    MacDesktop.Preset.CUSTOM -> s(R.string.mac_desktop_resolution_custom_detail,
        MacDesktop.resolutionSummary(cfg, metrics[0], metrics[1], metrics[2]))
    else -> cfg.preset.label
}

private fun modeLabel(mode: MacDesktop.Mode): String = when (mode) {
    MacDesktop.Mode.VIRTUAL_UHID -> s(R.string.mac_desktop_mode_virtual_uhid)
    MacDesktop.Mode.MIRROR_UHID -> s(R.string.mac_desktop_mode_mirror_uhid)
    MacDesktop.Mode.VIRTUAL_SDK -> s(R.string.mac_desktop_mode_virtual_sdk)
    MacDesktop.Mode.MIRROR_SDK -> s(R.string.mac_desktop_mode_mirror_sdk)
    else -> s(R.string.mac_desktop_mode_external)
}

private fun modeDetail(mode: MacDesktop.Mode): String = when (mode) {
    MacDesktop.Mode.VIRTUAL_UHID -> s(R.string.mac_desktop_mode_virtual_uhid_desc)
    MacDesktop.Mode.MIRROR_UHID -> s(R.string.mac_desktop_mode_mirror_uhid_desc)
    MacDesktop.Mode.VIRTUAL_SDK -> s(R.string.mac_desktop_mode_virtual_sdk_desc)
    MacDesktop.Mode.MIRROR_SDK -> s(R.string.mac_desktop_mode_mirror_sdk_desc)
    else -> s(R.string.mac_desktop_mode_external_desc)
}

private fun videoCodecLabel(codec: MacDesktop.VideoCodec, available: Set<MacDesktop.VideoCodec>): String =
    when (MacDesktop.VideoCodec.resolve(codec, available)) {
        MacDesktop.VideoCodec.H265 -> s(R.string.mac_desktop_video_codec_h265)
        MacDesktop.VideoCodec.H264 -> s(R.string.mac_desktop_video_codec_h264)
        else -> s(R.string.mac_desktop_video_codec_av1)
    }

private fun videoCodecDetail(codec: MacDesktop.VideoCodec): String = when (codec) {
    MacDesktop.VideoCodec.H265 -> s(R.string.mac_desktop_video_codec_h265_desc)
    MacDesktop.VideoCodec.H264 -> s(R.string.mac_desktop_video_codec_h264_desc)
    else -> s(R.string.mac_desktop_video_codec_av1_desc)
}

private fun videoBitRateLabel(bitRate: MacDesktop.VideoBitRate?): String =
    when (val rate = bitRate ?: MacDesktop.VideoBitRate.defaultBitRate()) {
        MacDesktop.VideoBitRate.M24 -> s(R.string.mac_desktop_video_bitrate_24)
        MacDesktop.VideoBitRate.M40 -> s(R.string.mac_desktop_video_bitrate_40)
        MacDesktop.VideoBitRate.M60 -> s(R.string.mac_desktop_video_bitrate_60)
        else -> s(R.string.mac_desktop_video_bitrate_80)
    }

private fun videoBitRateDetail(bitRate: MacDesktop.VideoBitRate): String = when (bitRate) {
    MacDesktop.VideoBitRate.M24 -> s(R.string.mac_desktop_video_bitrate_24_desc)
    MacDesktop.VideoBitRate.M40 -> s(R.string.mac_desktop_video_bitrate_40_desc)
    MacDesktop.VideoBitRate.M60 -> s(R.string.mac_desktop_video_bitrate_60_desc)
    else -> s(R.string.mac_desktop_video_bitrate_80_desc)
}

@Suppress("DEPRECATION")
private fun describeDisplay(display: Display): String {
    val dm = DisplayMetrics()
    display.getRealMetrics(dm)
    val res = if (dm.widthPixels > 0 && dm.heightPixels > 0) dm.widthPixels.toString() + "x" + dm.heightPixels else ""
    val name = display.name?.trim().orEmpty()
    return when {
        name.isNotEmpty() && res.isNotEmpty() -> name + " (" + res + ")"
        res.isNotEmpty() -> res
        name.isNotEmpty() -> name
        else -> "External"
    }
}

private fun openSystemSettings(context: Context, action: String) {
    try {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: RuntimeException) {
        Toast.makeText(context, action, Toast.LENGTH_SHORT).show()
    }
}

private fun openMainScreen(context: Context) {
    context.startActivity(
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )
}

private fun reopenMainScreen(context: Context) {
    context.startActivity(
        Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_MAC_RESTARTED)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )
}