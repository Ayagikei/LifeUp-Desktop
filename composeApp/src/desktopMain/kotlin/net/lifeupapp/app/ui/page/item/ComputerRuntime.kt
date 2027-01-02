package net.lifeupapp.app.ui.page.item

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.page.config.updateLink
import net.lifeupapp.app.ui.view.desktopLinks
import net.lifeupapp.app.ui.view.openDesktopLink
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.jetbrains.compose.resources.getString
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.unit.dp
import java.awt.Taskbar
import kotlinx.coroutines.delay
import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.AppTheme
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource
import java.awt.Desktop
import java.awt.Toolkit
import java.io.File
import java.net.Proxy
import java.net.URI
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import javax.swing.WindowConstants

private val mac = System.getProperty("os.name").startsWith("Mac")
private val windows = System.getProperty("os.name").startsWith("Windows")
private val loopback = Regex("""(127\.0\.0\.1|\[::1])(:[0-9]+)?""")

private fun String.appLink() = desktopLinks(this).singleOrNull()?.takeIf {
    it.address == this && it.canOpen && !it.web
}

private fun String.webhookUrl() = runCatching { URI(this) }.getOrNull()?.let { uri ->
    if (!uri.scheme.equals("http", true) || uri.rawFragment != null ||
        !loopback.matches(uri.rawAuthority.orEmpty())) return@let null
    // Check both the literal authority and the URL that OkHttp will actually send.
    toHttpUrlOrNull()?.takeIf { it.host == "127.0.0.1" || it.host == "::1" }
}

internal fun ComputerAction.valid(): Boolean {
    if (target.isBlank() || '\u0000' in target) return false
    return when (kind) {
        ComputerKind.APP, ComputerKind.FILE -> {
            val path = runCatching { Path.of(target) }.getOrNull() ?: return false
            path.isAbsolute && (!windows || !path.toString().startsWith("\\\\")) &&
                (kind == ComputerKind.FILE || when {
                    mac -> target.endsWith(".app", ignoreCase = true)
                    windows -> target.endsWith(".exe", ignoreCase = true)
                    else -> path.fileName != null
                })
        }
        ComputerKind.WEB -> updateLink(target)?.address == target
        ComputerKind.LINK -> target.appLink() != null
        ComputerKind.MESSAGE -> true
        ComputerKind.COUNTDOWN -> target.all { it in '0'..'9' } && (target.toIntOrNull() ?: 0) > 0
        ComputerKind.SHORTCUT -> mac && !target.startsWith('-') && target.none { it.isISOControl() }
        ComputerKind.WEBHOOK -> target.webhookUrl() != null
    }
}

