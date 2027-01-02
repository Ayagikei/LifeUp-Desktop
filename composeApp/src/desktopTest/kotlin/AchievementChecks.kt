package net.lifeupapp.app

import net.lifeupapp.app.ui.page.achievement.*
import net.lifeupapp.app.datasource.data.Achievement
import net.lifeupapp.app.datasource.data.AchievementCategory
import net.lifeupapp.app.datasource.data.AchievementCondition
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.IOException

internal suspend fun achievementChecks() {
    claimChecks()
    unlockModeChecks()
    inlineActionChecks()
    val user = AchievementCategory.builder { setId(4) }
    val system = user.copy(id = 5, type = AchievementCategory.AchievementType.SYSTEM.type)
    check(listOf(system, user, user.copy(id = null)).userLists() == listOf(user))
    check(listOf(system).userLists().isEmpty())
    check(claimParams(4) == listOf("id" to "4", "claim_only" to "true"))
    val existing = listOf(ConditionRow(20, target = "10", id = 77))
    check(existing.single().canTrigger(existing))
    check(!existing.single().copy(target = "11").canTrigger(existing))
    check(!existing.single().canTrigger(existing + existing))
    check(!ConditionRow(513).canTrigger(listOf(ConditionRow(513))))
    check(existing.conditionJson(true) == """[{"id":77,"type":20,"target":10}]""")
    check(existing.conditionJson(false) == """[{"type":20,"target":10}]""")
    check(achievementSkillParams(8, setOf(4L, 5L), setOf(4L, 5L)) == emptyList<Pair<String, String>>())
    check(achievementSkillParams(8, emptySet(), emptySet(), 0) == null)
    check(achievementSkillParams(8, emptySet(), setOf(5L), 8) == null)
    check(achievementSkillParams(8, emptySet(), emptySet(), 8)?.isEmpty() == true)
    check(achievementSkillParams(0, emptySet(), setOf(5L), 8) == listOf("skills" to "[]"))
    val secret = Achievement.builder {
        setName("answer")
        setDesc("details")
        setIconUri("picture")
        setItemId(3L)
        setCoin(42)
    }.copy(secret = true, skills = listOf(5L))
    val hidden = secret.forDisplay()
    check(hidden.name == "???" && hidden.desc.isEmpty() && hidden.iconUri.isEmpty())
    check(hidden.secretMasked == true && hidden.rewardLines().isEmpty() && hidden.coin == 0L && hidden.skills == null)
    check(secret.copy(status = 1).forDisplay().name == "answer")
    check(secret.copy(secret = null).forDisplay().name == "answer")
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

private suspend fun inlineActionChecks() = withContext(Dispatchers.Main) {
    val category = AchievementCategory.builder { setId(4) }
    val locked = Achievement.builder { setId(1); setCategoryId(4) }
    val pending = locked.copy(id = 2, status = 1)
    val original = AchievementStore.State(listOf(category), category, listOf(locked, pending), session = 7)
    val fresh = original.copy(achievements = original.achievements.map { it.copy() }, modes = UnlockModes())
    check(fresh.achievements == original.achievements && fresh.achievements.first() !== locked)
    check(fresh.claimTarget(pending) === fresh.achievements.last())
    check(fresh.manualTarget(locked) == null)
    fresh.modes.record(1, emptyList())
    check(fresh.manualTarget(locked) == 1L)
    check(fresh.claimTarget(pending.copy(unclaimedCount = 0)) == null)
    check(fresh.manualTarget(locked.copy(categoryId = 5)) == null)
    val duplicate = fresh.copy(achievements = fresh.achievements + original.achievements)
    check(duplicate.claimTarget(pending) == null && duplicate.manualTarget(locked) == null)
    val stale = fresh.copy(achievements = listOf(locked.copy(secretMasked = true), pending.copy(status = 2)))
    check(stale.claimTarget(pending) == null && stale.manualTarget(locked) == null)

    var session = 7L
    suspend fun eligible(
        rows: List<Achievement>,
        conditions: suspend (Long) -> List<AchievementCondition> = { emptyList() },
    ) = fresh.stillManual(1, conditions, { if (it == 4L) rows else emptyList() }, { session })
    check(eligible(listOf(locked.copy())))
    check(!eligible(emptyList()) && !eligible(listOf(locked, locked)))
    for (changed in listOf(locked.copy(secretMasked = true), locked.copy(secret = true),
        locked.copy(status = 1), locked.copy(status = 2), locked.copy(categoryId = 5), locked.copy(type = 1))) {
        check(!eligible(listOf(changed)))
    }
    check(!eligible(listOf(locked)) { listOf(AchievementCondition(progress = 0)) })
    check(!eligible(listOf(locked)) { throw IOException("Offline") })
    check(!fresh.stillManual(1, { emptyList() }, { throw IOException("Offline") }, { session }))
    check(!fresh.stillManual(1, { emptyList() }, { session++; listOf(locked) }, { session }))
    check(!eligible(listOf(locked)))
    session = 7L
    check(!eligible(listOf(locked)) { session++; emptyList() })
}

private suspend fun unlockModeChecks() = withContext(Dispatchers.Main) {
    val locked = Achievement.builder { setId(1); setProgress(0) }
    val reads = mutableListOf<Long>()
    val modes = UnlockModes { id ->
        reads.add(id)
        when (id) {
            1L -> emptyList()
            2L -> listOf(AchievementCondition(progress = 0))
            else -> throw IOException("Offline")
        }
    }
    check(!locked.canComplete(modes[1]))
    repeat(2) {
        modes.resolve(locked)
        modes.resolve(locked.copy(id = 2))
        modes.resolve(locked.copy(id = 3))
        modes.resolve(locked.copy(id = 4, secret = true))
        modes.resolve(locked.copy(id = 5, secretMasked = true))
        modes.resolve(locked.copy(id = 6, type = 1))
    }
    check(reads == listOf(1L, 2L, 3L))
    check(modes[1] == UnlockMode.MANUAL && locked.canComplete(modes[1]))
    check(modes[2] == UnlockMode.AUTOMATIC && !locked.canComplete(modes[2]))
    check(modes[3] == UnlockMode.UNKNOWN && !locked.canComplete(modes[3]))
    check(!locked.copy(secret = true).canComplete(modes[1]))
    check(!locked.copy(status = 1).canComplete(modes[1]))
    var inFlight = 0
    var peak = 0
    val bounded = UnlockModes {
        peak = maxOf(peak, ++inFlight)
        yield()
        inFlight--
        emptyList()
    }
    (1L..12L).map { id -> launch { bounded.resolve(locked.copy(id = id)) } }.joinAll()
    check(peak in 1..3)
}
private suspend fun claimChecks() = withContext(Dispatchers.Main) {
    fun row(id: Long, state: Int, type: Int = 0) = Achievement.builder {
        setId(id); setStatus(state); setType(type); setCategoryId(4)
    }
    val visible = listOf(row(1, 0), row(2, 1), row(2, 1), row(3, 2), row(4, 1, 1),
        row(5, 1), row(6, 1), row(7, 1), row(0, 1))
    check(visible.pendingIds().toList() == listOf(2L, 5L, 6L, 7L))
    check(!row(2, 1).copy(unclaimedCount = 0).canClaim())
    check(!row(2, 1).copy(secretMasked = true).canClaim())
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
    val singles = mutableListOf<Long>()
    val singleGate = CompletableDeferred<Unit>()
    val single = AchievementClaims(this, load = { singleGate.await(); fresh }, claim = { id -> singles.add(id); response(id) }) {}
    single.collect(4, listOf(row(2, 1)))
    single.collect(4, visible)
    check(single.busy && single.total == 1)
    singleGate.complete(Unit)
    awaitEnd(single)
    check(singles == listOf(2L) && single.outcome == ClaimOutcome(1, 0, 0))
    single.collect(4, listOf(row(5, 1)))
    awaitEnd(single)
    check(singles == listOf(2L) && single.outcome == ClaimOutcome(0, 1, 0))
    val strict = AchievementClaims(this, load = { fresh }, claim = { id ->
        buildJsonObject {
            put("id", id)
            put("status", 2)
            put("claimedCount", if (id == 2L) 3 else 0)
        }
    }) {}
    strict.collect(4, visible, claimOnly = true)
    awaitEnd(strict)
    check(strict.outcome == ClaimOutcome(1, 3, 0))
    strict.collect(4, visible, claimOnly = false)
    awaitEnd(strict)
    check(strict.outcome == ClaimOutcome(1, 3, 0))
    var reads = 0
    val claimed = mutableListOf<Long>()
    val changed = AchievementClaims(this, load = {
        if (reads++ == 0) fresh else listOf(row(2, 2), row(7, 0))
    }, claim = { id -> claimed.add(id); response(id) }) {}
    changed.collect(4, visible)
    awaitEnd(changed)
    check(reads == 2 && claimed == listOf(2L) && changed.outcome == ClaimOutcome(1, 3, 0))
    val incomplete = AchievementClaims(this, { fresh }, { response(it) }) {}
    incomplete.collect(4, visible, claimOnly = true)
    awaitEnd(incomplete)
    check(incomplete.outcome == ClaimOutcome(0, 2, 2))
    queue.collect(4, visible)
    queue.collect(4, visible)
    check(queue.busy && calls.isEmpty())
    gate.complete(Unit)
    awaitEnd(queue)
    check(calls == listOf(2L, 7L) && reloads == 1 && queue.outcome == ClaimOutcome(1, 2, 1))
    var session = 4L
    val switched = AchievementClaims(this, load = { visible }, claim = { id ->
        session++
        calls.add(id)
        response(id)
    }, generation = { session }) { error("Old connection refreshed") }
    switched.collect(4, visible)
    awaitEnd(switched)
    check(calls == listOf(2L, 7L, 2L) && switched.outcome == null)
    val missing = AchievementClaims(this, { throw IOException("Offline") }, { error("Unexpected write") }) {}
    missing.collect(4, visible)
    awaitEnd(missing)
    check(missing.outcome == ClaimOutcome(0, 0, 4))
    val ok = AchievementClaims(this, { visible }, { id -> response(id) }) { reloads++ }
    ok.collect(4, visible)
    awaitEnd(ok)
    check(ok.outcome == ClaimOutcome(4, 0, 0) && reloads == 2)
}
