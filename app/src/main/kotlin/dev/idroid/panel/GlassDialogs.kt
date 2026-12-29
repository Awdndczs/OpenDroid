// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * One dialog the Compose side draws: the same SoftGlass card, MIUIX text and MIUIX buttons as
 * the panels' own dialogs. Java code builds it through [Dialogs] so every modal in the app —
 * the update offer, the exit report, the network check, a clipboard question — looks the same.
 */
/** A press on one of a chooser's rows, with the row's index. */
fun interface ItemPress {
    fun press(index: Int)
}

class GlassDialogModel {
    var title: String? by mutableStateOf(null)
    var message: String? by mutableStateOf(null)
    var cancelable: Boolean = true
    var onCancel: Runnable? = null
    /** Rows of a chooser; a press passes the row's index to [onItem]. */
    val items = mutableStateListOf<String>()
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

/** Where the home shows these dialogs; null while no Compose screen is up (the setup wizard). */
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

@Composable
internal fun GlassDialogCard(model: GlassDialogModel, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = {
            if (model.cancelable) {
                model.onCancel?.run()
                onClose()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        DialogCard {
            model.title?.let {
                Text(
                    it,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    style = MiuixTheme.textStyles.subtitle,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
            model.message?.let {
                Text(
                    it,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 20.dp,
                            end = 20.dp,
                            top = if (model.title == null) 16.dp else 0.dp,
                            bottom = 8.dp,
                        ),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                )
            }
            model.items.forEachIndexed { index, row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onClose()
                            model.onItem?.press(index)
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(row, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
                }
            }
            if (model.buttons.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.weight(1f))
                    model.buttons.forEach { button ->
                        TextButton(
                            text = button.text,
                            onClick = {
                                onClose()
                                button.onClick.run()
                            },
                            colors = if (button.priority == 1) ButtonDefaults.textButtonColorsPrimary()
                            else ButtonDefaults.textButtonColors(),
                        )
                    }
                }
            }
        }
    }
}
