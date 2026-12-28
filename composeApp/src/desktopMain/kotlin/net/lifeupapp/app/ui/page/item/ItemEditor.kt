package net.lifeupapp.app.ui.page.item

import net.lifeupapp.app.ui.view.ClickableTextWithUrl
import net.lifeupapp.app.ui.view.desktopLinks

import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskOutline
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.component.DeskField
import net.lifeupapp.app.ui.component.DeskCheckbox
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CancellationException
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.ui.component.NamePicker
import net.lifeupapp.app.ui.component.PickerOption
import net.lifeupapp.app.ui.component.SegmentedChoice
import net.lifeupapp.app.ui.component.EditorPane
import net.lifeupapp.app.ui.theme.AppDimens
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Field(
    label: StringResource, text: String, modifier: Modifier = Modifier, invalid: Boolean = false,
    change: (String) -> Unit,
) {
    DeskField(
        text, change, modifier.fillMaxWidth(), isError = invalid, singleLine = true,
        label = { Text(stringResource(label)) }
    )
}

@Composable
internal fun Toggle(label: StringResource, checked: Boolean, change: (Boolean) -> Unit) {
    DeskCheckbox(stringResource(label), checked, change = change)
}

@Composable
internal fun ItemEditor(
    request: ShopDialog.Edit, store: ShopStore, busy: Boolean, cancel: () -> Unit, submit: (ItemDraft, ItemDraft) -> Unit,
) {
    var loaded by remember { mutableStateOf<ItemDraft?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        failed = false
        try {
            loaded = request.item?.id?.let { store.query(it) } ?: ItemDraft(category = request.category)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    if (failed) {
        Text(stringResource(Res.string.shopx_load))
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            DeskOutline({ attempt++ }) { Text(stringResource(Res.string.shopx_refresh)) }
            DeskTextButton(cancel) { Text(stringResource(Res.string.cancel)) }
        }
        return
    }
    val old = loaded
    if (old == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        DeskTextButton(cancel) { Text(stringResource(Res.string.cancel)) }
        return
    }
    ItemEditorContent(old, store, busy, cancel = cancel, submit = submit)
}

@Composable
internal fun MarketSection(
    title: String, mark: Mark, body: @Composable ColumnScope.() -> Unit,
) {
    AppCard(contentPadding = PaddingValues(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glyph(mark, tint = LocalAppPalette.current.accentInk)
            Text(title, style = MaterialTheme.typography.subtitle1)
        }
        Spacer(Modifier.height(AppDimens.space16))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp), content = body)
    }
}

@Composable
internal fun ItemEditorContent(
    old: ItemDraft, store: ShopStore, busy: Boolean, initialTab: Int = 0, cancel: () -> Unit = {},
    submit: (ItemDraft, ItemDraft) -> Unit,
) {
    var draft by remember(old) { mutableStateOf(old) }
    // Effects can be removed or appended. Keep each original selection aligned across tab changes.
    var originals by remember(old) { mutableStateOf(old.effects.orEmpty()) }
    var tab by remember(old) { mutableStateOf(initialTab) }
    val lists = store.categories.mapNotNull { c -> c.id?.takeIf { it >= 0 }?.let { PickerOption(it, c.name) } }
    val options = remember(store.items, store.categories) {
        val names = store.categories.associate { it.id to it.name }
        val duplicates = store.items.groupingBy { it.name }.eachCount()
        store.items.mapNotNull { item ->
            item.id?.let {
                val name = if (duplicates[item.name] == 1) item.name else
                    listOfNotNull(item.name, names[item.categoryId], item.desc.takeIf { d -> d.isNotBlank() }).joinToString(" / ")
                PickerOption(it, name)
            }
        }
    }
    val tabs = listOf(Res.string.shopx_basic, Res.string.shopx_effects, Res.string.shopx_more)
    EditorPane(
        page = tab,
        header = { SegmentedChoice(tabs.map { stringResource(it) }, tab, { tab = it }) },
        footer = { SaveItem(old, draft, busy, cancel, submit, tab, tabs, store.capabilities) { tab = it } }
    ) {
        when (tab) {
            0 -> BasicEditor(draft, old, lists) { draft = it }
            1 -> EffectsEditor(draft, store, options, originals, remove = { index ->
                if (index in originals.indices) originals = originals.filterIndexed { i, _ -> i != index }
                draft = draft.copy(effects = draft.effects?.filterIndexed { i, _ -> i != index })
            }) { draft = draft.copy(effects = it) }
            else -> MoreEditor(draft, old, "item.upload_media" in store.capabilities) { draft = it }
        }
    }
}

