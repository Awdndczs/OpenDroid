// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.haooz.softglass.GlassMaterialLevel
import com.haooz.softglass.GlassPreset
import com.haooz.softglass.chromeStyle
import com.haooz.softglass.backdrop.GlassEffectScope
import com.haooz.softglass.backdrop.backdrops.LayerBackdrop
import com.haooz.softglass.backdrop.drawBackdrop
import com.haooz.softglass.backdrop.effects.blur
import com.haooz.softglass.backdrop.effects.runtimeShaderEffect
import com.haooz.softglass.glass.BarFill
import com.haooz.softglass.glass.SOFT_GLASS_LIVE_SHADER
import com.haooz.softglass.glass.SoftGlassStyle
import com.haooz.softglass.glass.applySoftGlass

/**
 * The light every pane of this glass is lit by: from the upper left, 35 degrees above the
 * horizontal, and a little in front of the screen. The library's own is 60 degrees up
 * (-0.42, 0.74, -1.15); this one puts the highlight where the reference app has it.
 */
private val GlassLight = Triple(-0.819f, 0.574f, -1.15f)

/** The specular, brighter than the library's 0.8: the highlight is meant to read at a glance. */
private const val GLASS_REFLECT = 1.35f
private const val GLASS_REFLECT_LIGHTEN = 1.2f
private const val GLASS_LIGHT = 2.0f
private const val GLASS_LIGHT_OPPOSITE = 0.9f

/**
 * The bar's glass: the soft level, with the bar's own body colour — the numbers are the ones the
 * reference app took from HyperOS's floating chrome.
 */
@Composable
fun rememberBarGlassStyle(dark: Boolean): SoftGlassStyle =
    remember(dark) {
        GlassPreset.Default.chromeStyle(GlassMaterialLevel.SOFT, dark, fill = BarFill).copy(
            edgeWidth = 34f,
            thickness = 110f,
            refractionScale = 1.1f,
            refractIOR = 3.6f,
            bodyDensity = 1f,
            innerColorMix = 0.1f,
            glassColorMix = 0.04f,
            edgeHighlight = true,
            lightDirection = GlassLight,
            lightIntensity = GLASS_LIGHT,
            lightOppositeIntensity = GLASS_LIGHT_OPPOSITE,
            reflectionStrength = GLASS_REFLECT,
            reflectionLighten = GLASS_REFLECT_LIGHTEN,
        )
    }

/**
 * Blur first, then the refraction and the direction light on top. The same instance must come
 * back from remember: drawBackdrop compares the lambda by reference.
 */
fun barGlassEffects(style: SoftGlassStyle): GlassEffectScope.() -> Unit = {
    blur(4.5f.dp.toPx())
    runtimeShaderEffect(
        key = "bar_glass",
        shaderString = SOFT_GLASS_LIVE_SHADER,
        uniformShaderName = "content",
    ) {
        applySoftGlass(style, width = size.width, height = size.height)
    }
}
/**
 * The bar's numbers on a card would bend it like a drop of water the size of the card: the lens'
 * corner radius defaults to half the shorter side, which is a capsule for the bar and a ball for a
 * card. So a card gets its own style — shallower, with the corner radius it is drawn with.
 */
@Composable
fun rememberCardGlassStyle(dark: Boolean): SoftGlassStyle =
    remember(dark) {
        GlassPreset.Default.chromeStyle(GlassMaterialLevel.SOFT, dark, fill = BarFill).copy(
            edgeWidth = 26f,
            thickness = 64f,
            refractionScale = 1.05f,
            refractIOR = 3.4f,
            bodyDensity = 1f,
            innerColorMix = 0.1f,
            glassColorMix = 0.04f,
            edgeHighlight = true,
            lightDirection = GlassLight,
            lightIntensity = GLASS_LIGHT,
            lightOppositeIntensity = GLASS_LIGHT_OPPOSITE,
            reflectionStrength = GLASS_REFLECT,
            reflectionLighten = GLASS_REFLECT_LIGHTEN,
        )
    }

/** Cards share one shader key, so they must share one radius: their shapes are 20–26 dp. */
val CardGlassRadius: Dp = 22.dp

@Composable
fun rememberCardGlassEffects(style: SoftGlassStyle, radius: Dp = CardGlassRadius): GlassEffectScope.() -> Unit {
    val radiusPx = with(LocalDensity.current) { radius.toPx() }
    return remember(style, radiusPx) {
        {
            blur(4.5f.dp.toPx())
            runtimeShaderEffect(
                key = "card_glass",
                shaderString = SOFT_GLASS_LIVE_SHADER,
                uniformShaderName = "content",
            ) {
                applySoftGlass(style, width = size.width, height = size.height, radiusPx = radiusPx)
            }
        }
    }
}

/**
 * The same material, for anything that is a card rather than the bar: the cards sample the very
 * backdrop the bar does, so the wallpaper bends the same way through both.
 */
class GlassEnv(val backdrop: LayerBackdrop, val effects: GlassEffectScope.() -> Unit)

val LocalGlassEnv = staticCompositionLocalOf<GlassEnv?> { null }

/** A card's glass. Outside [LocalGlassEnv] it draws nothing, and the caller keeps its own fill. */
@Composable
fun Modifier.glassCard(shape: Shape): Modifier {
    val env = LocalGlassEnv.current ?: return this
    return drawBackdrop(backdrop = env.backdrop, shape = { shape }, effects = env.effects)
}

/**
 * The dialogs' glass: it samples the page itself, not just the wallpaper, so the cards and rows
 * behind it are seen bent through the panel — that is what makes it read as glass. Its blur is
 * three times the cards', its lens a little thicker, and it keeps a key of its own: one shader
 * program per key, so it cannot share the cards' corner radius.
 */
@Composable
fun rememberDialogGlassStyle(dark: Boolean): SoftGlassStyle =
    remember(dark) {
        GlassPreset.Default.chromeStyle(GlassMaterialLevel.SOFT, dark, fill = BarFill).copy(
            edgeWidth = 32f,
            thickness = 96f,
            refractionScale = 1.2f,
            refractIOR = 3.6f,
            bodyDensity = 1f,
            innerColorMix = 0.12f,
            glassColorMix = 0.06f,
            edgeHighlight = true,
            lightDirection = GlassLight,
            lightIntensity = GLASS_LIGHT,
            lightOppositeIntensity = GLASS_LIGHT_OPPOSITE,
            reflectionStrength = GLASS_REFLECT,
            reflectionLighten = GLASS_REFLECT_LIGHTEN,
        )
    }

/** Every dialog is drawn with this radius: the shader holds one value for all of them. */
val DialogGlassRadius: Dp = 30.dp

fun dialogGlassEffects(style: SoftGlassStyle): GlassEffectScope.() -> Unit = {
    blur(14f.dp.toPx())
    runtimeShaderEffect(
        key = "dialog_glass",
        shaderString = SOFT_GLASS_LIVE_SHADER,
        uniformShaderName = "content",
    ) {
        applySoftGlass(style, width = size.width, height = size.height, radiusPx = DialogGlassRadius.toPx())
    }
}
