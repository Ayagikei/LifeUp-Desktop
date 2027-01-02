package net.lifeupapp.app.ui.component

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.ui.page.list.taskResult

// The sidebar, status page and reward labels use one phone's attributes and one in-flight read.
@Stable
internal class SkillDirectory(
    private val scope: CoroutineScope,
    private val fetch: suspend () -> List<Skill> = ApiServiceImpl::getSkills,
    private val now: () -> Long = System::nanoTime,
) {
    var labels by mutableStateOf<Map<Long, Skill>>(emptyMap())
        private set
    var byId by mutableStateOf<Map<Long, Skill>>(emptyMap())
        private set
    var failed by mutableStateOf(false)
        private set
    private var read: Deferred<Result<List<Skill>>>? = null
    private var readAt = 0L

    val highest by derivedStateOf {
        if (failed) emptyList() else byId.values.sortedWith(compareByDescending<Skill> { it.level }.thenBy { it.order }).take(3)
    }

    fun request(refresh: Boolean = false): Deferred<Result<List<Skill>>> {
        read?.let { current ->
            if (current.isActive || !refresh && now() - readAt < 60_000_000_000L) return current
        }
        return scope.async {
            val result = taskResult { fetch() }
            ensureActive()
            val resolved = result.map { list ->
                list.map { skill -> if (skill.icon.isBlank()) skill else skill.copy(icon = ApiServiceImpl.getIconUrl(skill.icon)) }
            }
            resolved.onSuccess { list ->
                labels = list.mapNotNull { skill -> skill.id?.let { it to skill } }.toMap()
                byId = labels.filterValues { it.status != 1 }
            }
            failed = resolved.isFailure
            readAt = now()
            resolved.map { it.filter { skill -> skill.status != 1 } }
        }.also { read = it }
    }

    fun invalidate() {
        read?.cancel()
        read = null
    }

    fun afterReward() {
        if (read == null) return
        invalidate()
        request()
    }

    fun disconnect() {
        invalidate()
        labels = emptyMap()
        byId = emptyMap()
        failed = false
    }
}
