package net.lifeupapp.app.ui.page.item

import SkillIcon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark

import net.lifeupapp.app.ui.view.ClickableTextWithUrl

import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskTextButton
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.unimportantText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.ShopCategory
import net.lifeupapp.app.datasource.data.ShopItem
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.OnCloudChange
import net.lifeupapp.app.ui.ScaffoldState
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.ui.component.CoinAmount
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.component.NamePicker
import net.lifeupapp.app.ui.component.PickerOption
import net.lifeupapp.app.ui.component.QuantityField
import net.lifeupapp.app.ui.component.rememberApiCapabilities
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.theme.AppDimens
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.math.BigInteger

internal sealed interface ShopDialog {
    data class Edit(val item: ShopItem?, val category: Long) : ShopDialog
    data class Trade(val item: ShopItem, val buy: Boolean) : ShopDialog
    data class Relist(val item: ShopItem) : ShopDialog
    data object Lists : ShopDialog
}

@Composable
internal fun ShopScreen(section: ShopSection, openShop: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val global = AppStore.current
    val host = ScaffoldState.current.snackbarHostState
    val store = remember(global) { ShopStore(scope, global) }
    var dialog by remember { mutableStateOf<ShopDialog?>(null) }
    OnCloudChange(CloudChange.Shop, busy = dialog != null || store.loading) { store.refresh() }
    val capabilities = rememberApiCapabilities()
    LaunchedEffect(store, capabilities) {
        store.capabilities = capabilities
        store.refresh()
    }
    val browsing = rememberSaveableStateHolder()
    browsing.SaveableStateProvider(section.name) {
        ShopContent(modifier, store, section, openShop, onOpen = { dialog = it })
    }
    val current = dialog ?: return
    val title = when (current) {
        ShopDialog.Lists -> Res.string.shopx_lists
        is ShopDialog.Relist -> Res.string.market_relist
        is ShopDialog.Trade -> if (current.buy) Res.string.btn_purchase else Res.string.btn_use
        is ShopDialog.Edit -> if (current.item == null) Res.string.item_add else Res.string.shopx_edit
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    fun close() { if (!busy) dialog = null }
    fun submit(block: suspend () -> StringResource) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val message = block()
                dialog = null
                store.refresh()
                scope.launch { host.showSnackbar(getString(message)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ReviewUse) {
                dialog = ShopDialog.Trade(e.latest, buy = false)
                error = e.reason
                store.refresh()
            } catch (_: StaleShopItem) {
                error = Res.string.shopx_stale
                store.refresh()
            } catch (_: Exception) {
                error = Res.string.shopx_failure
                store.refresh()
            } finally {
                busy = false
            }
        }
    }
    val height = when (current) {
        is ShopDialog.Relist -> 236.dp
        is ShopDialog.Trade -> if (current.buy || current.item.effects.isNullOrEmpty()) 376.dp else 570.dp
        else -> null
    }
    Dialog(stringResource(title), ::close, scrollContent = current !is ShopDialog.Edit, preferredHeight = height) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(stringResource(it), Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colors.error) }
            when (current) {
                is ShopDialog.Relist -> {
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                            MerchandiseArt(current.item.name, current.item.icon, 48.dp, Modifier.size(64.dp))
                            Text(stringResource(Res.string.market_relist_confirm, current.item.name), Modifier.weight(1f))
                        }
                    }
                    TradeActions(title, valid = true, busy = busy, close = ::close) { submit { store.relist(current.item) } }
                }
                ShopDialog.Lists -> ListEditor(store.categories, busy) { list, name, hidden, inventory ->
                    submit {
                        store.category(list, name, hidden, inventory)
                        Res.string.shopx_saved
                    }
                }
                is ShopDialog.Edit -> ItemEditor(current, store, busy, ::close) { old, new ->
                    submit { store.save(old, new) }
                }
                is ShopDialog.Trade -> TradeEditor(current, busy, store, ::close) { count ->
                    submit { store.transact(current.item, current.buy, count) }
                }
            }
            if (current == ShopDialog.Lists) {
                DeskTextButton(onClick = ::close, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
            }
        }
    }
}

