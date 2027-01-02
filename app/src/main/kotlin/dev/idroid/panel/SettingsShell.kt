// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The pages the settings shell can show; the same order the old activity had. */
internal enum class SettingPage { Main, Display, Controls, Apps, Hardware, Mac, Language, Support, About, Licenses, Text, Advanced }

/** The app context, set once by the home activity: strings are needed outside composition too. */
internal lateinit var appContext: Context

/**
 * A string, or an empty one. A resource that a locale leaves out must never close the app: the
 * row simply reads blank and the miss is recorded for the crash log.
 */
internal fun s(id: Int, vararg args: Any): String = try {
    // getString(id, Object...) always formats: a string that carries %1$s and gets no
    // argument throws MissingFormatArgumentException. With no arguments read it as it is.
    if (args.isEmpty()) appContext.getString(id) else appContext.getString(id, *args)
} catch (error: Throwable) {
    Trace.mark("missing string 0x" + Integer.toHexString(id))
    ""
}

/** Rows of a menu; [danger] is the row drawn red, or -1 for none. */
class Pick(
    val title: String,
    val options: List<String>,
    val selected: Int,
    val onPick: (Int) -> Unit,
    val danger: Int = -1,
)

class Ask(val title: String, val initial: String, val hint: String?, val onOk: (String) -> Unit)

class Info(val title: String?, val body: String)

/** The dialogs a page can ask for; the shell draws whichever is set. */
class Sheets {
    var pick by mutableStateOf<Pick?>(null)
    /** Where the row that asks for a menu is, in the window: the menu hangs off it. */
    var anchor by mutableStateOf<Rect?>(null)
    var ask by mutableStateOf<Ask?>(null)
    var info by mutableStateOf<Info?>(null)
    /** A card a page draws itself, over the whole home: it needs the page behind it to be glass. */
    var card by mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null)
    /** What a touch beside that card does: the page lets go of it. */
    var onCardDismiss: (() -> Unit)? = null

    fun show(content: @Composable ColumnScope.() -> Unit, onDismiss: () -> Unit) {
        card = content
        onCardDismiss = onDismiss
    }

    fun hide() {
        card = null
        onCardDismiss = null
    }

    fun choose(title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
        pick = Pick(title, options, selected, onPick)
    }

    fun ask(title: String, initial: String, hint: String? = null, onOk: (String) -> Unit) {
        ask = Ask(title, initial, hint, onOk)
    }

    fun info(title: String?, body: String) {
        info = Info(title, body)
    }
}

internal val LocalSheets = staticCompositionLocalOf { Sheets() }

// ---- the shell ----

