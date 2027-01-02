package net.lifeupapp.app.ui.page.save.records

import kotlinx.coroutines.CancellationException
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.text.NumberFormat

internal data class ReportPage(
    val headers: List<String>,
    val rows: List<List<String>>,
    val note: String = "",
    val firstId: Long? = null,
    val summary: Summary? = null,
)

internal val Summary.completionLabel: String
    get() = if (tasksTotal == 0) "—" else NumberFormat.getPercentInstance().apply {
        maximumFractionDigits = 1
    }.format(taskCompleteRate)

internal val Summary.tomatoLabel: String
    get() = tomatoesExact?.toString()?.removeSuffix(".0") ?: tomatoes.toString()

internal fun delta(amount: Long, decrease: Boolean): String {
    val magnitude = amount.toString().removePrefix("-")
    return when {
        amount == 0L -> "0"
        decrease -> "-$magnitude"
        else -> "+$magnitude"
    }
}

internal suspend fun ReportRequest.caption(): String {
    if (kind == RecordKind.Levels) return getString(Res.string.recx_current)
    val dates = when {
        period != null -> "${period.first} – ${period.last}"
        allTimeThrough != null -> getString(Res.string.recx_through, time(allTimeThrough))
        else -> getString(Res.string.recx_all)
    }
    return "$dates (${zone.id})"
}

private suspend fun labels(vararg names: StringResource) = names.map { getString(it) }

internal class RecordReader(private val request: ReportRequest) {
    private var skills: Map<Long?, String>? = null
    private val api = ApiServiceImpl

    suspend fun load(offset: Int, limit: Int): ReportPage {
        val path = request.path(offset, limit)
        return when (request.kind) {
            RecordKind.Overview -> overview(api.read<Summary>(path))
            RecordKind.Levels -> levels(api.read<LevelRules>(path))
            RecordKind.Coins -> coins(api.read<List<CoinEntry>>(path))
            RecordKind.Inventory -> inventory(api.read<List<InventoryEntry>>(path))
            RecordKind.Experience -> experience(api.read<List<ExperienceEntry>>(path))
            RecordKind.Steps -> steps(api.read<List<StepEntry>>(path))
        }
    }

    internal suspend fun overview(response: Summary): ReportPage {
        val data = if (response.activity?.consistent() == false) response.copy(activity = null) else response
        val metrics = listOf(
            Res.string.recx_completed to "${data.tasksCompleted} / ${data.tasksTotal}",
            Res.string.recx_rate to data.completionLabel,
            Res.string.recx_minutes to data.pomodoroMinutes,
            Res.string.recx_focus to data.focusCount,
            Res.string.recx_tomatoes to data.tomatoLabel,
            Res.string.recx_feelings to data.feelingsCount,
            Res.string.recx_purchases to data.coinPurchaseConsumed,
            Res.string.recx_interest to data.interestChanged,
            Res.string.recx_using to data.usingDays,
            Res.string.recx_companion to data.companionDays,
        )
        val activity = data.activity?.let {
            listOf(
                Res.string.stats_xp_gain to it.expGained,
                Res.string.stats_xp_loss to it.expLost,
                Res.string.stats_xp_net to it.netXp,
                Res.string.stats_items_gained to it.itemsGained,
                Res.string.stats_bought to it.itemsPurchased,
                Res.string.stats_loot to it.itemsFromLootBoxes,
                Res.string.stats_other to it.otherItems,
                Res.string.stats_consumed to it.consumed,
                Res.string.stats_used to it.itemsUsed,
                Res.string.stats_materials to it.itemsInSynthesis,
                Res.string.stats_boxes to it.boxesOpened,
            )
        }.orEmpty()
        val dates = if (request.period == null && data.start != null && data.start != Long.MIN_VALUE && data.end != null) {
            request.time(data.start, true) + " – " + request.time(data.end, true)
        } else ""
        return ReportPage(
            labels(Res.string.recx_metric, Res.string.recx_value),
            (metrics + activity).map { (label, value) -> listOf(getString(label), value.toString()) }, dates,
            summary = data,
        )
    }

    private suspend fun levels(data: LevelRules) = ReportPage(
        labels(Res.string.recx_band, Res.string.recx_per_level),
        data.levels.map { listOf("${it.levelStart} – ${it.levelEnd}", it.perLevelExp.toString()) },
        getString(if (data.custom) Res.string.recx_custom_levels else Res.string.recx_default_levels)
    )

    private suspend fun coins(entries: List<CoinEntry>) = ReportPage(
        labels(Res.string.recx_time, Res.string.recx_change, Res.string.recx_balance, Res.string.recx_savings, Res.string.recx_detail),
        entries.map {
            listOf(request.time(it.time), delta(it.value, it.isDecrease), it.totalValue.toString(),
                it.savingBalance?.toString().orEmpty(), it.content.orEmpty())
        }, firstId = entries.firstOrNull()?.id
    )

    private suspend fun inventory(entries: List<InventoryEntry>) = ReportPage(
        labels(Res.string.recx_time, Res.string.recx_change, Res.string.recx_item, Res.string.recx_detail),
        entries.map {
            listOf(request.time(it.time), delta(it.changeNumber.toLong(), it.isDecrease),
                it.itemName ?: "—", it.desc.orEmpty())
        }, firstId = entries.firstOrNull()?.id
    )

    private suspend fun experience(entries: List<ExperienceEntry>): ReportPage {
        if (skills == null && entries.any { it.skillIds.isNotEmpty() }) {
            skills = try {
                api.getSkills().associate { it.id to it.name }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyMap()
            }
        }
        val unknown = getString(Res.string.recx_unknown_skill)
        return ReportPage(
            labels(Res.string.recx_time, Res.string.recx_change, Res.string.recx_skill, Res.string.recx_xp_total, Res.string.recx_detail),
            entries.map { entry ->
                val names = entry.skillIds.mapIndexed { index, id ->
                    skills?.get(id) ?: entry.relatedAttributes.getOrNull(index) ?: unknown
                }.ifEmpty { entry.relatedAttributes }
                listOf(request.time(entry.time), delta(entry.value.toLong(), entry.isDecrease),
                    names.joinToString(" / "), entry.totalValue.toString(), entry.content.orEmpty())
            }, firstId = entries.firstOrNull()?.id
        )
    }

    private suspend fun steps(entries: List<StepEntry>): ReportPage {
        val yes = getString(Res.string.recx_yes)
        val no = getString(Res.string.recx_no)
        return ReportPage(
            labels(Res.string.recx_date, Res.string.recx_daily, Res.string.recx_total, Res.string.recx_reward,
                Res.string.recx_reward_level, Res.string.recx_manual),
            entries.map {
                listOf(request.time(it.date, true), it.dailyStepCount.toString(), it.totalStepCount.toString(),
                    if (it.isGotReward) yes else no, it.rewardLevel?.toString().orEmpty(), if (it.isUserInput) yes else no)
            }, firstId = entries.firstOrNull()?.id
        )
    }
}