internal suspend fun runComputerAction(action: ComputerAction): Boolean = withContext(Dispatchers.IO) {
    if (!action.valid()) return@withContext false
    val target = action.target
    try {
        when (action.kind) {
            ComputerKind.APP -> {
                val file = File(target)
                if (mac) file.isDirectory && startProgram("/usr/bin/open", target, wait = true)
                else file.isFile && file.canExecute() && startProgram(target, wait = false)
            }
            ComputerKind.FILE -> {
                val file = File(target)
                (file.isFile || file.isDirectory) && Desktop.isDesktopSupported() &&
                    Desktop.getDesktop().run { open(file); true }
            }
            ComputerKind.WEB -> openDesktopLink(checkNotNull(updateLink(target)))
            ComputerKind.LINK -> openDesktopLink(checkNotNull(target.appLink()))
            ComputerKind.MESSAGE -> showWindow(target, null)
            ComputerKind.COUNTDOWN -> showWindow(null, target.toInt())
            ComputerKind.SHORTCUT -> startProgram("/usr/bin/shortcuts", "run", target, wait = true)
            ComputerKind.WEBHOOK -> {
                val request = Request.Builder().url(checkNotNull(target.webhookUrl())).post(emptyPost).build()
                webhookClient.newCall(request).execute().use { it.isSuccessful }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }
}

private fun startProgram(vararg argv: String, wait: Boolean): Boolean {
    val process = ProcessBuilder(*argv)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
    process.outputStream.close()
    return !wait || confirmLaunch(process)
}

// A shortcut can wait indefinitely for user input. Stop waiting for its receipt, not the shortcut.
internal fun confirmLaunch(process: Process): Boolean {
    return process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0
}

private val webhookClient by lazy {
    OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()
}

// retryOnConnectionFailure alone does not stop OkHttp's 503 Retry-After: 0 follow-up.
private val emptyPost = object : RequestBody() {
    override fun contentType() = null
    override fun contentLength() = 0L
    override fun isOneShot() = true
    override fun writeTo(sink: BufferedSink) = Unit
}

internal class ItemCountdown(private val deadline: Long, private val alert: () -> Unit) {
    private var finished = false

    fun tick(now: Long): Long {
        if (finished) return 0
        if (now < deadline) return (deadline - now + 999) / 1000
        finished = true
        alert()
        return 0
    }
}

// The window owns the effect independently of the shop. Disposing it cancels its timer.
private suspend fun showWindow(message: String?, minutes: Int?): Boolean = withContext(Dispatchers.Swing) {
    val done = getString(Res.string.computer_runtime_done)
    val frame = ComposeWindow().apply {
        title = getString(if (minutes == null) Res.string.computer_runtime_message else Res.string.computer_runtime_countdown)
        defaultCloseOperation = WindowConstants.DISPOSE_ON_CLOSE
        isAutoRequestFocus = false
        isLocationByPlatform = true
        setSize(392, 264)
    }
    val countdown = minutes?.let {
        ItemCountdown(System.currentTimeMillis() + it * 60_000L) {
            frame.title = done
            frame.extendedState = java.awt.Frame.NORMAL
            frame.toFront()
            Toolkit.getDefaultToolkit().beep()
            // Dock/taskbar attention is optional; the visible reminder remains until dismissed.
            runCatching {
                if (Taskbar.isTaskbarSupported()) Taskbar.getTaskbar().let { bar ->
                    if (bar.isSupported(Taskbar.Feature.USER_ATTENTION_WINDOW)) bar.requestWindowUserAttention(frame)
                    else if (bar.isSupported(Taskbar.Feature.USER_ATTENTION)) bar.requestUserAttention(true, false)
                }
            }
        }
    }
    frame.setContent {
        AppTheme {
            var seconds by remember { mutableLongStateOf((minutes ?: 0) * 60L) }
            LaunchedEffect(countdown) {
                if (countdown != null) while (seconds > 0) {
                    seconds = countdown.tick(System.currentTimeMillis())
                    if (seconds > 0) delay(500)
                }
            }
            ComputerReminder(message, seconds) { frame.dispose() }
        }
    }
    frame.isVisible = true
    true
}

@Composable
internal fun ComputerReminder(message: String?, seconds: Long, close: () -> Unit) {
    val running = message == null && seconds > 0
    val palette = LocalAppPalette.current
    Surface(Modifier.fillMaxSize(), color = palette.page) {
        Column(Modifier.padding(AppDimens.space24), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
            Glyph(if (message != null) Mark.Info else if (running) Mark.Focus else Mark.Check,
                modifier = Modifier.size(28.dp), tint = if (message == null && !running) palette.success else palette.accentInk)
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                Text(message ?: if (running) "%d:%02d".format(seconds / 60, seconds % 60)
                    else stringResource(Res.string.computer_runtime_done),
                    style = if (message == null) MaterialTheme.typography.h4 else MaterialTheme.typography.body1)
            }
            DeskButton(close, Modifier.widthIn(min = 112.dp)) {
                Text(stringResource(if (running) Res.string.computer_runtime_cancel else Res.string.computer_runtime_close))
            }
        }
    }
}
