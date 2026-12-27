package net.lifeupapp.app.ui.page.synthesis

import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Synthesis
import net.lifeupapp.app.datasource.data.SynthesisCategory
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.page.status.*

internal class SynthesisStore(scope: CoroutineScope, global: AppStoreImpl) :
    GrowthStore<SynthesisStore.State>(scope, global) {
    data class State(
        val items: List<Synthesis>,
        val categories: List<SynthesisCategory>,
        val categoryError: String?,
    )

    init { reload() }

    override suspend fun load(): State {
        val items = ApiServiceImpl.getSynthesis()
        val categories = request { ApiServiceImpl.getSynthesisCategories(includeHidden = true) }
        return State(items, categories.getOrNull().orEmpty().filter { (it.id ?: -1) >= 0 },
            categories.exceptionOrNull()?.message)
    }
}

internal fun formulaParams(id: Long?, category: Long?, input: List<ItemLine>, output: List<ItemLine>) =
    buildList {
        require(input.isNotEmpty() && output.isNotEmpty())
        if (id != null) {
            require(id > 0)
            add("id" to id.toString())
        }
        if (category != null) {
            require(category >= 0)
            add("category" to category.toString())
        }
        add("inputItems" to input.toItemJson())
        add("outputItems" to output.toItemJson())
    }

internal fun Synthesis.canCraft(times: Int) = (id ?: 0) > 0 && times in 1..canSynthesisTimes &&
    input.isNotEmpty() && output.isNotEmpty() &&
    (input + output).all { it.amount > 0 && it.amount.toLong() * times <= Int.MAX_VALUE }

internal fun craftReceipt(raw: String?, names: Map<Long, String>): String? {
    if (raw.isNullOrBlank()) return null
    val results = try {
        Json.parseToJsonElement(raw) as? JsonArray ?: return null
    } catch (_: IllegalArgumentException) {
        return null
    }
    return results.mapNotNull { entry ->
        val row = entry as? JsonObject ?: return@mapNotNull null
        val id = (row["item_id"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
        val count = (row["amount"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
        names[id]?.let { "$it × $count" }
    }.joinToString(", ").ifEmpty { null }
}
