package net.lifeupapp.app.ui.page.achievement

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Achievement
import net.lifeupapp.app.ui.page.status.request

internal fun Achievement.canComplete(mode: UnlockMode?) = mode == UnlockMode.MANUAL && status == 0 &&
    isNormalAchievement() && (id ?: 0) > 0 && secret != true && secretMasked != true

internal fun Achievement.canClaim() = isNormalAchievement() && status == 1 && (id ?: 0) > 0 &&
    secretMasked != true && (unclaimedCount ?: 1) > 0

internal fun List<Achievement>.pendingIds(): Set<Long> = mapNotNullTo(linkedSetOf()) {
    if (it.canClaim()) it.id else null
}

internal fun claimParams(id: Long) = listOf("id" to id.toString(), "claim_only" to "true")

internal data class ClaimOutcome(val confirmed: Int, val skipped: Int, val unconfirmed: Int)

internal class AchievementClaims(
    private val scope: CoroutineScope,
    private val load: suspend (Long) -> List<Achievement> = ApiServiceImpl::getAchievement,
    private val claim: suspend (Long) -> Map<String, JsonElement> = { id ->
        ApiServiceImpl.callApiWithResult("complete_achievement", claimParams(id)).rawData
    },
    private val generation: () -> Long = { OkHttpClientHolder.generation },
    private val refresh: () -> Unit,
) {
    var busy by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<ClaimOutcome?>(null)
        private set
    var total by mutableIntStateOf(0)
        private set
    var checked by mutableIntStateOf(0)
        private set

    fun clear() { if (!busy) outcome = null }

    fun collect(category: Long, shown: List<Achievement>, claimOnly: Boolean = false) {
        if (busy) return
        val requested = shown.pendingIds()
        if (requested.isEmpty()) return
        val session = generation()
        outcome = null
        total = requested.size
        checked = 0
        busy = true
        scope.launch {
            var confirmed = 0
            var skipped = 0
            var attempted = false
            try {
                // This endpoint also unlocks manual achievements. Only send IDs still pending
                // on the same phone and in the same list as the original selection.
                suspend fun freshIds() = request { load(category).filter { it.categoryId == category }.pendingIds() }.getOrNull()
                val fresh = freshIds()
                if (fresh != null) {
                    val eligible = requested.intersect(fresh)
                    skipped = requested.size - eligible.size
                    for (id in eligible) {
                        ensureActive()
                        if (session != generation()) return@launch
                        // Legacy phones also unlock manual achievements. Recheck after each earlier claim.
                        if (!claimOnly && attempted) {
                            val remaining = freshIds() ?: break
                            if (session != generation()) return@launch
                            if (id !in remaining) {
                                skipped++
                                continue
                            }
                        }
                        attempted = true
                        val data = request { claim(id) }.getOrNull() ?: break
                        if ((data["id"] as? JsonPrimitive)?.longOrNull == id) {
                            val count = (data["claimedCount"] as? JsonPrimitive)?.intOrNull
                            when {
                                count == 0 -> skipped++
                                count != null && count > 0 -> confirmed++
                                !claimOnly && "claimedCount" !in data &&
                                    (data["status"] as? JsonPrimitive)?.intOrNull == 2 -> confirmed++
                            }
                        }
                        checked++
                    }
                }
                ensureActive()
                if (session == generation()) {
                    outcome = ClaimOutcome(confirmed, skipped, requested.size - skipped - confirmed)
                    if (attempted || skipped > 0) refresh()
                }
            } finally {
                busy = false
            }
        }
    }
}
