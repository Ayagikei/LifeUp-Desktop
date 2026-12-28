package net.lifeupapp.app.ui.page.item

import kotlinx.serialization.json.*
import java.net.URI
import java.net.URISyntaxException

internal fun validItemIcon(icon: String): Boolean {
    if (icon.isBlank()) return true
    if (icon.startsWith("https://", true) || icon.startsWith("http://", true)) {
        return try {
            !URI(icon).host.isNullOrBlank()
        } catch (_: URISyntaxException) {
            false
        }
    }
    val points = icon.codePoints().toArray()
    return points.size <= 8 && points.none { Character.isLetterOrDigit(it) && !Character.isDigit(it) || Character.isWhitespace(it) } &&
        points.any { Character.getType(it) in listOf(
            Character.OTHER_SYMBOL.toInt(), Character.MATH_SYMBOL.toInt(), Character.ENCLOSING_MARK.toInt()
        ) || it == 0xFE0F }
}

private fun readLimits(raw: JsonElement?): Map<Int, String>? {
    if (raw == null || raw == JsonNull) return null
    return try {
        val result = mutableMapOf<Int, String>()
        raw.arrayValue().forEach {
            val obj = it.jsonObject
            val period = obj.value("limitType")?.toIntOrNull() ?: return null
            val count = obj.value("limitNumber")?.toIntOrNull() ?: return null
            if (period !in 0..3 || period in result || count <= 0 ||
                obj.any { (key, value) -> key !in listOf("limitType", "limitNumber") && value != JsonNull }
            ) return null
            result[period] = count.toString()
        }
        result
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal data class ItemDraft(
    val id: Long? = null,
    val name: String = "",
    val desc: String = "",
    val price: String = "0",
    val stock: String = "-1",
    val owned: String = "0",
    val category: Long = 0,
    val action: String = "",
    val noPurchase: Boolean = false,
    val unlisted: Boolean = false,
    val effects: List<Effect>? = emptyList(),
    val limits: Map<Int, String>? = emptyMap(),
    val scope: String = "purchase",
    val icon: String = "",
    val color: String = "",
    val order: String = "",
    val iconFile: java.io.File? = null,
) {
    val priceMax get() = if (id == null) 999999L else 999999999999L
    val stockMax get() = if (id == null) 99999 else 100000

    fun valid(original: ItemDraft, clearDesc: Boolean = false): Boolean =
        name.isNotBlank() && (clearDesc || original.desc.isBlank() || desc.isNotBlank()) &&
            price.toLongOrNull()?.let { it in 0..priceMax } == true &&
            stock.toIntOrNull()?.let { it in -1..stockMax } == true &&
            (owned.toIntOrNull() ?: -1) >= 0 && category >= 0 &&
            (order.toIntOrNull() != null || order.isEmpty() && original.order.isEmpty()) &&
            (icon == original.icon || validItemIcon(icon)) &&
            (color == original.color || color.isBlank() || Regex("#([a-fA-F0-9]{6}|[a-fA-F0-9]{8})").matches(color)) &&
            (effects == original.effects || effects?.validEffects() == true && original.effects != null) &&
            (limits == original.limits || original.limits != null && limits != null &&
                limits.values.all { (it.toIntOrNull() ?: 0) > 0 })

    // Diff only touched fields. Android replaces the entire effect list if "effects" is present.
    fun params(original: ItemDraft, uploads: Map<java.io.File, String> = emptyMap()): List<Pair<String, String>> = buildList {
        val edit = id != null
        if (edit) add("id" to id.toString())
        if (!edit || name != original.name) add((if (edit) "set_name" else "name") to name)
        if (desc != original.desc) {
            if (edit && desc.isBlank()) add("clear_desc" to "true")
            else add((if (edit) "set_desc" else "desc") to desc)
        }
        if (!edit || price != original.price) add((if (edit) "set_price" else "price") to price)
        if (stock != original.stock) add("stock_number" to stock)
        if (owned != original.owned) add("own_number" to owned)
        if (!edit || category != original.category) add((if (edit) "category_id" else "category") to category.toString())
        if (action != original.action) add("action_text" to action)
        if (noPurchase != original.noPurchase) add("disable_purchase" to noPurchase.toString())
        if (unlisted != original.unlisted) add("unlist" to unlisted.toString())
        if (order != original.order) add("order" to order)
        if (color != original.color) add("title_color_string" to color)
        if (iconFile != null || icon != original.icon) {
            add((if (edit) "set_icon" else "icon") to (iconFile?.let { uploads[it] } ?: icon))
        }
        if (effects != null && effects != original.effects) {
            add("effects" to JsonArray(effects.map { it.json(it.soundFile?.let(uploads::get)) }).toString())
        }
        if (limits != null && limits != original.limits) {
            val data = buildJsonArray {
                limits.forEach { (period, count) ->
                    addJsonObject {
                        put("limitType", period)
                        put("limitNumber", count.toInt())
                    }
                }
            }
            add("purchase_limit" to if (limits.isEmpty()) "null" else data.toString())
        }
        if (!limits.isNullOrEmpty() && (scope != original.scope || original.limits.isNullOrEmpty())) {
            add("limit_scope" to scope)
        }
    }

    fun conflicts(original: ItemDraft, latest: ItemDraft): Boolean {
        val changed = params(original).map { it.first } - "id"
        return latest.params(original).any { it.first in changed } ||
            (desc != original.desc && latest.desc != original.desc) ||
            (effects != original.effects && latest.effects != original.effects) ||
            ((limits != original.limits || scope != original.scope) &&
                (latest.limits != original.limits || latest.scope != original.scope))
    }

    companion object {
        fun read(data: Map<String, JsonElement>) = ItemDraft(
            id = requireNotNull(data.value("item_id")).toLong(),
            name = requireNotNull(data.value("name")),
            desc = data.value("desc").orEmpty(),
            price = requireNotNull(data.value("price")),
            stock = requireNotNull(data.value("stock_number")),
            owned = data.value("own_number") ?: "0",
            category = requireNotNull(data.value("category_id")).toLong(),
            action = data.value("action_text").orEmpty(),
            noPurchase = data.value("disable_purchase")?.toBooleanStrict() ?: false,
            unlisted = data.value("unlist")?.toBooleanStrict() ?: false,
            effects = readEffects(data["effects"]),
            limits = readLimits(data["purchase_limit"]),
            scope = data.value("limit_scope") ?: "purchase",
            icon = data.value("icon").orEmpty(),
            color = data.value("title_color_string").orEmpty(),
            order = data.value("order").orEmpty(),
        )
    }
}
