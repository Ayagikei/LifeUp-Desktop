@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package net.lifeupapp.app

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.data.Task
import net.lifeupapp.app.ui.component.PagedAppList
import net.lifeupapp.app.ui.connectionUrl
import net.lifeupapp.app.ui.page.feelings.FeelingsStore
import net.lifeupapp.app.ui.page.history.HistorySearch
import net.lifeupapp.app.ui.page.history.HistoryStore
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.*
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.Feelings
import net.lifeupapp.app.ui.page.feelings.FeelingsContent
import net.lifeupapp.app.ui.theme.AppTheme
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.getString
import org.jetbrains.skia.Surface

internal suspend fun pagingChecks() = withContext(Dispatchers.Main) {
    val surface = Surface.makeRasterN32Premul(820, 530)
    val host = TestScene(coroutineContext, IntSize(820, 530))
    val list = LazyListState()
    val samples = (1L..65).map {
        Feelings(it, "Journal entry $it", it == 2L, "", 1798857000000L - it * 60000, emptyList(), 2)
    }
    val history = (105L downTo 1L).map {
        Task.builder { setId(it); setName("Task $it"); setEndTime(1798857000000L); setStatus(1) }
    }
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val calls = CopyOnWriteArrayList<String>()
    val fail = AtomicBoolean()
    val releasePage = CountDownLatch(1)
    server.createContext("/") { exchange ->
        exchange.use {
            val uri = it.requestURI
            calls += uri.toString()
            val query = uri.query.split('&').associate { pair -> pair.substringBefore('=') to pair.substringAfter('=') }
            val offset = query.getValue("offset").toInt()
            val limit = query.getValue("limit").toInt()
            if (uri.path == "/feelings" && offset == 30) check(releasePage.await(20, TimeUnit.SECONDS))
            val data = when (uri.path) {
                "/feelings" -> Json.encodeToString(samples.drop(offset).take(limit))
                "/history" -> {
                    val before = query["before_id"]?.toLong() ?: Long.MAX_VALUE
                    Json.encodeToString(history.filter { row -> row.id!! < before }.drop(offset).take(limit))
                }
                else -> error("Unexpected request")
            }
            val bytes = """{"code":200,"message":"ok","data":$data}""".toByteArray()
            it.sendResponseHeaders(if (fail.get()) 500 else 200, bytes.size.toLong())
            it.responseBody.write(bytes)
        }
    }
    server.start()
    OkHttpClientHolder.connect(checkNotNull(connectionUrl("127.0.0.1", server.address.port.toString())), "")
    val journal = FeelingsStore(this) { error("No attachments") }
    suspend fun frame() {
        repeat(5) {
            host.render(surface.canvas.asComposeCanvas())
            delay(16)
        }
    }
    suspend fun settle() {
        frame()
        withTimeout(10000) { while (journal.fetching) delay(10) }
        frame()
    }
    suspend fun wheel(amount: Float) {
        val point = Offset(355f, 285f)
        host.scene.sendPointerEvent(PointerEventType.Move, point, type = PointerType.Mouse)
        host.scene.sendPointerEvent(PointerEventType.Scroll, point, scrollDelta = Offset(0f, amount), type = PointerType.Mouse)
        frame()
    }
    fun snapshot(name: String) {
        val dir = System.getenv("LIFEUP_DESKTOP_SCREENSHOTS") ?: return
        surface.makeImageSnapshot().use { image ->
            checkNotNull(image.encodeToData()).use { java.io.File(dir, "$name.png").writeBytes(it.bytes) }
        }
    }
    fun SemanticsNode.tree(): List<SemanticsNode> = listOf(this) + children.flatMap { it.tree() }
    fun nodes() = host.roots.flatMap { it.semanticsOwner.rootSemanticsNode.tree() }
    suspend fun search(text: String) {
        val field = nodes().first { it.config.contains(SemanticsActions.SetText) }
        check(field.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(text)) == true)
        frame()
    }
    suspend fun click(label: String) {
        val target = nodes().first { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true)
        }
        check(target.config[SemanticsActions.OnClick].action?.invoke() == true)
        frame()
    }
    try {
        host.scene.setContent {
            AppTheme {
                val state = journal.state
                FeelingsContent(items = state.feelings, onItemClicked = {}, onEditClicked = {},
                    onFavoriteClicked = {}, onDeleteClicked = {}, onExportClicked = {}, onRefreshClick = journal::onRefresh,
                    onAttachmentClicked = {}, onAddClicked = {}, onLoadMore = journal::loadMore,
                    hasMore = state.hasMore, loading = journal.fetching, moreError = state.moreError,
                    pageState = state.pageState, listState = list)
            }
        }
        settle()
        val first = "/feelings?offset=0&limit=30"
        check(calls == listOf(first) && journal.state.feelings.size == 30)
        search("no matches")
        check(calls.size == 1) { "Filtering without scrolling requested $calls" }
        search("")
        click(getString(Res.string.desk_fav))
        check(calls.size == 1)
        click(getString(Res.string.desk_all))
        list.scrollToItem(12)
        frame()
        check(calls.size == 1)
        withTimeout(10000) {
            while (calls.size == 1) wheel(6f)
        }
        val last = list.layoutInfo.visibleItemsInfo.last().index
        check(last >= 28 && journal.fetching)
        repeat(3) { wheel(5f) }
        check(calls.size == 2 && journal.state.nextOffset == 30)
        list.scrollToItem(30)
        frame()
        val anchor = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
        snapshot("journal-pending")
        releasePage.countDown()
        settle()
        println("Journal wheel: triggered near row ${last + 1}, offsets before and after wait: 30, ${journal.state.nextOffset}")
        check(calls == listOf(first, "/feelings?offset=30&limit=30"))
        check(anchor == (list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset))
        snapshot("journal-loaded")
        list.scrollToItem(58)
        settle()
        check(calls.size == 3 && calls.last() == "/feelings?offset=60&limit=30")
        list.scrollToItem(64)
        frame()
        check(calls.size == 3 && journal.state.feelings == samples)
        click(getString(Res.string.desk_refresh))
        settle()
        check(list.firstVisibleItemIndex == 0 && calls.size == 4 && calls.last() == first) { "Refresh replayed the old tail: $calls" }
        fail.set(true)
        click(getString(Res.string.desk_refresh))
        settle()
        check(journal.state.feelings.size == 30) { "Failed refresh discarded journal entries" }
        check(journal.state.failed)
        journal.dismissMessage() // FeelingsScreen consumes the refresh banner outside FeelingsContent.
        fail.set(false)
        journal.onRefresh()
        settle()
        fail.set(true)
        list.scrollToItem(29)
        settle()
        check(journal.state.moreError && journal.state.feelings == samples.take(30))
        check(!journal.state.failed) { "A global error banner would cover the inline retry action" }
        val readFailed = getString(Res.string.link_read_failed)
        check(nodes().any { it.config.getOrNull(SemanticsProperties.Text)?.any { label -> label.text == readFailed } == true })
        fail.set(false)
        click(getString(Res.string.desk_retry))
        settle()
        check(!journal.state.moreError && journal.state.feelings == samples.take(60))
        check(calls.takeLast(2) == List(2) { "/feelings?offset=30&limit=30" })
        click(getString(Res.string.desk_fav))
        check(calls.size == 8)
        click(getString(Res.string.load_more))
        settle()
        check(calls.size == 9 && journal.state.feelings == samples && !journal.state.hasMore)
        println("Journal: $calls")
        calls.clear()

        val store = HistoryStore(this, {})
        val rows = LazyListState()
        store.search(HistorySearch(), true)
        host.scene.setContent {
            AppTheme {
                val state by store.state.collectAsState()
                PagedAppList(rows, state.hasMore, state.loading, { store.load(append = true) }, failed = state.moreError) {
                    items(state.items) { task -> androidx.compose.material.Text(task.name) }
                }
            }
        }
        suspend fun historyFrame() {
            frame()
            withTimeout(10000) { while (store.state.value.loading) delay(10) }
            frame()
        }
        historyFrame()
        check(calls.single() == "/history?offset=0&limit=50")
        wheel(2f)
        check(rows.canScrollBackward && calls.size == 1)
        fail.set(true)
        withTimeout(10000) {
            while (calls.size == 1) wheel(5f)
        }
        historyFrame()
        check(store.state.value.moreError && store.state.value.items.size == 50)
        rows.scrollToItem(10)
        frame()
        rows.scrollToItem(48)
        frame()
        check(calls.size == 2)
        fail.set(false)
        click(getString(Res.string.desk_retry))
        historyFrame()
        check(calls[1] == calls[2] && calls[2].endsWith("before_time=1798857000000&before_id=56"))
        rows.scrollToItem(98)
        historyFrame()
        check(calls.size == 4 && calls.last().endsWith("before_id=6"))
        check(store.state.value.items == history && !store.state.value.hasMore)
        fail.set(true)
        store.load()
        historyFrame()
        check(store.state.value.refreshError && store.state.value.items == history) { "Failed refresh discarded task history" }
        fail.set(false)
        store.load()
        historyFrame()
        check(store.state.value.items == history.take(50) && !store.state.value.refreshError)
        println("History: $calls")
    } finally {
        releasePage.countDown()
        server.stop(0)
        host.close()
        surface.close()
    }
}