@Composable
internal fun SettingsScreen(
    modifier: Modifier = Modifier,
    sheets: Sheets = remember { Sheets() },
    // One install's own settings: the same pages under its name, reached from its card rather
    // than from the bar, and left by the arrow rather than by a bar of its own.
    title: String? = null,
    onBack: (() -> Unit)? = null,
    // A system or its apps changed from here: the home's list is built again, whether this page
    // was opened from the bar or from one of its cards.
    onInstallsChanged: () -> Unit = {},
) {
    val context = LocalContext.current
    var stack by remember { mutableStateOf(listOf(SettingPage.Main)) }
    var version by remember { mutableIntStateOf(0) }
    val page = stack.last()

    BackHandler(enabled = stack.size > 1) { stack = stack.dropLast(1) }

    CompositionLocalProvider(LocalSheets provides sheets) {
        Box(modifier.fillMaxSize().clipToBounds()) {
            // A page opened from one of these rows comes in from the right edge, as it would on the
            // phone's own settings; going back takes it off the same edge.
            AnimatedContent(
                targetState = stack,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val forward = targetState.size > initialState.size
                    val slide = tween<IntOffset>(durationMillis = 280)
                    if (forward) {
                        (slideInHorizontally(slide) { it } + fadeIn(tween(180))) togetherWith
                            slideOutHorizontally(slide) { -it / 5 }
                    } else {
                        (slideInHorizontally(slide) { -it / 5 } + fadeIn(tween(180))) togetherWith
                            slideOutHorizontally(slide) { it }
                    }
                },
                label = "settingsPage",
            ) { pages ->
                val shown = pages.last()
                // Each page carries the paper itself. A page that comes in from the right used to
                // be see-through, so the rows of the page it covered were still read under it.
                Box(Modifier.fillMaxSize()) {
                    Wallpaper(MiuixTheme.colorScheme.background.luminance() < 0.5f)
                    Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    if (shown == SettingPage.Main && title != null) {
                        PageTitle(title) { onBack?.invoke(); stack = listOf(SettingPage.Main) }
                    } else if (shown == SettingPage.Main) {
                        Text(
                            stringResource(R.string.settings_title),
                            modifier = Modifier.padding(start = 24.dp, top = 18.dp, end = 24.dp, bottom = 6.dp),
                            style = MiuixTheme.textStyles.title1,
                            color = MiuixTheme.colorScheme.onBackground,
                        )
                    } else {
                        PageTitle(s(pageTitleId(shown))) { stack = stack.dropLast(1) }
                    }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
                    ) {
                        key(version) {
                            val changed: () -> Unit = { version++; onInstallsChanged() }
                            val go: (SettingPage) -> Unit = { stack = stack + it }
                            Trace.mark("page=$shown")
                            when (shown) {
                                SettingPage.Main -> MainPage(
                                    context, sheets, go,
                                    single = title != null,
                                    onClosed = { onBack?.invoke() },
                                )
                                SettingPage.Display -> DisplayPage(context, sheets, changed)
                                SettingPage.Controls -> ControlsPage(context, sheets, changed)
                                SettingPage.Apps -> AppsPage(context)
                                SettingPage.Hardware -> HardwarePage(context, sheets, changed)
                                SettingPage.Mac -> MacPage(context, sheets, changed)
                                SettingPage.Language -> LanguagePage(context, sheets, changed)
                                SettingPage.Support -> SupportPage(context, sheets)
                                SettingPage.About -> AboutPage(context, sheets, changed, go)
                                SettingPage.Licenses -> LicensesPage(context, sheets, go)
                                SettingPage.Text -> TextAssetPage(context)
                                SettingPage.Advanced -> AdvancedPage(context, sheets, changed)
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun pageTitleId(page: SettingPage): Int = when (page) {
    SettingPage.Display -> R.string.settings_cat_display
    SettingPage.Controls -> R.string.settings_cat_controls
    SettingPage.Apps -> R.string.settings_cat_apps
    SettingPage.Hardware -> R.string.settings_cat_hardware
    SettingPage.Mac -> R.string.mac_desktop_title
    SettingPage.Language -> R.string.settings_language
    SettingPage.Support -> R.string.settings_cat_support
    SettingPage.About -> R.string.settings_cat_about
    SettingPage.Licenses -> R.string.settings_licenses
    SettingPage.Text -> R.string.licenses_gpl
    SettingPage.Advanced -> R.string.settings_advanced
    SettingPage.Main -> R.string.settings_title
}

// ---- the pieces every page is built from ----

@Composable
private fun PageTitle(title: String, onBack: () -> Unit) {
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

/** One card: rows with hairlines between them, a footnote inside it. */
@Composable
internal fun Group(heading: String? = null, content: @Composable ColumnScope.() -> Unit) {
    if (heading != null) {
        Spacer(Modifier.height(18.dp))
        Text(
            heading,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onBackgroundVariant,
        )
    } else {
        Spacer(Modifier.height(10.dp))
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .glassCard(RoundedCornerShape(20.dp)),
        content = content,
    )
}

@Composable
private fun Line(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun SettingRow(
    title: String,
    summary: String? = null,
    value: String? = null,
    enabled: Boolean = true,
    accent: Color? = null,
    help: String? = null,
    onClick: () -> Unit,
) {
    val sheets = LocalSheets.current
    Box(Modifier.fillMaxWidth().onGloballyPositioned { sheets.anchor = it.boundsInWindow() }) {
    BasicComponent(
        title = title,
        summary = summary,
        titleColor = BasicComponentDefaults.titleColor(
            color = accent ?: MiuixTheme.colorScheme.onSurface,
            disabledColor = MiuixTheme.colorScheme.onSurfaceSecondary,
        ),
        endActions = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (value != null) Text(
                    value,
                    modifier = Modifier.padding(start = 10.dp),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                )
                if (help != null) Box(
                    Modifier.padding(start = 8.dp).size(22.dp).clip(CircleShape).clickable { sheets.info(title, help) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("?", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.primary)
                }
                if (enabled) Icon(
                    MiuixIcons.Basic.ArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                )
            }
        },
        onClick = if (enabled) onClick else null,
    )
    }
}

@Composable
internal fun ToggleRow(
    title: String,
    summary: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    BasicComponent(
        title = title,
        summary = summary,
        endActions = {
            Switch(checked = checked, onCheckedChange = { if (enabled) onChange(it) }, enabled = enabled)
        },
    )
}

@Composable
internal fun Note(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        style = MiuixTheme.textStyles.footnote2,
        color = MiuixTheme.colorScheme.onSurfaceSecondary,
    )
}

@Composable
internal fun Plain(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 14.dp),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onBackgroundVariant,
    )
}

@Composable
internal fun Gap() {
    Spacer(Modifier.height(10.dp))
}

// ---- the dialogs ----

private fun Context.label(id: Int): String = getString(id)

@Composable
internal fun DialogCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp)
            .clip(RoundedCornerShape(24.dp))
            .glassCard(RoundedCornerShape(24.dp))
            .padding(vertical = 8.dp),
        content = content,
    )
}

@Composable
internal fun AskDialog(ask: Ask, onDismiss: () -> Unit) {
    var text by remember(ask) { mutableStateOf(ask.initial) }
    DialogSurface(onDismiss = onDismiss) {
        AlertTitle(ask.title)
        TextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            label = ask.hint ?: "",
        )
        AlertButtons(
            listOf(
                GlassDialogButton(appContext.getString(android.R.string.cancel), 0, Runnable { }),
                GlassDialogButton(appContext.getString(android.R.string.ok), 1, Runnable { ask.onOk(text) }),
            ),
        ) { onDismiss() }
    }
}
