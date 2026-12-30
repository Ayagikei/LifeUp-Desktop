package net.lifeupapp.app.ui.page.synthesis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.OnCloudChange
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.item.MerchandiseArt
import net.lifeupapp.app.ui.page.item.MarketSection
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.status.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.theme.accentSoft
import net.lifeupapp.app.ui.theme.unimportantText
import net.lifeupapp.app.ui.theme.success
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.stringResource

@Composable
fun SynthesisScreen(modifier: Modifier = Modifier) {
    val global = AppStore.current
    val scope = rememberCoroutineScope()
    val store = remember { SynthesisStore(scope, global) }
    val actions = store.actions
    val categories = store.data?.categories.orEmpty()
    val lists = categories.filterNot { it.hidden }
    var category by remember { mutableStateOf<Long?>(null) }
    val selected = lists.find { it.id == category }
    var editing by remember { mutableStateOf<Synthesis?>(null) }
    var editor by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var available by remember { mutableStateOf(false) }
    OnCloudChange(CloudChange.Synthesis, busy = editor || manage || actions.busy ||
        store.state == PageState.Loading) { store.reload() }
    fun edit(item: Synthesis?) {
        actions.clear()
        if (item == null && lists.isEmpty() && store.data?.categoryError == null && categories.isNotEmpty()) {
            manage = true
            return
        }
        editing = item
        editor = true
    }
    val all = stringResource(Res.string.module_synthesis)
    PageScaffold(
        modifier = modifier,
        categories = CategoryPicker(
            selected?.name ?: all, selected?.id ?: -1L,
            listOf(CategoryOption(-1, all)) + lists.map { CategoryOption(requireNotNull(it.id), it.name) },
            onSelect = { category = it },
        ),
        actions = {
            DeskTextButton({ actions.clear(); manage = true }, enabled = store.state == PageState.Content && !actions.busy) {
                Text(stringResource(Res.string.growthx_lists))
            }
            HeaderRefresh(stringResource(Res.string.growthx_refresh), store::reload)
            HeaderAdd(stringResource(Res.string.formula_add), { edit(null) }, enabled = store.state == PageState.Content && !actions.busy && store.data?.categoryError == null)
        },
        pageState = store.state
    ) {
        val visible = store.data?.items.orEmpty().filter { formula ->
            (selected == null || formula.categoryId == selected.id) && (!available || formula.canCraft(1)) &&
                (formula.name.contains(query.trim(), true) || formula.desc.contains(query.trim(), true) ||
                    (formula.input + formula.output).any { it.itemName.contains(query.trim(), true) })
        }
        Column {
            Feedback(actions)
            val receipt = remember(actions.craftResult, store.data) {
                actions.craftResult?.let { raw ->
                    craftReceipt(raw, store.data?.items.orEmpty().flatMap { it.output }.associate { it.itemId to it.itemName })
                }
            }
            receipt?.let { Text(it, color = LocalAppPalette.current.accentInk) }
            LoadMessage(false, store.data?.categoryError, store::reload)
            if (categories.isNotEmpty() && lists.isEmpty()) {
                Text(stringResource(Res.string.desk_formula_hidden), Modifier.padding(horizontal = pageGutter, vertical = 12.dp),
                    color = LocalAppPalette.current.muted)
            }
            Row(
                Modifier.padding(horizontal = pageGutter).padding(bottom = AppDimens.space12),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DesktopSearch(query, { query = it }, Modifier.weight(1f))
                Spacer(Modifier.width(AppDimens.space16))
                DeskCheckbox(stringResource(Res.string.growthx_available), available) { available = it }
            }
            AppList {
                if (visible.isEmpty()) item { Text(stringResource(Res.string.empty_synthesis)) }
                items(visible) { formula ->
                    key(formula.id) {
                        val categoryName = if (selected == null) lists.find { it.id == formula.categoryId }?.name else null
                        FormulaCard(formula, categoryName, actions) { edit(formula) }
                    }
                }
            }
        }
    }
    if (editor) FormulaEditor(editing, selected?.id, lists, actions) { editor = false }
    if (manage) FormulaLists(categories, actions) { manage = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormulaCard(formula: Synthesis, category: String?, actions: GrowthActions, edit: () -> Unit) {
    var times by remember(formula) { mutableStateOf("1") }
    var confirm by remember { mutableStateOf(false) }
    if (confirm || times != "1") net.lifeupapp.app.ui.DeferCloudRefresh()
    val title = formula.name.ifBlank { formula.output.joinToString(", ") { it.itemName } }
    val count = times.toIntOrNull() ?: 0
    val valid = formula.canCraft(count)
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.subtitle1)
            if (category != null) {
                Text(category, Modifier.widthIn(max = 176.dp).padding(horizontal = AppDimens.space8),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.unimportantText)
            }
            if ((formula.id ?: 0) > 0) {
                EditActions(stringResource(Res.string.growthx_edit), stringResource(Res.string.formula_delete),
                    edit, { confirm = true }, !actions.busy)
            }
        }
        if (formula.desc.isNotBlank()) Text(formula.desc, style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
        Recipe(formula, count.coerceAtLeast(1))
        FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(AppDimens.space8),
        ) {
            Row(Modifier.align(Alignment.CenterVertically).padding(end = AppDimens.space12),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                MetaChip(stringResource(Res.string.growthx_times, formula.canSynthesisTimes),
                    color = if (formula.canCraft(1)) MaterialTheme.colors.success else MaterialTheme.colors.unimportantText)
                if (formula.canSynthesisTimes > 1 && formula.canCraft(formula.canSynthesisTimes)) {
                    DeskTextButton({ times = formula.canSynthesisTimes.toString() }, enabled = !actions.busy) {
                        Text(stringResource(Res.string.desk_formula_max))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                QuantityField(stringResource(Res.string.growthx_count), times, formula.canSynthesisTimes,
                    enabled = !actions.busy, invalid = count <= 0 || (formula.canCraft(1) && !valid)) { times = it }
                DeskTonal({
                    actions.send("synthesize", listOf("id" to formula.id.toString(), "times" to times)) { times = "1" }
                }, enabled = valid && !actions.busy) { Text(stringResource(Res.string.btn_synthesize)) }
            }
        }
    }
    if (confirm) ConfirmDialog(title, stringResource(Res.string.confirm_delete),
        onDismiss = { confirm = false }, onConfirm = {
            confirm = false
            actions.send("synthesis_formula", listOf("id" to formula.id.toString(), "delete" to "true"))
        })
}

@Composable
private fun Recipe(formula: Synthesis, count: Int) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = AppDimens.space12)) {
        if (maxWidth < 500.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                RecipeGroup(formula.input, count, input = true)
                RecipeGroup(formula.output, count, input = false)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.space12),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RecipeGroup(formula.input, count, input = true, modifier = Modifier.weight(1f).fillMaxHeight())
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = LocalAppPalette.current.accentInk)
                RecipeGroup(formula.output, count, input = false, modifier = Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun RecipeGroup(lines: List<SynthesisItemInfo>, count: Int, input: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colors
    Column(
        modifier.fillMaxWidth().background(if (input) colors.background else colors.accentSoft, MaterialTheme.shapes.small)
            .padding(AppDimens.space12),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space8)
    ) {
        Text(stringResource(if (input) Res.string.growthx_inputs else Res.string.growthx_outputs),
            style = MaterialTheme.typography.caption, color = if (input) colors.unimportantText else LocalAppPalette.current.accentInk)
        lines.forEach { line ->
            val quantity = line.amount.toLong() * count
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                MerchandiseArt(line.itemName, ApiServiceImpl.getIconUrl(line.icon), 48.dp, Modifier.size(AppDimens.iconLg))
                Column(Modifier.weight(1f)) {
                    Text("${line.itemName} × $quantity", style = MaterialTheme.typography.subtitle2)
                    if (input) Text(
                        if (line.ownedNumber < quantity) {
                            stringResource(Res.string.marketui_shortage, line.ownedNumber, quantity - line.ownedNumber)
                        } else stringResource(Res.string.shopx_owned, line.ownedNumber),
                        style = MaterialTheme.typography.caption,
                        color = if (line.ownedNumber < quantity) colors.error else colors.success
                    )
                }
            }
        }
    }
}

