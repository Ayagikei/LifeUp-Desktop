package net.lifeupapp.app.ui.page.item

import net.lifeupapp.app.ui.view.ClickableTextWithUrl

import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Edit
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.coin
import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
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
    modifier: Modifier, store: ShopStore, initialInventory: Boolean = false, onOpen: (ShopDialog) -> Unit,
) {
    var inventory by remember { mutableStateOf(initialInventory) }
    val section = if (inventory) ShopSection.INVENTORY else ShopSection.SHOP
    val title = if (inventory) stringResource(Res.string.shopx_inventory) else StringText.module_shop
    var selected by remember { mutableStateOf(-1L) }
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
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
    PageScaffold(
        modifier = modifier,
        title = {
            CategoryMenuTitle(
                selectedId = category?.id,
                label = if (category != null && id >= 0) stringResource(Res.string.shopui_category, title, category.name) else title,
                expanded = expanded,
                options = categories.mapNotNull { c -> c.id?.let { CategoryOption(it, c.name) } },
                onExpand = { expanded = true },
                onDismiss = { expanded = false },
                onSelect = { selected = it; expanded = false }
            )
        },
        actions = {
            DeskTextButton({ onOpen(ShopDialog.Lists) }, enabled = !store.loading && !store.failed) {
                Text(stringResource(Res.string.shopx_lists))
            }
            DeskButton({ onOpen(ShopDialog.Edit(null, id.coerceAtLeast(0))) }, enabled = !store.loading && !store.failed) {
                Icon(Icons.Default.Add, null)
                Text(stringResource(Res.string.item_add))
            }
            DeskIconButton(store::refresh) { Icon(Icons.Default.Refresh, stringResource(Res.string.shopx_refresh)) }
        },
        pageState = when {
            store.loading -> PageState.Loading
            store.failed -> PageState.Error(stringResource(Res.string.shopx_load))
            else -> PageState.Content
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth - pageGutter * 2
            val columns = ((width + AppDimens.space12) / 260.dp).toInt().coerceAtLeast(1)
            Column {
                Column(Modifier.padding(horizontal = pageGutter).padding(bottom = AppDimens.space12)) {
                    val balance = store.coin?.let {
                        if (store.balanceStale) stringResource(Res.string.desk_balance_previous, it) else it.toString()
                    }
                    ShopTools(inventory, { inventory = it }, balance, query, { query = it }, width < 540.dp)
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
                                Glyph(if (inventory) Mark.Gift else Mark.Store,
                                    modifier = Modifier.size(32.dp), tint = LocalAppPalette.current.accentInk)
                                Text(stringResource(message), color = MaterialTheme.colors.unimportantText)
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
                                        AppCard(
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            onClick = item.id?.let { { onOpen(ShopDialog.Edit(item, item.categoryId)) } },
                                            contentPadding = PaddingValues(AppDimens.space12)
                                        ) {
                                            Merchandise(item, section, columns == 1, "item.relist" in store.capabilities, onOpen)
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
private fun ShopTools(
    inventory: Boolean, select: (Boolean) -> Unit, balance: String?, query: String,
    search: (String) -> Unit, compact: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
        SegmentedChoice(
            listOf(StringText.module_shop, stringResource(Res.string.shopx_inventory)),
            if (inventory) 1 else 0, { select(it == 1) }
        )
        if (compact) Spacer(Modifier.weight(1f)) else DesktopSearch(query, search, Modifier.weight(1f))
        if (balance != null) {
            CoinAmount(
                balance, Modifier.background(MaterialTheme.colors.coin.copy(alpha = .11f), MaterialTheme.shapes.small)
                    .padding(horizontal = AppDimens.space12, vertical = AppDimens.space8)
            )
        }
    }
    if (compact) {
        Spacer(Modifier.height(AppDimens.space8))
        DesktopSearch(query, search, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun ColumnScope.Merchandise(
    item: ShopItem, section: ShopSection, compact: Boolean, canRelist: Boolean, onOpen: (ShopDialog) -> Unit,
) {
    val inventory = section == ShopSection.INVENTORY
    val preview = if (inventory) remember(item) { item.usePreview() } else null
    val relist: (() -> Unit)? = if (inventory && item.unlist && canRelist && item.id != null) {
        { onOpen(ShopDialog.Relist(item)) }
    } else null
    if (compact) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            MerchandiseArt(item.name, item.icon, 68.dp, Modifier.size(88.dp))
            Column(Modifier.weight(1f)) { ProductDetails(item, preview, relist) }
            EditProduct(item, onOpen)
        }
    } else {
        Box {
            MerchandiseArt(item.name, item.icon, 86.dp, Modifier.fillMaxWidth().height(104.dp))
            Box(Modifier.align(Alignment.TopEnd)) { EditProduct(item, onOpen) }
        }
        Spacer(Modifier.height(AppDimens.space12))
        ProductDetails(item, preview, relist)
    }
    Spacer(Modifier.weight(1f))
    val trade = section.trade(item, preview)
    DeskButton(
        { trade?.let(onOpen) },
        modifier = Modifier.padding(top = AppDimens.space12).fillMaxWidth(),
        enabled = trade != null
    ) {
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

@Composable
private fun EditProduct(item: ShopItem, onOpen: (ShopDialog) -> Unit) {
    DeskIconButton({ onOpen(ShopDialog.Edit(item, item.categoryId)) }, enabled = item.id != null) {
        Icon(Icons.Default.Edit, stringResource(Res.string.shopx_edit), Modifier.size(17.dp),
            tint = MaterialTheme.colors.unimportantText)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductDetails(item: ShopItem, preview: UsePreview?, relist: (() -> Unit)?) {
    val inventory = preview != null
    val custom = item.titleColorString?.removePrefix("#")?.let { raw ->
        raw.toLongOrNull(16)?.let { hex -> Color(if (raw.length == 6) hex or 0xff000000L else hex) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        ClickableTextWithUrl(item.name, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.subTitle3.copy(color = custom ?: MaterialTheme.colors.onSurface))
        if (!inventory) CoinAmount(item.price.toString(), Modifier.widthIn(max = 118.dp))
    }
    if (item.desc.isNotBlank()) ClickableTextWithUrl(
        item.desc, modifier = Modifier.padding(top = AppDimens.space4), maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.caption.copy(color = MaterialTheme.colors.unimportantText)
    )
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
    FlowRow(
        Modifier.padding(top = AppDimens.space8),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space4)
    ) {
        MetaChip(stringResource(Res.string.shopx_owned, item.ownNumber),
            color = if (item.ownNumber > 0) LocalAppPalette.current.accentInk else MaterialTheme.colors.unimportantText)
        if (label != null) MetaChip(label, color = MaterialTheme.colors.unimportantText)
    }
    if (item.unlist) Row(
        Modifier.padding(top = AppDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)
    ) {
        MetaChip(stringResource(Res.string.market_unlisted), color = MaterialTheme.colors.unimportantText)
        if (relist != null) DeskTextButton(relist) { Text(stringResource(Res.string.market_relist)) }
    }
}
