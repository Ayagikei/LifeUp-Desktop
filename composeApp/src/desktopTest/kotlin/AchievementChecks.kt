package net.lifeupapp.app

import net.lifeupapp.app.ui.page.achievement.*
import net.lifeupapp.app.datasource.data.Achievement
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.IOException

internal suspend fun achievementChecks() {
    claimChecks()
    check(achievementSkillParams(8, emptySet()) == null)
    check(achievementSkillParams(8, null)?.isEmpty() == true)
    check(achievementSkillParams(8, setOf(3L, 7L, 3L)) == listOf("skills" to "3", "skills" to "7"))
    check(achievementSkillParams(0, setOf(3L))?.isEmpty() == true)
    check(achievementSkillParams(0, emptySet())?.isEmpty() == true)
    check(achievementSkillParams(-1, emptySet())?.isEmpty() == true)

    for (type in conditionLabels.keys) {
        val row = ConditionRow(type, 11L, "0")
        check(row.valid == (type !in 500..515)) { "Unexpected zero target rule for $type" }
        check(row.copy(target = "-1").valid)
        check(!row.copy(target = "").valid)
        check(!row.copy(target = "2147483648").valid)
    }
    check(listOf(ConditionRow(516, target = "0")).conditionJson() == """[{"type":516,"target":0}]""")
    check(listOf(ConditionRow(513, target = "-3")).conditionJson() == """[{"type":513,"target":-3}]""")
    check(runCatching { listOf(ConditionRow(515, target = "0")).conditionJson() }.exceptionOrNull() is IllegalArgumentException)
}

private suspend fun claimChecks() = withContext(Dispatchers.Main) {
    fun row(id: Long, state: Int, type: Int = 0) = Achievement.builder {
        setId(id); setStatus(state); setType(type); setCategoryId(4)
    }
    val visible = listOf(row(1, 0), row(2, 1), row(2, 1), row(3, 2), row(4, 1, 1),
        row(5, 1), row(6, 1), row(7, 1), row(0, 1))
    check(visible.pendingIds().toList() == listOf(2L, 5L, 6L, 7L))
    val fresh = listOf(row(1, 1), row(2, 1), row(5, 2), row(6, 0), row(7, 1))
    val calls = mutableListOf<Long>()
    var reloads = 0
    fun response(id: Long) = buildJsonObject { put("id", id); put("status", 2) }
    val gate = CompletableDeferred<Unit>()
    val queue = AchievementClaims(this, load = { check(it == 4L); gate.await(); fresh }, claim = { id ->
        calls.add(id)
        if (id == 7L) throw IOException("Lost reply")
        response(id)
    }) { reloads++ }
    suspend fun awaitEnd(batch: AchievementClaims) = withTimeout(3000) { while(batch.busy) delay(5) }
    queue.collect(4, visible)
    queue.collect(4, visible)
    check(queue.busy && calls.isEmpty())
    gate.complete(Unit)
    awaitEnd(queue)
    check(calls == listOf(2L, 7L) && reloads == 1 && queue.outcome == ClaimOutcome(1, 2, 1))
    var session = 4L
    val switched = AchievementClaims(this, load = { visible }, claim = {
        session++
        calls.add(it)
        response(it)
    }, generation = { session }) { error("Old connection refreshed") }
    switched.collect(4, visible)
    awaitEnd(switched)
    check(calls == listOf(2L, 7L, 2L) && switched.outcome == null)
    val missing = AchievementClaims(this, { throw IOException("Offline") }, { error("Unexpected write") }) {}
    missing.collect(4, visible)
    awaitEnd(missing)
    check(missing.outcome == ClaimOutcome(0, 0, 4))
    val ok = AchievementClaims(this, { visible }, { response(it) }) { reloads++ }
    ok.collect(4, visible)
    awaitEnd(ok)
    check(ok.outcome == ClaimOutcome(4, 0, 0) && reloads == 2)
}
