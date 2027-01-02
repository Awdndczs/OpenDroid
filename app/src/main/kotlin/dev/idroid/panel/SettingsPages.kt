// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.ui.window.Dialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.concurrent.Callable
import kotlinx.coroutines.delay

private val panel = "panel"

/** After this long in the daemon's first phase, the panel says what that phase is waiting for. */
private const val PREPARING_SLOW_MS = 25_000L

private fun prefs(c: Context) = c.getSharedPreferences(panel, Context.MODE_PRIVATE)

private fun toast(c: Context, id: Int) = Toast.makeText(c, id, Toast.LENGTH_LONG).show()

private fun phone(c: Context): Boolean = Device.current(c) == Device.PHONE

// ---- the categories ----

@Composable
internal fun MainPage(
    context: Context,
    sheets: Sheets,
    go: (SettingPage) -> Unit,
    // One device's own settings (reached from its card): it closes that device and nothing else,
    // and it leaves out what is the app's rather than this device's.
    single: Boolean = false,
    onClosed: () -> Unit = {},
) {
    val current = Device.current(context)
    val version = UpdateCheck.currentVersion(context)
    var shutDown by remember { mutableStateOf(false) }

    if (BatteryPrompt.showSettingsBanner(Setup.batteryUnrestricted(context))) {
        Group {
            SettingRow(
                s(R.string.battery_warn_title),
                summary = s(R.string.battery_settings_banner_detail),
                accent = MiuixTheme.colorScheme.error,
                onClick = { (context as? Activity)?.let { Setup.requestBatteryUnrestricted(it) } },
            )
        }
    }
    // 打开 App 的第一屏：默认是这里，开关打开就直接进上次打开的系统。
    var openLast by remember { mutableStateOf(LaunchPrefs.openLast(context)) }
    if (!single) Group {
        ToggleRow(
            s(R.string.settings_open_last),
            summary = s(R.string.settings_open_last_detail),
            checked = openLast,
        ) { on ->
            LaunchPrefs.setOpenLast(context, on)
            openLast = on
        }
    }
    Group {
        if (current == Device.MAC) SettingRow(s(R.string.mac_desktop_title)) { go(SettingPage.Mac) }
        SettingRow(s(R.string.settings_cat_display)) { go(SettingPage.Display) }
        if (current.ios() || current == Device.MAC) SettingRow(s(R.string.settings_cat_controls)) { go(SettingPage.Controls) }
        if (current.supportsIpa() || current == Device.MAC) SettingRow(s(R.string.settings_cat_apps)) { go(SettingPage.Apps) }
        SettingRow(s(R.string.settings_cat_hardware)) { go(SettingPage.Hardware) }
        SettingRow(s(R.string.settings_language), value = AppLanguage.summary(context)) { go(SettingPage.Language) }
    }
    Group {
        SettingRow(s(R.string.settings_advanced)) { go(SettingPage.Advanced) }
        SettingRow(s(R.string.settings_cat_support)) { go(SettingPage.Support) }
        if (!single) SettingRow(s(R.string.settings_cat_about), value = s(R.string.settings_version, version)) { go(SettingPage.About) }
    }
    Group {
        SettingRow(
            s(if (single) R.string.settings_shutdown_one else R.string.settings_shutdown_all),
            summary = s(if (single) R.string.settings_shutdown_one_detail else R.string.settings_shutdown_all_detail),
            accent = MiuixTheme.colorScheme.error,
        ) {
            shutDown = true
        }
    }
    if (shutDown) MessageDialog(
        title = s(if (single) R.string.settings_shutdown_one_confirm else R.string.settings_shutdown_all_confirm),
        body = s(if (single) R.string.settings_shutdown_one_confirm_detail else R.string.settings_shutdown_all_confirm_detail),
        confirm = s(R.string.settings_shutdown_all_action),
        danger = true,
        onDismiss = { shutDown = false },
        onConfirm = {
            if (DownloadService.running()) {
                toast(context, R.string.settings_device_busy)
            } else if (single) {
                // This device only: the one whose page this is, which the home made current when
                // its card was tapped. The app and the other devices are left running.
                val activity = context as? Activity
                LocationLink.stop(context)
                Thread {
                    Kernel.shutdown(context)
                    activity?.runOnUiThread { onClosed() }
                }.start()
            } else {
                val activity = context as? Activity
                LocationLink.stop(context)
                Thread {
                    Kernel.shutdownAll(context)
                    activity?.runOnUiThread {
                        MainActivity.closeTask()
                        activity.finishAndRemoveTask()
                    }
                }.start()
            }
        },
    )
    Gap()
}

// ---- 显示 ----

