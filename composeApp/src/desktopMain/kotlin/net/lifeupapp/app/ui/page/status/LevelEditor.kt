@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.status

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.add.EditorGrid
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private enum class Mode(val label: StringResource) {
    WALLET(Res.string.lvl_wallet), EXP(Res.string.lvl_exp), LEVEL(Res.string.lvl_level), RULES(Res.string.lvl_rules)
}

private enum class Outcome { MATCH, DIFFERENT, STALE, UNCONFIRMED }

private data class Change(
    val summary: String,
    val api: String,
    val fields: List<Pair<String, String>>,
    val unchanged: suspend () -> Boolean,
    val matches: suspend () -> Boolean,
)

@Composable
internal fun LevelEditor(data: StatusStore.State, reload: () -> Unit, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(Mode.WALLET) }
    var pending by remember { mutableStateOf<Change?>(null) }
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var busy by remember { mutableStateOf(false) }
    var preflightFailed by remember { mutableStateOf(false) }
    var book by remember { mutableStateOf<LevelBook?>(null) }
    var editedRows by remember { mutableStateOf<List<LevelRange>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val needsRules = mode == Mode.LEVEL || mode == Mode.RULES
    var requestedRules by remember { mutableStateOf(false) }
    LaunchedEffect(requestedRules, attempt) {
        if (requestedRules && book == null) {
            loadError = null
            request { currentLevels() }.onSuccess { book = it }.onFailure { loadError = "" }
        }
    }
    fun finish() {
        if (busy) return
        close()
        if (outcome != null || preflightFailed) {
            reload()
        }
    }
    val title = stringResource(Res.string.lvl_title)
    Dialog(title, ::finish) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            val result = outcome
            if (result != null) {
                val message = when (result) {
                    Outcome.MATCH -> Res.string.lvl_success
                    Outcome.DIFFERENT -> Res.string.lvl_different
                    Outcome.STALE -> Res.string.lvl_stale
                    Outcome.UNCONFIRMED -> Res.string.lvl_unconfirmed
                }
                Text(stringResource(message), color = if (result == Outcome.MATCH) LocalAppPalette.current.success else MaterialTheme.colors.error)
                DeskButton(::finish) { Text(stringResource(Res.string.lvl_back)) }
            } else if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(Res.string.lvl_verifying))
            } else {
                SegmentedChoice(Mode.entries.map { stringResource(it.label) }, mode.ordinal, { index ->
                    if (mode != Mode.entries[index]) {
                        mode = Mode.entries[index]
                        if (mode == Mode.LEVEL || mode == Mode.RULES) requestedRules = true
                        preflightFailed = false
                    }
                })
                if (needsRules && book == null) {
                    LoadMessage(loadError == null, loadError) { attempt++ }
                }
                val confirm: (Change) -> Unit = { pending = it }
                when (mode) {
                    Mode.WALLET -> WalletInput(data.coin, confirm)
                    Mode.EXP -> SkillInput(data.skills, null, confirm)
                    Mode.LEVEL -> book?.let { SkillInput(data.skills, it, confirm) }
                    Mode.RULES -> book?.let { RulesInput(it, editedRows ?: it.rows, { rows -> editedRows = rows }, confirm) }
                }
                if (preflightFailed) Text(stringResource(Res.string.growthx_load), color = MaterialTheme.colors.error)
                DeskTextButton(::finish, Modifier.align(Alignment.End)) { Text(stringResource(Res.string.cancel)) }
            }
        }
    }
    pending?.let { change ->
        ConfirmDialog(title, change.summary, onDismiss = { pending = null }, onConfirm = {
            pending = null
            busy = true
            preflightFailed = false
            scope.launch {
                try {
                    request { change.unchanged() }.onFailure { preflightFailed = true }.onSuccess { same ->
                        if (!same) {
                            outcome = Outcome.STALE
                        } else {
                            request { ApiServiceImpl.callApiWithResult(change.api, change.fields) }
                                .onFailure { outcome = Outcome.UNCONFIRMED }
                                .onSuccess {
                                    outcome = when (request { change.matches() }.getOrNull()) {
                                        true -> Outcome.MATCH
                                        false -> Outcome.DIFFERENT
                                        null -> Outcome.UNCONFIRMED
                                    }
                                }
                        }
                    }
                } finally {
                    busy = false
                }
            }
        })
    }
}

