package net.lifeupapp.app.ui.page.synthesis

import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Synthesis
import net.lifeupapp.app.datasource.data.SynthesisCategory
import net.lifeupapp.app.datasource.data.SynthesisItemInfo
import net.lifeupapp.app.datasource.data.ShopItem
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

// /items excludes unlisted goods. The recipe still describes its own ingredients and outputs.
internal fun formulaChoices(items: List<ShopItem>, lines: List<SynthesisItemInfo>): List<ShopItem> {
    if (lines.isEmpty()) return items
    val seen = items.mapNotNullTo(hashSetOf()) { it.id }
    return items + lines.mapNotNull { line ->
        if (line.itemId <= 0L || !seen.add(line.itemId)) return@mapNotNull null
        ShopItem.builder {
            setId(line.itemId)
            setName(line.itemName)
            setIconUri(ApiServiceImpl.getIconUrl(line.icon))
            setOwnNumber(line.ownedNumber)
        }
    }
}

private fun List<ItemLine>.matches(original: List<SynthesisItemInfo>): Boolean =
    size == original.size && indices.all { i ->
        this[i].id == original[i].itemId && this[i].count.toIntOrNull() == original[i].amount
    }

internal fun formulaParams(
    original: Synthesis?, category: Long?, input: List<ItemLine>, output: List<ItemLine>,
    metadata: Boolean = false, name: String = original?.name.orEmpty(), desc: String = original?.desc.orEmpty(),
): List<Pair<String, String>> {
    require(input.isNotEmpty() && output.isNotEmpty())
    val inputChanged = original == null || !input.matches(original.input)
    val outputChanged = original == null || !output.matches(original.output)
    val categoryChanged = category != null && category != original?.categoryId
    val nameChanged = metadata && name != original?.name.orEmpty()
    val descChanged = metadata && desc != original?.desc.orEmpty()
    if (!inputChanged && !outputChanged && !categoryChanged && !nameChanged && !descChanged) return emptyList()

    return buildList {
        if (original != null) {
            val id = requireNotNull(original.id)
            require(id > 0)
            add("id" to id.toString())
        }
        if (category != null && (!metadata || categoryChanged)) {
            require(category >= 0)
            add("category" to category.toString())
        }
        if (!metadata || inputChanged) add("inputItems" to input.toItemJson())
        if (!metadata || outputChanged) add("outputItems" to output.toItemJson())
        if (nameChanged) add("name" to name)
        if (descChanged) add("desc" to desc)
    }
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
