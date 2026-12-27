// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.haooz.softglass.backdrop.backdrops.LayerBackdrop
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.shape.ContinuousCapsule
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box as BoxLayout

/**
 * The app's first screen: the devices installed here, the settings, and the way to add another.
 * It is built with MIUIX, and its bar is the floating capsule the reference app draws, in glass.
 * iOS (and the other systems) open from here, each in a task of its own, so ending one leaves
 * this screen where it was.
 */
class HomeActivity : ComponentActivity() {

    private val tick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        setContent {
            val dark = isDark(this)
            val controller = remember { ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light) }
            MiuixTheme(controller = controller) { Home(tick.intValue) }
        }
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++   // a system may have been installed, or removed, while we were away
    }

    private fun isDark(c: Context): Boolean = when (ThemePrefs.mode(c)) {
        ThemePrefs.DARK -> true
        ThemePrefs.LIGHT -> false
        else -> (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
    }
}

// ---- the screens ----

private sealed interface Route {
    data object Devices : Route
    data object SettingsIndex : Route
    data object PickKind : Route
    data class PickModel(val kind: Device) : Route
    data class PickVersion(val kind: Device, val model: String) : Route
}

/** The kinds in the order the add page lists them. */
private val KINDS = listOf(Device.PHONE, Device.PAD, Device.MAC, Device.WATCH, Device.TV, Device.HOMEVIEW)