@Composable
private fun FormulaEditor(
    item: Synthesis?, default: Long?, lists: List<SynthesisCategory>, actions: GrowthActions, close: () -> Unit,
) {
    val title = stringResource(if (item == null) Res.string.formula_add else Res.string.growthx_edit)
    fun dismiss() { if (!actions.busy) { actions.clear(); close() } }
    Dialog(title, ::dismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
            val catalog = rememberRewardCatalog(needItems = true)
            RewardRetry(catalog)
            val metadata = "synthesis_formula.metadata" in rememberApiCapabilities()
            FormulaEditorContent(item, default, lists, catalog.items.values.toList(), actions.busy,
                metadata = metadata, cancel = ::dismiss) { params ->
                actions.send("synthesis_formula", params, close)
            }
            Feedback(actions)
        }
    }
}

@Composable
internal fun FormulaEditorContent(
    item: Synthesis?, default: Long?, lists: List<SynthesisCategory>, options: List<ShopItem>, busy: Boolean,
    cancel: () -> Unit = {}, metadata: Boolean = false, save: (List<Pair<String, String>>) -> Unit,
) {
    var name by remember(item) { mutableStateOf(item?.name.orEmpty()) }
    var desc by remember(item) { mutableStateOf(item?.desc.orEmpty()) }
    var category by remember(item) {
        mutableStateOf(if (item == null) default ?: lists.firstOrNull()?.id else item.categoryId)
    }
    fun List<SynthesisItemInfo>?.lines() = this?.map { ItemLine(it.itemId, it.amount.toString()) } ?: emptyList()
    var input by remember { mutableStateOf(item?.input.lines()) }
    var review by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf(item?.output.lines()) }
    val inputOptions = remember(item, options) { formulaChoices(options, item?.input.orEmpty()) }
    val outputOptions = remember(item, options) { formulaChoices(options, item?.output.orEmpty()) }
    val valid = input.isNotEmpty() && output.isNotEmpty() && input.validLines() && output.validLines() &&
        input.all { row -> inputOptions.any { it.id == row.id } } &&
        output.all { row -> outputOptions.any { it.id == row.id } }
    val params = remember(valid, item, category, input, output, metadata, name, desc) {
        if (valid) formulaParams(item, category, input, output, metadata, name, desc) else emptyList()
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        MarketSection(stringResource(Res.string.shopui_recipe_list), Mark.List) {
            if (metadata) {
                Field(name, Res.string.market_formula_name) { name = it }
                Field(desc, Res.string.market_formula_desc, multiline = true) { desc = it }
            }
            if (lists.isEmpty()) {
                Text(stringResource(Res.string.desk_formula_default))
            } else NamePicker(lists.map { PickerOption(requireNotNull(it.id), it.name) }, category, { category = it }, allowClear = false)
        }
        FormulaLines(Res.string.growthx_inputs, input, inputOptions) { input = it }
        FormulaLines(Res.string.growthx_outputs, output, outputOptions) { output = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space12, Alignment.End)) {
            DeskTextButton(cancel, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
            DeskButton({
                if (!metadata && item != null && (item.name.isNotBlank() || item.desc.isNotBlank())) review = true
                else save(params)
            }, enabled = params.isNotEmpty() && !busy) {
                Text(stringResource(Res.string.growthx_save))
            }
        }
    }
    if (review && item != null && params.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { review = false },
            title = { Text(stringResource(Res.string.desk_formula_review)) },
            text = { Text(stringResource(Res.string.desk_formula_lost_text)) },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeskTextButton({ review = false; save(params) }) {
                        Text(stringResource(Res.string.desk_formula_overwrite), color = MaterialTheme.colors.error)
                    }
                    DeskOutline({ review = false }) { Text(stringResource(Res.string.cancel)) }
                }
            },
            confirmButton = {
                DeskButton({ review = false; save(formulaParams(null, category, input, output)) }) {
                    Text(stringResource(Res.string.desk_formula_copy))
                }
            }
        )
    }
}

@Composable
private fun FormulaLines(
    label: org.jetbrains.compose.resources.StringResource, rows: List<ItemLine>, options: List<ShopItem>,
    update: (List<ItemLine>) -> Unit,
) {
    AppCard(contentPadding = PaddingValues(20.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.subtitle1)
            ItemLines(rows, options, update)
        }
    }
}

@Composable
private fun FormulaLists(categories: List<SynthesisCategory>, actions: GrowthActions, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    val type = "type" to "synthesis"
    GrowthForm(stringResource(Res.string.growthx_lists), actions, close) {
        Field(name, Res.string.category_name) { name = it }
        DeskButton({ actions.send("category", listOf(type, "name" to name.trim()), close) },
            enabled = name.isNotBlank() && !actions.busy) { Text(stringResource(Res.string.category_add)) }
        categories.forEach { cat ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(cat.name, Modifier.weight(1f))
                DeskOutline({
                    actions.send("category", listOf(type, "edit_id" to cat.id.toString(), "hidden" to (!cat.hidden).toString()), close)
                }, enabled = !actions.busy) {
                    Text(stringResource(if (cat.hidden) Res.string.category_unhide else Res.string.category_hide))
                }
            }
        }
    }
}
