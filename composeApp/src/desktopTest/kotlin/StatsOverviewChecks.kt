@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
package net.lifeupapp.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeout
import net.lifeupapp.app.base.OkHttpClientHolder
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Paint
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.ui.page.save.records.*
import net.lifeupapp.app.ui.theme.AppTheme
import net.lifeupapp.app.ui.theme.ThemeStyle
import org.jetbrains.compose.resources.getString
import org.jetbrains.skia.Surface
import java.io.File
import java.text.NumberFormat

internal suspend fun statsOverviewChecks() {
    val sample = Summary(
        tomatoes = 5, tomatoesExact = 5.125, pomodoroMinutes = 143, focusCount = 7,
        tasksCompleted = 5, tasksTotal = 8, taskCompleteRate = .625, feelingsCount = 3,
        activity = StatisticsActivity(780, 165, 32, 14, 6, 8, 4, 2),
        usingDays = 108, companionDays = 154, interestChanged = -17, coinPurchaseConsumed = 296,
    )
    check(sample.completionLabel == NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }.format(.625))
    check(sample.tomatoLabel == "5.125" && sample.copy(tomatoesExact = null).tomatoLabel == "5")
    val empty = sample.copy(
        tomatoes = 0, tomatoesExact = 0.0, pomodoroMinutes = 0, focusCount = 0,
        tasksCompleted = 0, tasksTotal = 0, taskCompleteRate = 0.0, feelingsCount = 0,
        activity = StatisticsActivity(0, 0, 0, 0, 0, 0, 0, 0),
        interestChanged = 0, coinPurchaseConsumed = 0,
    )
    check(empty.completionLabel == "—" && empty.tomatoLabel == "0")
    val reader = RecordReader(ReportRequest(RecordKind.Overview, null))
    val legacy = sample.copy(activity = null)
    val oldRows = reader.overview(legacy).rows
    val activity = checkNotNull(sample.activity)
    val invalid = reader.overview(sample.copy(activity = activity.copy(itemsGained = 1)))
    check(invalid.summary?.activity == null && invalid.rows == oldRows)
    val large = reader.overview(sample.copy(activity = activity.copy(itemsUsed = Long.MAX_VALUE)))
    check(large.rows.any { it.last() == "9223372036854775813" })
    val rows = reader.overview(sample).rows
    check(oldRows.size == 10 && rows.take(oldRows.size) == oldRows)
    check(rows.drop(10).map { it.last() } == listOf("780", "165", "615", "32", "14", "6", "12", "14", "8", "4", "2"))
    checkCustomCoin(sample, reader)
    renderStats(legacy, IntSize(960, 620), ThemeStyle.MODERN, false, "stats-legacy")
    renderStats(sample.copy(activity = StatisticsActivity(0, 8, 10, 0, 10, 0, 0, 0)),
        IntSize(720, 920), ThemeStyle.MODERN, false, "stats-single")
    renderStats(sample, IntSize(960, 740), ThemeStyle.MODERN, false, "stats-wide")
    renderStats(sample, IntSize(348, 1900), ThemeStyle.JOURNAL, true, "stats-narrow")
    renderStats(empty, IntSize(540, 1420), ThemeStyle.JOURNAL, false, "stats-empty")
}

private const val MINT = 0xFF00C594.toInt()

