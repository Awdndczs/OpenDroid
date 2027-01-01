// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * The settings on their own: the launcher's long press and the running system's quick actions
 * come here, so asking for the settings never touches the system that is running. The pages are
 * the home's own ([SettingsScreen]); nothing else of the home is built, and no guest is started,
 * switched or stopped by this window.
 */
class SettingsWindow : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appContext = applicationContext
        CrashGuard.install(applicationContext)
        setContent {
            val dark = ThemePrefs.isDark(this)
            val controller = remember { ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light) }

            val main = remember { Handler(Looper.getMainLooper()) }
            val glassDialog = remember { mutableStateOf<GlassDialogModel?>(null) }
            DisposableEffect(Unit) {
                GlassDialogs.presenter = { model ->
                    if (Looper.myLooper() == Looper.getMainLooper()) glassDialog.value = model
                    else main.post { glassDialog.value = model }
                }
                onDispose { GlassDialogs.presenter = null }
            }

            MiuixTheme(controller = controller) {
                // The cards' glass samples the same paper the home gives it, so a card in this
                // window looks like the card in the home.
                val paper = rememberLayerBackdrop()
                val cardStyle = rememberCardGlassStyle(dark)
                val cardEffects = rememberCardGlassEffects(cardStyle)
                val env = remember(paper, cardEffects) { GlassEnv(paper, cardEffects) }
                CompositionLocalProvider(LocalGlassEnv provides env) {
                    Box(Modifier.fillMaxSize().layerBackdrop(paper, recordKey = dark)) {
                        Wallpaper(dark)
                        SettingsScreen()
                    }
                }
                glassDialog.value?.let { GlassDialogCard(it) { glassDialog.value = null } }
            }
        }
    }
}
