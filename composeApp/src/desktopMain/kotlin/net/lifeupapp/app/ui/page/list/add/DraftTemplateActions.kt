@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list.add

import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.TaskCategory
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.TaskAction
import net.lifeupapp.app.ui.page.list.TaskNotice
import net.lifeupapp.app.ui.page.template.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DraftTemplateActions(
    draft: TaskDraft, categories: List<TaskCategory>, action: TaskAction, original: TaskDraft?,
    pendingTag: Boolean, update: (TaskDraft) -> Unit,
) {
    val capabilities = rememberApiCapabilities()
    var library by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var candidate by remember { mutableStateOf<TaskDraft?>(null) }
    var withoutPreview by remember { mutableStateOf(false) }
    // On older phones StoredReminder is keep/clear only, even after the user selects clear.
    val hadOffset = original?.beforeStart != null || original?.beforeDeadline != null
    val ready = !action.busy && !pendingTag
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        DeskOutline({ library = true }, enabled = ready) {
            Glyph(Mark.Templates)
            Text(stringResource(Res.string.template_browse))
        }
        DeskTextButton({ action.clear(); saving = true },
            enabled = ready && draft.templateProjection().issue(null, capabilities) == null) {
            Text(stringResource(Res.string.template_save_draft))
        }
    }
    if (library) Dialog(stringResource(Res.string.module_templates), { library = false }, scrollContent = false) {
        TemplateLibrary(Modifier.fillMaxSize()) { item, preview ->
            withoutPreview = preview == null
            candidate = item.copyInto(draft, preview, categories.mapNotNull { it.id }.toSet(), original != null, capabilities, hadOffset)
            library = false
        }
    }
    candidate?.let { next ->
        ConfirmDialog(stringResource(Res.string.template_copy_draft),
            stringResource(Res.string.template_copy_warning, next.name) +
                if (withoutPreview) "\n" + stringResource(Res.string.template_copy_no_preview) else "",
            onConfirm = { update(next); candidate = null }, onDismiss = { candidate = null })
    }
    if (saving) Dialog(stringResource(Res.string.template_save_draft), { if (!action.busy) saving = false },
        preferredHeight = 430.dp) {
        SaveDraftTemplate(draft, action) { saving = false }
    }
}

@Composable
internal fun SaveDraftTemplate(draft: TaskDraft, action: TaskAction, close: () -> Unit) {
    var name by remember { mutableStateOf(draft.name) }
    val capabilities = rememberApiCapabilities()
    val fields = remember(name, draft, capabilities) { draft.createTemplateFields(name, capabilities) }
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        DetailSection {
            Field(Res.string.template_name, name) { name = it }
            DetailFact(stringResource(Res.string.task_details_name), draft.name)
            Text(stringResource(Res.string.template_save_limits), style = MaterialTheme.typography.body2,
                color = LocalAppPalette.current.muted)
        }
        TaskNotice(action)
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            DeskTextButton(close, enabled = !action.busy) { Text(stringResource(Res.string.cancel)) }
            DeskButton({ action.submit("task_template", fields, Res.string.template_draft_saved, close) },
                enabled = !action.busy && fields.isNotEmpty()) { Text(stringResource(Res.string.template_create)) }
        }
    }
}