@Composable
private fun TradeActions(label: StringResource, valid: Boolean, busy: Boolean, close: () -> Unit, submit: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space12, Alignment.End)) {
        DeskTextButton(close, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
        DeskButton(submit, enabled = valid && !busy) { Text(stringResource(label)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TradeEditor(
    trade: ShopDialog.Trade, busy: Boolean, store: ShopStore, close: () -> Unit, submit: (Int) -> Unit
) {
    val item = trade.item
    var quantity by remember { mutableStateOf("1") }
    val count = quantity.toIntOrNull() ?: 0
    val preview = if (!trade.buy) remember(item) { item.usePreview() } else null
    val limit = preview?.limit ?: item.maxPurchaseNumber ?: Int.MAX_VALUE
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            MerchandiseArt(item.name, item.icon, 60.dp, Modifier.size(76.dp))
            Column(Modifier.weight(1f)) {
                ClickableTextWithUrl(item.name, style = MaterialTheme.typography.subtitle1)
                if (item.desc.isNotBlank()) ClickableTextWithUrl(item.desc, modifier = Modifier.padding(top = AppDimens.space4),
                    style = MaterialTheme.typography.body2.copy(color = MaterialTheme.colors.unimportantText))
                Text(stringResource(Res.string.shopx_owned, item.ownNumber),
                    Modifier.padding(top = AppDimens.space4), style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.unimportantText)
            }
        }
        Divider(Modifier.padding(vertical = AppDimens.space16), color = LocalAppPalette.current.border)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            Box(Modifier.padding(end = AppDimens.space12)) {
                QuantityField(
                    stringResource(if (trade.buy) Res.string.formula_amount else Res.string.shopx_times),
                    quantity, limit, enabled = !busy, invalid = count !in 1..limit,
                ) { quantity = it }
            }
            if (trade.buy && count in 1..limit) {
                val total = BigInteger.valueOf(item.price) * BigInteger.valueOf(count.toLong())
                CoinAmount(stringResource(Res.string.shopx_total, total.toString()), Modifier.align(Alignment.CenterVertically))
            }
        }
        if (preview != null) {
            Spacer(Modifier.height(AppDimens.space12))
            UseDetails(preview, count, store)
        } else if (count !in 1..limit) {
            Text(stringResource(Res.string.shopx_range, limit), Modifier.padding(top = AppDimens.space8),
                color = MaterialTheme.colors.error)
        } else if (item.purchaseLimitType != null) {
            Text(stringResource(Res.string.market_buy_left, limit), Modifier.padding(top = AppDimens.space8),
                style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
        }
    }
    TradeActions(if (trade.buy) Res.string.btn_purchase else Res.string.btn_use, count in 1..limit, busy, close) {
        submit(count)
    }
}

@Composable
private fun UseDetails(preview: UsePreview, count: Int, store: ShopStore) {
    if (preview.craftCost != null) {
        Text(stringResource(Res.string.shop_review_available, preview.limit))
        if (count > 0) Text(stringResource(
            Res.string.shop_review_cost, preview.craftCost, preview.total(count).toString()
        ), style = MaterialTheme.typography.subtitle1)
    }
    val warning = when {
        count > 0 && preview.missing(count) > 0 ->
            stringResource(Res.string.shop_review_missing, preview.missing(count).toString())
        preview.limit > 0 && count !in 1..preview.limit -> stringResource(Res.string.shopx_range, preview.limit)
        else -> null
    }
    if (warning != null) Text(warning, color = MaterialTheme.colors.error)
    if (preview.effects == null) Text(stringResource(Res.string.desk_unknown_effect),
        style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
    preview.effects?.forEach { EffectPreview(it, store) }
}

@Composable
private fun EffectPreview(effect: Effect, store: ShopStore) {
    val title = stringResource(effectName(effect.type))
    val quantity = if (effect.max.isBlank()) effect.min else "${effect.min} – ${effect.max}"
    val detail = when {
        effect.coins || effect.experience || effect.stock -> quantity
        effect.type == 8 -> stringResource(Res.string.desk_seconds, effect.min)
        effect.type == 9 -> effect.text
        effect.type == 16 -> effect.soundName ?: effect.text
        else -> ""
    }
    Row(
        Modifier.padding(top = AppDimens.space8),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EffectSymbol(effect.type)
        if (effect.type == 9) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.subtitle2)
                ClickableTextWithUrl(detail, style = MaterialTheme.typography.body2)
            }
        } else Text("$title  $detail")
    }
    if (effect.experience) {
        val directory = store.skillDirectory
        LaunchedEffect(directory) { directory.request() }
        effect.skills.distinct().forEach { id ->
            val skill = directory.labels[id]
            Row(Modifier.padding(start = 42.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val icon = Modifier.size(26.dp).clip(CircleShape).clearAndSetSemantics {}
                if (skill != null && (skill.icon.isNotBlank() || skill.type in 1..6)) {
                    key(id, skill.icon) { SkillIcon(skill, icon) }
                } else Glyph(Mark.Stats, modifier = icon)
                Text(skill?.name?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.desk_picker_unknown_skill, id.toString()))
            }
        }
    }
    if (effect.stock || effect.type == 6) PreviewItem(store, effect.target)
    if (effect.type == 7) {
        val sum = effect.rewards.filterNot { it.fixed }.sumOf { it.weight.toLong() }
        for (reward in effect.rewards) {
            val chance = if (reward.fixed) "100%" else if (sum <= 0) "—"
                else java.text.NumberFormat.getPercentInstance().apply { maximumFractionDigits = 2 }
                    .format(reward.weight.toDouble() / sum)
            PreviewItem(store, reward.id, "× ${reward.amount}   $chance")
        }
    }
}