@Composable
internal fun DisplayPage(context: Context, sheets: Sheets, changed: () -> Unit) {
    val current = Device.current(context)
    val activity = context as? Activity
    val panelPrefs = remember { prefs(context) }

    Group(s(R.string.settings_appearance)) {
        SettingRow(
            s(R.string.settings_theme),
            value = when (ThemePrefs.mode(context)) {
                ThemePrefs.LIGHT -> s(R.string.theme_light)
                ThemePrefs.DARK -> s(R.string.theme_dark)
                else -> s(R.string.theme_system)
            },
        ) {
            sheets.choose(
                s(R.string.settings_theme),
                listOf(s(R.string.theme_system), s(R.string.theme_light), s(R.string.theme_dark)),
                ThemePrefs.mode(context),
            ) { which ->
                ThemePrefs.setMode(context, which)
                activity?.recreate()
            }
        }
    }

    if (current == Device.PHONE) {
        val displayPrefs = remember { context.getSharedPreferences(PhoneDisplay.PREFS, Context.MODE_PRIVATE) }
        val defaults = remember { PhoneDisplay.defaults(context) }
        val display = remember {
            Device.phoneDisplay(
                context,
                displayPrefs.getInt(PhoneDisplay.WIDTH, defaults[0]),
                displayPrefs.getInt(PhoneDisplay.SCALE, defaults[1]),
            )
        }
        Group(s(R.string.phone_display)) {
            SettingRow(s(R.string.phone_resolution), value = resolutionLabel(context)) {
                val pad = current == Device.PAD
                val presets = if (pad) listOf("1488x2266", "1620x2160", "2048x2732") else listOf("750x1334", "1170x2532", "1284x2778")
                val options = buildList {
                    add(s(R.string.phone_resolution_default))
                    presets.forEach { add(it.replace('x', '×')) }
                    add(s(R.string.phone_resolution_custom))
                }
                val custom = PhoneDisplay.custom(context)
                val selected = when {
                    custom == null -> 0
                    else -> presets.indexOf(custom.joinToString("x")).takeIf { it >= 0 }?.plus(1) ?: options.lastIndex
                }
                sheets.choose(s(R.string.phone_resolution), options, selected) { which ->
                    when {
                        which == 0 -> displayPrefs.edit().remove(PhoneDisplay.CUSTOM).apply()
                        which == options.lastIndex -> sheets.ask(
                            s(R.string.phone_resolution),
                            custom?.joinToString("x") ?: "750x1334",
                            s(R.string.phone_resolution_hint),
                        ) { text ->
                            val v = text.lowercase().replace('×', 'x').replace(" ", "").replace("*", "x").trim()
                            displayPrefs.edit().putString(PhoneDisplay.CUSTOM, v).apply()
                            if (PhoneDisplay.custom(context) == null) {
                                toast(context, R.string.phone_resolution_bad)
                                displayPrefs.edit().remove(PhoneDisplay.CUSTOM).apply()
                            }
                            changed()
                        }
                        else -> displayPrefs.edit().putString(PhoneDisplay.CUSTOM, presets[which - 1]).apply()
                    }
                    changed()
                }
            }
            // Only where it has room to work: a panel longer than 21:9, which it fills up to
            // 22.5:9. A 19.5:9 phone already fills, and the iPhone 14 preset keeps 844 pt, so on
            // those the switch would do nothing and is not offered (as upstream's page does).
            if (displayPrefs.getInt(PhoneDisplay.WIDTH, PhoneDisplay.DEFAULT_WIDTH) != PhoneDisplay.IPHONE_14
                && Device.offersImmersive(context)
            ) {
                ToggleRow(
                    s(R.string.phone_immersive),
                    summary = s(R.string.phone_immersive_detail),
                    checked = displayPrefs.getBoolean(PhoneDisplay.IMMERSIVE, false),
                ) { on ->
                    displayPrefs.edit().putBoolean(PhoneDisplay.IMMERSIVE, on).apply()
                    changed()
                }
            }
            Note(s(R.string.display_next_boot))
        }
        Group {
            ToggleRow(
                s(R.string.phone_pixel_perfect),
                summary = s(R.string.phone_pixel_perfect_detail),
                checked = displayPrefs.getBoolean(PhoneDisplay.PIXEL_PERFECT, false),
            ) { on ->
                displayPrefs.edit().putBoolean(PhoneDisplay.PIXEL_PERFECT, on).apply()
                changed()
            }
            val islandModes = listOf("off", "activities", "always")
            // An SE's screen is plain at the top, so it has neither the notch nor the island to set.
            val islandless = Device.islandless(context)
            var island by remember { mutableIntStateOf(islandModes.indexOf(panelPrefs.getString(Kernel.DYNAMIC_ISLAND, "off")).coerceAtLeast(0)) }
            LaunchedEffect(islandless) {
                if (islandless && panelPrefs.getString(Kernel.DYNAMIC_ISLAND, "off") != "off") {
                    panelPrefs.edit().putString(Kernel.DYNAMIC_ISLAND, "off").apply()
                    island = 0
                }
            }
            if (!islandless) {
            SettingRow(
                s(R.string.settings_dynamic_island),
                value = listOf(
                    s(R.string.settings_dynamic_island_off),
                    s(R.string.settings_dynamic_island_activities),
                    s(R.string.settings_dynamic_island_always),
                )[island],
            ) {
                sheets.choose(
                    s(R.string.settings_dynamic_island),
                    listOf(
                        s(R.string.settings_dynamic_island_off),
                        s(R.string.settings_dynamic_island_activities),
                        s(R.string.settings_dynamic_island_always),
                    ),
                    island,
                ) { which ->
                    if (which != island) {
                        panelPrefs.edit().putString(Kernel.DYNAMIC_ISLAND, islandModes[which]).apply()
                        island = which
                        changed()
                    }
                }
            }
            Note(s(R.string.settings_dynamic_island_detail))
            }
            ToggleRow(
                s(R.string.settings_lock_screen),
                summary = s(R.string.settings_lock_screen_detail),
                checked = panelPrefs.getBoolean(LockScreen.LOCK_PREF, false),
            ) { on ->
                panelPrefs.edit().putBoolean(LockScreen.LOCK_PREF, on).apply()
                changed()
            }
        }
    }

    Group(s(R.string.panel_brightness)) {
        val follows = remember { mutableStateOf(WindowBrightness.follows(activity!!)) }
        var level by remember { mutableFloatStateOf(WindowBrightness.level(activity).toFloat()) }
        ToggleRow(s(R.string.panel_brightness_follow), checked = follows.value) { on ->
            WindowBrightness.setFollow(activity, on)
            follows.value = on
            changed()
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
            Slider(
                value = if (follows.value) 100f else level,
                onValueChange = { level = it },
                enabled = !follows.value,
                valueRange = 0f..100f,
                onValueChangeFinished = {
                    WindowBrightness.setLevel(activity, level.toInt())
                    changed()
                },
            )
        }
        if (current == Device.PHONE) {
            ToggleRow(
                s(R.string.panel_guest),
                summary = s(R.string.panel_guest_detail),
                checked = panelPrefs.getBoolean(WindowBrightness.GUEST, false),
            ) { on ->
                panelPrefs.edit().putBoolean(WindowBrightness.GUEST, on).apply()
                MainActivity.refreshBrightnessFromPrefs()
                changed()
            }
        }
    }

    Group {
        val refresh = Gpu.RefreshMode.current(context)
        SettingRow(
            s(R.string.settings_refresh),
            summary = context.getString(refresh.detail),
            help = s(R.string.settings_refresh_help),
        ) {
            val modes = Gpu.RefreshMode.values().toList()
            sheets.choose(
                s(R.string.settings_refresh),
                modes.map { context.getString(it.label) },
                modes.indexOf(refresh),
            ) { which ->
                modes[which].save(context)
                changed()
            }
        }
        Note(s(R.string.display_next_boot))
    }

    if (Gpu.cpuChosen(context)) {
        Group {
            ToggleRow(
                s(R.string.settings_cpu_rendering),
                summary = s(R.string.settings_cpu_rendering_detail),
                checked = true,
            ) { on ->
                Gpu.chooseCpu(context, on)
                changed()
            }
            Note(if (current == Device.PHONE) s(R.string.settings_cpu_rendering_lighter) else s(R.string.display_next_boot))
        }
    }

    if (current == Device.PAD) {
        val displayPrefs = remember { context.getSharedPreferences(PhoneDisplay.PREFS, Context.MODE_PRIVATE) }
        Group(s(R.string.phone_display)) {
            SettingRow(s(R.string.phone_resolution), value = resolutionLabel(context)) {
                val presets = listOf("1488x2266", "1620x2160", "2048x2732")
                val options = buildList {
                    add(s(R.string.phone_resolution_default))
                    presets.forEach { add(it.replace('x', '×')) }
                    add(s(R.string.phone_resolution_custom))
                }
                sheets.choose(s(R.string.phone_resolution), options, 0) { which ->
                    if (which in 1..presets.size) {
                        displayPrefs.edit().putString(PhoneDisplay.CUSTOM, presets[which - 1]).apply()
                    } else if (which == 0) {
                        displayPrefs.edit().remove(PhoneDisplay.CUSTOM).apply()
                    }
                    changed()
                }
            }
            Note(s(R.string.phone_resolution_detail))
        }
    }

    Group {
        ToggleRow(
            s(R.string.settings_performance),
            summary = s(R.string.settings_performance_detail),
            checked = PerformanceOverlay.enabled(context),
        ) { on ->
            PerformanceOverlay.setEnabled(context, on)
            changed()
        }
    }

    Group {
        ToggleRow(
            s(R.string.settings_vulkan_compat),
            summary = s(R.string.settings_vulkan_compat_detail),
            checked = Gpu.vulkanCompat(context),
        ) { on ->
            Gpu.chooseVulkanCompat(context, on)
            changed()
        }
        Note(s(R.string.display_next_boot))
    }

    if (Gpu.carriesBundledDriver(context)) {
        val modes = Gpu.driverModes(context)
        val driver = Gpu.DriverMode.current(context).takeIf { modes.contains(it) } ?: Gpu.DriverMode.AUTO
        Group(s(R.string.settings_advanced_graphics)) {
            SettingRow(s(R.string.settings_gpu_driver), value = context.getString(driver.label)) {
                sheets.choose(
                    s(R.string.settings_gpu_driver),
                    modes.map { context.getString(it.label) },
                    modes.indexOf(driver).coerceAtLeast(0),
                ) { which ->
                    modes[which].save(context)
                    changed()
                }
            }
            if (Gpu.carriesTurnip(context)) {
                val turnip = Gpu.TurnipMode.current(context)
                SettingRow(
                    s(R.string.settings_turnip_mode),
                    summary = s(R.string.settings_turnip_help, context.getString(turnip.label)),
                    help = s(R.string.settings_turnip_help),
                ) {
                    val all = Gpu.TurnipMode.values().toList()
                    sheets.choose(
                        s(R.string.settings_turnip_mode),
                        all.map { context.getString(it.label) },
                        all.indexOf(turnip),
                    ) { which ->
                        all[which].save(context)
                        changed()
                    }
                }
            }
            Note(s(R.string.display_next_boot))
        }
    }
    Gap()
}