@Composable
private fun SaveItem(
    old: ItemDraft, draft: ItemDraft, busy: Boolean, cancel: () -> Unit, submit: (ItemDraft, ItemDraft) -> Unit,
    tab: Int, tabs: List<StringResource>, capabilities: Set<String>, openTab: (Int) -> Unit,
) {
    val clearDesc = "item.clear_desc" in capabilities
    val valid = draft.valid(old, clearDesc)
    if (!valid && draft != old) {
        val (target, issue) = when {
            draft.effects != old.effects && draft.effects?.validEffects() != true -> 1 to Res.string.shopx_effect_error
            draft.limits?.values?.any { (it.toIntOrNull() ?: 0) <= 0 } == true -> 2 to Res.string.shopx_limit_error
            draft.name.isBlank() -> 0 to Res.string.shopx_name_error
            !clearDesc && old.desc.isNotBlank() && draft.desc.isBlank() -> 0 to Res.string.shopx_desc_error
            draft.icon != old.icon && !validItemIcon(draft.icon) -> 2 to Res.string.shopx_icon_error
            draft.invalidOrder(old) -> 2 to Res.string.shopx_basic_error
            else -> 0 to Res.string.shopx_basic_error
        }
        if (tab == target) Text(stringResource(issue), color = MaterialTheme.colors.error)
        else DeskTextButton({ openTab(target) }) {
            Text(stringResource(issue), Modifier.weight(1f, fill = false), color = MaterialTheme.colors.error)
            Text(stringResource(tabs[target]))
            Glyph(Mark.Next)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space12, Alignment.End)) {
        DeskTextButton(cancel, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
        DeskButton({ submit(old, draft) }, enabled = !busy && valid && draft != old) {
            Text(stringResource(Res.string.item_save))
        }
    }
}

@Composable
private fun BasicEditor(d: ItemDraft, old: ItemDraft, lists: List<PickerOption>, update: (ItemDraft) -> Unit) {
    MarketSection(stringResource(Res.string.shopui_cart), Mark.Tag) {
        Field(Res.string.item_name, d.name) { update(d.copy(name = it)) }
        DeskField(
            d.desc, { update(d.copy(desc = it)) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.item_desc)) }, maxLines = 4
        )
        val links = remember(d.name, d.desc) {
            val source = d.name + "\n" + d.desc
            desktopLinks(source).distinctBy { it.address }.map { source.substring(it.start, it.end) }
        }
        if (links.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            links.forEach { ClickableTextWithUrl(it, style = MaterialTheme.typography.body2) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            Text(stringResource(Res.string.shopx_list), style = MaterialTheme.typography.subtitle2)
            NamePicker(lists, d.category, { it?.let { id -> update(d.copy(category = id)) } }, allowClear = false)
        }
        Field(Res.string.item_action_text, d.action) { update(d.copy(action = it)) }
    }
    MarketSection(stringResource(Res.string.shopui_stock), Mark.Store) {
        val invalidPrice = d.price.toLongOrNull()?.let { it !in 0..d.priceMax } != false
        val invalidStock = d.stock.toIntOrNull()?.let { it !in -1..d.stockMax } != false
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
            Field(Res.string.shopx_price, d.price, Modifier.weight(1f), invalidPrice) { update(d.copy(price = it)) }
            Field(Res.string.item_own, d.owned, Modifier.weight(1f), (d.owned.toIntOrNull() ?: -1) < 0) {
                update(d.copy(owned = it))
            }
        }
        if (invalidPrice) Text(stringResource(Res.string.shopx_price_error, d.priceMax.toString()), color = MaterialTheme.colors.error)
        Toggle(Res.string.shopx_unlimited, d.stock == "-1") { update(d.copy(stock = if (it) "-1" else "1")) }
        if (d.stock != "-1") {
            Field(Res.string.shopx_stock, d.stock, invalid = invalidStock) { update(d.copy(stock = it)) }
            if (invalidStock) Text(stringResource(Res.string.shopx_stock_error, d.stockMax), color = MaterialTheme.colors.error)
        }
        Toggle(Res.string.item_disable_purchase, d.noPurchase) { update(d.copy(noPurchase = it)) }
    }
}