@Composable
private fun Home(refresh: Int) {
    val context = LocalContext.current
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    var tab by remember { mutableIntStateOf(0) }
    var route by remember { mutableStateOf<Route>(Route.Devices) }

    val backdrop = rememberLayerBackdrop()
    val barStyle = rememberBarGlassStyle(dark)
    val effects = remember(barStyle) { barGlassEffects(barStyle) }

    BackHandler(enabled = route != Route.Devices) {
        route = when (val r = route) {
            is Route.PickVersion -> Route.PickModel(r.kind)
            is Route.PickModel -> Route.PickKind
            is Route.PickKind -> Route.Devices
            else -> Route.Devices
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Wallpaper(dark)
            when (val r = route) {
                Route.Devices -> if (tab == 0) DevicesPage(refresh, dark) else SettingsIndexPage(dark)
                Route.SettingsIndex -> SettingsIndexPage(dark)
                Route.PickKind -> PickKindPage(dark, onBack = { route = Route.Devices }) {
                    route = Route.PickModel(it)
                }
                is Route.PickModel -> PickModelPage(r.kind, dark, onBack = { route = Route.PickKind }) {
                    route = Route.PickVersion(r.kind, it)
                }
                is Route.PickVersion -> PickVersionPage(r.kind, r.model, dark, onBack = {
                    route = Route.PickModel(r.kind)
                }) {
                    route = Route.Devices
                    tab = 0
                }
            }
        }

        if (route == Route.Devices) {
            BottomBar(
                tab = tab,
                dark = dark,
                backdrop = backdrop,
                effects = effects,
                onSelect = { tab = it },
                onAdd = {
                    tab = 0
                    route = Route.PickKind
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** A wallpaper, so the glass has something to bend: a soft gradient with two glows. */
@Composable
private fun Wallpaper(dark: Boolean) {
    val base = if (dark) Color(0xFF111114) else Color(0xFFF2F3F7)
    val a = if (dark) Color(0xFF1B2340) else Color(0xFFD8E4FF)
    val b = if (dark) Color(0xFF2A1B33) else Color(0xFFFFE3D6)
    Canvas(Modifier.fillMaxSize()) {
        drawRect(base)
        drawCircle(Brush.radialGradient(listOf(a, Color.Transparent), center = Offset(size.width * 0.15f, size.height * 0.1f), radius = size.width * 0.9f), radius = size.width * 0.9f, center = Offset(size.width * 0.15f, size.height * 0.1f))
        drawCircle(Brush.radialGradient(listOf(b, Color.Transparent), center = Offset(size.width * 0.9f, size.height * 0.55f), radius = size.width * 0.8f), radius = size.width * 0.8f, center = Offset(size.width * 0.9f, size.height * 0.55f))
    }
}

@Composable
private fun DevicesPage(refresh: Int, dark: Boolean) {
    val context = LocalContext.current
    // Installed: a device's root is there. Read on every visit, which is what refresh counts.
    val installed = remember(refresh) { KINDS.filter { it.installed(context) } }
    val current = remember(refresh) { Device.selected(context) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text(
            string(R.string.home_devices),
            modifier = Modifier.padding(start = 24.dp, top = 18.dp, end = 24.dp, bottom = 6.dp),
            style = MiuixTheme.textStyles.title1,
            color = MiuixTheme.colorScheme.onBackground,
        )
        Text(
            string(R.string.home_devices_detail),
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onBackgroundVariant,
        )
        if (installed.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    string(R.string.home_empty),
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(installed) { device ->
                    DeviceCard(
                        device = device,
                        dark = dark,
                        isCurrent = device == current,
                        onClick = { boot(context, device) },
                        onLongClick = { settings(context, device) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeviceCard(device: Device, dark: Boolean, isCurrent: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MiuixTheme.colorScheme.surface)
            .border(1.dp, Color.White.copy(alpha = if (dark) 0.06f else 0.7f), shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(16.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(96.dp),
            contentAlignment = Alignment.Center,
        ) {
            DeviceGlyph(device, tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            device.name,
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            device.system + " " + device.version,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            maxLines = 1,
        )
        if (isCurrent) {
            Spacer(Modifier.height(6.dp))
            Text(
                string(R.string.home_current),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SettingsIndexPage(dark: Boolean) {
    val context = LocalContext.current
    val device = remember { Device.current(context) }
    val rows = buildList {
        add(string(R.string.settings_cat_display) to "DISPLAY")
        if (device.ios() || device == Device.MAC) add(string(R.string.settings_cat_controls) to "CONTROLS")
        if (device.supportsIpa() || device == Device.MAC) add(string(R.string.settings_cat_apps) to "APPS")
        add(string(R.string.settings_cat_hardware) to "HARDWARE")
        add(string(R.string.settings_language) to "LANGUAGE")
        add(string(R.string.settings_cat_support) to "SUPPORT")
        add(string(R.string.settings_cat_about) to "ABOUT")
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text(
            string(R.string.home_settings),
            modifier = Modifier.padding(start = 24.dp, top = 18.dp, end = 24.dp, bottom = 6.dp),
            style = MiuixTheme.textStyles.title1,
            color = MiuixTheme.colorScheme.onBackground,
        )
        Text(
            device.name + " · " + device.system + " " + device.version,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onBackgroundVariant,
        )
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp)) {
            items(rows) { (title, page) ->
                CardRow(title = title, onClick = { openSettingsPage(context, page) })
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun CardRow(title: String, subtitle: String? = null, noteColor: Color? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MiuixTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
            if (subtitle != null) Text(
                subtitle,
                style = MiuixTheme.textStyles.footnote2,
                color = noteColor ?: MiuixTheme.colorScheme.onSurfaceSecondary,
            )
        }
        Text("›", style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.onSurfaceSecondary)
    }
}

// ---- adding a device: kind, then model, then firmware ----

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Text("‹", style = MiuixTheme.textStyles.title1, color = MiuixTheme.colorScheme.onBackground)
        }
        Text(title, style = MiuixTheme.textStyles.title2, color = MiuixTheme.colorScheme.onBackground)
    }
}

@Composable
private fun PickKindPage(dark: Boolean, onBack: () -> Unit, onPick: (Device) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PageHeader(string(R.string.home_add_title), onBack)
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(KINDS) { kind ->
                val installed = kind.installed(context)
                val shape = RoundedCornerShape(26.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(MiuixTheme.colorScheme.surface)
                        .border(1.dp, Color.White.copy(alpha = if (dark) 0.06f else 0.7f), shape)
                        .clickable { onPick(kind) }
                        .padding(16.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
                        DeviceGlyph(kind, tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(52.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(kind.kind, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                    Text(
                        string(if (installed) R.string.home_installed else R.string.home_not_installed),
                        style = MiuixTheme.textStyles.footnote2,
                        color = if (installed) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.onSurfaceSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PickModelPage(kind: Device, dark: Boolean, onBack: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PageHeader(string(R.string.home_pick_model), onBack)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)) {
            if (kind == Device.PHONE) {
                items(Device.MODELS.toList()) { row ->
                    val has = Ipsw.has(context, row[0])
                    CardRow(
                        title = row[1],
                        subtitle = row[0] + " · " + row[2] + (if (has) "" else " · " + string(R.string.home_no_firmware)),
                    ) { onPick(row[0]) }
                    Spacer(Modifier.height(10.dp))
                }
            } else {
                item {
                    CardRow(title = kind.name, subtitle = kind.model + " · " + kind.system + " " + kind.version) {
                        onPick(kind.model)
                    }
                }
            }
        }
    }
}

@Composable
private fun PickVersionPage(kind: Device, model: String, dark: Boolean, onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    // The newest first; a note under a version says what it does here, as the picker says it.
    val versions = remember(kind, model) {
        if (kind == Device.PHONE) {
            Ipsw.of(context, model).sortedWith { a, b ->
                val x = Ipsw.version(a.version)
                val y = Ipsw.version(b.version)
                var c = 0
                for (i in 0 until 3) if (x[i] != y[i]) { c = y[i].compareTo(x[i]); break }
                c
            }
        } else {
            listOf(Ipsw.Entry(kind.version, kind.build, kind.ipswSize, kind.ipswUrl))
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PageHeader(string(R.string.home_pick_version), onBack)
        if (versions.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(string(R.string.home_no_firmware), style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onBackgroundVariant)
            }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)) {
            items(versions) { entry ->
                val note = versionNote(context, kind, model, entry.version,
                        if (dark) Color.White else Color.Black)
                CardRow(
                    title = entry.label(),
                    subtitle = note?.first,
                    noteColor = note?.second,
                ) {
                    install(context, kind, model, entry)
                    onDone()
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/**
 * What a model's firmware does here: the sentence, and whether it works (white), is untested or
 * partly broken (yellow), or does not work yet (red). Null where nothing is known.
 */
private fun versionNote(
    context: Context, kind: Device, model: String, version: String, white: Color,
): Pair<String, Color>? {
    if (kind != Device.PHONE) return null
    val yellow = Color(0xFFF5A623)
    val red = Color(0xFFFF453A)
    if (version == "27.2.1") return when (model) {
        "iPhone14,3" -> context.getString(R.string.iphone_note_touch) to yellow
        "iPhone14,8", "iPhone15,2" -> context.getString(R.string.iphone_note_untested) to yellow
        "iPhone14,7", "iPhone15,3" -> context.getString(R.string.iphone_note_tested) to white
        else -> null
    }
    if (version == "18.6.1") return (if (model == "iPhone14,6")
        context.getString(R.string.iphone_note_se3_fixing) to yellow
    else context.getString(R.string.iphone_note_unsupported) to red)
    if (version == "26.5" || version == "27.3")
        return context.getString(R.string.iphone_note_unsupported) to red
    return null
}

// ---- going somewhere ----

private fun boot(context: Context, device: Device) {
    val app = context.applicationContext
    Device.select(app, device)
    context.startActivity(Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
}

private fun settings(context: Context, device: Device) {
    Device.select(context.applicationContext, device)
    context.startActivity(Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun openSettingsPage(context: Context, page: String) {
    context.startActivity(Intent(context, SettingsActivity::class.java)
        .putExtra("page", page)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** The device is chosen and the app opened: the guide (Setup) takes it from the firmware on. */
private fun install(context: Context, kind: Device, model: String, entry: Ipsw.Entry) {
    val app = context.applicationContext
    if (kind == Device.PHONE) {
        Device.selectPhone(app, model, entry.version, entry.build, entry.bytes, entry.url)
        Device.select(app, Device.PHONE)
    } else {
        Device.select(app, kind)
    }
    boot(context, kind)
}

// ---- the bar: the reference app's floating capsule, to the pixel, with a ball to add ----

private object BarMetrics {
    val ItemWidth = 76.dp
    val ItemHeight = 50.dp
    val CapsulePadding = 4.dp
    val CircleSize = 54.dp
    val CircleGap = 12.dp
    val BottomMargin = 14.dp
}

private val BarRadius = 28.dp

private val BarTabs = listOf("devices" to BarGlyph.Devices, "settings" to BarGlyph.Settings)

@Composable
private fun BottomBar(
    tab: Int,
    dark: Boolean,
    backdrop: LayerBackdrop,
    effects: GlassEffectScope.() -> Unit,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val capsuleShape = RoundedCornerShape(BarRadius)
    val sliderShape = RoundedCornerShape(BarMetrics.ItemHeight / 2)

    val surface = if (dark) Color(0xFF2C2C2C) else Color.White
    val highlightColor = if (dark) Color(0xFF4C4C4C) else Color(0xFFE8E8E8)
    val borderBrush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.04f)),
    )

    // The slider follows the finger while dragging, then springs into the slot it landed in.
    val itemWidthPx = with(LocalDensity.current) { BarMetrics.ItemWidth.toPx() }
    var dragging by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val pillAnim = remember { Animatable(0f) }
    var pillAnimating by remember { mutableStateOf(false) }
    val rest = animateFloatAsState(
        targetValue = itemWidthPx * tab.coerceIn(0, 1),
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.85f),
        label = "pill",
    )
    val sliderX = when {
        dragging -> dragX
        pillAnimating -> pillAnim.value
        else -> rest.value
    }

    var pressed by remember { mutableStateOf(false) }
    val sliderScale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = tween(180),
        label = "sliderScale",
    )
    val sliderColor by animateColorAsState(
        targetValue = if (pressed) lerp(highlightColor, Color.Black, 0.12f) else highlightColor,
        animationSpec = tween(180),
        label = "sliderColor",
    )

    val capsuleWidth = BarMetrics.ItemWidth * 2 + BarMetrics.CapsulePadding * 2
    val capsuleHeight = BarMetrics.ItemHeight + BarMetrics.CapsulePadding * 2
    val labels = listOf(string(R.string.home_devices), string(R.string.home_settings))

    Row(
        modifier = modifier.padding(bottom = bottomInset + BarMetrics.BottomMargin),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BarMetrics.CircleGap),
    ) {
        Box(
            modifier = Modifier
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitFirstDown(requireUnconsumed = false)
                            pressed = true
                            while (true) {
                                val event = awaitPointerEvent()
                                if (!event.changes.any { it.pressed }) break
                            }
                            pressed = false
                        }
                    }
                }
                .pointerInput(itemWidthPx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            dragging = false
                            val target = if (dragX >= itemWidthPx / 2f) 1 else 0
                            pillAnimating = true
                            scope.launch {
                                pillAnim.snapTo(dragX)
                                pillAnim.animateTo(
                                    targetValue = itemWidthPx * target,
                                    animationSpec = spring(stiffness = 380f, dampingRatio = 0.85f),
                                )
                                pillAnimating = false
                            }
                            onSelect(target)
                        },
                        onDragCancel = {
                            dragging = false
                            pillAnimating = false
                        },
                        onHorizontalDrag = { change, drag ->
                            change.consume()
                            if (!dragging) {
                                dragging = true
                                dragX = itemWidthPx * tab.coerceIn(0, 1)
                            }
                            dragX = (dragX + drag).coerceIn(0f, itemWidthPx)
                        },
                    )
                }
                .width(capsuleWidth)
                .height(capsuleHeight)
                .drawBackdrop(backdrop = backdrop, shape = { ContinuousCapsule() }, effects = effects)
                .border(width = 1.dp, brush = borderBrush, shape = capsuleShape),
        ) {
            Box(
                modifier = Modifier.matchParentSize().padding(BarMetrics.CapsulePadding),
            ) {
                Box(
                    modifier = Modifier
                        .height(BarMetrics.ItemHeight)
                        .width(BarMetrics.ItemWidth)
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                placeable.place(sliderX.toInt(), 0)
                            }
                        }
                        .graphicsLayer {
                            scaleX = sliderScale
                            scaleY = sliderScale
                        }
                        .clip(sliderShape)
                        .background(sliderColor),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BarTabs.forEachIndexed { index, (_, glyph) ->
                        CapsuleItem(
                            label = labels[index],
                            glyph = glyph,
                            selected = tab == index,
                            dimmed = pressed,
                            dark = dark,
                            width = BarMetrics.ItemWidth,
                            onClick = { onSelect(index) },
                        )
                    }
                }
            }
        }

        // The ball: another device
        Box(
            modifier = Modifier
                .size(BarMetrics.CircleSize)
                .drawBackdrop(backdrop = backdrop, shape = { ContinuousCapsule() }, effects = effects)
                .border(width = 1.dp, brush = borderBrush, shape = CircleShape)
                .clickable { onAdd() },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(22.dp)) {
                val u = size.width / 24f
                val stroke = 1.8f * u
                val cx = 12f * u
                val cy = 12f * u
                drawLine(Color.White, Offset(cx, cy - 6f * u), Offset(cx, cy + 6f * u), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(Color.White, Offset(cx - 6f * u, cy), Offset(cx + 6f * u, cy), strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun CapsuleItem(
    label: String,
    glyph: BarGlyph,
    selected: Boolean,
    width: Dp,
    dark: Boolean,
    dimmed: Boolean = false,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(
        targetValue = when {
            selected && dimmed -> (if (dark) Color.White else Color.Black).copy(alpha = 0.55f)
            selected -> if (dark) Color.White else Color.Black
            else -> if (dark) Color(0xE6FFFFFF) else Color(0xE6000000)
        },
        animationSpec = tween(200),
        label = "tabTint",
    )
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .width(width)
            .height(BarMetrics.ItemHeight)
            .clip(RoundedCornerShape(BarMetrics.ItemHeight / 2))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BarIcon(kind = glyph, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(text = label, style = MiuixTheme.textStyles.footnote2, color = tint)
    }
}

private enum class BarGlyph { Devices, Settings }

/** Icons on the bar: a 24 grid, about 1.8 dp of stroke, round caps, as the reference draws them. */
@Composable
private fun BarIcon(kind: BarGlyph, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val u = size.width / 24f
        val stroke = Stroke(width = 1.8f * u, cap = StrokeCap.Round)
        when (kind) {
            BarGlyph.Devices -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(5.2f * u, 2.8f * u),
                    size = Size(13.6f * u, 18.4f * u),
                    cornerRadius = CornerRadius(3.4f * u, 3.4f * u),
                    style = stroke,
                )
                drawLine(tint, Offset(10.4f * u, 18.2f * u), Offset(13.6f * u, 18.2f * u),
                    strokeWidth = 1.8f * u, cap = StrokeCap.Round)
            }
            BarGlyph.Settings -> {
                val c = Offset(12f * u, 12f * u)
                drawCircle(tint, radius = 6.6f * u, center = c, style = Stroke(1.8f * u))
                for (k in 0 until 8) {
                    rotate(45f * k, c) {
                        drawLine(tint, Offset(12f * u, 2.6f * u), Offset(12f * u, 5.4f * u),
                            strokeWidth = 1.8f * u, cap = StrokeCap.Round)
                    }
                }
            }
        }
    }
}

/** The device drawn small: a phone, a tablet, a laptop, a watch, a TV, or the HomeView's square. */
@Composable
private fun DeviceGlyph(device: Device, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()
        fun frame(width: Float, height: Float, radius: Float) {
            val x = (w - width) / 2
            val y = (h - height) / 2
            drawRoundRect(tint, Offset(x, y), Size(width, height),
                androidx.compose.ui.geometry.CornerRadius(radius), style = Stroke(stroke))
        }
        when (device) {
            Device.PHONE -> frame(w * 0.46f, h * 0.82f, w * 0.09f)
            Device.PAD -> frame(w * 0.66f, h * 0.78f, w * 0.08f)
            Device.MAC -> {
                frame(w * 0.70f, h * 0.48f, w * 0.05f)
                drawLine(tint, Offset(w * 0.18f, h * 0.72f), Offset(w * 0.82f, h * 0.72f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
            Device.WATCH -> {
                frame(w * 0.52f, h * 0.52f, w * 0.14f)
                drawLine(tint, Offset(w * 0.38f, h * 0.20f), Offset(w * 0.38f, h * 0.30f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.20f), Offset(w * 0.62f, h * 0.30f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.70f), Offset(w * 0.38f, h * 0.80f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.70f), Offset(w * 0.62f, h * 0.80f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
            Device.TV -> {
                frame(w * 0.80f, h * 0.50f, w * 0.05f)
                drawLine(tint, Offset(w * 0.40f, h * 0.72f), Offset(w * 0.36f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.60f, h * 0.72f), Offset(w * 0.64f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
            Device.HOMEVIEW -> frame(w * 0.74f, h * 0.56f, w * 0.16f)
        }
    }
}

/** The activity's strings; the layout is the same in each language. */
@Composable
private fun string(id: Int): String = LocalContext.current.getString(id)