package net.lifeupapp.app

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Task
import net.lifeupapp.app.ui.page.history.HistorySearch
import net.lifeupapp.app.ui.page.history.HistoryStore
import net.lifeupapp.app.ui.view.PageState

internal suspend fun historyContractChecks() = coroutineScope {
    val host = "http://localhost:13276"
    fun row(id: Long) = Task.builder { setId(id); setEndTime(100) }
    val old = ApiServiceImpl.historyUrl(host, 50, 50, null, false, null, null, null)
    check(old.query == "offset=50&limit=50")
    val url = ApiServiceImpl.historyUrl(host, 50, 50, " A&B +%_ ", true, 0, 101, row(3))
    check(url.queryParameter("q") == "A&B +%_")
    check(url.queryParameter("before_time") == "100" && url.queryParameter("before_id") == "3")
    check(url.queryParameter("offset") == "0" && url.queryParameter("include_rewards") == "true")
    check(url.queryParameter("time_range_start") == "0" && url.queryParameter("time_range_end") == "101")

    val started = CompletableDeferred<Unit>()
    val blocked = CompletableDeferred<List<Task>>()
    val calls = mutableListOf<Pair<Int, Long?>>()
    val store = HistoryStore(this, {}) { offset, _, search, cursor ->
        calls += offset to cursor?.id
        when (search?.query) {
            "slow" -> { started.complete(Unit); blocked.await() }
            "none" -> emptyList()
            "older" -> listOf(row(1))
            else -> if (offset == 0) (51L downTo 2L).map(::row) else listOf(row(1))
        }
    }
    suspend fun ready() = withTimeout(3000) { store.state.first { !it.loading } }
    store.search(HistorySearch("slow"), true)
    withTimeout(3000) { started.await() }
    store.search(HistorySearch("older"), true)
    check(ready().items.single().id == 1L)
    blocked.complete(listOf(row(4)))
    store.search(HistorySearch("none"), true)
    check(ready().pageState == PageState.Empty)
    store.search(HistorySearch(), true)
    check(ready().items.size == 50)
    store.load(append = true)
    check(ready().items.size == 51 && calls.last() == (50 to 2L))
    store.search(null, true)
    check(ready().hasMore)
    store.load(append = true)
    check(ready().items.size == 51 && calls.last() == (50 to null))
    val count = calls.size
    store.search(HistorySearch(), false)
    check(ready().pageState is PageState.Error && calls.size == count)
}
