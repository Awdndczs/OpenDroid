// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clipToBounds
import kotlin.math.abs
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.haooz.softglass.backdrop.backdrops.LayerBackdrop
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.State
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import java.util.concurrent.Callable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.unit.sp
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.shape.ContinuousCapsule
import dev.idroid.panel.ui.Sign
import dev.idroid.panel.ui.Signs
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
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

    private companion object {
        /** The fine-location ask that makes Android show SSIDs and scan results. */
        const val NEARBY_WIFI_REQUEST = 21
    }

    private val tick = mutableIntStateOf(0)
    // A request for the settings page (the launcher's long press, the quick actions' switch):
    // the home is this task, so it turns its own page rather than opening another one.
    private val jump = mutableIntStateOf(0)
    // Every modal the app raises (the update offer included) is drawn here, on the glass card.
    private val glassDialog = mutableStateOf<GlassDialogModel?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        appContext = applicationContext
        CrashGuard.install(applicationContext)
        // 欢迎页先要权限：一进门就把跑系统要用的清单一次问完（定位、通知、本地网络、蓝牙、
        // 相机、麦克风、电话状态），等系统画面出来了再问，对话框就盖在客体脸上了。
        // 但系统的对话框不先压上来：先摆一张卡片说明白每一项是干什么用的，点了才问。
        // 只问第一回：拒了就是用户答过了，之后靠设置里的权限行补，不再每次启动弹。
        if (!StartPermissions.asked(this)) {
            // 权限已经全在系统里了（换机恢复、或者用户自己给过），就没有要解释的东西，也不再问。
            if (StartPermissions.wanted(this).isEmpty()) StartPermissions.markAsked(this)
            else permissionsNotePending = true
        } else if (!atWelcome()) {
            // 老用户补定位：Wi-Fi 名字和邻居列表要它。
            askForNearbyWifi()
        }
        // A newer build on GitHub: the offer is raised at the start, once a process.
        UpdateCheck.onLaunch(this)
        val asked = intent?.getBooleanExtra("settings", false) == true
        if (asked) {
            jump.intValue++
            intent.removeExtra("settings")
        }
        // 上次打开的系统：开关开着就这一次直接进去；它自己一个任务，所以首页还是回来时的那页。
        // 来要设置的那一次不开：设置是这次要看的，系统留在它自己的任务里。
        if (!asked && LaunchPrefs.openLast(this)) {
            Instances.lastOpened(this)?.takeIf { Instances.installed(it, this) }?.let {
                Instances.activate(applicationContext, it.id)
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        setContent {
            val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
            DisposableEffect(Unit) {
                GlassDialogs.presenter = { model ->
                    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) glassDialog.value = model
                    else main.post { glassDialog.value = model }
                }
                onDispose { GlassDialogs.presenter = null }
            }
            val dark = isDark(this)
            val controller = remember { ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light) }
            // 说明页先上，系统的权限清单等它被点过再要：两张卡片不叠在一起，用户先知道为什么。
            LaunchedEffect(Unit) {
                if (permissionsNotePending) {
                    permissionsNotePending = false
                    glassDialog.value = startPermissionsDialog()
                }
            }
            MiuixTheme(controller = controller) {
                Home(tick.intValue, jump.intValue) {
                    glassDialog.value?.let { model -> GlassDialogOverlay(model) { glassDialog.value = null } }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("settings", false)) {
            jump.intValue++
            intent.removeExtra("settings")
        }
    }

    /** 第一次进门要摆的那张说明卡片：先讲清楚，再让系统的清单压上来。 */
    private var permissionsNotePending = false

    /**
     * 为什么要这些权限：每一项都是跑系统时当场要用的，摆在欢迎页上一次问完，就不会在客体的
     * 画面上盖一层系统对话框。点“全部允许”才发请求，点“以后再说”就是答过了。
     */
    private fun startPermissionsDialog(): GlassDialogModel {
        val model = GlassDialogModel()
        model.title = getString(R.string.start_permissions_title)
        model.message = getString(R.string.start_permissions_body)
        model.onCancel = Runnable { StartPermissions.markAsked(this) }
        model.buttons.add(
            GlassDialogButton(getString(R.string.start_permissions_allow), 1, Runnable {
                StartPermissions.markAsked(this)
                // 卡片已经画出来了，窗口是挂好的，这时要不会被系统吞掉。
                StartPermissions.ask(this)
            })
        )
        model.buttons.add(
            GlassDialogButton(getString(R.string.start_permissions_later), 0, Runnable {
                StartPermissions.markAsked(this)
            })
        )
        return model
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++   // a system may have been installed, or removed, while we were away
    }

    /** Whether this launch opens on the welcome page: nothing installed, and it was never seen. */
    private fun atWelcome(): Boolean =
        Instances.list(applicationContext).isEmpty() && !LaunchPrefs.welcomeShown(applicationContext)

    /**
     * Android hides the SSID of the network in use and returns no scan results at all unless
     * this app holds fine location (and the device's location switch is on): the guest would
     * fall back to the made-up "Android Wi-Fi" name and list no neighbours. Asked once at the
     * home, then the link is refreshed so "nearby" appears without a restart.
     */
    private fun askForNearbyWifi() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) return
        requestPermissions(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            NEARBY_WIFI_REQUEST,
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == NEARBY_WIFI_REQUEST || requestCode == StartPermissions.REQUEST) WifiLink.refresh()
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
    /** The official welcome, the first time the app is opened and there is no device yet. */
    data object Welcome : Route
    data object PickKind : Route
    /** [welcome]: its back leads to the welcome, which is where this kind was chosen. */
    data class PickModel(val kind: Device, val welcome: Boolean = false) : Route
    data class PickVersion(val kind: Device, val model: String, val welcome: Boolean = false) : Route
    /** A device picked: its firmware comes down here, before the system is opened. */
    data class Download(val install: Instances.Instance) : Route
}

