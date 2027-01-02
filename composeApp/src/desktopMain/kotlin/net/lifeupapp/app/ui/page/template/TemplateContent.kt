@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.template

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.add.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextOverflow
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.AppStore

@Composable
fun TemplateContent(modifier: Modifier = Modifier) = TemplateScreen(modifier)

@Composable
fun TemplateScreen(modifier: Modifier = Modifier) = TemplateLibrary(modifier)

@Composable
internal fun TemplateLibrary(
    modifier: Modifier = Modifier,
    copyToEditor: ((TaskTemplate, PhonePreview?) -> Unit)? = null,
) {
    val globalStore = AppStore.current
    val capabilities = rememberApiCapabilities()
    val patch = "task_template.patch" in capabilities
    val phoneCreation = supportsPhoneCreation(capabilities)
    val scope = rememberCoroutineScope()
    val store = remember { TemplateStore(scope, globalStore) }
    val state by store.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<TaskTemplate?>(null) }
    var use by remember { mutableStateOf<TaskTemplate?>(null) }
    var delete by remember { mutableStateOf<TaskTemplate?>(null) }
    val drafts = remember(state.items) { state.items.associate { it.id to it.draft() } }
    val catalog = rememberRewardCatalog(
        needSkills = drafts.values.any { it.skills.isNotEmpty() && it.exp != "0" },
        needItems = drafts.values.any { it.rewards.isNotEmpty() }
    )
    val action = store.action
    var selectionChanged by remember { mutableStateOf(false) }
    var selectionFailed by remember { mutableStateOf(false) }
    val busy = action.busy || state.loading || use != null
    val visible = remember(state.items, query, catalog.items, catalog.skillLabels) {
        val q = query.trim()
        state.items.filter { item ->
            val draft = drafts.getValue(item.id)
            item.name.contains(q, true) || draft.name.contains(q, true) || draft.notes.contains(q, true) ||
                catalog.matches(draft.rewardPreview(), q)
        }
    }
    Column(modifier) {
        if (!create && rename == null && use == null) TaskNotice(action)
        if (selectionFailed) Text(stringResource(Res.string.template_preview_failed), color = MaterialTheme.colors.error)
        if (selectionChanged) Text(stringResource(Res.string.template_selection_changed), color = MaterialTheme.colors.error)
        if (use != null && !phoneCreation && copyToEditor != null) LinearProgressIndicator(Modifier.fillMaxWidth())
        PageScaffold(
            modifier = Modifier.weight(1f),
            title = { Text(stringResource(Res.string.module_templates)) },
            actions = {
                HeaderRefresh(stringResource(Res.string.taskx_refresh), { catalog.refresh(); store.onRefresh() }, enabled = !busy)
                HeaderAdd(stringResource(Res.string.template_create), { action.clear(); create = true }, enabled = !busy)
            },
            pageState = state.pageState
        ) {
            Column {
                PageSearch(query, { query = it }, stringResource(Res.string.desk_ui_find_template))
                AdaptiveList { columns ->
                    if (catalog.itemError || catalog.skillError) item { RewardRetry(catalog) }
                    if (visible.isEmpty()) item {
                        Text(stringResource(if (query.isBlank()) Res.string.desk_ui_new_template else Res.string.taskx_no_match))
                    }
                    cardRows(visible, columns) { item ->
                        TemplateCard(item, drafts.getValue(item.id), catalog, !busy, patch, copyToEditor != null,
                            { action.clear(); selectionChanged = false; selectionFailed = false; use = item },
                            { action.clear(); rename = item }, { delete = item })
                    }
                }
            }
        }
    }
    if (create || rename != null) {
        val target = rename
        var name by remember { mutableStateOf(target?.name.orEmpty()) }
        var todo by remember(target) { mutableStateOf(target?.draft()?.name.orEmpty()) }
        var notes by remember(target) { mutableStateOf(target?.draft()?.notes.orEmpty()) }
        val title = stringResource(when {
            create -> Res.string.template_create
            patch -> Res.string.template_edit
            else -> Res.string.taskx_rename
        })
        var pendingTag by remember(target) { mutableStateOf(false) }
        val fields = if (pendingTag) emptyList() else templateChangeFields(target, patch, name, todo, notes)
        val close = { create = false; rename = null }
        Dialog(title, { if (!action.busy) close() }) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Field(Res.string.template_name, name) { name = it }
                if (target == null || patch) {
                    Field(Res.string.task_details_name, todo) { todo = it }
                    Field(Res.string.task_details_notes, notes, multiline = true) { notes = it }
                    TagEditor(notes, { notes = it }, onPendingChange = { pendingTag = it })
                }
                TaskNotice(action)
                DeskButton({ store.change(fields, close) }, Modifier.align(Alignment.End),
                    enabled = !busy && fields.isNotEmpty()) {
                    Text(title)
                }
            }
        }
    }
    use?.let { item ->
        val changed = {
            use = null
            selectionChanged = true
            store.onRefresh()
        }
        if (phoneCreation) {
            PhoneTemplateDialog(item, action, catalog, copyToEditor, changed) { use = null }
            return@let
        }
        if (copyToEditor != null) {
            LaunchedEffect(item) {
                val selected = taskResult { readSelection(item, null) }.getOrElse {
                    use = null
                    selectionFailed = true
                    return@LaunchedEffect
                } ?: return@LaunchedEffect changed()
                copyToEditor(selected, null)
            }
            return@let
        }
        val draft = remember(item) {
            val original = item.forCreation()
            original.copy(category = original.category?.takeIf { id -> state.categories.any { it.id == id } }
                ?: state.categories.firstOrNull()?.id)
        }
        Dialog(item.name, { if (!action.busy) use = null }, scrollContent = false) {
            TaskEditor(draft, state.categories, action, template = true, catalog = catalog, cancel = { use = null }) { use = null }
        }
    }
    delete?.let { item ->
        ConfirmDialog(
            stringResource(Res.string.template_delete), stringResource(Res.string.taskx_delete_template, item.name),
            onDismiss = { delete = null },
            onConfirm = {
                store.change(listOf("method" to "delete", "id" to item.id.toString())) {}
                delete = null
            }
        )
    }
}

