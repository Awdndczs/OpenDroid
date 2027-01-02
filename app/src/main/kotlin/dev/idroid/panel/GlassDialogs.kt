// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The app's alert, drawn inside the page rather than as a window of its own: a window has nothing
 * behind it to sample, so the glass there would be a flat colour. Everything a dialog says — the
 * title, the words under it, a list, the buttons — is laid out as the panel's own alert was: a big
 * bold title, the body under it, and the buttons as pills the width of the card.
 */
/** A press on one of a chooser's rows, with the row's index. */
fun interface ItemPress {
    fun press(index: Int)
}

/** One row of a chooser: its words, the line under them, and whether it is the one in effect. */
class GlassRow(val text: String, val detail: String? = null, val chosen: Boolean = false)

class GlassDialogModel {
    var title: String? by mutableStateOf(null)
    var message: String? by mutableStateOf(null)
    var cancelable: Boolean = true
    var onCancel: Runnable? = null
    /** Rows of a chooser; a press passes the row's index to [onItem]. */
    val rows = mutableStateListOf<GlassRow>()
    var onItem: ItemPress? = null
    val buttons = mutableStateListOf<GlassDialogButton>()

    /** Set by the host on the way in: closing the card from the card itself. */
    var close: Runnable? = null

    fun dismiss() {
        val c = close
        close = null
        c?.run()
    }
}

/** A button of a glass dialog: [priority] 0 is the ordinary one, 1 the primary, 2 a danger. */
class GlassDialogButton(
    val text: String,
    val priority: Int,
    val onClick: Runnable,
)

/** Where the home shows these dialogs; null while no Compose screen is up (over a running iOS). */
object GlassDialogs {
    @Volatile
    var presenter: ((GlassDialogModel) -> Unit)? = null

    @JvmStatic
    fun present(model: GlassDialogModel): Boolean {
        val p = presenter ?: return false
        p(model)
        return true
    }
}

/** The card every dialog of the app is drawn on: soft glass, 30 dp corners, no fill of its own. */
@Composable
internal fun AlertCard(
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = com.haooz.softglass.shape.ContinuousRoundedRectangle(DialogGlassRadius)
    // Without a glass to draw (a device that cannot sample, or a window of its own) the card still
    // has to be a card: a flat surface holds it up.
    val solid = fill || LocalGlassEnv.current == null
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .clip(shape)
            .then(if (solid) Modifier.background(MiuixTheme.colorScheme.surface) else Modifier)
            .glassCard(shape)
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
        content = content,
    )
}

@Composable
internal fun AlertTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
        style = MiuixTheme.textStyles.title3.copy(
            fontSize = 24.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight.Bold,
        ),
        color = MiuixTheme.colorScheme.onSurface,
    )
}

@Composable
internal fun AlertBody(text: String) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .verticalScroll(rememberScrollState())
            .padding(start = 4.dp, end = 4.dp),
        style = MiuixTheme.textStyles.body2.copy(fontSize = 15.sp, lineHeight = 22.sp),
        color = MiuixTheme.colorScheme.onSurface,
    )
}

/** The buttons of the card: a pill each, the width of it, the main one last. */
@Composable
internal fun AlertButtons(buttons: List<GlassDialogButton>, onDone: () -> Unit) {
    if (buttons.isEmpty()) return
    Spacer(Modifier.height(18.dp))
    // Ordinary ones first, so the main one sits where the thumb is.
    val ordered = buttons.sortedBy { it.priority == 1 }
    // Two buttons sit side by side as the system's alerts do: Cancel on the left, the one that
    // does something on the right. Anything else stacks, a pill to a row.
    if (ordered.size == 2) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ordered.forEach { button -> AlertPill(button, Modifier.weight(1f), onDone) }
        }
    } else {
        ordered.forEach { button -> AlertPill(button, Modifier.fillMaxWidth(), onDone) }
    }
}

@Composable
private fun AlertPill(button: GlassDialogButton, modifier: Modifier, onDone: () -> Unit) {
    val main = button.priority == 1
    val danger = button.priority == 2
    val fill = when {
        danger -> MiuixTheme.colorScheme.error
        main -> MiuixTheme.colorScheme.primary
        else -> MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val ink = when {
        danger -> MiuixTheme.colorScheme.onError
        main -> MiuixTheme.colorScheme.onPrimary
        else -> MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(50))
            .background(fill)
            .clickable {
                onDone()
                button.onClick.run()
            }
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            button.text,
            style = MiuixTheme.textStyles.button.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
            color = ink,
            textAlign = TextAlign.Center,
        )
    }
}