private suspend fun checkCustomCoin(sample: Summary, reader: RecordReader) {
    val uri = "content://net.sarasarasa.lifeup.provider/custom/custom_coin.webp"
    val data = sample.copy(coinIconUri = uri)
    check(reader.overview(data).rows == reader.overview(sample).rows)
    val hits = AtomicInteger()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val origin = checkNotNull(net.lifeupapp.app.ui.connectionUrl("127.0.0.1", server.address.port.toString()))
    val image = Surface.makeRasterN32Premul(40, 40).use { surface ->
        Paint().use { paint ->
            paint.color = MINT
            surface.canvas.drawCircle(20f, 20f, 20f, paint)
            paint.color = 0xFFFFFFFF.toInt()
            surface.canvas.rotate(45f, 20f, 20f)
            surface.canvas.drawRect(org.jetbrains.skia.Rect.makeXYWH(12f, 12f, 16f, 16f), paint)
        }
        surface.makeImageSnapshot().use { checkNotNull(it.encodeToData(EncodedImageFormat.PNG)).use { encoded -> encoded.bytes } }
    }
    server.createContext("/files/") { exchange ->
        exchange.use {
            if (it.requestURI.path != "/files/$uri" || it.requestHeaders.getFirst("Authorization") != "fixture") {
                it.sendResponseHeaders(403, -1)
                return@use
            }
            val count = hits.incrementAndGet()
            if (count == 3) OkHttpClientHolder.connect(origin, "replacement")
            val bytes = if (count == 2) byteArrayOf(1, 2) else image
            it.sendResponseHeaders(200, bytes.size.toLong())
            it.responseBody.write(bytes)
        }
    }
    server.start()
    try {
        OkHttpClientHolder.connect(origin, "fixture")
        val session = OkHttpClientHolder.generation
        check(loadCoinIcon("https://example.invalid/icon", session) == null)
        renderStats(data, IntSize(960, 740), ThemeStyle.MODERN, false, "stats-custom")
        check(hits.get() == 1)
        renderStats(data, IntSize(960, 740), ThemeStyle.MODERN, false, "stats-invalid")
        check(hits.get() == 2)
        check(loadCoinIcon(uri, session) == null && hits.get() == 3)
    } finally {
        server.stop(0)
    }
}

private suspend fun renderStats(data: Summary, size: IntSize, style: ThemeStyle, dark: Boolean, name: String) =
    withContext(Dispatchers.Main) {
        val host = TestScene(coroutineContext, size, Density(1f, if (dark) 1.2f else 1f))
        val scene = host.scene
        val roots = host.roots
        try {
            Surface.makeRasterN32Premul(size.width, size.height).use { surface ->
                scene.setContent {
                    AppTheme(style = style, useDarkTheme = dark) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colors.background).padding(12.dp)) {
                            AppCard { StatsOverview(data) }
                        }
                    }
                }
                repeat(3) {
                    host.render(surface.canvas.asComposeCanvas())
                    delay(20)
                }
                if (name == "stats-custom") {
                    withTimeout(5000) {
                        while (true) {
                            host.render(surface.canvas.asComposeCanvas())
                            val painted = surface.makeImageSnapshot().use { image ->
                                org.jetbrains.skia.Bitmap.makeFromImage(image).use { bitmap ->
                                    (0 until size.width).count { x ->
                                        (0 until size.height).any { y -> bitmap.getColor(x, y) == MINT }
                                    }
                                }
                            }
                            if (painted > 32) break // Both money metrics use the same downloaded image.
                            delay(20)
                        }
                    }
                }
                fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap { nodes(it) }
                val all = roots.flatMap { nodes(it.semanticsOwner.rootSemanticsNode) }
                val labels = all.mapNotNull { node ->
                    val text = node.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text ?: return@mapNotNull null
                    check(!node.boundsInRoot.isEmpty) { "$name: invisible text $text" }
                    text
                }
                val progress = all.mapNotNull { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current }
                check(labels.containsAll(listOf(data.completionLabel, getString(Res.string.recx_all), "108", "154")))
                check((getString(Res.string.stats_xp_net) in labels) == (data.activity != null))
                data.activity?.let {
                    check(labels.containsAll(listOf(it.netXp.toString(), it.otherItems.toString(), it.consumed.toString())))
                }
                if (data.tasksTotal == 0) {
                    check(progress.isEmpty() && "0 / 0" in labels && getString(Res.string.cycle_minutes, 0) in labels)
                } else {
                    check(progress.single() == .625f)
                    val duration = getString(Res.string.stats_hours_minutes, 2, 23)
                    check(labels.containsAll(listOf("5 / 8", "5.125", "7", "3", "296", "-17", duration)))
                    val rate = all.first { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == data.completionLabel }
                    val focus = all.first { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == duration }
                    if (size.width < 400) check(focus.boundsInRoot.top > rate.boundsInRoot.bottom)
                    else check(focus.boundsInRoot.left > rate.boundsInRoot.right)
                }
                System.getenv("LIFEUP_DESKTOP_SCREENSHOTS")?.let { dir ->
                    surface.makeImageSnapshot().use { image ->
                        checkNotNull(image.encodeToData()).use { File(dir, "$name.png").writeBytes(it.bytes) }
                    }
                }
            }
        } finally {
            host.close()
        }
    }
