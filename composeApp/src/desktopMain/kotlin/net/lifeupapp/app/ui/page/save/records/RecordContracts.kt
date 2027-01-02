package net.lifeupapp.app.ui.page.save.records

import kotlinx.serialization.Serializable
import lifeupdesktop.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal enum class RecordKind(val title: StringResource, val path: String, val paged: Boolean = true) {
    Overview(Res.string.recx_overview, "/statistics", false),
    Coins(Res.string.recx_coins, "/coin_records"),
    Experience(Res.string.recx_experience, "/exp_records"),
    Inventory(Res.string.recx_inventory, "/inventory_records"),
    Steps(Res.string.recx_steps, "/step_records"),
    Levels(Res.string.recx_levels, "/level_defines", false),
}

internal data class RecordRange(val first: LocalDate, val last: LocalDate, val zone: ZoneId) {
    val start = first.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    init { require(start < end) }

    companion object {
        fun parse(start: String, end: String, zone: ZoneId): RecordRange? = try {
            val first = LocalDate.parse(start.trim())
            val last = LocalDate.parse(end.trim())
            if (first > last) null else RecordRange(first, last, zone)
        } catch (_: DateTimeException) {
            null
        } catch (_: ArithmeticException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

internal data class ReportRequest(
    val kind: RecordKind,
    val period: RecordRange?,
    val zone: ZoneId = period?.zone ?: ZoneId.systemDefault(),
    val includeFocusStart: Boolean = false,
) {
    // Without bounds the phone starts at the first task or 30 days ago, excluding earlier records.
    val allTimeThrough = if (kind == RecordKind.Overview && period == null) System.currentTimeMillis() else null

    fun path(offset: Int, limit: Int): String {
        if (kind == RecordKind.Levels) return kind.path
        val query = buildList {
            if (kind.paged) {
                require(offset >= 0 && limit in 1..200)
                add("offset=$offset")
                add("limit=$limit")
            }
            if (period != null) {
                add("time_range_start=${period.start}")
                add("time_range_end=${period.end}")
                if (kind == RecordKind.Overview && includeFocusStart) add("include_start=true")
            } else if (allTimeThrough != null) {
                add("time_range_start=${Long.MIN_VALUE}")
                add("time_range_end=$allTimeThrough")
            }
        }
        return kind.path + if (query.isEmpty()) "" else query.joinToString("&", prefix = "?")
    }

    fun time(millis: Long?, day: Boolean = false): String {
        if (millis == null) return "—"
        val date = Instant.ofEpochMilli(millis).atZone(zone)
        return if (day) date.toLocalDate().toString() else timestamp.format(date)
    }
}

private val timestamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

@Serializable
internal data class Summary(
    val start: Long? = null,
    val end: Long? = null,
    val tomatoes: Int,
    val pomodoroMinutes: Int,
    val focusCount: Int,
    val tasksCompleted: Int,
    val tasksTotal: Int,
    val taskCompleteRate: Double,
    val feelingsCount: Int,
    val usingDays: Int,
    val companionDays: Int,
    val interestChanged: Long,
    val coinPurchaseConsumed: Long,
    val tomatoesExact: Double? = null,
    val activity: StatisticsActivity? = null,
    val coinIconUri: String? = null,
)

@Serializable
internal data class StatisticsActivity(
    val expGained: Long,
    val expLost: Long,
    val itemsGained: Long,
    val itemsPurchased: Long,
    val itemsFromLootBoxes: Long,
    val itemsUsed: Long,
    val itemsInSynthesis: Long,
    val boxesOpened: Long,
) {
    val netXp get() = expGained - expLost
    val otherItems get() = itemsGained - itemsPurchased - itemsFromLootBoxes
    val consumed get() = itemsUsed.toBigInteger() + itemsInSynthesis.toBigInteger() + boxesOpened.toBigInteger()

    // A third-party bridge may send inconsistent totals. Vico rejects negative slices.
    fun consistent() = expGained >= 0 && expLost >= 0 && itemsGained >= 0 &&
        itemsPurchased >= 0 && itemsFromLootBoxes >= 0 && itemsGained - itemsPurchased >= itemsFromLootBoxes &&
        itemsUsed >= 0 && itemsInSynthesis >= 0 && boxesOpened >= 0
}

@Serializable
internal data class CoinEntry(
    val id: Long? = null, val time: Long? = null, val value: Long, val isDecrease: Boolean,
    val totalValue: Long, val resCode: Int, val relatedId: Long? = null,
    val content: String? = null, val savingBalance: Long? = null,
)

@Serializable
internal data class ExperienceEntry(
    val id: Long? = null, val time: Long? = null, val value: Int, val isDecrease: Boolean,
    val totalValue: Int, val resCode: Int, val relatedId: Long? = null, val content: String? = null,
    val skillIds: List<Long>, val relatedAttributes: List<String>,
)

@Serializable
internal data class InventoryEntry(
    val id: Long? = null, val time: Long? = null, val itemId: Long? = null, val itemName: String? = null,
    val changeNumber: Int, val isDecrease: Boolean, val resCode: Int, val desc: String? = null,
)

@Serializable
internal data class StepEntry(
    val id: Long? = null, val date: Long? = null, val dailyStepCount: Long, val totalStepCount: Long,
    val isGotReward: Boolean, val isUserInput: Boolean, val rewardLevel: Int? = null,
)

@Serializable
internal data class LevelRules(val custom: Boolean, val levels: List<LevelBand>)

@Serializable
internal data class LevelBand(
    val id: Long? = null, val levelStart: Int, val levelEnd: Int, val perLevelExp: Int,
)