private fun ItemDraft.invalidOrder(old: ItemDraft) =
    order.toIntOrNull() == null && (old.order.isNotEmpty() || order.isNotEmpty())

@Composable
private fun MoreEditor(d: ItemDraft, old: ItemDraft, upload: Boolean, update: (ItemDraft) -> Unit) {
    MarketSection(stringResource(Res.string.shopx_limits), Mark.Calendar) {
        val limits = d.limits
        if (limits == null) {
            Text(stringResource(Res.string.shopx_keep_limits))
        } else {
            val periods = listOf(Res.string.shopx_day, Res.string.shopx_week, Res.string.shopx_month, Res.string.shopx_year)
            periods.forEachIndexed { index, label ->
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                    Box(Modifier.weight(1f)) {
                        Toggle(label, index in limits) {
                            update(d.copy(limits = if (it) limits + (index to "1") else limits - index))
                        }
                    }
                    limits[index]?.let { count ->
                        Field(Res.string.shopx_cap, count, Modifier.weight(1f), (count.toIntOrNull() ?: 0) <= 0) {
                            update(d.copy(limits = limits + (index to it)))
                        }
                    }
                }
            }
            if (limits.isNotEmpty()) {
                val scopes = listOf("purchase" to Res.string.btn_purchase, "use" to Res.string.btn_use, "both" to Res.string.shopx_both)
                Text(stringResource(Res.string.shopx_scope))
                SegmentedChoice(
                    scopes.map { stringResource(it.second) },
                    scopes.indexOfFirst { it.first == d.scope },
                    { update(d.copy(scope = scopes[it].first)) }
                )
            }
        }
    }
    MarketSection(stringResource(Res.string.shopui_display), Mark.Picture) {
        Field(Res.string.shopx_order, d.order, invalid = d.invalidOrder(old)) {
            update(d.copy(order = it))
        }
        val label = stringResource(Res.string.desk_color)
        val chosen = d.color.removePrefix("#").toLongOrNull(16)
        val current = chosen?.let { java.awt.Color(it.toInt(), d.color.length == 9) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            Box(Modifier.size(18.dp).background(
                current?.let { androidx.compose.ui.graphics.Color(it.rgb) } ?: MaterialTheme.colors.onSurface, CircleShape))
            Text(label, Modifier.weight(1f))
            DeskOutline({
                val next = javax.swing.JColorChooser.showDialog(null, label, current ?: java.awt.Color.BLACK)
                if (next != null) update(d.copy(color = "#%06X".format(next.rgb and 0xFFFFFF)))
            }) { Text(stringResource(Res.string.desk_choose_color)) }
            if (d.color.isNotEmpty()) DeskTextButton({ update(d.copy(color = "")) }) {
                Text(stringResource(Res.string.desk_reset))
            }
        }
        var changingIcon by remember { mutableStateOf(old.icon.isEmpty() || d.icon != old.icon) }
        if (changingIcon) {
            val invalid = d.icon != old.icon && !validItemIcon(d.icon)
            Field(Res.string.shopx_icon, d.icon.takeIf { it != old.icon }.orEmpty(), invalid = invalid) {
                update(d.copy(icon = it.ifBlank { old.icon }, iconFile = null))
            }
            if (invalid) Text(stringResource(Res.string.shopx_icon_error), color = MaterialTheme.colors.error)
        }
        if (upload) MarketFilePicker(d.iconFile, sound = false) { update(d.copy(icon = old.icon, iconFile = it)) }
        if (old.icon.isNotEmpty()) {
            if (d.icon.isEmpty() && d.iconFile == null) Text(stringResource(Res.string.shopx_removed_icon))
            DeskTextButton({
                changingIcon = !changingIcon
                update(d.copy(icon = old.icon, iconFile = null))
            }) { Text(stringResource(if (changingIcon) Res.string.shopx_keep_icon else Res.string.shopx_replace)) }
            if (d.icon.isNotEmpty()) DeskTextButton({ update(d.copy(icon = "", iconFile = null)) }) {
                Text(stringResource(Res.string.shopx_clear_icon), color = MaterialTheme.colors.error)
            }
        }
    }
    MarketSection(stringResource(Res.string.shopui_listing), Mark.Store) {
        if (!old.unlisted) Toggle(Res.string.item_unlist, d.unlisted) { update(d.copy(unlisted = it)) }
        if (d.unlisted) Text(stringResource(Res.string.shopx_unlist_info))
    }
}
