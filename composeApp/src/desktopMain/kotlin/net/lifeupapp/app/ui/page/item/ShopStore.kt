package net.lifeupapp.app.ui.page.item

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.ShopCategory
import net.lifeupapp.app.datasource.data.ShopItem
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.component.PickerOption
import org.jetbrains.compose.resources.StringResource

internal class ShopStore(private val scope: CoroutineScope, private val globalStore: AppStoreImpl) {
    private val api = ApiServiceImpl
    var items by mutableStateOf(emptyList<ShopItem>())
        private set
    var categories by mutableStateOf(emptyList<ShopCategory>())
        private set
    var skills by mutableStateOf<List<PickerOption>?>(null)
        private set
    val coin get() = globalStore.coinValue
    val balanceStale get() = globalStore.connectionIssue
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    private var load: Job? = null

    fun refresh() {
        load?.cancel()
        loading = true
        failed = false
        load = scope.launch {
            while (!globalStore.isReadyToCall) delay(500)
            try {
                val lists = api.getShopItemCategories(includeHidden = true)
                val catalog = api.getAllItems().map { it.copy(icon = api.getIconUrl(it.icon)) }
                ensureActive()
                categories = lists
                items = catalog
                loading = false
                globalStore.fetchCoin()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (loading) failed = true
                loading = false
            }
        }
    }

    suspend fun fetchSkills() {
        skills = try {
            api.getSkills().mapNotNull { skill -> skill.id?.let { PickerOption(it, skill.name) } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun query(id: Long): ItemDraft {
        val data = api.callApiWithResult("query", listOf("key" to "item", "item_id" to id.toString())).rawData
        return ItemDraft.read(data).also { require(it.id == id) }
    }

    suspend fun readLoot(id: Long): List<Reward> {
        val data = api.callApiWithResult("loot_box/v2", listOf("id" to id.toString(), "query" to "true")).rawData
        return data.getValue("items").arrayValue().map { it.jsonObject.reward() }
    }

    suspend fun save(original: ItemDraft, draft: ItemDraft): StringResource {
        val id = original.id
        if (id != null && draft.conflicts(original, query(id))) throw StaleShopItem()
        val result = api.callApiWithResult(if (id == null) "add_item" else "item", draft.params(original))
        // Once accepted, never leave a create button active just because readback failed.
        val saved = id ?: result.rawData.value("item_id")?.toLongOrNull() ?: return Res.string.shopx_verify
        val actual = try {
            query(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Res.string.shopx_verify
        }
        return if (draft.matchesSaved(original, actual)) Res.string.shopx_saved else Res.string.shopx_verify
    }

    suspend fun category(list: ShopCategory?, name: String, hidden: Boolean, inventory: Boolean) {
        val params = buildList {
            add("type" to "shop")
            if (list != null) add("edit_id" to requireNotNull(list.id).toString())
            if (name != list?.name) add("name" to name)
            if (list != null && hidden != list.hidden) add("hidden" to hidden.toString())
            if (list != null && inventory != list.inventoryHidden) add("inventory_hidden" to inventory.toString())
        }
        api.callApiWithResult("category", params)
    }

    suspend fun transact(item: ShopItem, buy: Boolean, quantity: Int): StringResource {
        val id = requireNotNull(item.id)
        if (buy && item.price != query(id).price.toLong()) throw StaleShopItem()
        if (!buy) item.checkUse(quantity) { query(id) }
        val data = api.callApiWithResult(
            if (buy) "purchase_item" else "use_item", transactionParams(id, buy, quantity)
        ).rawData
        val result = data.value("result")?.toIntOrNull()
        if ((!buy && result == 0) || (buy && result == 4)) globalStore.skillDirectory.afterReward()
        return transactionResult(buy, result)
    }
}

internal class StaleShopItem : Exception()

internal class ReviewUse(val latest: ShopItem, val reason: StringResource) : Exception()

internal suspend fun ShopItem.checkUse(times: Int, query: suspend () -> ItemDraft) {
    val shown = usePreview()
    require(times in 1..shown.limit)
    // Older phones may support use_item without exporting effects or the full item query.
    if (shown.effects == null) return
    val fresh = query()
    val actual = UsePreview(fresh.owned.toInt(), fresh.effects)
    val reason = when {
        shown.effects != actual.effects -> Res.string.shop_review_changed
        times > actual.limit -> Res.string.shopx_short
        else -> return
    }
    throw ReviewUse(copy(
        name = fresh.name,
        desc = fresh.desc,
        ownNumber = actual.owned,
        effects = actual.effects?.map { it.json() },
    ), reason)
}

internal fun transactionParams(id: Long, buy: Boolean, quantity: Int) = buildList {
    require(id > 0 && quantity > 0)
    add("id" to id.toString())
    add((if (buy) "purchase_quantity" else "use_times") to quantity.toString())
    if (!buy) add("ui" to "false")
}

internal fun transactionResult(buy: Boolean, result: Int?): StringResource = when (result) {
    0 -> if (buy) Res.string.purchase_success else Res.string.shopx_used
    1 -> Res.string.purchase_database_error
    2 -> if (buy) Res.string.purchase_not_enough_coin else Res.string.shopx_limit
    3 -> Res.string.purchase_item_not_found
    4 -> if (buy) Res.string.purchase_and_use_success else Res.string.shopx_timer
    5 -> if (buy) Res.string.purchase_success_use_failure else Res.string.shopx_short
    6 -> if (buy) Res.string.item_disable_purchase else Res.string.item_disable_use
    7 -> if (buy) Res.string.shopx_sold else Res.string.shopx_limit
    in 8..16 -> Res.string.shopx_limit
    else -> Res.string.shopx_failure
}

private fun ItemDraft.matchesSaved(original: ItemDraft, actual: ItemDraft): Boolean {
    val fields = params(original).map { it.first }
    return fields.all {
        when (it) {
            "set_name", "name" -> name == actual.name
            "set_desc", "desc" -> desc == actual.desc
            "set_price", "price" -> price.toLongOrNull() == actual.price.toLongOrNull()
            "category_id", "category" -> category == actual.category
            "own_number" -> owned.toIntOrNull() == actual.owned.toIntOrNull()
            "stock_number" -> stock.toIntOrNull() == actual.stock.toIntOrNull()
            "action_text" -> action == actual.action
            "order" -> order.toIntOrNull() == actual.order.toIntOrNull()
            "unlist" -> unlisted == actual.unlisted
            "disable_purchase" -> noPurchase == actual.noPurchase
            "effects" -> effects?.map { e -> e.copy(limit = e.limit ?: false).json() } ==
                actual.effects?.map { e -> e.copy(limit = e.limit ?: false).json() }
            "purchase_limit" -> limits?.mapValues { entry -> entry.value.toIntOrNull() } ==
                actual.limits?.mapValues { entry -> entry.value.toIntOrNull() }
            "limit_scope" -> actual.scope == scope
            "title_color_string" -> color.equals(actual.color, ignoreCase = true)
            else -> true
        }
    }
}
