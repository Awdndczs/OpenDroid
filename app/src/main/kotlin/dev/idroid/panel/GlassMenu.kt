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

/**
 * A menu out of the row that asked for it, as the panels of the phone do it: a card of the home's
 * own glass, hung under the row (or over it where there is no room below), grown from that edge as
 * it comes. Rows are what a chooser is; [Pick.title] is the small name above them.
 */
@Composable
internal fun GlassMenu(pick: Pick, anchor: Rect?, onDismiss: () -> Unit) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val shape = remember { RoundedCornerShape(24.dp) }
    val gap = with(density) { 8f.dp.toPx() }
    val margin = with(density) { 12f.dp.toPx() }
    val rows = with(density) { (52f * pick.options.size).dp.toPx() } + with(density) { 48f.dp.toPx() }
    val height = window.height.toFloat()
    // Below the row where the menu fits there, above it otherwise.
    val below = anchor == null || anchor.bottom + gap + rows <= height - margin
    val full = with(density) { (window.width - 2 * margin).toFloat().toDp() }

    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val grow by animateFloatAsState(
        if (shown) 1f else 0.88f,
        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow * 2.2f),
        label = "menuGrow",
    )
    val fade by animateFloatAsState(if (shown) 1f else 0f, tween(120), label = "menuFade")

    Popup(
        popupPositionProvider = remember(anchor, below) {
            object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                    popupContentSize: IntSize,
                ): IntOffset {
                    val rect = anchor ?: Rect(0f, 0f, 0f, 0f)
                    val x = rect.left.roundToInt()
                        .coerceIn(margin.roundToInt(), (windowSize.width - popupContentSize.width - margin).roundToInt()
                            .coerceAtLeast(margin.roundToInt()))
                    val y = if (below) rect.bottom.roundToInt() + gap.roundToInt()
                    else (rect.top.roundToInt() - popupContentSize.height - gap.roundToInt())
                        .coerceAtLeast(margin.roundToInt())
                    return IntOffset(x, y)
                }
            }
        },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, dismissOnClickOutside = true, dismissOnBackPress = true),
    ) {
        Column(
            Modifier
                .width(full)
                .graphicsLayer {
                    scaleX = grow
                    scaleY = grow
                    alpha = fade
                    transformOrigin = TransformOrigin(0.5f, if (below) 0f else 1f)
                }
                .clip(shape)
                .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.55f), shape)
                .glassCard(shape)
                .padding(vertical = 6.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (pick.title.isNotEmpty()) Text(
                pick.title,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 6.dp),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
            )
            pick.options.forEachIndexed { index, option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            pick.onPick(index)
                        }
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        option,
                        modifier = Modifier.weight(1f),
                        style = MiuixTheme.textStyles.body1,
                        color = if (index == pick.danger) MiuixTheme.colorScheme.error
                        else MiuixTheme.colorScheme.onSurface,
                    )
                    if (index == pick.selected) Text(
                        "✓",
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