private fun resolutionLabel(c: Context): String {
    val custom = PhoneDisplay.custom(c)
    if (custom == null) {
        val own = Device.current(c).panelSize()
        return if (own == null) c.getString(R.string.phone_resolution_default)
        else c.getString(R.string.phone_resolution_default) + " · " + "${own[0]}×${own[1]}"
    }
    return "${custom[0]}×${custom[1]} px"
}

/** "iPhone SE (3rd generation) · iOS 18.6.1", for a list that can hold two iPhones. */
internal fun installLabel(install: Instances.Instance): String {
    val kind = Instances.kind(install)
    val name = if (kind == Device.PHONE) {
        val row = Device.modelRow(install.model)
        row?.get(1) ?: install.model.ifEmpty { kind.name }
    } else kind.name
    val version = install.version.ifEmpty { kind.version }
    return name + " · " + kind.system + " " + version
}

// ---- 交互 ----

@Composable
internal fun ControlsPage(context: Context, sheets: Sheets, changed: () -> Unit) {
    val current = Device.current(context)
    val p = remember { prefs(context) }
    val activity = context as? Activity

    Trace.mark("controls/phone")
    if (current == Device.PHONE) {
        Trace.mark("controls/nav")
        Group {
            SettingRow(s(R.string.nav_title), summary = s(R.string.nav_detail)) {
                activity?.startActivity(
                    Intent(activity, MainActivity::class.java)
                        .setAction(GuestQuickActions.ACTION)
                        .addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP,
                        ),
                )
            }
            ToggleRow(s(R.string.nav_button), summary = s(R.string.nav_button_detail), checked = p.getBoolean(QuickButton.ENABLED, false)) { on ->
                p.edit().putBoolean(QuickButton.ENABLED, on).apply()
                changed()
            }
        }
        Trace.mark("controls/watch")
        if (Device.WATCH.installed(context)) {
            Group {
                ToggleRow(s(R.string.companion_alarms), summary = s(R.string.companion_alarms_detail), checked = p.getBoolean(NativeAlarms.ENABLED, false)) { on ->
                    p.edit().putBoolean(NativeAlarms.ENABLED, on).apply()
                    changed()
                }
            }
        }
        Trace.mark("controls/pip")
        if (MainActivity.hasPip(context)) {
            Group {
                if (Device.WATCH.installed(context)) {
                    ToggleRow(s(R.string.companion_auto_float), summary = s(R.string.companion_auto_float_detail), checked = p.getBoolean(WatchActivity.AUTO_FLOAT, false)) { on ->
                        p.edit().putBoolean(WatchActivity.AUTO_FLOAT, on).apply()
                        changed()
                    }
                }
                ToggleRow(
                    s(R.string.settings_pip),
                    summary = s(if (p.getBoolean(MainActivity.PIP, false)) R.string.settings_pip_on else R.string.settings_pip_off),
                    checked = p.getBoolean(MainActivity.PIP, false),
                ) { on ->
                    p.edit().putBoolean(MainActivity.PIP, on).apply()
                    changed()
                }
            }
        }
        Trace.mark("controls/bars")
        if (Build.VERSION.SDK_INT >= 30) {
            val navBar = p.getBoolean(MainActivity.NAV_BAR, false)
            Group {
                ToggleRow(
                    s(R.string.settings_nav_bar),
                    summary = s(if (navBar) R.string.settings_nav_bar_on else R.string.settings_nav_bar_off),
                    checked = navBar,
                ) { on ->
                    p.edit().putBoolean(MainActivity.NAV_BAR, on).apply()
                    changed()
                }
                val room = p.getBoolean(MainActivity.STATUS_ROOM, false)
                ToggleRow(
                    s(R.string.settings_status_room),
                    summary = s(if (room) R.string.settings_status_room_on else R.string.settings_status_room_off),
                    checked = room,
                ) { on ->
                    p.edit().putBoolean(MainActivity.STATUS_ROOM, on).apply()
                    changed()
                }
                if (!navBar) {
                    val bottomRoom = p.getBoolean(MainActivity.BOTTOM_ROOM, false)
                    ToggleRow(
                        s(R.string.settings_bottom_room),
                        summary = s(if (bottomRoom) R.string.settings_bottom_room_on else R.string.settings_bottom_room_off),
                        checked = bottomRoom,
                    ) { on ->
                        p.edit().putBoolean(MainActivity.BOTTOM_ROOM, on).apply()
                        changed()
                    }
                }
            }
        }
        Trace.mark("controls/edges")
        val rightHome = p.getBoolean(MainActivity.RIGHT_EDGE_HOME, true)
        val pinScreen = p.getBoolean(MainActivity.PIN_SCREEN, false)
        Group {
            ToggleRow(
                s(R.string.settings_right_edge_home),
                summary = s(if (rightHome) R.string.settings_right_edge_home_on else R.string.settings_right_edge_home_off),
                checked = rightHome,
            ) { on ->
                p.edit().putBoolean(MainActivity.RIGHT_EDGE_HOME, on).apply()
                changed()
            }
            ToggleRow(
                s(R.string.settings_pin_screen),
                summary = s(if (pinScreen) R.string.settings_pin_screen_on else R.string.settings_pin_screen_off),
                checked = pinScreen,
            ) { on ->
                p.edit().putBoolean(MainActivity.PIN_SCREEN, on).apply()
                changed()
            }
        }
        Trace.mark("controls/stop")
        Group {
            ToggleRow(s(R.string.stop_on_remove), summary = s(R.string.stop_on_remove_detail), checked = p.getBoolean(BackgroundService.STOP_ON_REMOVE, false)) { on ->
                p.edit().putBoolean(BackgroundService.STOP_ON_REMOVE, on).apply()
                changed()
            }
        }
    }

    Trace.mark("controls/pad")
    if (current == Device.PAD) {
        val zoom = p.getBoolean(PanelView.PAD_ZOOM, true)
        Group {
            ToggleRow(
                s(R.string.settings_pad_zoom),
                summary = s(if (zoom) R.string.settings_pad_zoom_on else R.string.settings_pad_zoom_off),
                checked = zoom,
            ) { on ->
                p.edit().putBoolean(PanelView.PAD_ZOOM, on).apply()
                changed()
            }
        }
    }

    Trace.mark("controls/mac")
    if (current == Device.MAC) {
        Group {
            run {
                val touch = MacTouchMode.get(p)
                SettingRow(s(R.string.settings_mac_touch), value = s(touch.label)) {
                    val modes = MacTouchMode.values()
                    sheets.choose(
                        s(R.string.settings_mac_touch),
                        modes.map { s(it.label) },
                        touch.ordinal,
                    ) { which -> modes[which].select(p); changed() }
                }
                ToggleRow(
                    s(R.string.settings_mac_keyboard_button),
                    summary = s(R.string.settings_mac_keyboard_button_detail),
                    checked = p.getBoolean(MacControls.PREF_KEYBOARD_BUTTON, true),
                ) { on ->
                    p.edit().putBoolean(MacControls.PREF_KEYBOARD_BUTTON, on).apply()
                    changed()
                }
                ToggleRow(
                    s(R.string.settings_mac_top_handle),
                    summary = s(R.string.settings_mac_top_handle_detail),
                    checked = p.getBoolean(MacControls.PREF_TOP_HANDLE, true),
                ) { on ->
                    p.edit().putBoolean(MacControls.PREF_TOP_HANDLE, on).apply()
                    changed()
                }
                val capture = KeyboardCapture.enabled(context)
                ToggleRow(
                    s(R.string.settings_mac_capture_keys),
                    summary = s(
                        when {
                            !capture -> R.string.settings_mac_capture_keys_off
                            KeyboardCapture.ready(context) -> R.string.settings_mac_capture_keys_on
                            else -> R.string.settings_mac_capture_keys_needs_bridge
                        },
                    ),
                    checked = capture,
                ) { on ->
                    KeyboardCapture.setEnabled(context, on)
                    changed()
                }
                SettingRow(
                    s(R.string.settings_privilege),
                    summary = privilegeStatus(context),
                    help = s(R.string.settings_privilege_help),
                ) { privilegePicker(context, sheets, changed) }
                Note(s(R.string.settings_mac_mouse_detail) + "\n" + s(R.string.settings_mac_touch_external))
            }
        }
    }
    Trace.mark("controls/end")
    Gap()
}

