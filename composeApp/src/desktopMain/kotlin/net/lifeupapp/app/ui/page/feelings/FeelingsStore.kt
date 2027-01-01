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
    var fetching by mutableStateOf(false)
        private set
    private var exportJob: Job? = null
    var state by mutableStateOf(FeelingsState())
        private set

    data class FeelingsState(
        val pageState: PageState = PageState.Loading,
        val feelings: List<Feelings> = emptyList(),
        val nextOffset: Int = 0,
        val showingDialog: Boolean = false,
        val exported: Int? = null,
        val saved: File? = null,
        val showAddedDialog: Boolean = false,
        val editingFeeling: Feelings? = null,
        val saving: Boolean = false,
        val failed: Boolean = false,
        val conflict: Boolean = false,
        val hasMore: Boolean = false
    ) {
        fun loadFailed() = if (feelings.isEmpty()) copy(pageState = PageState.Error(""), hasMore = false)
            else copy(failed = true)

        fun appendPage(page: List<Feelings>, pageSize: Int): FeelingsState {
            // 手机在前面插入新记录时，下一页可能重复返回上一页末尾的记录。
            val seen = feelings.mapNotNullTo(hashSetOf()) { it.id }
            val entries = feelings + page.filter { it.id == null || seen.add(it.id) }
            return copy(
                feelings = entries, nextOffset = nextOffset + page.size, hasMore = page.size == pageSize,
                pageState = if (entries.isEmpty()) PageState.Empty else PageState.Content
            )
        }
    }

    init { onRefresh() }

    fun onRefresh() {
        fetchJob?.cancel()
        state = state.copy(pageState = PageState.Loading, feelings = emptyList(), nextOffset = 0, hasMore = true)
        loadMore()
    }

    fun loadMore() {
        if (fetchJob?.isActive == true || !state.hasMore) return
        fetching = true
        fetchJob = scope.launch {
            try {
                val page = api.getFeelings(state.nextOffset, size)
                ensureActive()
                state = state.appendPage(page, size)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state = state.loadFailed()
            } finally {
                if (isActive) fetching = false
            }
        }
    }

    fun onAdd() { state = state.copy(showAddedDialog = true, editingFeeling = null, failed = false, conflict = false) }

    fun onEdit(id: Long) {
        val entry = state.feelings.find { it.id == id } ?: return
        state = state.copy(showAddedDialog = true, editingFeeling = entry, failed = false, conflict = false)
    }

    fun onCloseAddDialog() {
        if (state.saving) return
        val refresh = state.conflict
        state = state.copy(showAddedDialog = false, editingFeeling = null, failed = false, conflict = false)
        if (refresh) onRefresh()
    }

    fun toggleFavorite(id: Long) {
        val entry = state.feelings.firstOrNull { it.id == id } ?: return
        mutate {
            api.createOrUpdateFeeling(id = id, isFavorite = !entry.isFav).getOrThrow()
            state = state.copy(feelings = state.feelings.map { if (it.id == id) it.copy(isFav = !entry.isFav) else it })
        }
    }

    fun deleteFeeling(id: Long, capabilities: Set<String>) = mutate {
        val entry = state.feelings.firstOrNull { it.id == id } ?: return@mutate
        val params = buildList {
            add("id" to id.toString())
            add("delete" to "true")
            if ("feeling.edit_fields" in capabilities) entry.revision?.let { add("expected_revision" to it) }
            if ("feeling.image_patch" in capabilities) entry.imageRevision?.let { add("expected_image_revision" to it) }
        }
        api.callApiWithResult("feeling", params)
        onRefresh()
    }

    private fun mutate(action: suspend () -> Unit) {
        if (state.saving) return
        state = state.copy(saving = true, failed = false, conflict = false)
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                state = state.copy(failed = true, conflict = e.message?.contains("feeling_revision_conflict") == true)
            } catch (_: Exception) {
                state = state.copy(failed = true)
            } finally {
                state = state.copy(saving = false)
            }
        }
    }

    fun saveFeeling(
        content: String, time: Long, kept: List<String>, files: List<File>, type: Int?, target: Long?,
        usageCount: Int?, capabilities: Set<String>
    ) = mutate {
        val entry = state.editingFeeling
        val uploaded = if (files.isEmpty()) emptyList() else api.uploadFilesToUris(files)
        if (uploaded.size != files.size || uploaded.any { it.isBlank() }) throw IOException("Incomplete upload")
        val canPatch = "feeling.image_patch" in capabilities
        val images = journalImageUpdate(entry?.attachments, kept, uploaded, canPatch)
        val fields = journalEditFields(entry, content, time, type, target, usageCount, capabilities)
        api.sendFeeling(
            id = entry?.id, content = fields.content, time = fields.time,
            imageUris = images?.uris, appendImages = images?.append == true,
            removeImages = images?.removed.orEmpty(),
            relateType = fields.type, relateId = fields.target, usageCount = fields.usageCount,
            expectedRevision = fields.expectedRevision,
            expectedImageRevision = entry?.imageRevision?.takeIf { canPatch && images?.append == false }
        ).getOrThrow()
        state = state.copy(showAddedDialog = false, editingFeeling = null)
        onRefresh()
    }

    fun showExport(show: Boolean) { state = state.copy(showingDialog = show) }
    fun cancelExport() { exportJob?.cancel() }
    fun dismissMessage() { state = state.copy(saved = null, failed = false, conflict = false) }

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