/**
 * How deep a page is: a page the one before it opened comes in from the right edge, and going
 * back takes it off the same edge, as the settings' pages do.
 */
private fun depth(route: Route): Int = when (route) {
    Route.Devices, Route.Welcome -> 0
    Route.PickKind -> 1
    is Route.PickModel -> 2
    is Route.PickVersion -> 3
    is Route.Download -> 4
}

/** The kinds in the order the add page lists them. */
internal val KINDS = listOf(Device.PHONE, Device.PAD, Device.MAC, Device.WATCH, Device.TV, Device.VISION, Device.HOMEVIEW)

@Composable
private fun Home(refresh: Int, jump: Int = 0, overlay: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    // Nothing installed yet, and the welcome has never been seen: the guide's first page, as the
    // official app opens. Once it has been seen — or a system was there and is now deleted — the
    // home stays the home, with nothing on it and the bar's + to add another.
    var route by remember {
        mutableStateOf<Route>(
            if (Instances.list(context.applicationContext).isEmpty() &&
                !LaunchPrefs.welcomeShown(context.applicationContext)
            ) {
                Route.Welcome
            } else {
                Route.Devices
            },
        )
    }
    // 欢迎页见过一次就不再是首页：这一段只记账，权限在 Activity 的 onCreate 里先问了（见那边）。
    LaunchedEffect(route) {
        if (route == Route.Welcome) LaunchPrefs.setWelcomeShown(context.applicationContext)
    }
    val widthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }

    // 0 is the devices and 1 the settings. Everything the drag touches writes this one number:
    // the pages slide by it, the bar's slider sits on it, so the two always agree.
    var pos by remember { mutableFloatStateOf(0f) }
    var anchor by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val spec = remember { spring<Float>(stiffness = 380f, dampingRatio = 0.85f) }
    fun settle(target: Float) {
        val to = target.coerceIn(0f, 1f)
        scope.launch { animate(pos, to, animationSpec = spec) { value, _ -> pos = value } }
    }

    var crash by remember { mutableStateOf(CrashGuard.last(context)) }

    // One install's own settings: the settings' pages without the bar, under that device's name.
    var deviceSettings by remember { mutableStateOf<Instances.Instance?>(null) }

    // Installs made, opened or removed while the home stayed on screen: the list and the
    // settings are built again by these.
    var listTick by remember { mutableIntStateOf(0) }
    var settingsTick by remember { mutableIntStateOf(0) }

    // The settings were asked for from outside: go to that page once, then stay where the user
    // goes. A system of another task is not touched by this: it keeps running where it is.
    LaunchedEffect(jump) {
        if (jump > 0) settle(1f)
    }

    val backdrop = rememberLayerBackdrop()
    // Only the wallpaper: a card samples this, so a card's glass bends the paper and not the
    // cards drawn beside it (which are inside the bar's layer).
    val paper = rememberLayerBackdrop()
    val barStyle = rememberBarGlassStyle(dark)
    val effects = remember(barStyle) { barGlassEffects(barStyle) }
    val cardStyle = rememberCardGlassStyle(dark)
    val cardEffects = rememberCardGlassEffects(cardStyle)

    BackHandler(enabled = deviceSettings != null) { deviceSettings = null }

    BackHandler(enabled = route != Route.Devices) {
        route = when (val r = route) {
            is Route.PickVersion -> Route.PickModel(r.kind, r.welcome)
            is Route.PickModel -> if (r.welcome) Route.Welcome else Route.PickKind
            is Route.PickKind -> Route.Devices
            is Route.Download -> Route.Devices
            else -> Route.Devices
        }
    }

    val glassEnv = remember(paper, cardEffects) { GlassEnv(paper, cardEffects) }
    // The dialogs sample the page, not only the paper: rows and cards behind them are what a
    // glass panel is for. They are drawn outside the recorded layer, or they would sample
    // themselves.
    val dialogStyle = rememberDialogGlassStyle(dark)
    val dialogEffects = remember(dialogStyle) { dialogGlassEffects(dialogStyle) }
    val dialogEnv = remember(backdrop, dialogEffects) { GlassEnv(backdrop, dialogEffects) }
    val sheets = remember { Sheets() }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalGlassEnv provides glassEnv) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Box(Modifier.fillMaxSize().layerBackdrop(paper, recordKey = dark)) { Wallpaper(dark) }
            AnimatedContent(
                targetState = route,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val forward = depth(targetState) > depth(initialState)
                    val slide = tween<IntOffset>(durationMillis = 300)
                    if (forward) {
                        (slideInHorizontally(slide) { it } + fadeIn(tween(200))) togetherWith
                            slideOutHorizontally(slide) { -it / 5 }
                    } else {
                        (slideInHorizontally(slide) { -it / 5 } + fadeIn(tween(200))) togetherWith
                            slideOutHorizontally(slide) { it }
                    }
                },
                label = "homePage",
            ) { r ->
            // The picker's pages come in from the right over the devices, and carry the paper
            // themselves as the settings' pages do: a see-through one would let the cards of the
            // page under it be read through.
            if (r is Route.PickKind || r is Route.PickModel || r is Route.PickVersion) Wallpaper(dark)
            when (r) {
                Route.Devices -> Box(
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .draggable(
                            state = rememberDraggableState { delta ->
                                pos = (pos - delta / widthPx).coerceIn(0f, 1f)
                            },
                            orientation = Orientation.Horizontal,
                            enabled = deviceSettings == null,
                            onDragStarted = { anchor = pos },
                            onDragStopped = { velocity ->
                                // A page turns only when the finger went 40% of the screen and was
                                // still moving fast; otherwise it goes back where it was.
                                val travel = abs(pos - anchor) * widthPx
                                if (travel >= widthPx * 0.4f && abs(velocity) >= 900f) {
                                    settle(if (velocity < 0f) 1f else 0f)
                                } else {
                                    settle(anchor)
                                }
                            },
                        ),
                ) {
                    Box(Modifier.fillMaxSize().offset { IntOffset((-pos * widthPx).roundToInt(), 0) }) {
                        DevicesPage(
                            refresh = refresh + listTick,
                            dark = dark,
                            sheets = sheets,
                            onOpen = { install -> openInstall(context, install) },
                            onSettings = { install ->
                                // Its settings are that install's: the page opens on them.
                                Instances.activate(context.applicationContext, install.id)
                                settingsTick++
                                deviceSettings = install
                            },
                            onDelete = { install -> confirmDeleteInstall(context, install) { listTick++ } },
                        )
                    }
                    Box(Modifier.fillMaxSize().offset { IntOffset(((1f - pos) * widthPx).roundToInt(), 0) }) {
                        key(settingsTick) { SettingsScreen(sheets = sheets, onInstallsChanged = { listTick++ }) }
                    }
                }
                Route.Welcome -> WelcomePage(dark) { kind -> route = Route.PickModel(kind, welcome = true) }
                Route.PickKind -> PickKindPage(dark, onBack = { route = Route.Devices }) {
                    route = Route.PickModel(it)
                }
                is Route.PickModel -> PickModelPage(r.kind, dark, onBack = {
                    route = if (r.welcome) Route.Welcome else Route.PickKind
                }) {
                    route = Route.PickVersion(r.kind, it, r.welcome)
                }
                is Route.PickVersion -> PickVersionPage(r.kind, r.model, dark, onBack = {
                    route = Route.PickModel(r.kind, r.welcome)
                }) { made ->
                    // Picked: the firmware has to come down before there is a system to open, and
                    // that wait is a page of the home, not another task's guide.
                    route = Route.Download(made)
                }
                is Route.Download -> DownloadPage(
                    install = r.install,
                    dark = dark,
                    onOpen = {
                        openInstall(context, r.install)
                        route = Route.Devices
                        pos = 0f
                        listTick++
                    },
                    onBack = {
                        route = Route.Devices
                        pos = 0f
                        listTick++
                    },
                )
            }
            }
        }

        if (deviceSettings != null) {
            // The devices under an install's settings are not to be touched: only that page is.
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
        }

        deviceSettings?.let { scoped ->
            key(scoped.id) {
                SettingsScreen(
                    modifier = Modifier.fillMaxSize(),
                    sheets = sheets,
                    title = s(R.string.home_settings_title, installName(scoped)),
                    // Left by the arrow or by closing the device from that page: either way the
                    // list behind it is built again, since what runs there just changed.
                    onBack = { deviceSettings = null; listTick++ },
                    onInstallsChanged = { listTick++ },
                )
            }
        }

        }

        if (route == Route.Devices && deviceSettings == null) {
            BottomBar(
                progress = pos,
                dark = dark,
                backdrop = backdrop,
                effects = effects,
                onDrag = { pos = it },
                onSettle = { settle(it.toFloat()) },
                onAdd = {
                    pos = 0f
                    route = Route.PickKind
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        crash?.let { text ->
            CrashPanel(text) {
                CrashGuard.clear(context)
                crash = null
            }
        }

        // The dialogs of the whole app: over everything, and in this window, so their glass has
        // the page behind it to bend.
        // The menu hangs off its row in a popup of its own: it keeps the cards' glass, which is
        // what it was measured against.
        CompositionLocalProvider(LocalGlassEnv provides glassEnv) {
            sheets.pick?.let { GlassMenu(it, sheets.anchor) { sheets.pick = null } }
        }
        CompositionLocalProvider(LocalGlassEnv provides dialogEnv) {
            sheets.card?.let { card ->
                DialogSurface(
                    onDismiss = {
                        val go = sheets.onCardDismiss
                        sheets.hide()
                        go?.invoke()
                    },
                    content = card,
                )
            }
            sheets.ask?.let { ask -> AskDialog(ask) { sheets.ask = null } }
            sheets.info?.let { info ->
                MessageCard(info.title, info.body, onDismiss = { sheets.info = null })
            }
            overlay()
        }
    }
}

/** A wallpaper, so the glass has something to bend: a soft gradient with two glows. */
@Composable
internal fun Wallpaper(dark: Boolean) {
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
private fun DevicesPage(
    refresh: Int,
    dark: Boolean,
    sheets: Sheets,
    onOpen: (Instances.Instance) -> Unit,
    onSettings: (Instances.Instance) -> Unit,
    onDelete: (Instances.Instance) -> Unit,
) {
    val context = LocalContext.current
    // Installed: one card per install, so two iPhones (18.6.1 and 27.2.1) both have one.
    val installed = remember(refresh) {
        Instances.list(context).filter { Instances.installed(it, context) }
    }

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
            Column(
                modifier = Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 120.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.device_void),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(200.dp).clip(RoundedCornerShape(24.dp)),
                )
                Text(
                    string(R.string.home_empty),
                    modifier = Modifier.padding(top = 20.dp),
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onBackgroundVariant,
                    textAlign = TextAlign.Center,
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
                items(installed) { install ->
                    // The card's own rect, so its menu hangs off that card and not off the last row
                    // a settings page touched.
                    var rect by remember { mutableStateOf<Rect?>(null) }
                    Box(Modifier.onGloballyPositioned { rect = it.boundsInWindow() }) {
                        DeviceCard(
                            install = install,
                            dark = dark,
                            onClick = { onOpen(install) },
                            onLongClick = {
                                sheets.anchor = rect
                                sheets.pick = Pick(
                                    title = "",
                                    options = listOf(
                                        s(R.string.home_open),
                                        s(R.string.settings_title),
                                        s(R.string.settings_delete_system_delete),
                                    ),
                                    selected = -1,
                                    onPick = { which ->
                                        when (which) {
                                            0 -> onOpen(install)
                                            1 -> onSettings(install)
                                            else -> onDelete(install)
                                        }
                                    },
                                    danger = 2,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeviceCard(install: Instances.Instance, dark: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val kind = Instances.kind(install)
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .glassCard(shape)
            .border(1.dp, Color.White.copy(alpha = if (dark) 0.06f else 0.7f), shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(16.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(96.dp),
            contentAlignment = Alignment.Center,
        ) {
            DeviceIcon(kind, tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            // The card says what it is, not which model: “iPhone”, with “iOS” under it. The model
            // and the version are the settings' to tell apart two of them.
            kind.name,
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            kind.system,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun CardRow(title: String, subtitle: String? = null, noteColor: Color? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().clip(shape).glassCard(shape)) {
        BasicComponent(
            title = title,
            summary = subtitle,
            summaryColor = BasicComponentDefaults.summaryColor(
                color = noteColor ?: MiuixTheme.colorScheme.onSurfaceSecondary,
                disabledColor = MiuixTheme.colorScheme.onSurfaceSecondary,
            ),
            endActions = {
                Icon(
                    MiuixIcons.Basic.ArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                )
            },
            onClick = onClick,
        )
    }
}

// ---- adding a device: kind, then model, then firmware ----

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                MiuixIcons.Basic.ArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp).rotate(180f),
                tint = MiuixTheme.colorScheme.onBackground,
            )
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
                val shape = RoundedCornerShape(26.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .glassCard(shape)
                        .border(1.dp, Color.White.copy(alpha = if (dark) 0.06f else 0.7f), shape)
                        .clickable { onPick(kind) }
                        .padding(16.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) {
                        // The official app's own sign for the device, in the accent blue and no tile.
                        Sign(kind.tile().sign, 46.dp, MiuixTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(kind.kind, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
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
private fun PickVersionPage(kind: Device, model: String, dark: Boolean, onBack: () -> Unit, onDone: (Instances.Instance) -> Unit) {
    val context = LocalContext.current
    // The newest first; a note under a version says what it does here, as the picker says it.
    // Every kind asks the list first and falls back to the one firmware it was built around, so a
    // kind whose older systems are in the list (a phone's iOS 18, a pad's 27.3) offers them too.
    val versions = remember(kind, model) {
        val listed = Ipsw.of(context, model).sortedWith { a, b ->
            val x = Ipsw.version(a.version)
            val y = Ipsw.version(b.version)
            var c = 0
            for (i in 0 until 3) if (x[i] != y[i]) { c = y[i].compareTo(x[i]); break }
            c
        }
        listed.ifEmpty { listOf(Ipsw.Entry(kind.version, kind.build, kind.ipswSize, kind.ipswUrl)) }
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
                    onDone(install(context, kind, model, entry))
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

// ---- the wait after picking: firmware, then the root, then the system ----

/**
 * The page a device picked goes to instead of booting: the firmware is downloaded here, unpacked
 * into a root here, and the system opens by itself when both are done. It is a page of the home,
 * so back keeps whatever has come down and the devices it returns to are the home's own list.
 */
/**
 * What the wait is like at one moment, read off the drawing thread and handed over whole: a tick
 * changes one value the page compares, and nothing on disk is asked while it draws.
 */
internal data class Wait(
    val ready: Boolean = false,
    val running: Boolean = false,
    val installing: Boolean = false,
    val downloaded: Boolean = false,
    val have: Long = 0,
    val done: Long = 0,
    val whole: Long = 0,
    val step: String = "",
    val installStep: Int = -1,
    val detail: String = "",
    val tone: Int = 0,        // 0 the surface's own colour, 1 a warning, 2 a failure
    val failed: Boolean = false,
    val metered: Boolean = false,
)

/** One reading of the download, the unpacking and the root: the disk's answers, not the drawing's. */
private fun readWait(context: Context, metered: Boolean): Wait {
    val status = FirmwareDownload.status
    val build = FirmwareInstall.status
    val installing = DownloadService.installing()
    val running = DownloadService.running()
    val have = FirmwareDownload.have(context)
    val whole = if (installing) FirmwareInstall.total() else FirmwareDownload.total(context)
    val done = when {
        installing -> build.done
        running -> status.done
        else -> have
    }
    var step = ""
    var detail = ""
    var tone = 0
    var failed = build.phase == FirmwareInstall.Phase.FAILED
    when {
        installing -> {
            step = FirmwareInstall.stepWord(context)
            detail = FirmwareInstall.progressDetail(context)
        }
        running -> when (status.phase) {
            FirmwareDownload.Phase.CONNECTING -> detail = context.getString(R.string.firmware_connecting)
            FirmwareDownload.Phase.DOWNLOADING ->
                if (status.speed > 0) detail = context.getString(
                    R.string.firmware_speed,
                    Setup.bytes(status.speed.toLong()),
                    Setup.duration(context, ((whole - done) / status.speed).toLong()),
                ) + if (status.open > 0) " · " + context.getString(R.string.firmware_connections_live, status.open) else ""
            FirmwareDownload.Phase.WAITING -> {
                detail = context.getString(R.string.firmware_waiting, status.retryIn)
                tone = 1
            }
            FirmwareDownload.Phase.VERIFYING -> detail = context.getString(R.string.firmware_verifying)
            FirmwareDownload.Phase.PAUSED -> detail = context.getString(R.string.firmware_paused)
            FirmwareDownload.Phase.FAILED -> {
                detail = context.getString(
                    R.string.firmware_error,
                    if (status.noSpace) context.getString(R.string.firmware_no_space) else status.error ?: "",
                )
                tone = 2
                failed = true
            }
            else -> Unit
        }
        else -> when {
            // An install that failed is what the page has to say: "downloaded" would show the
            // press as if nothing had happened, and the reason is the only way out of it.
            build.phase == FirmwareInstall.Phase.FAILED -> {
                detail = build.error ?: context.getString(R.string.install_failed, "")
                tone = 2
                failed = true
            }
            FirmwareDownload.downloaded(context) -> detail = context.getString(R.string.firmware_downloaded)
            status.phase == FirmwareDownload.Phase.PAUSED -> detail = context.getString(R.string.firmware_paused)
            status.phase == FirmwareDownload.Phase.FAILED -> {
                detail = context.getString(
                    R.string.firmware_error,
                    if (status.noSpace) context.getString(R.string.firmware_no_space) else status.error ?: "",
                )
                tone = 2
                failed = true
            }
        }
    }
    return Wait(
        ready = Kernel.hasFirmware(context),
        running = running,
        installing = installing,
        downloaded = FirmwareDownload.downloaded(context),
        have = have,
        done = done,
        whole = whole,
        step = step,
        installStep = if (installing) build.step else -1,
        detail = detail,
        tone = tone,
        failed = failed,
        metered = metered,
    )
}

@Composable
private fun DownloadPage(
    install: Instances.Instance,
    dark: Boolean,
    onOpen: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val metered = remember {
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
    }
    // The page is drawn once and stays: what moves is this one value, and only the lines that show
    // it read it — the glass behind them is not redrawn twice a second for a number.
    val wait = remember(install.id) { mutableStateOf(Wait(metered = metered)) }
    LaunchedEffect(install.id) {
        while (true) {
            wait.value = withContext(Dispatchers.IO) { readWait(context, metered) }
            delay(400)
        }
    }
    // Both ends of the wait happen without a press: the root is built as soon as the firmware is
    // in, and the system opens as soon as there is a root to open. Each of them once.
    var opened by remember(install.id) { mutableStateOf(false) }
    var unpacking by remember(install.id) { mutableStateOf(false) }
    LaunchedEffect(install.id) {
        snapshotFlow { wait.value }.collect { w ->
            if (w.ready) {
                if (!opened) {
                    opened = true
                    onOpen()
                }
            } else if (w.installing || w.failed) {
                // The install has started (or has already said why it cannot): one press at a time,
                // and a press that changed nothing is not counted as one.
                unpacking = false
            } else if (w.downloaded && !unpacking) {
                unpacking = true
                DownloadService.start(context, false)
            }
        }
    }
    // Nor does the download wait for a press when the connection is a Wi-Fi: on mobile data it
    // does, because a firmware is gigabytes and that is the user's to decide.
    LaunchedEffect(install.id) {
        if (metered) return@LaunchedEffect
        val idle = withContext(Dispatchers.IO) {
            !Kernel.hasFirmware(context) && !DownloadService.running() && !DownloadService.installing() &&
                !FirmwareDownload.downloaded(context)
        }
        if (!idle) return@LaunchedEffect
        DownloadService.start(context, false)
        FirmwareDownload.status.phase = FirmwareDownload.Phase.CONNECTING
        FirmwareInstall.status.phase = FirmwareInstall.Phase.IDLE
    }

    DownloadScreen(
        install = install,
        dark = dark,
        wait = wait.value,
        onStart = {
            DownloadService.start(context, true)
            FirmwareDownload.status.phase = FirmwareDownload.Phase.CONNECTING
            FirmwareInstall.status.phase = FirmwareInstall.Phase.IDLE
        },
        onPause = { DownloadService.pause(context) },
        onUnpack = {
            // The press asks for the unpack; the service says when it is one (RUNNING is its to
            // set). Claiming it here left a page that said "unpacking" with nothing running.
            unpacking = true
            DownloadService.start(context, false)
        },
        onBack = onBack,
    )
}

/**
 * What a model's firmware does here: the sentence, and whether it works (white), is untested or
 * partly broken (yellow), or does not work yet (red). Null where nothing is known.
 */
private fun versionNote(
    context: Context, kind: Device, model: String, version: String, white: Color,
): Pair<String, Color>? {
    val yellow = Color(0xFFF5A623)
    val red = Color(0xFFFF453A)
    // The pad's 27.2.1 is the one it was built around; the other two are the phone's list, offered
    // here as well and untested on a pad.
    if (kind == Device.PAD) return when (version) {
        "27.2.1" -> null
        else -> context.getString(R.string.iphone_note_untested) to yellow
    }
    if (kind != Device.PHONE) return null
    if (version == "27.2.1") return when (model) {
        "iPhone14,3" -> context.getString(R.string.iphone_note_touch) to yellow
        "iPhone14,8", "iPhone15,2" -> context.getString(R.string.iphone_note_untested) to yellow
        "iPhone14,7", "iPhone15,3" -> context.getString(R.string.iphone_note_tested) to white
        else -> null
    }
    // iOS 18 lists for every phone. iPhone14,7 is the one fwprep carries the 22G100 cache patches
    // for; the rest have their own cache, which has not been matched yet.
    if (version == "18.6.2") return when (model) {
        "iPhone14,7" -> context.getString(R.string.iphone_note_tested) to white
        else -> context.getString(R.string.iphone_note_untested) to yellow
    }
    if (version == "18.6.1") return (if (model == "iPhone14,6")
        context.getString(R.string.iphone_note_se3_fixing) to yellow
    else context.getString(R.string.iphone_note_unsupported) to red)
    // 27.3 runs on the HomeView here, so it is offered for the phones too, untested.
    if (version == "27.3") return context.getString(R.string.iphone_note_untested) to yellow
    if (version == "26.5") return context.getString(R.string.iphone_note_unsupported) to red
    return null
}

// ---- going somewhere ----

/** The name a card shows: an iPhone by its model, the others by their kind. */
internal fun installName(install: Instances.Instance): String {
    val kind = Instances.kind(install)
    if (kind != Device.PHONE) return kind.name
    val row = Device.modelRow(install.model)
    return row?.get(1) ?: install.model.ifEmpty { kind.name }
}

internal fun installSystem(install: Instances.Instance): String {
    val kind = Instances.kind(install)
    return kind.system + " " + install.version.ifEmpty { kind.version }
}

/**
 * Opening a device makes its install the one the app is, and opens its system the way the app did
 * before the home existed: a task of its own ([MainActivity]), so the home stays the page that is
 * come back to and a running system is not the home's own window.
 */
private fun openInstall(context: Context, install: Instances.Instance) {
    Instances.activate(context.applicationContext, install.id)
    // 下次开 App 时要打开的那个：记住的是真正进去过的系统，不是刚建好还没开的。
    Instances.opened(context.applicationContext, install.id)
    context.startActivity(
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/** The install is made and the app opened: the guide (Setup) takes it from the firmware on. */
private fun install(context: Context, kind: Device, model: String, entry: Ipsw.Entry): Instances.Instance {
    val app = context.applicationContext
    return if (kind == Device.PHONE) {
        Instances.create(app, Device.PHONE, model, entry.version, entry.build, entry.bytes, entry.url,
            Device.panelSpec(model))
    } else {
        Instances.create(app, kind, kind.model, kind.version, kind.build, 0, null, null)
    }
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
    progress: Float,
    dark: Boolean,
    backdrop: LayerBackdrop,
    effects: GlassEffectScope.() -> Unit,
    onDrag: (Float) -> Unit,
    onSettle: (Int) -> Unit,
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

    // The slider is the page position in bar units: it is not animated here at all, so dragging it
    // and sliding the pages are the same gesture seen twice.
    val itemWidthPx = with(LocalDensity.current) { BarMetrics.ItemWidth.toPx() }
    val sliderX = progress.coerceIn(0f, 1f) * itemWidthPx
    val current = if (progress >= 0.5f) 1 else 0
    val progressState = rememberUpdatedState(progress)

    var dragging by remember { mutableStateOf(false) }
    var dragPx by remember { mutableFloatStateOf(0f) }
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
                        onDragStart = {
                            dragPx = progressState.value.coerceIn(0f, 1f) * itemWidthPx
                            dragging = true
                        },
                        onDragEnd = {
                            dragging = false
                            onSettle(if (dragPx >= itemWidthPx / 2f) 1 else 0)
                        },
                        onDragCancel = {
                            dragging = false
                            onSettle(if (dragPx >= itemWidthPx / 2f) 1 else 0)
                        },
                        onHorizontalDrag = { change, drag ->
                            change.consume()
                            if (!dragging) dragPx = progressState.value.coerceIn(0f, 1f) * itemWidthPx
                            dragPx = (dragPx + drag).coerceIn(0f, itemWidthPx)
                            onDrag(dragPx / itemWidthPx)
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
                        .offset { IntOffset(sliderX.roundToInt(), 0) }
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
                            selected = current == index,
                            dimmed = pressed,
                            dark = dark,
                            width = BarMetrics.ItemWidth,
                            onClick = { onSettle(index) },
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

/** The device, as its icon. */
@Composable
internal fun DeviceIcon(device: Device, tint: Color, modifier: Modifier = Modifier) {
    // Every card draws the sign the picker draws for the same thing (see Device.tile): one mark
    // per device, instead of a sign on the page that adds one and a picture of it on the home.
    Sign(device.tile().sign, 64.dp, tint, modifier)
}

/** The activity's strings; the layout is the same in each language. */
@Composable
internal fun string(id: Int): String = LocalContext.current.getString(id)

/**
 * The card menu's Delete: the same answer the settings give, in the same glass card. A system that
 * is the one the app has open is closed with it, and the app stays where it is — the home, with
 * that card gone — unless its images could not be deleted and it is still there to boot; any other
 * one is simply taken off the home.
 */
private fun confirmDeleteInstall(context: Context, install: Instances.Instance, done: () -> Unit) {
    val kind = Instances.kind(install)
    val label = installLabel(install)
    val app = context.applicationContext
    val active = install.id == Instances.active(app)?.id
    val card = Dialogs.builder(context)
        .setTitle(s(R.string.settings_delete_system_confirm, kind.system, label))
        .setMessage(
            s(R.string.settings_delete_system_confirm_detail, label) +
                if (active) "\n\n" + s(R.string.settings_delete_system_running, label) else "",
        )
        .setPositiveButton(s(R.string.settings_delete_system_delete)) { _, _ ->
            if (DownloadService.running()) {
                android.widget.Toast.makeText(context, s(R.string.settings_device_busy), android.widget.Toast.LENGTH_SHORT).show()
            } else if (Installer.busy()) {
                android.widget.Toast.makeText(context, Installer.busyMessage(), android.widget.Toast.LENGTH_SHORT).show()
            } else {
                Thread {
                    try {
                        Installer.between(Callable { Kernel.deleteSystem(app, install) })
                    } catch (e: Exception) {
                        // the task reports it
                    }
                    (context as? android.app.Activity)?.runOnUiThread {
                        if (active && Instances.installed(install, context)) {
                            // The images are still there, so the system still boots: open it, as
                            // after a switch.
                            context.startActivity(
                                Intent(context, MainActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                            )
                        } else {
                            // Deleted, or only its apps and data: the home stays the home. Not the
                            // guide's first page, which is for a first run only.
                            done()
                        }
                    }
                }.start()
            }
        }
        .setNegativeButton(s(R.string.home_cancel), null)
        .create()
    Dialogs.danger(card).show()
}