// ---- 应用 ----

@Composable
internal fun AppsPage(context: Context) {
    val current = Device.current(context)
    val activity = context as? Activity ?: return
    if (current == Device.MAC) {
        Group {
            SettingRow(s(R.string.mac_dmg), summary = s(R.string.mac_dmg_detail)) { MacApps.choose(activity) }
            SettingRow(s(R.string.files_mac_downloads), summary = s(R.string.mac_downloads_detail)) { MacApps.downloads(activity) }
        }
        Gap()
        return
    }
    Group {
        SettingRow(s(R.string.ipa_pick), summary = s(R.string.ipa_pick_detail, current.system)) { InstallActivity.pick(activity) }
        SettingRow(s(R.string.ipa_history), summary = s(R.string.ipa_history_detail)) {
            Installer.recover(context)
            InstallHistory.show(activity)
        }
        if (current.ios()) {
            SettingRow(
                s(R.string.share_install),
                summary = s(if (current == Device.PAD) R.string.share_detail_pad else R.string.share_detail),
            ) { Installer.manageHelper(activity, current) }
            if (current == Device.PHONE) SettingRow(s(R.string.clip_title), summary = s(R.string.clip_detail)) { GuestClipboard.menu(activity) }
            SettingRow(s(R.string.folder_title), summary = s(R.string.folder_detail)) { AndroidFolder.choose(activity, current) }
        }
    }
    Gap()
}

// ---- 硬件 ----

@Composable
internal fun HardwarePage(context: Context, sheets: Sheets, changed: () -> Unit) {
    val current = Device.current(context)
    val p = remember { prefs(context) }
    val activity = context as? Activity

    if (current == Device.PHONE) {
        val audio = p.getBoolean(MainActivity.AUDIO_EFFECTS, false)
        Group {
            ToggleRow(s(R.string.settings_camera), summary = s(R.string.settings_camera_detail), checked = p.getBoolean(CameraLink.ENABLED, true)) { on ->
                p.edit().putBoolean(CameraLink.ENABLED, on).apply()
                changed()
            }
            if (p.getBoolean(CameraLink.HAS_WIDE, false)) {
                ToggleRow(s(R.string.camera_wide), summary = s(R.string.camera_wide_detail), checked = p.getBoolean(CameraLink.PREFER_WIDE, false)) { on ->
                    p.edit().putBoolean(CameraLink.PREFER_WIDE, on).apply()
                    changed()
                }
            }
            val optedIn = MicLink.optedIn(context)
            val micOn = MicLink.enabled(context)
            ToggleRow(
                s(R.string.mic_input),
                summary = s(
                    when {
                        !optedIn -> R.string.mic_disabled
                        micOn -> R.string.mic_enabled
                        else -> R.string.mic_revoked
                    },
                ),
                checked = optedIn,
            ) { on ->
                (context as? Activity)?.let { MicLink.toggle(it, on) }
                changed()
            }
            ToggleRow(
                s(R.string.settings_audio_effects),
                summary = s(if (audio) R.string.settings_audio_effects_on else R.string.settings_audio_effects_off),
                checked = audio,
            ) { on ->
                p.edit().putBoolean(MainActivity.AUDIO_EFFECTS, on).apply()
                BackgroundService.audioSettingsChanged()
                changed()
            }
        }
    }

    if (current.ios()) {
        Group {
            ToggleRow(
                s(R.string.settings_background_audio),
                summary = s(R.string.settings_background_audio_detail),
                checked = p.getBoolean(BackgroundService.BACKGROUND_AUDIO, false),
            ) { on ->
                p.edit().putBoolean(BackgroundService.BACKGROUND_AUDIO, on).apply()
                BackgroundService.audioSettingsChanged()
                changed()
            }
        }
        Group {
            SettingRow(
                s(R.string.settings_privilege),
                summary = privilegeStatus(context),
                help = s(R.string.settings_privilege_help),
            ) { privilegePicker(context, sheets, changed) }
        }
    }

    Group {
        if (current.ios() || current == Device.MAC) {
            SettingRow(
                s(R.string.location_access),
                summary = s(if (LocationLink.granted(context)) R.string.location_allowed else R.string.location_denied),
            ) {
                val activity = context as? Activity
                if (activity == null || LocationLink.granted(context)) appPermissions(context)
                else if (!LocationLink.askFromSettings(activity)) appPermissions(context)
            }
        }
        if (CellularLink.supported(context)) {
            val optedIn = CellularLink.optedIn(context)
            val granted = CellularLink.granted(context)
            ToggleRow(
                s(R.string.cellular_status),
                summary = s(if (optedIn && !granted) R.string.cellular_status_revoked else R.string.cellular_status_detail),
                checked = optedIn,
            ) { on ->
                (context as? Activity)?.let { CellularLink.toggle(it, on) }
                changed()
            }
        }
        if (Build.VERSION.SDK_INT >= 37) {
            SettingRow(s(R.string.net_lan)) {
                val activity = context as? Activity
                if (activity == null || !askNearbyDevices(activity)) appPermissions(context)
            }
        }
        SettingRow(
            s(R.string.battery_item),
            summary = s(if (Setup.batteryUnrestricted(context)) R.string.battery_off else R.string.battery_on),
            help = s(R.string.battery_help),
        ) { (context as? Activity)?.let { Setup.requestBatteryUnrestricted(it) } }
    }
    Gap()
}

/**
 * The "local network" row: Android 13 and later want the nearby-devices grant before any app
 * can see this phone on the LAN, so the row shows Android's own prompt first and only sends
 * the user to the app's page once that prompt has already been refused. True when the press
 * was handled here.
 */
private fun askNearbyDevices(a: Activity): Boolean {
    val permission = android.Manifest.permission.NEARBY_WIFI_DEVICES
    if (a.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) return false
    val prefs = a.getSharedPreferences("panel", Context.MODE_PRIVATE)
    if (prefs.getBoolean("lan-asked", false)) return false
    prefs.edit().putBoolean("lan-asked", true).apply()
    a.requestPermissions(arrayOf(permission), 22)
    return true
}

