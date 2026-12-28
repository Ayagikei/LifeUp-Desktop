package net.lifeupapp.app.ui.page.save

import androidx.compose.runtime.*
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.BackupSelection
import net.lifeupapp.app.datasource.net.ApiError
import net.lifeupapp.app.datasource.net.HttpException

internal class SaveStore(private val scope: CoroutineScope) {
    sealed interface Status {
        data object Idle : Status
        data object Busy : Status
        data object Failed : Status
        data object Sent : Status
        data object CannotOpen : Status
        data class Saved(val file: File) : Status
    }

    var status by mutableStateOf<Status>(Status.Idle)
        private set

    private fun transfer(block: suspend () -> Status) {
        if (status == Status.Busy) return
        status = Status.Busy
        scope.launch {
            status = try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Status.Failed
            }
        }
    }

    fun onExportToDir(dir: File, selection: BackupSelection) = transfer {
        val url = ApiServiceImpl.exportBackup(selection)
        Status.Saved(writeBackup(dir.toPath()) { temp ->
            OkHttpClientHolder.readFile(url) { input ->
                Files.newOutputStream(temp).use { input.copyTo(it) }
            }
        }.toFile())
    }

    fun onImportBackup(file: File) = transfer {
        try {
            ApiServiceImpl.importData(file)
            Status.Sent
        } catch (error: HttpException) {
            if (error.error == ApiError.UnknownError(422)) Status.CannotOpen else throw error
        }
    }
}

// Only clean the private temporary file from this transfer. Never replace a completed backup.
internal fun writeBackup(dir: Path, download: (Path) -> Long): Path {
    val temp = Files.createTempFile(dir, "LifeUp-", ".partial")
    try {
        if (download(temp) == 0L) throw IOException("Empty backup")
        val output = temp.resolveSibling(temp.fileName.toString().removeSuffix(".partial") + ".lfbak")
        return Files.move(temp, output)
    } finally {
        try {
            Files.deleteIfExists(temp)
        } catch (_: IOException) {
            // Keep the original transfer failure.
        } catch (_: SecurityException) {
            // The destination directory may no longer be accessible.
        }
    }
}
