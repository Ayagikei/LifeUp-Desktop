package net.lifeupapp.app.ui.page.item

import androidx.compose.foundation.layout.Row
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.DeskOutline
import net.lifeupapp.app.ui.component.DeskTextButton
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.io.IOException
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.UnsupportedAudioFileException
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

@Composable
internal fun MarketFilePicker(file: File?, sound: Boolean, change: (File?) -> Unit) {
    val label = stringResource(if (sound) Res.string.market_choose_sound else Res.string.market_choose_icon)
    Row {
        DeskOutline({
            val extensions = if (sound) arrayOf("mp3", "wav", "ogg", "flac", "m4a", "aac")
                else arrayOf("png", "jpg", "jpeg", "gif", "webp")
            val chooser = JFileChooser().apply {
                isAcceptAllFileFilterUsed = false
                fileFilter = FileNameExtensionFilter(label, *extensions)
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) change(chooser.selectedFile)
        }) { Text(label) }
        if (file != null) DeskTextButton({ change(null) }) { Text(stringResource(Res.string.cancel)) }
    }
    if (file != null) {
        Text(file.name)
        if (sound) SoundPreview(file)
    }
}

@Composable
private fun SoundPreview(file: File) {
    var playing by remember(file) { mutableStateOf(false) }
    var failed by remember(file) { mutableStateOf(false) }
    DeskTextButton({ playing = !playing }) {
        Text(stringResource(if (playing) Res.string.cancel else Res.string.market_play_sound))
    }
    if (failed) Text(stringResource(Res.string.market_bad_sound), color = MaterialTheme.colors.error)
    LaunchedEffect(file, playing) {
        if (playing) {
            failed = !withContext(Dispatchers.IO) { playSound(file) }
            playing = false
        }
    }
}

private suspend fun playSound(file: File): Boolean = try {
    AudioSystem.getAudioInputStream(file).use { stream ->
        AudioSystem.getSourceDataLine(stream.format).use { line ->
            line.open(stream.format)
            line.start()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = stream.read(buffer)
                if (count < 0) break
                line.write(buffer, 0, count)
            }
            line.drain()
        }
    }
    true
} catch (_: UnsupportedAudioFileException) {
    false
} catch (_: LineUnavailableException) {
    false
} catch (_: IllegalArgumentException) {
    false
} catch (_: IOException) {
    false
}