@Composable
private fun WalletInput(current: Long?, confirm: (Change) -> Unit) {
    if (current == null) {
        Text(stringResource(Res.string.lvl_missing))
        return
    }
    var amount by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    val target = walletTarget(current, amount)
    Text(stringResource(Res.string.lvl_current, current.toString()))
    EditorGrid {
        Field(amount, Res.string.lvl_target, Modifier.weight(1f), valid = amount.isEmpty() || target != null) { amount = it }
        Field(reason, Res.string.lvl_reason, Modifier.weight(1f)) { reason = it }
    }
    if (amount.isNotEmpty() && target == null) Text(stringResource(Res.string.lvl_invalid_coin), color = MaterialTheme.colors.error)
    val summary = stringResource(Res.string.lvl_coin_confirm, current.toString(), target.toString())
    FormActions {
        DeskButton({
            val fields = buildList {
                add("coin" to target.toString())
                add("silent" to "true")
                if (reason.isNotBlank()) add("content" to reason.trim())
            }
            confirm(Change(summary, "edit_coin", fields,
                unchanged = { ApiServiceImpl.getCoin().getOrThrow() == current },
                matches = { ApiServiceImpl.getCoin().getOrThrow() == target }))
        }, enabled = target != null && target != current) { Text(stringResource(Res.string.lvl_set)) }
    }
}

@Composable
private fun SkillInput(skills: List<Skill>, book: LevelBook?, confirm: (Change) -> Unit) {
    var selected by remember { mutableStateOf<Long?>(null) }
    var input by remember { mutableStateOf("") }
    val skill = StatusSkillPicker(skills, selected) {
        if (it != selected) input = ""
        selected = it
    } ?: return
    val value = input.toIntOrNull()
    val plan = remember(book, value) { book?.let { planLevels(it.rows, value) } }
    val target = if (plan == null) value?.takeIf { it >= 0 } else plan.startExp
    Text(stringResource(Res.string.lvl_skill_now, skill.level, skill.exp))
    if (plan != null) {
        if (plan.count > 0) Text(stringResource(Res.string.lvl_possible, plan.count.toString()))
        else Text(stringResource(Res.string.lvl_empty), color = MaterialTheme.colors.error)
    }
    Field(input, if (plan == null) Res.string.lvl_exp else Res.string.lvl_level,
        Modifier.widthIn(max = 320.dp), valid = input.isEmpty() || target != null) {
        input = it
    }
    if (input.isNotEmpty() && target == null) {
        Text(stringResource(if (plan == null) Res.string.status_bad_exp else Res.string.status_bad_level),
            color = MaterialTheme.colors.error)
    } else if (plan != null && target != null) {
        Text(stringResource(Res.string.status_level_preview, target), color = LocalAppPalette.current.accentInk)
    }
    val summary = stringResource(Res.string.lvl_skill_confirm, skill.name, skill.exp.toString(), target.toString()) +
        if (plan != null) " " + stringResource(Res.string.lvl_start, value.toString()) else ""
    suspend fun readSkill() = ApiServiceImpl.getSkills().find { it.id == skill.id }
    FormActions {
        DeskButton({
            // Android level lookup falls back to the last generated level if this level has never been reached.
            val fields = listOf("skills" to skill.id.toString(), "exp" to target.toString())
            confirm(Change(summary, "edit_exp", fields,
                unchanged = { readSkill()?.exp == skill.exp && (book == null || currentLevels() == book) },
                matches = { readSkill()?.let { it.exp == target && (book == null || it.level == value) } == true }))
        }, enabled = target != null && target != skill.exp) { Text(stringResource(Res.string.lvl_set)) }
    }
}

