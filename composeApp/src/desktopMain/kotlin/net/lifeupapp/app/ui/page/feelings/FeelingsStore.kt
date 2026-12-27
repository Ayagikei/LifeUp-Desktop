package net.lifeupapp.app.ui.page.feelings

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Feelings
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.view.PageState
import java.io.File
import java.io.IOException
import java.util.UUID

internal class FeelingsStore(private val scope: CoroutineScope, private val globalStore: AppStoreImpl) {
    private val api = ApiServiceImpl
    private val size = 30
    private var fetchJob: Job? = null
    private var exportJob: Job? = null
    var state by mutableStateOf(FeelingsState())
        private set

    data class FeelingsState(
        val pageState: PageState = PageState.Loading,
        val feelings: List<Feelings> = emptyList(),
        val showingDialog: Boolean = false,
        val exported: Int? = null,
        val saved: File? = null,
        val showAddedDialog: Boolean = false,
        val editingFeeling: Feelings? = null,
        val saving: Boolean = false,
        val failed: Boolean = false,
        val hasMore: Boolean = false
    )

    init { onRefresh() }

    fun onRefresh() {
        fetchJob?.cancel()
        state = state.copy(pageState = PageState.Loading, feelings = emptyList(), hasMore = true)
        loadMore()
    }

    fun loadMore() {
        if (fetchJob?.isActive == true || !state.hasMore) return
        fetchJob = scope.launch {
            try {
                val page = api.getFeelings(state.feelings.size, size)
                val entries = state.feelings + page
                state = state.copy(
                    feelings = entries, hasMore = page.size == size,
                    pageState = if (entries.isEmpty()) PageState.Empty else PageState.Content
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state = state.copy(pageState = PageState.Content, failed = true)
            }
        }
    }

    fun onAdd() { state = state.copy(showAddedDialog = true, editingFeeling = null, failed = false) }

    fun onEdit(id: Long) {
        val entry = state.feelings.find { it.id == id } ?: return
        state = state.copy(showAddedDialog = true, editingFeeling = entry, failed = false)
    }

    fun onCloseAddDialog() {
        if (!state.saving) state = state.copy(showAddedDialog = false, editingFeeling = null, failed = false)
    }

    fun toggleFavorite(id: Long) {
        val entry = state.feelings.firstOrNull { it.id == id } ?: return
        mutate {
            api.createOrUpdateFeeling(id = id, isFavorite = !entry.isFav).getOrThrow()
            state = state.copy(feelings = state.feelings.map { if (it.id == id) it.copy(isFav = !entry.isFav) else it })
        }
    }

    fun deleteFeeling(id: Long) = mutate {
        api.callApiWithResult("feeling", listOf("id" to id.toString(), "delete" to "true"))
        onRefresh()
    }

    private fun mutate(action: suspend () -> Unit) {
        if (state.saving) return
        state = state.copy(saving = true, failed = false)
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state = state.copy(failed = true)
            } finally {
                state = state.copy(saving = false)
            }
        }
    }

    fun saveFeeling(
        content: String, time: Long, kept: List<String>, files: List<File>, type: Int?, target: Long?
    ) = mutate {
        val entry = state.editingFeeling
        val uploaded = if (files.isEmpty()) emptyList() else api.uploadFilesToUris(files)
        if (uploaded.size != files.size || uploaded.any { it.isBlank() }) throw IOException("Incomplete upload")
        val changed = files.isNotEmpty() || kept != entry?.attachments.orEmpty()
        api.createOrUpdateFeeling(
            id = entry?.id, content = content, time = time.takeUnless { entry?.time == it },
            imageUris = if (changed) kept + uploaded else null,
            relateType = type, relateId = if (type == 2) 0L else target
        ).getOrThrow()
        state = state.copy(showAddedDialog = false, editingFeeling = null)
        onRefresh()
    }

    fun showExport(show: Boolean) { state = state.copy(showingDialog = show) }
    fun cancelExport() { exportJob?.cancel() }
    fun dismissMessage() { state = state.copy(saved = null, failed = false) }

    fun export(dir: File, dateFormat: String, favoritesOnly: Boolean) {
        if (exportJob?.isActive == true) return
        state = state.copy(showingDialog = false, exported = 0, saved = null, failed = false)
        exportJob = scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    JournalExport(api::getFeelings, ::download).write(dir, dateFormat, favoritesOnly) { count ->
                        withContext(Dispatchers.Main) { state = state.copy(exported = count) }
                    }
                }
                state = state.copy(saved = saved)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state = state.copy(failed = true)
            } finally {
                state = state.copy(exported = null)
            }
        }
    }

    private fun download(uri: String, file: File) {
        val bytes = OkHttpClientHolder.readFile(api.getIconUrl(uri)) { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        if (bytes == 0L) throw IOException("Empty image")
    }

    fun openAttachment(uri: String) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val file = downloadJournalImage(globalStore.cacheDir, "photo-${UUID.randomUUID()}", uri, ::download)
                    java.awt.Desktop.getDesktop().open(file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state = state.copy(failed = true)
            }
        }
    }
}