private fun appPermissions(c: Context) {
    try {
        c.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.fromParts("package", c.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: Exception) {
        try {
            c.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (ignored: Exception) {
            // nothing to open
        }
    }
}

private fun privilegeStatus(c: Context): String {
    val mode = HostPrivilege.getMode(c)
    if (mode == HostPrivilege.Mode.OFF) return c.getString(R.string.settings_priv_status_off)
    return when (HostPrivilege.activeTier()) {
        HostPrivilege.Tier.DIRECT_ROOT -> c.getString(R.string.settings_priv_status_root)
        HostPrivilege.Tier.SHIZUKU_ROOT -> cradlePrivilegeStatus(c, true)
        HostPrivilege.Tier.SHIZUKU_ADB -> c.getString(R.string.settings_priv_status_shizuku_adb)
        else -> c.getString(R.string.settings_priv_status_waiting, privilegeModeLabel(c, mode))
    }
}

private fun cradlePrivilegeStatus(c: Context, root: Boolean): String {
    if (root && HostPrivilege.shizukuUid() == 0) return c.getString(R.string.settings_priv_status_shizuku_root)
    return if (root) c.getString(R.string.settings_priv_status_shizuku_adb)
    else c.getString(R.string.settings_priv_status_shizuku_adb)
}

private fun privilegeModeLabel(c: Context, mode: HostPrivilege.Mode): String = when (mode) {
    HostPrivilege.Mode.OFF -> c.getString(R.string.settings_priv_mode_off)
    HostPrivilege.Mode.SHIZUKU -> c.getString(R.string.settings_priv_mode_shizuku)
    HostPrivilege.Mode.ROOT -> c.getString(R.string.settings_priv_mode_root)
    else -> c.getString(R.string.settings_priv_mode_auto)
}

private fun privilegePicker(c: Context, sheets: Sheets, changed: () -> Unit) {
    val modes = listOf(
        HostPrivilege.Mode.OFF,
        HostPrivilege.Mode.AUTO,
        HostPrivilege.Mode.SHIZUKU,
        HostPrivilege.Mode.ROOT,
    )
    val labels = modes.map { privilegeModeLabel(c, it) }
    val now = HostPrivilege.getMode(c)
    sheets.choose(c.getString(R.string.settings_privilege), labels, modes.indexOf(now).coerceAtLeast(0)) { which ->
        KeyboardCapture.bridgeChosen(c)
        HostPrivilege.setMode(c, modes[which], true)
        changed()
    }
}

// ---- 语言 ----

@Composable
internal fun LanguagePage(context: Context, sheets: Sheets, changed: () -> Unit) {
    val current = Device.current(context)
    val activity = context as? Activity
    Group {
        SettingRow(s(R.string.settings_language_app), value = AppLanguage.summary(context)) {
            sheets.choose(
                s(R.string.settings_language),
                AppLanguage.labels(context).toList(),
                AppLanguage.selected(context),
            ) { which ->
                AppLanguage.save(context, AppLanguage.TAGS[which])
                IosFiles.rootsChanged(context)
                activity?.recreate()
            }
        }
        if (current.ios()) {
            SettingRow(
                s(R.string.settings_language_guest),
                value = AppLanguage.guestLabels(context).getOrNull(AppLanguage.guestSelected(context)).orEmpty(),
            ) {
                sheets.choose(
                    s(R.string.settings_language_guest),
                    AppLanguage.guestLabels(context).toList(),
                    AppLanguage.guestSelected(context),
                ) { which ->
                    AppLanguage.saveGuest(context, AppLanguage.TAGS[which])
                    changed()
                }
            }
        }
        Note(s(if (current.ios()) R.string.settings_language_guest_note else R.string.settings_language_note))
    }
    Gap()
}
// ---- 支持 ----

@Composable
internal fun SupportPage(context: Context, sheets: Sheets) {
    val current = Device.current(context)
    val activity = context as? Activity ?: return
    val p = remember { prefs(context) }
    var logState by remember { mutableStateOf(LOG_IDLE) }
    var logText by remember { mutableStateOf<String?>(null) }
    var crashes by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Group {
        SettingRow(s(R.string.settings_feedback), summary = s(R.string.settings_feedback_detail)) {
            val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE
            val device = Build.MANUFACTURER + " " + Build.MODEL + ", " + soc + ", Android " + Build.VERSION.RELEASE
            val version = UpdateCheck.currentVersion(context)
            sheets.choose(
                s(R.string.settings_feedback),
                listOf(
                    s(R.string.feedback_prefill) + "\n" + version + " · " + device,
                    s(R.string.feedback_chooser),
                ),
                0,
            ) { which ->
                val url = if (which == 0) {
                    android.net.Uri.parse("https://github.com/" + UpdateCheck.REPO + "/issues/new").buildUpon()
                        .appendQueryParameter("template", "bug.yml")
                        .appendQueryParameter("version", version)
                        .appendQueryParameter("device", device)
                        .build().toString()
                } else {
                    "https://github.com/" + UpdateCheck.REPO + "/issues/new/choose"
                }
                UpdateCheck.open(context, url)
            }
        }
        SettingRow(
            s(R.string.settings_logs),
            summary = s(
                when (logState) {
                    LOG_ON -> R.string.logs_collecting
                    LOG_DONE -> R.string.settings_logs_detail
                    LOG_FAILED -> R.string.logs_failed
                    else -> R.string.settings_logs_detail
                },
            ),
            help = s(R.string.settings_logs_help),
        ) {
            if (busy) return@SettingRow
            busy = true
            logState = LOG_ON
            Thread {
                var zip: java.io.File? = null
                var failed = false
                try {
                    zip = LogShare.collect(context.applicationContext)
                } catch (e: Exception) {
                    failed = true
                }
                val z = zip
                activity.runOnUiThread {
                    busy = false
                    logState = if (failed || z == null) LOG_FAILED else LOG_DONE
                    if (z != null && !activity.isFinishing) LogShare.share(activity, z)
                }
            }.start()
        }
        SettingRow(s(R.string.logs_text), summary = s(R.string.logs_text_detail)) {
            if (busy) return@SettingRow
            busy = true
            Thread {
                val text = LogShare.excerpt(context.applicationContext)
                activity.runOnUiThread {
                    busy = false
                    logText = text
                }
            }.start()
        }
    }

    var diag by remember { mutableStateOf(false) }
    var diagPrevious by remember { mutableStateOf<String?>(null) }

    Group(s(R.string.settings_developer_diagnostics)) {
        if (current.ios()) {
            SettingRow(s(R.string.net_check), summary = s(R.string.net_check_detail)) { NetworkCheck.show(activity, current) }
            // Off upstream by a marker file only adb could write; here it is on unless turned off.
            val bridgeOff = java.io.File(current.home(context), NetworkLink.DNS_BRIDGE_OFF)
            var bridge by remember { mutableStateOf(!bridgeOff.exists()) }
            ToggleRow(s(R.string.net_dns_bridge), summary = s(R.string.net_dns_bridge_detail), checked = bridge) { on ->
                bridge = on
                if (on) bridgeOff.delete() else runCatching {
                    bridgeOff.parentFile?.mkdirs()
                    bridgeOff.createNewFile()
                }
            }
            val key = IconCache.REBUILD + current.model
            ToggleRow(s(R.string.rebuild_icons), summary = s(R.string.rebuild_icons_detail), checked = p.getBoolean(key, false)) { on ->
                p.edit().putBoolean(key, on).apply()
            }
        }
        SettingRow(s(R.string.diag_title)) {
            diag = true
            diagPrevious = BootDiagnostics.previous(context)
        }
        SettingRow(s(R.string.exit_title), summary = s(R.string.exit_detail)) { ExitReport.preview(activity) }
        if (current.ios()) {
            SettingRow(s(R.string.crashes_title), summary = s(R.string.crashes_detail)) {
                if (crashes == null) crashReport(context, activity) { crashes = it }
            }
        }
    }

    if (diag) DiagDialog(context, diagPrevious, onDismiss = { diag = false })

    logText?.let { text ->
        val lines = text.take(40000)
        EditableDialog(
            title = s(R.string.logs_text),
            hint = s(R.string.logs_text_detail),
            text = lines,
            confirm = s(R.string.exit_share),
            onDismiss = { logText = null },
        ) { edited -> LogShare.shareSummary(activity, edited) }
    }
    crashes?.let { text ->
        MessageDialog(s(R.string.crashes_title), text, onDismiss = { crashes = null })
    }
    Gap()
}

private const val LOG_IDLE = 0
private const val LOG_ON = 1
private const val LOG_DONE = 2
private const val LOG_FAILED = 3

private fun crashReport(context: Context, activity: Activity, done: (String) -> Unit) {
    val device = Device.current(context)
    Thread {
        val entries = try {
            AppCrashes.read(java.io.File(device.home(context), "ikernel.log"))
        } catch (e: Exception) {
            null
        }
        activity.runOnUiThread {
            val text = StringBuilder(context.getString(R.string.crashes_scope, AppCrashes.GROUPS, AppCrashes.LIMIT / 1024))
            if (entries == null) {
                text.append("\n\n").append(context.getString(R.string.crashes_failed))
            } else {
                if (entries.isEmpty()) text.append("\n\n").append(context.getString(R.string.crashes_empty))
                entries.forEach { e ->
                    text.append("\n\n").append(
                        context.getString(
                            if (e.extension) R.string.crashes_extension else R.string.crashes_app,
                            e.process, e.signal, e.count,
                        ),
                    )
                }
            }
            done(text.toString())
        }
    }.start()
}

@Composable
private fun EditableDialog(
    title: String,
    hint: String,
    text: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    PageCard(onDismiss = onDismiss) {
        var body by remember { mutableStateOf(text) }
        AlertTitle(title)
        Text(hint, style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceSecondary)
        Spacer(Modifier.height(10.dp))
        TextField(
            value = body,
            onValueChange = { body = it },
            modifier = Modifier.fillMaxWidth().height(220.dp),
            label = hint,
        )
        AlertButtons(
            listOf(
                GlassDialogButton(appContext.getString(android.R.string.cancel), 0, Runnable { }),
                GlassDialogButton(confirm, 1, Runnable { onConfirm(body) }),
            ),
        ) { onDismiss() }
    }
}

// ---- 关于 ----

@Composable
internal fun AboutPage(context: Context, sheets: Sheets, changed: () -> Unit, go: (SettingPage) -> Unit) {
    val version = UpdateCheck.currentVersion(context)
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val p = remember { prefs(context) }

    Column(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("OpenDroid", style = MiuixTheme.textStyles.title1, color = MiuixTheme.colorScheme.onBackground)
        Text(
            stringResourceVersion(context, version),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onBackgroundVariant,
        )
    }

    Group {
        SettingRow(
            s(R.string.settings_update),
            value = result ?: if (checking) s(R.string.update_checking) else s(R.string.settings_version, version),
        ) {
            if (checking) return@SettingRow
            checking = true
            UpdateCheck.check(context) { newer, error ->
                checking = false
                result = when {
                    error != null -> s(R.string.update_failed, error)
                    newer == null -> s(R.string.update_latest, version)
                    else -> s(R.string.update_available, newer.version)
                }
            }
        }
        ToggleRow(s(R.string.settings_beta), summary = s(R.string.settings_beta_detail), checked = UpdateCheck.beta(context)) { on ->
            UpdateCheck.setBeta(context, on)
            changed()
        }
        Note(s(R.string.settings_beta_note))
    }
    Plain(s(R.string.about_body))
    Group {
        SettingRow(s(R.string.about_source), summary = "github.com/" + UpdateCheck.REPO) { UpdateCheck.open(context, "https://github.com/" + UpdateCheck.REPO) }
        SettingRow(s(R.string.about_releases)) { UpdateCheck.open(context, "https://github.com/" + UpdateCheck.REPO + "/releases") }
        SettingRow(s(R.string.settings_licenses)) { go(SettingPage.Licenses) }
    }
    Plain(s(R.string.about_firmware))
    Plain(s(R.string.about_trademark))
    Gap()
}

private fun stringResourceVersion(c: Context, version: String): String = c.getString(R.string.settings_version, version)

// ---- 许可 ----

@Composable
internal fun LicensesPage(context: Context, sheets: Sheets, go: (SettingPage) -> Unit) {
    Plain(s(R.string.licenses_body))
    Group {
        SettingRow(s(R.string.licenses_gpl), summary = "GPL-3.0-or-later") { go(SettingPage.Text) }
        SettingRow(s(R.string.licenses_notices)) { go(SettingPage.Text) }
    }
    Group(s(R.string.licenses_components)) {
        SettingRow("reims-vgpu", summary = "GPL-2.0-or-later OR LGPL-3.0-or-later") { UpdateCheck.open(context, "https://github.com/steelbrain/reims-vgpu") }
        SettingRow("metal2vulkan", summary = "GPL-2.0-or-later OR LGPL-3.0-or-later") { UpdateCheck.open(context, "https://github.com/steelbrain/metal2vulkan") }
        SettingRow("go-apfs", summary = "Apache-2.0") { UpdateCheck.open(context, "https://github.com/blacktop/go-apfs") }
        SettingRow("lzfse-cgo (LZFSE)", summary = "MIT, BSD-3-Clause") { UpdateCheck.open(context, "https://github.com/blacktop/lzfse-cgo") }
        SettingRow("liblzraven-rs (LZRaven)", summary = "GPL-2.0-or-later") { UpdateCheck.open(context, "https://github.com/GravityLinux/liblzraven-rs") }
        SettingRow("go-plist", summary = "BSD") { UpdateCheck.open(context, "https://github.com/blacktop/go-plist") }
        SettingRow("golang-lru", summary = "MPL-2.0") { UpdateCheck.open(context, "https://github.com/hashicorp/golang-lru") }
        SettingRow("Go", summary = "BSD-3-Clause") { UpdateCheck.open(context, "https://go.dev/LICENSE") }
        SettingRow(s(R.string.licenses_robot), summary = "CC BY 3.0") {
            UpdateCheck.open(context, "https://developer.android.com/distribute/marketing-tools/brand-guidelines")
        }
    }
    Gap()
}

@Composable
internal fun TextAssetPage(context: Context) {
    val text = remember {
        try {
            context.assets.open("LICENSE").bufferedReader().use { SettingsText.reflow(it.readText()) }
        } catch (e: Exception) {
            ""
        }
    }
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        style = MiuixTheme.textStyles.footnote2,
        color = MiuixTheme.colorScheme.onBackground,
    )
}

// ---- 设备（高级）----

@Composable
internal fun AdvancedPage(context: Context, sheets: Sheets, changed: () -> Unit) {
    val current = Device.current(context)
    val activity = context as? Activity ?: return
    val panelPrefs = remember { prefs(context) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }

    var safeAsk by remember { mutableStateOf(false) }
    var setupAsk by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }

    if (Device.PHONE.installed(context)) {
        Group {
            SettingRow(s(R.string.safe_start), summary = s(R.string.safe_detail)) {
                if (working) return@SettingRow
                if (DownloadService.running()) {
                    toast(context, R.string.settings_device_busy)
                } else if (Installer.busy()) {
                    toast(context, Installer.busyMessage())
                } else if (Setup.needed(context)) {
                    activity.startActivity(
                        Intent(context, SetupActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                    )
                    activity.finish()
                } else {
                    safeAsk = true
                }
            }
            if (current.ios() && current.installed(context)) {
                SettingRow(s(R.string.settings_assistant), summary = s(R.string.settings_assistant_detail)) {
                    if (working) return@SettingRow
                    if (DownloadService.running()) {
                        toast(context, R.string.settings_device_busy)
                    } else if (Installer.busy()) {
                        toast(context, Installer.busyMessage())
                    } else {
                        setupAsk = true
                    }
                }
            }
        }
    }
    if (safeAsk) MessageDialog(
        title = s(R.string.safe_start),
        body = s(R.string.safe_detail),
        confirm = s(android.R.string.ok),
        onDismiss = { safeAsk = false },
        onConfirm = {
            working = true
            Thread {
                var failure: String? = null
                try {
                    if (Kernel.safeBoot(context) != Kernel.State.RUNNING) failure = s(R.string.safe_failed)
                } catch (e: Exception) {
                    failure = s(R.string.safe_failed) + " " + e.message
                }
                val error = failure
                activity.runOnUiThread {
                    working = false
                    if (error == null) {
                        activity.startActivity(
                            Intent(context, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                        )
                    } else {
                        Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        },
    )
    if (setupAsk) MessageDialog(
        title = s(R.string.settings_assistant_confirm, current.name),
        body = s(R.string.settings_assistant_keep),
        confirm = s(android.R.string.ok),
        onDismiss = { setupAsk = false },
        onConfirm = {
            working = true
            Thread {
                var done = false
                try {
                    done = Kernel.reopenSetup(context)
                } catch (e: Exception) {
                    // it says so below
                }
                val ok = done
                activity.runOnUiThread {
                    working = false
                    toast(context, if (ok) R.string.settings_assistant_done else R.string.settings_assistant_failed)
                }
            }.start()
        },
    )
    if (current == Device.WATCH) {
        val onCharger = BatteryLink.watchOnCharger(context)
        Group {
            ToggleRow(
                s(R.string.settings_watch_charger),
                summary = s(if (onCharger) R.string.settings_watch_charger_on else R.string.settings_watch_charger_off),
                checked = onCharger,
            ) { on ->
                BatteryLink.setWatchOnCharger(context, on)
                changed()
            }
        }
    }

    Group(s(R.string.settings_advanced)) {
        val serial = Kernel.serial(context)
        SettingRow(
            s(R.string.settings_serial),
            summary = serial ?: s(R.string.settings_serial_default, Kernel.defaultSerial(context)),
        ) {
            sheets.ask(
                s(R.string.settings_serial),
                serial ?: "",
                s(R.string.settings_serial_detail, current.system, Kernel.defaultSerial(context)),
            ) { text ->
                try {
                    Kernel.setSerial(context, text.trim().ifEmpty { null })
                } catch (e: Exception) {
                    toast(context, R.string.settings_device_busy)
                }
                changed()
            }
        }
        SettingRow(
            s(R.string.settings_download_connections),
            summary = FirmwareConnectionChooser.label(context, FirmwareConnectionChooser.get(context)),
            help = s(R.string.settings_download_connections_help),
        ) {
            val choices = FirmwareConnections.CHOICES
            sheets.choose(
                s(R.string.settings_download_connections),
                choices.map { FirmwareConnectionChooser.label(context, it) },
                choices.indexOf(FirmwareConnectionChooser.get(context)).coerceAtLeast(0),
            ) { which ->
                panelPrefs.edit().putInt(FirmwareConnections.KEY, choices[which]).apply()
                changed()
            }
        }
    }

    if (current == Device.PHONE) {
        val home = Kernel.home(context)
        val root = java.io.File(home, "root")
        val key = PackageBootstrap.ENABLED + current.model
        val tweaksKey = PackageBootstrap.TWEAKS_ENABLED + current.model
        // Since 0.14 the package manager is put in from inside the running system: the guest
        // daemon fetches Irisin's release and registers its app there, so there is nothing here
        // to download and unpack. What the switch can check is that the system is up.
        val there = DaemonClient.readLocalBootstrap(root) != null || PackageBootstrap.isInstalled(root)
        var busy by remember { mutableStateOf<String?>(null) }   // the phase being shown, or null
        var asking by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf<String?>(null) }
        // The two downloads under Irisin are this phone's own: the guest on the SE3 could not
        // reach GitHub at all (NSURLErrorDomain -1001), so they are fetched here and written
        // into the system instead of being fetched from inside it.
        val bootstrapThere = java.io.File(root, "private/var/jb/usr/bin").isDirectory()
        var sileoThere by remember {
            mutableStateOf(java.io.File(root, "private/var/jb/Applications/Sileo.app").isDirectory())
        }
        var sileoBusy by remember { mutableStateOf(false) }
        var rootlessAsk by remember { mutableStateOf(false) }
        var rootlessBusy by remember { mutableStateOf<String?>(null) }
        val on = there && panelPrefs.getBoolean(key, false)
        val install = { layout: String ->
            busy = s(R.string.settings_bootstrap_phase_preparing)
            val activity = context as? Activity
            fun show(text: String?) {
                if (text == null) return
                activity?.runOnUiThread { busy = text }
            }
            // What the daemon says of where it is, in words: the phases and, while the package
            // comes down, how much of it is here. bootstrap.install answers only once it is done,
            // which is why the panel used to sit on the first line for the whole download.
            fun words(status: DaemonClient.BootstrapStatus, waited: Long): String? = when (status.phase ?: "") {
                "preparing" -> if (waited >= PREPARING_SLOW_MS) {
                    s(R.string.settings_bootstrap_preparing_slow)
                } else s(R.string.settings_bootstrap_phase_preparing)
                "downloading" -> if (status.totalBytes > 0) s(
                    R.string.settings_bootstrap_phase_downloading_progress,
                    Setup.bytes(status.downloadedBytes),
                    Setup.bytes(status.totalBytes),
                ) else s(R.string.settings_bootstrap_phase_downloading)
                "extracting" -> s(R.string.settings_bootstrap_phase_extracting)
                "installing" -> s(R.string.settings_bootstrap_phase_installing)
                "firmware" -> s(R.string.settings_bootstrap_phase_firmware)
                "packages" -> s(R.string.settings_bootstrap_phase_packages)
                "failed" -> status.message?.takeIf { it.isNotEmpty() }
                    ?: s(R.string.settings_bootstrap_install_failed_title)
                else -> null
            }
            Thread({
                var why: String? = null
                var done = false
                try {
                    val client = DaemonClient.forRoot(root)
                    // The system has to be running: the install is the daemon's to do.
                    if (!DaemonClient.isReachable(root)) {
                        why = null
                        activity?.runOnUiThread {
                            busy = null
                            sheets.info(
                                s(R.string.settings_bootstrap_not_running_title),
                                s(R.string.settings_bootstrap_not_running_message),
                            )
                        }
                        return@Thread
                    }
                    val started = android.os.SystemClock.elapsedRealtime()
                    fun waited(): Long = android.os.SystemClock.elapsedRealtime() - started
                    var following = true
                    val follower = Thread({
                        while (following) {
                            try {
                                show(words(client.bootstrapStatus(DaemonClient.PROBE_TIMEOUT_MS), waited()))
                            } catch (e: java.io.IOException) {
                                // The daemon is busy with the install: ask again on the next turn.
                            }
                            try {
                                Thread.sleep(300)
                            } catch (e: InterruptedException) {
                                return@Thread
                            }
                        }
                    }, "irisin-status").apply { isDaemon = true }
                    follower.start()
                    try {
                        client.installBootstrap(layout, false, null) { status -> show(words(status, waited())) }
                    } finally {
                        following = false
                    }
                    done = true
                } catch (e: java.io.IOException) {
                    why = e.message ?: e.toString()
                }
                activity?.runOnUiThread {
                    busy = null
                    if (done) {
                        panelPrefs.edit().putBoolean(key, true).apply()
                        changed()
                    } else {
                        failed = why ?: s(R.string.settings_bootstrap_install_failed_title)
                    }
                }
            }, "irisin-install").start()
        }
        Group {
            ToggleRow(
                s(R.string.settings_packages),
                summary = busy ?: s(R.string.settings_packages_detail),
                checked = on,
                enabled = busy == null,
            ) { want ->
                if (!want) {
                    panelPrefs.edit().putBoolean(key, false).putBoolean(tweaksKey, false).apply()
                    changed()
                } else if (there) {
                    panelPrefs.edit().putBoolean(key, true).apply()
                    changed()
                } else {
                    asking = true
                }
            }
            if (on) {
                ToggleRow(
                    s(R.string.settings_tweaks),
                    summary = s(R.string.settings_tweaks_detail),
                    checked = panelPrefs.getBoolean(tweaksKey, false),
                ) { want ->
                    panelPrefs.edit().putBoolean(tweaksKey, want).apply()
                    changed()
                }
            }
            SettingRow(
                s(R.string.settings_sileo),
                summary = when {
                    sileoBusy -> s(R.string.settings_sileo_working)
                    sileoThere -> s(R.string.settings_sileo_there)
                    !bootstrapThere -> s(R.string.settings_sileo_need_bootstrap)
                    else -> s(R.string.settings_sileo_detail)
                },
            ) {
                if (sileoBusy) return@SettingRow
                if (!bootstrapThere) {
                    toast(context, R.string.settings_sileo_need_bootstrap)
                    return@SettingRow
                }
                sileoBusy = true
                val activity = context as? Activity
                Thread({
                    val put = try {
                        GuestFiles.installSileo(context, root)
                    } catch (e: Exception) {
                        -1
                    }
                    activity?.runOnUiThread {
                        sileoBusy = false
                        if (put > 0) {
                            sileoThere = true
                            toast(context, R.string.settings_sileo_done)
                        } else {
                            toast(context, R.string.settings_sileo_failed)
                        }
                    }
                }, "sileo-install").start()
            }
            SettingRow(
                s(R.string.settings_rootless),
                summary = when {
                    rootlessBusy != null -> rootlessBusy!!
                    PackageBootstrap.isInstalled(root) -> s(R.string.settings_rootless_there)
                    else -> s(R.string.settings_rootless_detail)
                },
            ) {
                if (rootlessBusy != null) return@SettingRow
                rootlessAsk = true
            }
            Note(s(R.string.display_next_boot))
        }
        if (rootlessAsk) MessageDialog(
            title = s(R.string.settings_rootless_confirm),
            body = s(R.string.settings_rootless_warning),
            confirm = s(R.string.settings_rootless_start),
            onDismiss = { rootlessAsk = false },
        ) {
            rootlessAsk = false
            rootlessBusy = s(R.string.settings_rootless_downloading, "0%")
            val activity = context as? Activity
            Thread({
                var why: String? = null
                try {
                    val fwprep = java.io.File(context.applicationInfo.nativeLibraryDir, "libfwprep.so")
                    val dir = PackageDownload.dir(home)
                    val items = PackageDownload.items(fwprep)
                    val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
                    PackageDownload.fetch(
                        items,
                        dir,
                        PackageDownload.https("OpenDroid"),
                        { done, total ->
                            val percent = if (total > 0) "${done * 100 / total}%" else ""
                            activity?.runOnUiThread {
                                rootlessBusy = s(R.string.settings_rootless_downloading, percent)
                            }
                        },
                        cancelled,
                    )
                    activity?.runOnUiThread { rootlessBusy = s(R.string.settings_rootless_installing) }
                    PackageBootstrap.installOrRefresh(PackageBootstrap.archive(fwprep, dir), root, true)
                } catch (e: Exception) {
                    why = e.message ?: e.toString()
                }
                activity?.runOnUiThread {
                    rootlessBusy = null
                    if (why == null) {
                        toast(context, R.string.settings_rootless_done)
                        changed()
                    } else {
                        failed = s(R.string.settings_rootless_failed, why ?: "")
                    }
                }
            }, "rootless-install").start()
        }
        if (asking) MessageDialog(
            title = s(R.string.settings_packages_confirm),
            body = s(R.string.settings_packages_warning),
            confirm = s(R.string.settings_packages_enable),
            onDismiss = { asking = false },
        ) {
            asking = false
            sheets.choose(
                s(R.string.settings_bootstrap_install_title),
                listOf(
                    s(R.string.settings_bootstrap_layout_roothide_recommended),
                    s(R.string.settings_bootstrap_layout_rootless_deprecated),
                ),
                0,
            ) { which ->
                install(if (which == 0) DaemonClient.LAYOUT_ROOTHIDE else DaemonClient.LAYOUT_ROOTLESS)
            }
        }
        failed?.let { why ->
            MessageDialog(
                title = s(R.string.settings_bootstrap_install_failed_title),
                body = s(R.string.settings_bootstrap_install_failed, why),
                copy = true,
                onDismiss = { failed = null },
            )
        }
    }

    // One row per install, so "iPhone SE · iOS 18.6.1" and "iPhone 14 Pro Max · iOS 27.2.1" are
    // two systems that can be deleted apart.
    val installed = Instances.list(context).filter { Instances.installed(it, context) }
    if (installed.isNotEmpty()) {
        Group {
            SettingRow(s(R.string.settings_delete_system), summary = s(R.string.settings_delete_system_detail)) {
                sheets.choose(
                    s(R.string.settings_delete_system_choose),
                    installed.map { installLabel(it) },
                    0,
                ) { which -> confirmDelete = installed[which].id }
            }
        }
    }

    confirmDelete?.let { id ->
        val install = Instances.byId(context, id)
        if (install == null) {
            confirmDelete = null
            return@let
        }
        val now = id == Instances.active(context)?.id
        val kind = Instances.kind(install)
        val name = installLabel(install)
        MessageDialog(
            title = s(R.string.settings_delete_system_confirm, kind.system, name),
            body = s(R.string.settings_delete_system_confirm_detail, name) +
                if (now) "\n\n" + s(R.string.settings_delete_system_running, name) else "",
            confirm = s(R.string.settings_delete_system_delete),
            danger = true,
            onDismiss = { confirmDelete = null },
            onConfirm = {
                if (DownloadService.running()) {
                    toast(context, R.string.settings_device_busy)
                } else if (Installer.busy()) {
                    toast(context, Installer.busyMessage())
                } else {
                    Thread {
                        try {
                            Installer.between(Callable { Kernel.deleteSystem(context, install) })
                        } catch (e: Exception) {
                            // the task reports it
                        }
                        activity.runOnUiThread {
                            if (now && Instances.installed(install, context)) {
                                // The images are still there, so the system still boots: open it.
                                activity.startActivity(
                                    Intent(context, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                                )
                            } else {
                                // Deleted: this page and the home behind it are built again. The
                                // guide's first page is for a first run, not for a deletion.
                                confirmDelete = null
                                changed()
                            }
                        }
                    }.start()
                }
            },
        )
    }
    Gap()
}

/**
 * Boot and display diagnostics where the rest of the settings are, not in the old activity: the
 * numbers come back once a second while it is open, and the report kept from the last restart can
 * be read and dropped.
 */
@Composable
private fun DiagDialog(context: Context, previous: String?, onDismiss: () -> Unit) {
    var report by remember { mutableStateOf(BootDiagnostics.summary(context, Kernel.stats)) }
    var old by remember { mutableStateOf(previous) }
    var showingOld by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            if (!showingOld) report = BootDiagnostics.summary(context, Kernel.stats)
        }
    }

    val buttons = if (showingOld) {
        listOf(
            GlassDialogButton(
                s(R.string.exit_clear), 2,
                Runnable {
                    BootDiagnostics.clearPrevious(context, old)
                    old = null
                    showingOld = false
                },
            ),
            GlassDialogButton(s(android.R.string.cancel), 0, Runnable { showingOld = false }),
        )
    } else {
        buildList {
            if (old != null) add(GlassDialogButton(s(R.string.boot_previous), 0, Runnable { showingOld = true }))
            add(GlassDialogButton(s(android.R.string.ok), 1, Runnable { }))
        }
    }
    PageCard(onDismiss = onDismiss) {
        AlertTitle(s(if (showingOld) R.string.boot_previous else R.string.diag_title))
        AlertBody(if (showingOld) old ?: "" else report)
        AlertButtons(buttons) { onDismiss() }
    }
}
