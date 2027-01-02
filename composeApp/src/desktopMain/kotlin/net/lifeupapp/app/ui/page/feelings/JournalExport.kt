package net.lifeupapp.app.ui.page.feelings

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import net.lifeupapp.app.datasource.data.Feelings
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Locale

internal class JournalExport(
    private val fetch: suspend (Int, Int) -> List<Feelings>,
    private val download: (String, File) -> Unit
) {
    suspend fun write(parent: File, format: String, favoritesOnly: Boolean, progress: suspend (Int) -> Unit): File {
        val root = Files.createTempDirectory(parent.toPath(), "LifeUp-").toFile()
        val media = root.resolve("attachments")
        val groupDate = SimpleDateFormat(format, Locale.ROOT)
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)
        val seen = mutableSetOf<Long>()
        val copies = mutableMapOf<String, String>()
        var offset = 0
        var count = 0
        val size = 50
        while (true) {
            val page = fetch(offset, size)
            var fresh = false
            for (entry in page) {
                currentCoroutineContext().ensureActive()
                if (entry.id != null && !seen.add(entry.id)) continue
                fresh = true
                if (favoritesOnly && !entry.isFav) continue
                val group = groupDate.format(entry.time)
                val file = root.resolve("$group.md")
                val block = buildString {
                    if (!file.exists()) appendLine("# $group\n")
                    append("## ").append(time.format(entry.time))
                    if (entry.isFav) append(" ★")
                    appendLine()
                    if (entry.title.isNotBlank()) appendLine("> ${entry.title}")
                    appendLine().appendLine(entry.content).appendLine()
                    for (uri in entry.attachments) {
                        val name = copies.getOrPut(uri) {
                            Files.createDirectories(media.toPath())
                            downloadJournalImage(media, "image-${copies.size + 1}", uri, download).name
                        }
                        appendLine("![](attachments/$name)\n")
                    }
                }
                file.appendText(block)
                progress(++count)
            }
            if (page.size < size) break
            if (!fresh) throw IOException("Repeated journal page")
            offset += page.size
        }
        return root
    }
}
