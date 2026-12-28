package net.lifeupapp.app.ui.page.item

import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.data.ShopItem
import java.net.URI
import java.net.URISyntaxException

internal data class Reward(
    val id: Long? = null,
    val amount: String = "1",
    val weight: String = "1",
    val fixed: Boolean = false,
) {
    val valid get() = (id ?: 0) > 0 && (amount.toIntOrNull() ?: 0) > 0 && (weight.toIntOrNull() ?: -1) >= 0

    fun withFixed(checked: Boolean) = copy(
        fixed = checked,
        weight = if (checked && (weight.toIntOrNull() ?: -1) < 0) "0" else weight,
    )
}

internal data class UsePreview(val owned: Int, val effects: List<Effect>?) {
    val craftCost = effects?.firstOrNull { it.type == 6 }?.min?.toIntOrNull()?.takeIf { it > 0 }
    val limit = if (effects.orEmpty().any { it.type == 1 }) 0 else owned / (craftCost ?: 1)
    fun total(times: Int) = times.toLong() * (craftCost ?: 1)
    fun missing(times: Int) = (total(times) - owned).coerceAtLeast(0)
}

internal fun ShopItem.usePreview() = UsePreview(ownNumber, readEffects(effects?.let { JsonArray(it) }))

internal data class Effect(
    val type: Int,
    val min: String = "1",
    val max: String = "",
    val limit: Boolean? = null,
    val skills: List<Long> = emptyList(),
    val target: Long? = null,
    val text: String = "",
    val webView: Boolean = false,
    val soundName: String? = null,
    val rewards: List<Reward> = emptyList(),
    val soundFile: java.io.File? = null,
) {
    val coins get() = type in listOf(2, 3, 11)
    val experience get() = type in listOf(4, 5, 12)
    val stock get() = type in 13..15
    val signed get() = type in listOf(11, 12, 15)
    val validRange: Boolean get() {
        val low = min.toIntOrNull()?.toLong() ?: return false
        val high = max.ifEmpty { min }.toLongOrNull() ?: return false
        if ((!signed && low < 0) || low > high) return false
        return if (coins) low >= 0 || high <= Long.MAX_VALUE + low
        else high <= Int.MAX_VALUE && high - low <= Int.MAX_VALUE
    }

    // Android draws from an Int sum and skips empty boxes entirely.
    val validWeights: Boolean get() {
        val sum = rewards.filterNot { it.fixed }.sumOf { (it.weight.toIntOrNull() ?: 0).toLong() }
        return sum <= Int.MAX_VALUE && (sum > 0 || rewards.any { it.fixed })
    }

    val valid: Boolean get() = when (type) {
        1, 10 -> true
        6 -> (target ?: 0) > 0 && (min.toIntOrNull() ?: 0) > 0
        7 -> validWeights && rewards.all { it.valid } &&
            rewards.distinctBy { it.id to it.amount.toIntOrNull() }.size == rewards.size
        8 -> (min.toIntOrNull() ?: 0) > 0
        9 -> try {
            val uri = URI(text)
            uri.isAbsolute && (uri.scheme.lowercase() !in listOf("http", "https") || !uri.host.isNullOrBlank())
        } catch (_: URISyntaxException) {
            false
        }
        16 -> text.isNotBlank() && text !in listOf(".", "..") && text.none { it == '/' || it == '\\' }
        else -> validRange && (coins || experience && skills.isNotEmpty() && skills.all { it > 0 } ||
            stock && (target ?: 0) > 0)
    }

    fun json(upload: String? = null): JsonObject = buildJsonObject {
        put("type", type)
        putJsonObject("info") {
            when (type) {
                6 -> {
                    put("item_id", target)
                    put("require_number", min.toInt())
                }
                7 -> putJsonArray("items") {
                    rewards.forEach { reward ->
                        addJsonObject {
                            put("item_id", reward.id)
                            put("amount", reward.amount.toInt())
                            put("probability", reward.weight.toInt())
                            put("is_fixed_reward", reward.fixed)
                        }
                    }
                }
                8 -> put("seconds", min.toInt())
                9 -> {
                    put("url", text)
                    put("use_web_view", webView)
                }
                16 -> {
                    if (upload != null) put("uri", upload) else put("file_name", text)
                    soundName?.let { put("display_name", it) }
                }
                1, 10 -> Unit
                else -> {
                    put("min", min.toInt())
                    put("max", max.ifEmpty { min }.toLong())
                    limit?.let { put("using_limit", it) }
                    if (experience) putJsonArray("ids") { skills.forEach { add(it) } }
                    if (stock) put("item_id", target)
                }
            }
        }
    }
}

internal fun Map<String, JsonElement>.value(key: String): String? =
    (get(key) as? JsonPrimitive)?.contentOrNull

internal fun JsonElement.arrayValue(): JsonArray =
    (if (this is JsonPrimitive) Json.parseToJsonElement(content) else this).jsonArray

internal fun JsonObject.reward() = Reward(
    id = value("item_id")?.toLongOrNull(),
    amount = value("amount") ?: "1",
    weight = value("probability") ?: "1",
    fixed = (value("is_fixed_reward") ?: value("fixed"))?.toBooleanStrict() ?: false,
)

// The phone omits effects if it cannot export the whole list losslessly.
internal fun readEffects(raw: JsonElement?): List<Effect>? {
    if (raw == null || raw == JsonNull) return null
    return try {
        raw.arrayValue().map { row ->
            val type = requireNotNull(row.jsonObject.value("type")).toInt()
            val info = row.jsonObject["info"]?.jsonObject ?: JsonObject(emptyMap())
            val min = info.value("min") ?: info.value("seconds") ?: info.value("require_number") ?: "1"
            val effect = Effect(
                type, min, info.value("max")?.takeUnless { it == min }.orEmpty(),
                info.value("using_limit")?.toBooleanStrict(),
                info["ids"]?.jsonArray?.map { it.jsonPrimitive.long }.orEmpty(),
                info.value("item_id")?.toLong(),
                info.value("url") ?: info.value("file_name").orEmpty(),
                info.value("use_web_view")?.toBooleanStrict() ?: false,
                info.value("display_name"),
                info["items"]?.jsonArray?.map { it.jsonObject.reward() }.orEmpty(),
            )
            // Never rebuild a future shape with fields this editor would drop.
            if (type !in 1..16 || effect.json() != row) return null
            effect
        }
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IllegalStateException) {
        null
    }
}

internal fun List<Effect>.validEffects(): Boolean =
    all { it.valid } && (none { it.type == 1 } || size == 1) && count { it.type == 6 || it.type == 7 } <= 1
