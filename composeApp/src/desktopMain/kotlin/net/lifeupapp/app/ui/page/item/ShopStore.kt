package net.lifeupapp.app.ui.page.item

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.ShopCategory
import net.lifeupapp.app.datasource.data.ShopItem
import net.lifeupapp.app.ui.AppStoreImpl
import org.jetbrains.compose.resources.StringResource

internal class ShopStore(private val scope: CoroutineScope, private val globalStore: AppStoreImpl) {
    private val api = ApiServiceImpl
    var capabilities by mutableStateOf(emptySet<String>())
    var items by mutableStateOf(emptyList<ShopItem>())
        private set
    var categories by mutableStateOf(emptyList<ShopCategory>())
        private set
    val itemsById by derivedStateOf { items.mapNotNull { item -> item.id?.let { it to item } }.toMap() }
    val skillDirectory get() = globalStore.skillDirectory
    val coin get() = globalStore.coinValue
    val balanceStale get() = globalStore.connectionIssue
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    private var load: Job? = null
    var session by mutableStateOf(ShopSession(0, null))
        private set
    val bindings = ComputerBindings()

    private suspend fun profile(generation: Long): String? {
        if ("item.profile_guard" !in capabilities) return null
        return try {
            ShopSession(generation, null).currentProfile()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // Keep the original shop usable, but never guess which actions to run.
        }
    }