/** What covers the page: the dimming, and the card in the middle of it. */
@Composable
internal fun GlassDialogOverlay(model: GlassDialogModel, onClose: () -> Unit) {
    val dismiss = {
        if (model.cancelable) {
            model.onCancel?.run()
            onClose()
        }
    }
    BackHandler(enabled = model.cancelable) { dismiss() }
    var shown by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
    // As the system puts an alert up: it comes in a little larger and settles, over a dimming that
    // is already there — 220 ms easing out, no bounce and nothing that shrinks away from the finger.
    val scale = animateFloatAsState(
        if (shown) 1f else 1.18f,
        tween(220, easing = FastOutSlowInEasing),
        label = "alertScale",
    ).value
    val fade = animateFloatAsState(
        if (shown) 1f else 0f,
        tween(200, easing = LinearOutSlowInEasing),
        label = "alertFade",
    ).value
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .alpha(fade)
                .background(MiuixTheme.colorScheme.windowDimming.copy(alpha = 0.42f))
                .pointerInput(Unit) { detectTapGestures { dismiss() } },
        )
        AlertCard(
            Modifier
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = fade
                },
        ) {
            model.title?.let { AlertTitle(it) }
            model.message?.let { AlertBody(it) }
            if (model.rows.isNotEmpty()) {
                Spacer(Modifier.height(if (model.title == null && model.message == null) 0.dp else 12.dp))
                Column(Modifier.fillMaxWidth()) {
                    model.rows.forEachIndexed { index, row ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onClose()
                                    model.onItem?.press(index)
                                }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    row.text,
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                row.detail?.let {
                                    Text(
                                        it,
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = MiuixTheme.colorScheme.onSurfaceSecondary,
                                    )
                                }
                            }
                            if (row.chosen) Text(
                                "✓",
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            AlertButtons(model.buttons.toList()) { onClose() }
        }
    }
}

/** A card with the page dimmed behind it, drawn where the glass is: in the page, not a window. */
@Composable
internal fun DialogSurface(
    onDismiss: () -> Unit,
    fill: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(enabled = true) { onDismiss() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.windowDimming.copy(alpha = 0.42f))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        )
        AlertCard(Modifier.padding(horizontal = 24.dp), fill = fill, content = content)
    }
}

/**
 * The same card in a window of its own: a page whose own dialogs sit inside a scrolling column has
 * nowhere to lay an overlay over the screen, and a dialog that stands over a running system has no
 * page behind it at all. The glass is still asked for; the surface under it keeps the card readable
 * where the window cannot sample what is behind it.
 */
@Composable
internal fun WindowAlert(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val env = LocalGlassEnv.current
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalGlassEnv provides env) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AlertCard(Modifier.padding(horizontal = 32.dp), fill = true, content = content)
            }
        }
    }
}

/** A message card drawn in the page; the shell's own [Sheets.info] uses this one. */
@Composable
internal fun MessageCard(
    title: String?,
    body: String,
    confirm: String? = null,
    danger: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (() -> Unit)? = null,
) {
    DialogSurface(onDismiss = onDismiss) {
        title?.let { AlertTitle(it) }
        AlertBody(body)
        AlertButtons(messageButtons(confirm, danger, onConfirm)) { onDismiss() }
    }
}

/**
 * A message a page puts up. It is not drawn where the page is: the page hands the card to the
 * home, which draws it above the layer the page itself is recorded in — a glass drawn inside that
 * layer samples itself, and turns into a smear. A page that leaves the screen takes its card with it.
 */
@Composable
internal fun MessageDialog(
    title: String?,
    body: String,
    confirm: String? = null,
    danger: Boolean = false,
    copy: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (() -> Unit)? = null,
) {
    val sheets = LocalSheets.current
    DisposableEffect(title, body, confirm, danger, copy) {
        sheets.show(
            content = {
                title?.let { AlertTitle(it) }
                AlertBody(body)
                val buttons = messageButtons(confirm, danger, onConfirm).toMutableList()
                // The failures that come here are long: a URLError carries the whole URL and its
                // parameters, and those are what a bug report needs. Copy them, whole.
                if (copy) buttons.add(
                    0,
                    GlassDialogButton(
                        appContext.getString(R.string.dialog_copy),
                        0,
                        Runnable { copyToClipboard(listOfNotNull(title, body).joinToString("\n\n")) },
                    ),
                )
                AlertButtons(buttons) { onDismiss() }
            },
            onDismiss = onDismiss,
        )
        onDispose { sheets.hide() }
    }
}

/** Puts text on the clipboard: what these dialogs show is too long to select by hand. */
internal fun copyToClipboard(text: String) {
    val manager = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
        as? android.content.ClipboardManager ?: return
    manager.setPrimaryClip(android.content.ClipData.newPlainText("OpenDroid", text))
    // Android 13 and later show their own copy confirmation over the app.
    if (android.os.Build.VERSION.SDK_INT < 33) {
        android.widget.Toast.makeText(
            appContext, R.string.dialog_copied, android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
}

/** A page's own card, drawn the same way: it brings whatever composable it needs. */
@Composable
internal fun PageCard(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val sheets = LocalSheets.current
    DisposableEffect(Unit) {
        sheets.show(content = content, onDismiss = onDismiss)
        onDispose { sheets.hide() }
    }
}

private fun messageButtons(
    confirm: String?,
    danger: Boolean,
    onConfirm: (() -> Unit)?,
): List<GlassDialogButton> {
    val ok = appContext.getString(android.R.string.ok)
    val cancel = appContext.getString(android.R.string.cancel)
    return if (onConfirm == null) {
        listOf(GlassDialogButton(confirm ?: ok, 1, Runnable { }))
    } else {
        listOf(
            GlassDialogButton(cancel, 0, Runnable { }),
            GlassDialogButton(confirm ?: ok, if (danger) 2 else 1, Runnable { onConfirm() }),
        )
    }
}
