package net.lifeupapp.app.ui.page.status

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.readStatusBatch
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.datasource.data.SkillGroup
import net.lifeupapp.app.ui.AppStoreImpl

internal class StatusStore(scope: CoroutineScope, global: AppStoreImpl) :
    GrowthStore<StatusStore.State>(scope, global, reloadsWallet = true) {
    data class State(
        val skills: List<Skill>,
        val coin: Long?,
        val settings: Map<String, String>,
        val groups: List<SkillGroup>,
        val error: String?,
    ) {
        val savings get() = settings["atm_balance"]?.toLongOrNull()
    }

    init { reload() }

    override suspend fun load(): State = coroutineScope {
        val status = if ("cloud.batch_results" in global.cloudInfo?.capabilities.orEmpty()) {
            async { request { ApiServiceImpl.readStatusBatch() } }
        } else null
        val wallet = if (status == null) global.refreshWallet() else global.refreshWallet {
            request { status.await().getOrThrow().balance.getOrThrow() }
        }
        val groups = async { request { ApiServiceImpl.getSkillGroups() } }
        val settings = async {
            request {
                val fields = if (status == null) {
                    ApiServiceImpl.callApiWithResult("shop_settings", listOf("query" to "true")).rawData
                } else status.await().getOrThrow().settings.getOrThrow()
                fields.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.contentOrNull?.let { key to it } }.toMap()
            }
        }
        val skills = global.skillDirectory.request(refresh = true).await().getOrThrow()
        State(skills, wallet.await().getOrNull(), settings.await().getOrNull().orEmpty(),
            groups.await().getOrNull().orEmpty().sortedBy { it.order },
            statusError(listOf(wallet.await(), settings.await(), groups.await())))
    }
}

internal fun statusError(requests: List<Result<*>>): String? =
    requests.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { it.message.orEmpty() }

internal fun validSetting(key: String, value: String) = when (key) {
    "line_of_credit" -> value.toLongOrNull()?.let { it in 0L..999999L } == true
    "atm_balance" -> value.toLongOrNull()?.let { it >= 0 } == true
    "atm_interest", "credit_interest", "discount_rate_for_returning" ->
        value.toFloatOrNull()?.let { it.isFinite() && it >= 0 } == true
    else -> false
}

internal fun adjustmentQuantity(type: String, number: String): Long? = when (type) {
    "coin" -> number.toLongOrNull()?.takeIf { it > 0 }
    "item", "exp" -> number.toLongOrNull()?.takeIf { it in 1L..Int.MAX_VALUE.toLong() }
    else -> null
}

internal fun adjustmentParams(type: String, number: String, reason: String, target: Long?): List<Pair<String, String>>? {
    val quantity = adjustmentQuantity(type, number) ?: return null
    if (reason.isBlank() || type != "coin" && (target ?: 0) <= 0) return null
    return buildList {
        add("type" to type)
        add("number" to quantity.toString())
        add("content" to reason.trim())
        add("silent" to "true")
        if (type == "exp") add("skills" to target.toString())
        if (type == "item") add("item_id" to target.toString())
    }
}

internal fun levelProgress(current: Int, remaining: Int): Float {
    val earned = current.coerceAtLeast(0).toFloat()
    if (remaining <= 0) return 1f
    return earned / (earned + remaining)
}
