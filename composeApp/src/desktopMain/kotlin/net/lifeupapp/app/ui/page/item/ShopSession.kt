package net.lifeupapp.app.ui.page.item

import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonPrimitive
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.ApiServiceImpl

internal class TradeUnconfirmed : IOException()
internal data class TradeOutcome(val result: Int, val failed: List<ComputerAction> = emptyList())

internal data class ShopSession(val generation: Long, val profile: String?) {
    private suspend fun read(id: Long? = null) = ApiServiceImpl.shopRequest(
        "query", buildList {
            add("key" to "profile")
            if (id != null) add("item_id" to id.toString())
        }, generation
    ).also {
        if (it["api_result"] != JsonPrimitive(true) || "error_code" in it) throw StaleShopItem()
    }

    suspend fun currentProfile(): String {
        val id = read().value("profile_id") ?: throw StaleShopItem()
        if (!UUID.fromString(id).toString().equals(id, ignoreCase = true)) throw StaleShopItem()
        return id
    }

    suspend fun identity(id: Long, name: String): ItemIdentity? {
        if (generation != OkHttpClientHolder.generation) throw StaleShopItem()
        if (profile == null) return null
        val info = read(id)
        if (info.value("profile_id") != profile || info.value("item_name") != name ||
            "item_id" in info && info.value("item_id")?.toLongOrNull() != id
        ) throw StaleShopItem()
        val created = info.value("item_created_at")?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        return ItemIdentity(profile, id, created)
    }

    suspend fun verify(key: ItemIdentity, name: String) {
        if (identity(key.id, name) != key) throw StaleShopItem()
    }

    suspend fun use(
        key: ItemIdentity, name: String, count: Int, actions: List<ComputerAction>,
        run: suspend (ComputerAction) -> Boolean = ::runComputerAction,
    ): TradeOutcome {
        require(count > 0)
        verify(key, name)
        // Never include id/name. A legacy handler must reject this shape before it can spend anything.
        val params = listOf(
            "guarded_item_id" to key.id.toString(), "expected_profile_id" to key.profile,
            "expected_item_created_at" to key.createdAt.toString(), "use_times" to count.toString(), "ui" to "false",
        )
        val result = trade("use_item", params, key)
        if (result != 0) return TradeOutcome(result)
        // After consumption, local failures must not fall back into the phone submission UI.
        val failed = actions.filterNot { action ->
            try {
                run(action)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
        return TradeOutcome(result, failed)
    }

    suspend fun trade(method: String, params: List<Pair<String, String>>, key: ItemIdentity? = null): Int {
        val data = try {
            ApiServiceImpl.shopRequest(method, params, generation)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw TradeUnconfirmed()
        }
        if (data["api_result"] == JsonPrimitive(false) &&
            data.value("error_code") in setOf("profile_mismatch", "item_mismatch")) throw StaleShopItem()
        if (data["api_result"] != JsonPrimitive(true) || "error_code" in data) throw TradeUnconfirmed()
        if (key != null && (data["profile_id"] != JsonPrimitive(key.profile) ||
                data["item_created_at"] != JsonPrimitive(key.createdAt))) throw TradeUnconfirmed()
        val result = data.value("result")?.toIntOrNull() ?: throw TradeUnconfirmed()
        if (key != null && data["result"] != JsonPrimitive(result)) throw TradeUnconfirmed()
        return result
    }
}