@Composable
private fun TemplateCard(
    item: TaskTemplate, draft: TaskDraft, catalog: RewardCatalog, enabled: Boolean, patch: Boolean,
    inEditor: Boolean, use: () -> Unit, rename: () -> Unit, delete: () -> Unit
) {
    val colors = LocalAppPalette.current
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glyph(Mark.Templates, modifier = Modifier.size(21.dp), tint = colors.accentInk)
            Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.subtitle1)
            EditActions(stringResource(if (patch) Res.string.template_edit else Res.string.taskx_rename),
                stringResource(Res.string.template_delete),
                rename, delete, enabled)
        }
        Column(Modifier.padding(vertical = 10.dp).heightIn(min = 50.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (draft.name.isNotBlank() && draft.name != item.name) Text(draft.name, style = MaterialTheme.typography.body2)
            if (draft.notes.isNotBlank()) Text(draft.notes, style = MaterialTheme.typography.body2,
                color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        RewardStrip(draft.rewardPreview(), catalog, Modifier.padding(bottom = 12.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (draft.frequency != 0) Box(Modifier.align(Alignment.CenterVertically).padding(end = 8.dp)) {
                MetaChip(getFrequencyText(draft.frequency, draft.days))
            } else Spacer(Modifier.weight(1f))
            DeskOutline(use, enabled = enabled) {
                Glyph(if (inEditor) Mark.Templates else Mark.Plus)
                Text(stringResource(if (inEditor) Res.string.template_select else Res.string.template_create_task))
            }
        }
    }
}
