package net.lifeupapp.app.ui.page.save.records

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

private const val EXPORT_PAGE_SIZE = 200

internal fun markdownCell(value: String): String = buildString {
    for (ch in value.replace("\r\n", "\n")) {
        when (ch) {
            '\n', '\r' -> append("<br>")
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '|', '\\', '[', ']', '*', '_', '`', '~', '!' -> append('\\').append(ch)
            else -> append(ch)
        }
    }
}

private fun Appendable.tableRow(values: List<String>) {
    appendLine(values.joinToString(" | ", "| ", " | ", transform = ::markdownCell))
}

internal suspend fun Appendable.writeLedger(
    paged: Boolean,
    load: suspend (Int, Int) -> ReportPage,
    progress: suspend (Int) -> Unit = {},
) {
    var offset = 0
    var previous: Long? = null
    while (true) {
        currentCoroutineContext().ensureActive()
        val page = load(offset, EXPORT_PAGE_SIZE)
        // An old provider ignoring offset would repeat page one indefinitely.
        if (previous != null && previous == page.firstId) throw IOException("Repeated ledger page")
        previous = page.firstId
        if (offset == 0) {
            if (page.note.isNotEmpty()) appendLine(markdownCell(page.note)).appendLine()
            tableRow(page.headers)
            tableRow(page.headers.map { "---" })
        }
        for (row in page.rows) tableRow(row)
        offset = Math.addExact(offset, page.rows.size)
        progress(offset)
        if (!paged || page.rows.size < EXPORT_PAGE_SIZE) return
    }
}

internal suspend fun exportReport(
    directory: Path, request: ReportRequest, progress: suspend (Int) -> Unit,
): Path = withContext(Dispatchers.IO) {
    val folder = directory.toRealPath()
    val kind = request.kind.name.lowercase()
    val temporary = Files.createTempFile(folder, "LifeUp-$kind-", ".part")
    val destination = temporary.resolveSibling(temporary.fileName.toString().removeSuffix(".part") + ".md")
    try {
        Files.newBufferedWriter(temporary, Charsets.UTF_8).use { writer ->
            writer.appendLine("# LifeUp — " + markdownCell(getString(request.kind.title))).appendLine()
            writer.appendLine(markdownCell(request.caption())).appendLine()
            writer.writeLedger(request.kind.paged, RecordReader(request)::load, progress)
        }
        currentCoroutineContext().ensureActive()
        Files.move(temporary, destination)
    } finally {
        Files.deleteIfExists(temporary)
    }
}
