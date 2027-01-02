// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-01.

package dev.idroid.panel

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures

/**
 * A chooser, as the system's alerts are drawn: its name above, the choices under it, and Cancel
 * beside the one that takes the choice. The row that asked for it is where it comes from, but the
 * card is the alert's — a title one reads first, and a decision to make, rather than a tap that
 * acts before it is meant.
 */
@Composable
internal fun GlassMenu(pick: Pick, anchor: Rect?, onDismiss: () -> Unit) {
    var chosen by remember(pick) { mutableStateOf(pick.selected) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val scale = animateFloatAsState(
        if (shown) 1f else 1.18f,
        tween(220, easing = FastOutSlowInEasing),
        label = "menuScale",
    ).value
    val fade = animateFloatAsState(
        if (shown) 1f else 0f,
        tween(200, easing = LinearOutSlowInEasing),
        label = "menuFade",
    ).value
    BackHandler(enabled = true) { onDismiss() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .alpha(fade)
                .background(MiuixTheme.colorScheme.windowDimming.copy(alpha = 0.42f))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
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
            if (pick.title.isNotEmpty()) AlertTitle(pick.title)
            Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                pick.options.forEachIndexed { index, option ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { chosen = index }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            option,
                            modifier = Modifier.weight(1f),
                            style = MiuixTheme.textStyles.body1,
                            color = if (index == pick.danger) MiuixTheme.colorScheme.error
                            else MiuixTheme.colorScheme.onSurface,
                        )
                        if (index == chosen) Text(
                            "✓",
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
            }
            AlertButtons(
                listOf(
                    GlassDialogButton(appContext.getString(android.R.string.cancel), 0, Runnable { }),
                    GlassDialogButton(appContext.getString(android.R.string.ok), 1, Runnable { pick.onPick(chosen) }),
                ),
            ) { onDismiss() }
        }
    }
}
