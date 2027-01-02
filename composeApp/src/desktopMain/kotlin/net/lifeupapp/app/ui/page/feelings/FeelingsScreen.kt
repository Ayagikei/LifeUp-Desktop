package net.lifeupapp.app.ui.page.feelings

import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskTextButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import lifeupdesktop.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.launch
import net.lifeupapp.app.ui.page.save.showDirectoryChooser
import net.lifeupapp.app.datasource.data.Feelings
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.OnCloudChange
import net.lifeupapp.app.ui.page.feelings.add.FeelingsInputDialog
import net.lifeupapp.app.ui.component.DeskCheckbox
import net.lifeupapp.app.ui.text.StringText
@Composable
fun FeelingsScreen(modifier: Modifier = Modifier) {
    val coroutineScope = rememberCoroutineScope()
    val globalStore = AppStore.current
    val model = remember { FeelingsStore(coroutineScope) { globalStore.cacheDir } }
    val state = model.state
    val capabilities = net.lifeupapp.app.ui.component.rememberApiCapabilities()

    var selectedEntry by remember { mutableStateOf<Feelings?>(null) }
    val listState = key(state.pageState) { androidx.compose.foundation.lazy.rememberLazyListState() }
    OnCloudChange(CloudChange.Feelings, busy = selectedEntry != null || model.fetching || state.saving || state.showAddedDialog ||
        state.showingDialog || state.exported != null || listState.canScrollBackward) { model.onRefresh() }
    FeelingsContent(
        listState = listState,
        modifier = modifier,
        items = state.feelings,
        onItemClicked = { selectedEntry = it },
        onEditClicked = model::onEdit,
        onFavoriteClicked = model::toggleFavorite,
        onDeleteClicked = { model.deleteFeeling(it, capabilities) },
        onExportClicked = { model.showExport(true) },
        onRefreshClick = model::onRefresh,
        onAttachmentClicked = model::openAttachment,
        onAddClicked = model::onAdd,
        onLoadMore = model::loadMore,
        hasMore = state.hasMore,
        loading = model.fetching,
        moreError = state.moreError,
        pageState = state.pageState
    )

    selectedEntry?.let { selected ->
        // Keep the editor and detail on the same record across list refreshes.
        val item = if (selected.id == null) selected else state.feelings.find { it.id == selected.id }
        if (item == null) {
            LaunchedEffect(selected) { selectedEntry = null }
        } else {
            var sharing by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            Dialog(stringResource(Res.string.feeling_detail_title), { if (!sharing) selectedEntry = null },
                scrollContent = false, preferredHeight = if (item.attachments.isEmpty()) 460.dp else 620.dp) {
                FeelingDetail(item,
                    onEdit = {
                        item.id?.let { id ->
                            selectedEntry = null
                            model.onEdit(id)
                        }
                    },
                    onAttachment = model::openAttachment,
                    onShare = { sharing = true },
                    saving = state.saving,
                )
                if (sharing) {
                    Dialog(stringResource(Res.string.feeling_detail_share), { if (!busy) sharing = false },
                        scrollContent = false, preferredHeight = 590.dp) {
                        FeelingSharePreview(item, busy) { busy = it }
                    }
                }
            }
        }
    }

    if (state.showAddedDialog) {
        FeelingsInputDialog(
            original = state.editingFeeling,
            editFields = "feeling.edit_fields" in capabilities,
            imagePatch = "feeling.image_patch" in capabilities,
            conflict = state.conflict,
            initialContent = state.editingFeeling?.content.orEmpty(),
            initialLinkTitle = state.editingFeeling?.takeIf { it.type != 2 }?.title.orEmpty(),
            initialTimeMillis = state.editingFeeling?.time,
            onCloseRequest = model::onCloseAddDialog,
            initialAttachments = state.editingFeeling?.attachments.orEmpty(),
            saving = state.saving,
            failed = state.failed,
            onSubmit = { content, time, kept, files, type, target, count ->
                model.saveFeeling(content, time, kept, files, type, target, count, capabilities)
            }
        )
    }

    val snack = net.lifeupapp.app.ui.ScaffoldState.current.snackbarHostState
    val failure = stringResource(if (state.conflict) Res.string.journal_delete_conflict else Res.string.desk_error)
    val saved = state.saved?.let { stringResource(Res.string.desk_saved, it.absolutePath) }
    LaunchedEffect(saved, state.failed, state.showAddedDialog) {
        if (!state.showAddedDialog && (saved != null || state.failed)) {
            snack.showSnackbar(if (state.failed) failure else saved.orEmpty())
            model.dismissMessage()
        }
    }
    if (state.showingDialog) {
        val dirTitle = StringText.common_dir_select_title
        val choose = StringText.common_dir_select_button
        val tooltip = StringText.common_dir_select_button_tooltip
        AlertDialog(
            onDismissRequest = { model.showExport(false) },
            buttons = {
                ExportOptions({ model.showExport(false) }) { selected, favoritesOnly ->
                    coroutineScope.launch {
                        val dir = showDirectoryChooser(dirTitle, choose, tooltip)
                        if (dir != null) model.export(dir, selected, favoritesOnly)
                    }
                }
            }
        )
    }
    state.exported?.let { count ->
        AlertDialog(
            onDismissRequest = model::cancelExport,
            title = { Text("${StringText.feelings_export_progress_dialog_title} $count") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            buttons = { ExportActions { DeskTextButton(onClick = model::cancelExport) { Text(StringText.cancel) } } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportActions(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(AppDimens.space24),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space12, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) { content() }
}

@Composable
internal fun ExportOptions(close: () -> Unit, export: (String, Boolean) -> Unit) {
    var selected by remember { mutableStateOf("yyyy-MM-dd") }
    var favoritesOnly by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(max = 520.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(start = AppDimens.space24, top = AppDimens.space24, end = AppDimens.space24),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            Text(StringText.feelings_export_dialog_title, style = MaterialTheme.typography.h6)
            Text(stringResource(Res.string.desk_export_desc))
            Column(Modifier.selectableGroup()) {
                listOf(
                    StringText.feelings_export_group_by_day to "yyyy-MM-dd",
                    StringText.feelings_export_group_by_month to "yyyy-MM",
                    StringText.feelings_export_group_by_year to "yyyy"
                ).forEach { (title, pattern) ->
                    Row(Modifier.fillMaxWidth().selectable(selected == pattern, role = Role.RadioButton) {
                        selected = pattern
                    }.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RadioButton(selected == pattern, onClick = null)
                        Text(title, style = MaterialTheme.typography.body2)
                    }
                }
            }
            DeskCheckbox(stringResource(Res.string.routine_export_favorites), favoritesOnly, Modifier.fillMaxWidth()) { favoritesOnly = it }
        }
        ExportActions {
            DeskTextButton(close, Modifier.widthIn(min = 88.dp)) { Text(StringText.cancel) }
            DeskButton({ export(selected, favoritesOnly) }, Modifier.widthIn(min = 112.dp).heightIn(min = 42.dp)) {
                Text(stringResource(Res.string.desk_export))
            }
        }
    }
}