    fun refresh() {
        load?.cancel()
        loading = true
        failed = false
        load = scope.launch {
            while (!globalStore.isReadyToCall) delay(500)
            try {
                val generation = OkHttpClientHolder.generation
                val archive = profile(generation)
                val lists = api.getShopItemCategories(includeHidden = true)
                val listed = api.getAllItems()
                val owned = if ("item.inventory" in capabilities) {
                    api.read<List<ShopItem>>("/items?inventory=true")
                } else emptyList()
                val catalog = mergeCatalog(listed, owned).map { it.copy(icon = api.getIconUrl(it.icon)) }
                if (archive != null && profile(generation) != archive) throw StaleShopItem()
                ensureActive()
                if (generation != OkHttpClientHolder.generation) throw StaleShopItem()
                session = ShopSession(generation, archive)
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

    suspend fun query(id: Long): ItemDraft {
        val data = api.callApiWithResult("query", listOf("key" to "item", "item_id" to id.toString())).rawData
        return ItemDraft.read(data).also { require(it.id == id) }
    }

    suspend fun readLoot(id: Long): List<Reward> {
        val data = api.callApiWithResult("loot_box/v2", listOf("id" to id.toString(), "query" to "true")).rawData
        return data.getValue("items").arrayValue().map { it.jsonObject.reward() }
    }

    private fun checkSession(pinned: ShopSession) {
        if (pinned != session || pinned.generation != OkHttpClientHolder.generation) throw StaleShopItem()
    }

    suspend fun openForm(request: ShopDialog.Edit, pinned: ShopSession): ItemForm {
        checkSession(pinned)
        val item = request.item ?: return ItemForm(ItemDraft(category = request.category), pinned)
        val id = requireNotNull(item.id)
        val original = query(id)
        if (original.name != item.name || original.unlisted != item.unlist) throw StaleShopItem()
        // The profile query excludes unlisted inventory. It can still be edited on the phone.
        val key = if (original.unlisted) null else pinned.identity(id, item.name)
        val actions = try {
            key?.let { bindings.read(it) } ?: emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // A damaged local file must not be silently overwritten by an empty draft.
        }
        return ItemForm(original, pinned, key, actions).also { verifyForm(it) }
    }

    suspend fun verifyForm(form: ItemForm) {
        val pinned = form.session
        checkSession(pinned)
        val id = form.original.id
        if (id != null && !form.original.unlisted) {
            if (pinned.identity(id, form.original.name) != form.key) throw StaleShopItem()
        } else {
            if (pinned.profile != null && pinned.currentProfile() != pinned.profile) throw StaleShopItem()
            if (id != null) {
                val current = query(id)
                if (!current.unlisted || current.name != form.original.name) throw StaleShopItem()
            }
        }
        checkSession(pinned)
    }

    suspend fun save(form: ItemForm, draft: ItemDraft, actions: List<ComputerAction>): StringResource {
        val original = form.original
        val id = original.id
        require(id == draft.id)
        checkSession(form.session)
        val params = if (draft == original) emptyList() else {
            require(draft.valid(original, "item.clear_desc" in capabilities))
            val files = listOfNotNull(draft.iconFile) + draft.effects.orEmpty().mapNotNull { it.soundFile }
            require(files.isEmpty() || "item.upload_media" in capabilities)
            if (files.isNotEmpty()) verifyForm(form)
            val uploads = files.distinct().associateWith {
                api.uploadMarketFile(it).also { uri ->
                    require(uri.startsWith("content://net.lifeupapp.lifeup.http.fileprovider/temp_files/"))
                }
            }
            if (id != null && draft.conflicts(original, query(id))) throw StaleShopItem()
            draft.params(original, uploads)
        }
        val existingIds = itemsById.keys
        return form.commit(draft, actions,
            verify = { verifyForm(form) },
            write = {
                api.shopRequest(if (id == null) "add_item" else "item", params, form.session.generation)
            },
            read = { saved ->
                checkSession(form.session)
                val actual = query(saved)
                val profile = form.session.profile
                if (actual.unlisted && profile != null && form.session.currentProfile() != profile) throw StaleShopItem()
                checkSession(form.session)
                actual
            },
            identity = { saved, name ->
                checkSession(form.session)
                if (id == null && saved in existingIds) throw StaleShopItem()
                form.session.identity(saved, name).also { checkSession(form.session) }
            },
            bind = { key, updated ->
                bindings.save(key, updated) { checkSession(form.session) }
            },
        )
    }

    suspend fun relist(item: ShopItem): StringResource {
        val id = requireNotNull(item.id)
        require("item.relist" in capabilities && item.unlist && item.ownNumber > 0)
        api.callApiWithResult("item", listOf("id" to id.toString(), "relist" to "true"))
        val fresh = query(id)
        return if (!fresh.unlisted && fresh.stock == "-1") Res.string.shopx_saved else Res.string.shopx_verify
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

    suspend fun transact(
        trade: ShopDialog.Trade, quantity: Int, snapshot: TradeSnapshot,
    ): TradeOutcome {
        val item = trade.item
        val id = requireNotNull(item.id)
        val session = snapshot.session
        if (session.generation != OkHttpClientHolder.generation || session != this.session) throw StaleShopItem()
        val key = snapshot.key
        if (trade.buy && item.price != query(id).price.toLong()) throw StaleShopItem()
        if (!trade.buy) snapshot.review(item, quantity) { query(id) }
        val outcome = if (key != null && !trade.buy) {
            session.use(key, item.name, quantity, snapshot.actions)
        } else {
            snapshot.verify(item)
            val method = if (trade.buy) "purchase_item" else "use_item"
            TradeOutcome(session.trade(method, transactionParams(id, trade.buy, quantity)))
        }
        if ((!trade.buy && outcome.result == 0) || (trade.buy && outcome.result == 4)) {
            globalStore.skillDirectory.afterReward()
        }
        return outcome
    }
}

internal data class TradeSnapshot(
    val session: ShopSession, val key: ItemIdentity?, val actions: List<ComputerAction>,
) {
    suspend fun verify(item: ShopItem) {
        if (session.identity(requireNotNull(item.id), item.name) != key) throw StaleShopItem()
    }

    suspend fun review(item: ShopItem, count: Int, query: suspend () -> ItemDraft) {
        try {
            item.checkUse(count, query)
        } catch (review: ReviewUse) {
            // The preview may change, but it must never switch to another item or archive.
            verify(item)
            throw review
        }
    }
}

internal class StaleShopItem : Exception()

internal data class ItemForm(
    val original: ItemDraft,
    val session: ShopSession,
    val key: ItemIdentity? = null,
    val actions: List<ComputerAction>? = emptyList(),
) {
    val canConfigure get() = !original.unlisted && session.profile != null && (original.id == null || key != null) && actions != null

    suspend fun commit(
        draft: ItemDraft, updated: List<ComputerAction>, verify: suspend () -> Unit,
        write: suspend () -> Map<String, JsonElement>, read: suspend (Long) -> ItemDraft,
        identity: suspend (Long, String) -> ItemIdentity?,
        bind: suspend (ItemIdentity, List<ComputerAction>) -> Unit,
    ): StringResource {
        val localChange = updated != actions.orEmpty()
        require(!localChange || canConfigure && !draft.unlisted && updated.all { it.valid() } && updated.distinctBy { it.kind }.size == updated.size)
        require(original.id == draft.id && (draft != original || original.id != null && localChange))
        verify()
        if (draft == original) {
            val pinned = requireNotNull(key)
            if (pinned.id != draft.id || pinned.profile != session.profile || identity(pinned.id, draft.name) != pinned)
                throw StaleShopItem()
            bind(pinned, updated)
            return Res.string.shopx_saved
        }

        // After dispatch, readback or disk failures must never return to an active create button.
        var fallback = Res.string.item_desktop_unconfirmed
        val receipt = try {
            write()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return fallback
        }
        // internal_error can follow a successful item insert and a failed inventory insert.
        if (receipt["api_result"] == JsonPrimitive(false) && receipt.value("error_code") in
            setOf("missing_required_parameter", "invalid_format", "unsupported_api", "entity_not_found", "invalid_parameter")
        ) throw IllegalArgumentException("Item save rejected")
        if (receipt["api_result"] != JsonPrimitive(true) || "error_code" in receipt) return fallback
        return try {
            if (!localChange) fallback = Res.string.shopx_verify
            val reported = receipt.value("item_id")?.toLongOrNull()
            val saved = original.id ?: reported ?: return fallback
            if (saved <= 0 || "item_id" in receipt && saved != reported) return fallback
            val pinned = if (localChange) {
                val current = identity(saved, draft.name) ?: return fallback
                if (current.id != saved || current.profile != session.profile || current.createdAt <= 0 ||
                    key != null && current != key ||
                    "profile_id" in receipt && receipt.value("profile_id") != current.profile ||
                    "item_created_at" in receipt && receipt.value("item_created_at")?.toLongOrNull() != current.createdAt
                ) return fallback
                current
            } else null
            val actual = read(saved)
            if (actual.id != saved || actual.name != draft.name || actual.unlisted != draft.unlisted || !draft.matchesSaved(original, actual)) return fallback
            if (pinned != null) {
                fallback = Res.string.item_desktop_not_saved
                if (identity(saved, draft.name) != pinned) return fallback
                bind(pinned, updated)
            } else if (session.profile != null && !draft.unlisted) {
                val current = identity(saved, draft.name)
                if (key != null && current != key) return fallback
            }
            Res.string.shopx_saved
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            fallback
        }
    }
}

internal fun mergeCatalog(listed: List<ShopItem>, owned: List<ShopItem>): List<ShopItem> {
    if (owned.isEmpty()) return listed
    val inventory = owned.filter { it.id != null && it.ownNumber > 0 }.associateBy { it.id }.toMutableMap()
    return listed.map { inventory.remove(it.id) ?: it } + inventory.values
}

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
    2 -> if (buy) Res.string.purchase_not_enough_coin else Res.string.marketui_use_exp
    3 -> Res.string.purchase_item_not_found
    4 -> if (buy) Res.string.purchase_and_use_success else Res.string.shopx_timer
    5 -> if (buy) Res.string.purchase_success_use_failure else Res.string.shopx_short
    6 -> if (buy) Res.string.marketui_buy_restricted else Res.string.item_disable_use
    7 -> if (buy) Res.string.shopx_sold else Res.string.marketui_use_coins
    else -> if (buy) Res.string.shopx_failure else useRequirement(result)
}

private fun useRequirement(result: Int?): StringResource = when (result) {
    8 -> Res.string.marketui_use_stock
    9 -> Res.string.marketui_use_level
    10 -> Res.string.marketui_use_time
    11 -> Res.string.marketui_use_owned
    12 -> Res.string.marketui_use_task
    13 -> Res.string.marketui_use_achievement
    14 -> Res.string.marketui_use_period
    15 -> Res.string.marketui_use_cycle
    16 -> Res.string.marketui_use_skill_exp
    else -> Res.string.shopx_failure
}

private fun ItemDraft.matchesSaved(original: ItemDraft, actual: ItemDraft): Boolean {
    val fields = params(original).map { it.first }
    return fields.all {
        when (it) {
            "set_name", "name" -> name == actual.name
            "set_desc", "desc" -> desc == actual.desc
            "clear_desc" -> actual.desc.isEmpty()
            "set_price", "price" -> price.toLongOrNull() == actual.price.toLongOrNull()
            "category_id", "category" -> category == actual.category
            "own_number" -> owned.toIntOrNull() == actual.owned.toIntOrNull()
            "stock_number" -> stock.toIntOrNull() == actual.stock.toIntOrNull()
            "action_text" -> action == actual.action
            "order" -> order.toIntOrNull() == actual.order.toIntOrNull()
            "unlist" -> unlisted == actual.unlisted
            "disable_purchase" -> noPurchase == actual.noPurchase
            "set_icon", "icon" -> if (iconFile != null) actual.icon.isNotBlank() && actual.icon != original.icon else true
            "effects" -> effects?.mapIndexed { index, effect ->
                val stored = actual.effects?.getOrNull(index)
                val file = if (effect.soundFile == null) effect.text else stored?.text?.takeIf { name ->
                    name.isNotBlank() && name != original.effects?.getOrNull(index)?.text
                } ?: return false
                effect.copy(limit = effect.limit ?: false, text = file).json()
            } ==
                actual.effects?.map { e -> e.copy(limit = e.limit ?: false).json() }
            "purchase_limit" -> limits?.mapValues { entry -> entry.value.toIntOrNull() } ==
                actual.limits?.mapValues { entry -> entry.value.toIntOrNull() }
            "limit_scope" -> actual.scope == scope
            "title_color_string" -> color.equals(actual.color, ignoreCase = true)
            else -> true
        }
    }
}