@Composable
private fun PreviewItem(store: ShopStore, id: Long?, amount: String? = null) {
    Row(Modifier.padding(start = 42.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EffectItemArt(store, id)
        Text(effectItemName(store, id), Modifier.weight(1f))
        if (amount != null) Text(amount)
    }
}

@Composable
private fun ListEditor(
    lists: List<ShopCategory>,
    busy: Boolean,
    onSave: (ShopCategory?, String, Boolean, Boolean) -> Unit,
) {
    var selected by remember { mutableStateOf<ShopCategory?>(null) }
    val list = selected
    val hiddenLabel = stringResource(Res.string.shopx_hidden)
    val inventoryLabel = stringResource(Res.string.shopx_inventory_hidden)
    AppCard {
        Text(stringResource(Res.string.shopx_manage))
        NamePicker(lists.mapNotNull { c ->
            c.id?.let {
                PickerOption(it, listOfNotNull(c.name, hiddenLabel.takeIf { c.hidden },
                    inventoryLabel.takeIf { c.inventoryHidden }).joinToString(" / "))
            }
        }, list?.id, { id -> selected = lists.firstOrNull { it.id == id } }, allowClear = false)
        if (list != null) {
            DeskTextButton({ selected = null }) { Text(stringResource(Res.string.category_add)) }
        }
    }
    var name by remember(list) { mutableStateOf(list?.name.orEmpty()) }
    var hidden by remember(list) { mutableStateOf(list?.hidden ?: false) }
    var inventory by remember(list) { mutableStateOf(list?.inventoryHidden ?: false) }
    AppCard {
        Text(list?.name ?: stringResource(Res.string.category_add), style = MaterialTheme.typography.subtitle1)
        Field(Res.string.category_name, name) { name = it }
        if (list != null && list.id != -1L) {
            Toggle(Res.string.shopx_hidden, hidden) { hidden = it }
            Toggle(Res.string.shopx_inventory_hidden, inventory) { inventory = it }
        }
    }
    DeskButton(
        { onSave(list, name, hidden, inventory) },
        enabled = !busy && name.isNotBlank() &&
            (list == null || name != list.name || hidden != list.hidden || inventory != list.inventoryHidden)
    ) { Text(stringResource(if (list == null) Res.string.category_add else Res.string.shopx_save)) }
}
