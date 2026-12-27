// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Keeps the last crash's stack trace in a file, so a page that dies on a device we cannot debug
 * leaves something to read. The trace is also shown in the app: no adb needed.
 */
/** The last few places the app reached, kept so a crash without a useful trace still says where. */
internal object Trace {
    private val marks = ArrayDeque<String>()

    fun mark(tag: String) {
        synchronized(marks) {
            marks.addLast(tag)
            if (marks.size > 40) marks.removeFirst()
        }
    }

    fun dump(): String = synchronized(marks) { marks.joinToString("\n") }
}

internal object CrashGuard {
    private const val FILE = "crash-last.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { save(app, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun save(context: Context, error: Throwable) {
        runCatching {
            val text = "where:\n" + Trace.dump() + "\n\n" +
                StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            File(context.filesDir, FILE).writeText(text)
            android.util.Log.e("OpenDroidCrash", text)
        }
    }

    fun last(context: Context): String? = runCatching {
        val file = File(context.filesDir, FILE)
        if (file.exists()) file.readText() else null
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }
}

@Composable
internal fun CrashPanel(text: String, modifier: Modifier = Modifier, onClose: () -> Unit) {
    Box(
        modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MiuixTheme.colorScheme.surface)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("出错了", style = MiuixTheme.textStyles.title2, color = MiuixTheme.colorScheme.error)
            Text(
                text,
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                "点空白处关掉",
                modifier = Modifier.clickable(onClick = onClose),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
}