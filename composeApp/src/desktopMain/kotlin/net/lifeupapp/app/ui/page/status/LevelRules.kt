package net.lifeupapp.app.ui.page.status

import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.ApiServiceImpl

internal data class LevelRange(
    val start: String,
    val end: String,
    val exp: String,
    val source: JsonObject = JsonObject(emptyMap()),
) {
    fun encode() = buildJsonObject {
        source.forEach { (key, value) -> put(key, value) }
        fun number(key: String, alias: String, text: String) {
            put(key, text.toInt())
            if (alias in source) put(alias, text.toInt())
        }
        number("levelStart", "level_start", start)
        number("levelEnd", "level_end", end)
        number("perLevelExp", "per_level_exp", exp)
    }
}

internal data class LevelBook(
    val custom: Boolean,
    val rows: List<LevelRange>,
    val activeCustom: Boolean = custom,
) {
    fun fields() = listOf("levels" to JsonArray(rows.map { it.encode() }).toString())

    fun sameRules(other: LevelBook) = custom == other.custom &&
        rows.map { Triple(it.start, it.end, it.exp) } == other.rows.map { Triple(it.start, it.end, it.exp) }
}

internal fun readLevelBook(raw: Map<String, JsonElement>, source: String? = null): LevelBook {
    val custom = raw.getValue("custom").jsonPrimitive.boolean
    val active = raw["activeCustom"]?.jsonPrimitive?.boolean
    if (source != null) {
        require(active != null && custom == (source == "custom"))
    } else {
        require(active == null || active == custom)
    }
    val value = raw.getValue("levels")
    val data = if (value is JsonPrimitive) Json.parseToJsonElement(value.content) else value
    val rows = data.jsonArray.map { element ->
        val obj = element.jsonObject
        fun number(name: String, alias: String) = (obj[name] ?: obj.getValue(alias)).jsonPrimitive.int.toString()
        LevelRange(number("levelStart", "level_start"), number("levelEnd", "level_end"),
            number("perLevelExp", "per_level_exp"), obj)
    }.sortedBy { it.start.toInt() }
    return LevelBook(custom, rows, active ?: custom)
}

internal fun levelQuery(source: String?) = buildList {
    add("query" to "true")
    if (source != null) {
        require(source == "builtin" || source == "custom")
        add("source" to source)
    }
}

internal suspend fun currentLevels(source: String? = null) = readLevelBook(
    ApiServiceImpl.callApiWithResult("level_define", levelQuery(source)).rawData, source
)

internal enum class RuleIssue { INVALID, GAP, LIMIT, EMPTY }

internal data class LevelPlan(val count: Long, val issue: RuleIssue?, val startExp: Int?)

// Android carries the previous cost through a gap. Send continuous rows to older phones, too.
private fun List<LevelRange>.effectiveEnd(index: Int, end: Int): Long {
    val nextStart = getOrNull(index + 1)?.start?.toIntOrNull() ?: return end.toLong()
    return maxOf(end.toLong(), nextStart.toLong() - 1)
}

// Android stops before Int.MAX_VALUE - 5000, even when the final range is open-ended.
// Evaluate whole segments instead of iterating over every level.
internal fun planLevels(rows: List<LevelRange>, target: Int? = null): LevelPlan {
    var count = 0L
    var total = 0L
    var expected = 1L
    var startExp: Int? = null
    for ((index, row) in rows.withIndex()) {
        val start = row.start.toIntOrNull() ?: 0
        val end = row.end.toIntOrNull() ?: 0
        val exp = row.exp.toIntOrNull() ?: 0
        if (start < 1 || end < start || exp <= 0) return LevelPlan(count, RuleIssue.INVALID, null)
        if (start.toLong() < expected || (index == 0 && start != 1)) return LevelPlan(count, RuleIssue.GAP, null)
        val width = rows.effectiveEnd(index, end) - start + 1
        val usable = if (count == start - 1L) minOf(width, (Int.MAX_VALUE - 5001L - total) / exp) else 0L
        if (target != null && target >= start && target < start + usable) {
            startExp = (total + (target - start).toLong() * exp).toInt()
        }
        count += usable
        total += usable * exp
        expected = end.toLong() + 1
    }
    val issue = when {
        count == 0L -> RuleIssue.EMPTY
        count > 10_000L -> RuleIssue.LIMIT
        else -> null
    }
    return LevelPlan(count, issue, startExp)
}

internal fun LevelPlan.forSubmission(rows: List<LevelRange>): LevelBook {
    require(issue == null)
    val reachable = rows.takeWhile { it.start.toLong() <= count }.mapIndexed { index, row ->
        val end = minOf(rows.effectiveEnd(index, row.end.toInt()), count)
        if (end == row.end.toLong()) row else row.copy(end = end.toString())
    }
    return LevelBook(true, reachable)
}

internal fun walletTarget(balance: Long?, input: String): Long? {
    val value = input.toLongOrNull() ?: return null
    if (balance == null || value !in -9000000000000000000L..9000000000000000000L) return null
    // edit_coin computes a signed Long delta, then takes its magnitude.
    return value.takeIf { (it.toBigInteger() - balance.toBigInteger()).abs().bitLength() <= 63 }
}
