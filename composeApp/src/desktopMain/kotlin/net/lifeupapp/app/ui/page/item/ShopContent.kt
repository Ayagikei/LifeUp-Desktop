package net.lifeupapp.app.ui.page.item

import net.lifeupapp.app.ui.view.ClickableTextWithUrl

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuDataProvider
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.ShopItem
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.text.StringText
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.subTitle3
import net.lifeupapp.app.ui.theme.unimportantText
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.stringResource

internal enum class ShopSection {
    SHOP, INVENTORY;

    fun includes(item: ShopItem): Boolean = when (this) {
        SHOP -> !item.unlist
        INVENTORY -> item.ownNumber > 0
    }

    fun trade(item: ShopItem, preview: UsePreview? = null): ShopDialog.Trade? {
        if (item.id == null || !includes(item)) return null
        return when (this) {
            SHOP -> if (item.disablePurchase || item.stockNumber == 0 || (item.maxPurchaseNumber ?: 1) <= 0) null
                else ShopDialog.Trade(item, buy = true)
            INVENTORY -> if (item.disableUse || (preview ?: item.usePreview()).limit < 1) null
                else ShopDialog.Trade(item, buy = false)
        }
    }
}

@Composable
internal fun ShopContent(
    modifier: Modifier, store: ShopStore, section: ShopSection, openShop: () -> Unit, onOpen: (ShopDialog) -> Unit,
) {
    val inventory = section == ShopSection.INVENTORY
    var selected by rememberSaveable { mutableStateOf(-1L) }
    var query by rememberSaveable { mutableStateOf("") }
    val categories = store.categories.filterNot { if (inventory) it.inventoryHidden else it.hidden }
    val category = categories.firstOrNull { it.id == selected }
    val id = category?.id ?: -1L
    val visible = remember(store.items, categories, id, query, inventory) {
        val ids = categories.mapNotNull { it.id }.toSet()
        val q = query.trim()
        store.items.filter {
            section.includes(it) &&
                (if (id >= 0) it.categoryId == id else store.categories.isEmpty() || it.categoryId in ids) &&
                (it.name.contains(q, true) || it.desc.contains(q, true))
        }
    }
    val title = if (inventory) stringResource(Res.string.shopx_inventory) else StringText.module_shop
    val all = stringResource(Res.string.shopx_all_items)
    PageScaffold(
        modifier = modifier,
        categories = CategoryPicker(
            category?.name ?: title, id,
            listOf(CategoryOption(-1, all)) + categories.mapNotNull { c -> c.id?.let { CategoryOption(it, c.name) } },
            onSelect = { selected = it },
        ),
        actions = {
            DeskTextButton({ onOpen(ShopDialog.Lists) }, enabled = !store.loading && !store.failed) {
                Text(stringResource(Res.string.shopx_lists))
            }
            HeaderRefresh(stringResource(Res.string.shopx_refresh), store::refresh)
            if (!inventory) HeaderAdd(stringResource(Res.string.item_add), {
                onOpen(ShopDialog.Edit(null, id.coerceAtLeast(0)))
            }, enabled = !store.loading && !store.failed)
        },
        pageState = when {
            store.loading -> PageState.Loading
            store.failed -> PageState.Error(stringResource(Res.string.shopx_load))
            else -> PageState.Content
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth - pageGutter * 2
            val minCard = 198.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = ((width + AppDimens.space12) / (minCard + AppDimens.space12)).toInt().coerceAtLeast(1)
            Column {
                Column(Modifier.padding(horizontal = pageGutter).padding(bottom = AppDimens.space12)) {
                    val balance = if (inventory) null else store.coin?.let {
                        if (store.balanceStale) stringResource(Res.string.desk_balance_previous, it) else it.toString()
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                        DesktopSearch(query, { query = it }, Modifier.weight(1f),
                            stringResource(if (inventory) Res.string.shopui_find_inventory else Res.string.shopui_find_shop))
                        if (balance != null) CoinAmount(balance, Modifier.padding(end = AppDimens.space4))
                    }
                }
                key(inventory, id) {
                    AppList {
                        if (visible.isEmpty()) item {
                            val message = when {
                                inventory && query.isNotBlank() -> Res.string.shopui_search_inventory
                                query.isNotBlank() -> Res.string.shopui_search_shop
                                inventory -> Res.string.shopui_empty_inventory
                                else -> Res.string.shopui_empty_shop
                            }
                            Column(Modifier.fillMaxWidth().padding(AppDimens.space24),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                                Glyph(if (inventory) Mark.Backpack else Mark.Store,
                                    modifier = Modifier.size(32.dp), tint = LocalAppPalette.current.accentInk)
                                Text(stringResource(message), color = MaterialTheme.colors.unimportantText)
                                if (inventory && query.isBlank()) {
                                    DeskOutline(openShop) {
                                        Glyph(Mark.Store)
                                        Text(stringResource(Res.string.shopui_visit_shop))
                                    }
                                }
                            }
                        }
                        items((visible.size + columns - 1) / columns) { row ->
                            Row(
                                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)
                            ) {
                                repeat(columns) { column ->
                                    val item = visible.getOrNull(row * columns + column)
                                    if (item == null) Spacer(Modifier.weight(1f))
                                    else key(item.id, item.icon, column) {
                                        Box(Modifier.weight(1f).fillMaxHeight()) {
                                            ProductCard(item, section, columns == 1, "item.relist" in store.capabilities, onOpen)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProductCard(
    item: ShopItem, section: ShopSection, single: Boolean, canRelist: Boolean, onOpen: (ShopDialog) -> Unit,
) {
    val edit = { onOpen(ShopDialog.Edit(item, item.categoryId)) }
    val label = stringResource(Res.string.shopx_edit)
    // Also expose Edit to the nested link menu when the pointer is over a URL.
    ContextMenuDataProvider(items = { if (item.id != null) listOf(ContextMenuItem(label, edit)) else emptyList() }) {
        ContextMenuArea(items = { emptyList() }, enabled = item.id != null) {
            AppCard(
                modifier = Modifier.fillMaxHeight(), onClick = if (item.id != null) edit else null,
                contentPadding = PaddingValues(AppDimens.space12)
            ) {
                Merchandise(item, section, single, canRelist, onOpen)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.Merchandise(
    item: ShopItem, section: ShopSection, single: Boolean, canRelist: Boolean, onOpen: (ShopDialog) -> Unit,
) {
    val inventory = section == ShopSection.INVENTORY
    val preview = if (inventory) remember(item) { item.usePreview() } else null
    val relist: (() -> Unit)? = if (inventory && item.unlist && canRelist && item.id != null) {
        { onOpen(ShopDialog.Relist(item)) }
    } else null
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
        val extra = if (single) AppDimens.space8 else 0.dp
        MerchandiseArt(item.name, item.icon, AppDimens.productArt + extra,
            Modifier.size(AppDimens.productTile + extra), normalize = true)
        ProductName(item)
    }
    if (item.desc.isNotBlank()) ClickableTextWithUrl(
        item.desc, modifier = Modifier.padding(top = AppDimens.space12), maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.caption.copy(color = MaterialTheme.colors.unimportantText)
    )
    Spacer(Modifier.weight(1f))
    ProductDetails(item, preview, relist)
    val trade = section.trade(item, preview)
    Divider(Modifier.padding(top = AppDimens.space12, bottom = AppDimens.space8),
        color = LocalAppPalette.current.border)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(AppDimens.space8),
    ) {
        val summary = Modifier.align(Alignment.CenterVertically).padding(end = AppDimens.space8).width(IntrinsicSize.Max)
        if (inventory) {
            Text(stringResource(Res.string.shopx_owned, item.ownNumber), summary,
                color = LocalAppPalette.current.muted, style = MaterialTheme.typography.body2)
        } else CoinAmount(item.price.toString(), summary)
        val button = Modifier.width(IntrinsicSize.Max).widthIn(min = 72.dp)
        DeskTonal({ trade?.let(onOpen) }, modifier = button,
            enabled = trade != null) {
            val action = when {
                !inventory -> stringResource(Res.string.btn_purchase)
                item.disableUse -> stringResource(Res.string.marketui_disabled)
                preview != null && preview.missing(1) > 0 ->
                    stringResource(Res.string.shop_review_missing, preview.missing(1).toString())
                trade == null -> stringResource(Res.string.marketui_disabled)
                else -> item.actionText.orEmpty().ifBlank { stringResource(Res.string.btn_use) }
            }
            Text(action, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ProductName(item: ShopItem) {
    val custom = item.titleColorString?.removePrefix("#")?.let { raw ->
        raw.toLongOrNull(16)?.let { hex -> Color(if (raw.length == 6) hex or 0xff000000L else hex) }
    }
    ClickableTextWithUrl(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.subTitle3.copy(color = custom ?: MaterialTheme.colors.onSurface))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductDetails(item: ShopItem, preview: UsePreview?, relist: (() -> Unit)?) {
    val inventory = preview != null
    val label = when {
        preview?.craftCost != null -> stringResource(Res.string.shop_review_available, preview.limit)
        inventory -> null
        item.disablePurchase -> stringResource(Res.string.shopx_unavailable)
        item.stockNumber == 0 -> stringResource(Res.string.shopx_sold)
        item.maxPurchaseNumber == 0 && item.purchaseLimitType != null -> stringResource(when (item.purchaseLimitType) {
            in 0..3 -> Res.string.market_buy_period
            10, 11 -> Res.string.market_buy_skill
            in 20..24 -> Res.string.market_buy_time
            30 -> Res.string.market_buy_owned
            else -> Res.string.market_buy_condition
        })
        item.maxPurchaseNumber == 0 -> stringResource(Res.string.purchase_not_enough_coin)
        item.stockNumber > 0 -> stringResource(Res.string.shopx_left, item.stockNumber)
        else -> null
    }
    // The grid measures row heights before laying out the cards. Reserve each chip's unbroken width
    // so that wrapping onto a second line contributes to the row's intrinsic height.
    val chip = Modifier.width(IntrinsicSize.Max)
    if (!inventory || label != null) FlowRow(
        Modifier.padding(top = AppDimens.space8),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space4)
    ) {
        if (!inventory) MetaChip(stringResource(Res.string.shopx_owned, item.ownNumber), modifier = chip,
            color = if (item.ownNumber > 0) LocalAppPalette.current.accentInk else MaterialTheme.colors.unimportantText)
        if (label != null) MetaChip(label, color = MaterialTheme.colors.unimportantText, modifier = chip)
    }
    if (item.unlist) FlowRow(
        Modifier.padding(top = AppDimens.space4),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)
    ) {
        MetaChip(stringResource(Res.string.market_unlisted), color = MaterialTheme.colors.unimportantText,
            modifier = chip.align(Alignment.CenterVertically))
        if (relist != null) DeskTextButton(relist, Modifier.width(IntrinsicSize.Max)) { Text(stringResource(Res.string.market_relist)) }
    }
}