@Composable
private fun RulesInput(
    book: LevelBook, rows: List<LevelRange>, updateRows: (List<LevelRange>) -> Unit,
    confirm: (Change) -> Unit,
) {
    val plan = remember(rows) { planLevels(rows) }
    Text(stringResource(if (book.custom) Res.string.lvl_custom else Res.string.lvl_default))
    Text(stringResource(Res.string.lvl_ranges), style = MaterialTheme.typography.body2)
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(rows) { index, row ->
            fun update(next: LevelRange) { updateRows(rows.toMutableList().apply { set(index, next) }) }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val start = row.start.toIntOrNull() ?: 0
                Field(row.start, Res.string.lvl_from, Modifier.weight(1f), valid = start > 0) { update(row.copy(start = it)) }
                val last = index == rows.lastIndex
                val end = if (last && row.end == Int.MAX_VALUE.toString()) "" else row.end
                Field(end, Res.string.lvl_to, Modifier.weight(1.25f), valid = (row.end.toIntOrNull() ?: 0) >= maxOf(1, start)) {
                    update(row.copy(end = if (last && it.isEmpty()) Int.MAX_VALUE.toString() else it))
                }
                Field(row.exp, Res.string.lvl_cost, Modifier.weight(1.25f), valid = (row.exp.toIntOrNull() ?: 0) > 0) {
                    update(row.copy(exp = it))
                }
                DeskIconButton({ updateRows(rows.filterIndexed { i, _ -> i != index }) }, enabled = rows.size > 1) {
                    Glyph(Mark.Close, stringResource(Res.string.status_remove_range, index + 1))
                }
            }
        }
    }
    val next = (rows.lastOrNull()?.end?.toIntOrNull()?.toLong() ?: 0L) + 1L
    DeskOutline({ updateRows(rows + LevelRange(next.toString(), next.toString(), "")) },
        enabled = next in 1..Int.MAX_VALUE.toLong()) { Text(stringResource(Res.string.lvl_add)) }
    val message = when (plan.issue) {
        RuleIssue.GAP -> Res.string.lvl_gap
        RuleIssue.INVALID -> Res.string.lvl_invalid
        RuleIssue.EMPTY -> Res.string.lvl_empty
        RuleIssue.LIMIT -> Res.string.lvl_limit
        null -> null
    }
    if (message != null) Text(stringResource(message), color = MaterialTheme.colors.error)
    else Text(stringResource(Res.string.lvl_possible, plan.count.toString()))
    val save = stringResource(Res.string.lvl_rules_confirm, plan.count.toString())
    val edited = remember(plan, rows) { if (plan.issue == null) plan.forSubmission(rows) else null }
    val adjusted = if (edited != null && rows.last().end.toLong() > plan.count) {
        stringResource(Res.string.desk_level_effective, plan.count.toString())
    } else null
    if (adjusted != null) Text(adjusted, style = MaterialTheme.typography.body2)
    FormActions {
        DeskButton({
            if (edited == null) return@DeskButton
            val summary = listOfNotNull(adjusted, save).joinToString("\n\n")
            confirm(Change(summary, "level_define", edited.fields(),
                unchanged = { currentLevels() == book }, matches = { currentLevels().sameRules(edited) }))
        }, enabled = message == null && rows != book.rows) { Text(stringResource(Res.string.lvl_save)) }
    }
    RuleSwitch(book, rows == book.rows, confirm)
}

@Composable
private fun RuleSwitch(book: LevelBook, unchanged: Boolean, confirm: (Change) -> Unit) {
    val supportsPreview = "level_define.source" in rememberApiCapabilities()
    val source = if (book.custom) "builtin" else "custom"
    var preview by remember(book, supportsPreview) { mutableStateOf<LevelBook?>(null) }
    var failed by remember(book) { mutableStateOf(false) }
    var retry by remember(book) { mutableStateOf(0) }
    LaunchedEffect(book, supportsPreview, retry) {
        if (supportsPreview) {
            failed = false
            request { currentLevels(source) }.onSuccess { preview = it }.onFailure { failed = true }
        }
    }
    val target = preview
    val switch = stringResource(if (book.custom) Res.string.lvl_reset else Res.string.lvl_restore)
    val prompt = stringResource(when {
        book.custom -> Res.string.lvl_reset_confirm
        supportsPreview -> Res.string.level_preview_confirm
        else -> Res.string.lvl_restore_confirm
    })
    Divider(color = LocalAppPalette.current.border)
    if (supportsPreview) {
        Text(stringResource(if (book.custom) Res.string.level_preview_builtin else Res.string.level_preview_custom),
            style = MaterialTheme.typography.subtitle2)
        when {
            target == null -> LoadMessage(!failed, if (failed) "" else null) { retry++ }
            target.activeCustom != book.custom -> Text(stringResource(Res.string.lvl_stale), color = MaterialTheme.colors.error)
            target.rows.isEmpty() -> Text(stringResource(Res.string.level_preview_empty))
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
                itemsIndexed(target.rows) { _, row ->
                    val end = if (row.end == Int.MAX_VALUE.toString()) "∞" else row.end
                    val label = if (row.start == end) stringResource(Res.string.level_preview_single, row.start, row.exp)
                    else stringResource(Res.string.level_preview_range, row.start, end, row.exp)
                    Text(label)
                }
            }
        }
    }
    DeskOutline({
        confirm(Change(prompt, "level_define", listOf("custom" to (!book.custom).toString()),
            unchanged = { currentLevels() == book && (target == null || currentLevels(source) == target) },
            matches = { currentLevels().let {
                it.custom != book.custom && it.rows.isNotEmpty() && (target == null || it.sameRules(target))
            } }))
    }, enabled = unchanged && (!supportsPreview ||
        (target != null && target.activeCustom == book.custom && target.rows.isNotEmpty()))) { Text(switch) }
}
