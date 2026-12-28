package net.lifeupapp.app.ui.page.feelings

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
    val model = remember { FeelingsStore(coroutineScope, globalStore) }
    val state = model.state
    val capabilities = net.lifeupapp.app.ui.component.rememberApiCapabilities()

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    OnCloudChange(CloudChange.Feelings, busy = model.fetching || state.saving || state.showAddedDialog ||
        state.showingDialog || state.exported != null || listState.canScrollBackward) { model.onRefresh() }
    FeelingsContent(
        listState = listState,
        modifier = modifier,
        items = state.feelings,
        onItemClicked = model::onEdit,
        onFavoriteClicked = model::toggleFavorite,
        onDeleteClicked = { model.deleteFeeling(it, capabilities) },
        onExportClicked = { model.showExport(true) },
        onRefreshClick = model::onRefresh,
        onAttachmentClicked = model::openAttachment,
        onAddClicked = model::onAdd,
        onLoadMore = model::loadMore,
        hasMore = state.hasMore,
        pageState = state.pageState
    )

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
        var selected by remember { mutableStateOf("yyyy-MM-dd") }
        var favoritesOnly by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { model.showExport(false) },
            title = { Text(StringText.feelings_export_dialog_title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            },
            dismissButton = {
                DeskTextButton(onClick = { model.showExport(false) }) { Text(StringText.cancel) }
            },
            confirmButton = {
                DeskButton(onClick = {
                    coroutineScope.launch {
                        val dir = showDirectoryChooser(dirTitle, choose, tooltip)
                        if (dir != null) model.export(dir, selected, favoritesOnly)
                    }
                }) { Text(stringResource(Res.string.desk_export)) }
            }
        )
    }
    state.exported?.let { count ->
        AlertDialog(
            onDismissRequest = model::cancelExport,
            title = { Text("${StringText.feelings_export_progress_dialog_title} $count") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = { DeskTextButton(onClick = model::cancelExport) { Text(StringText.cancel) } }
        )
    }
}
