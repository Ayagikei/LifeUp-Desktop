package net.lifeupapp.app.ui.page.list.share

import net.lifeupapp.app.ui.page.list.TodoItem
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.UUID
import javax.imageio.ImageIO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class Kind { TITLE, TASK, NOTE, SUBTASK }
internal data class ShareBlock(val kind: Kind, val text: String, val done: Boolean = false)

internal fun shareBlocks(title: String, entries: List<TodoItem>, notes: Boolean) = buildList {
    add(ShareBlock(Kind.TITLE, title))
    for (item in entries) {
        val task = item.task
        val progress = task.countProgress?.let { " (${it.currentCount}/${it.targetCount})" }.orEmpty()
        add(ShareBlock(Kind.TASK, item.text + progress, item.isDone))
        if (notes && task.notes.isNotBlank()) add(ShareBlock(Kind.NOTE, task.notes))
        for (sub in task.subTasks) add(ShareBlock(Kind.SUBTASK, sub.todo, sub.status == 1))
    }
}

private fun String.escapeMarkdown() = buildString {
    for (char in this@escapeMarkdown) {
        when (char) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            else -> {
                if (char in "\\\u0060*_{}[]()#+-.!|~") append('\\')
                append(char)
            }
        }
    }
}

internal fun shareMarkdown(blocks: List<ShareBlock>) = buildString {
    for (block in blocks) {
        val check = if (block.done) "[x]" else "[ ]"
        val text = block.text.lines().map { it.trim().escapeMarkdown() }
        when (block.kind) {
            Kind.TITLE -> appendLine("# " + text.joinToString(" ")).appendLine()
            Kind.TASK -> appendLine("- $check " + text.joinToString("  \n  "))
            Kind.NOTE -> text.forEach { appendLine("  > $it  ") }
            Kind.SUBTASK -> appendLine("  - $check " + text.joinToString("  \n    "))
        }
    }
}

internal class ClipboardPng(private val image: BufferedImage) : Transferable {
    override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
    override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor
    override fun getTransferData(flavor: DataFlavor): BufferedImage {
        if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
        return image
    }
}

// Create fresh files even when two saves are requested in the same second.
internal fun saveMarkdown(parent: Path, text: String): Path {
    val path = parent.resolve("LifeUp-${UUID.randomUUID().toString().take(8)}.md")
    return Files.write(path, text.toByteArray(Charsets.UTF_8), CREATE_NEW)
}

internal suspend fun saveImages(parent: Path, cards: ShareCards): Path {
    val single = cards.pages.size == 1
    val target = if (single) parent.resolve("LifeUp-${UUID.randomUUID().toString().take(8)}.png")
        else Files.createTempDirectory(parent, "LifeUp-")
    cards.pages.indices.forEach { index ->
        currentCoroutineContext().ensureActive()
        val image = cards.draw(index)
        val output = if (single) Files.newOutputStream(target, CREATE_NEW)
            else Files.newOutputStream(target.resolve("LifeUp-${(index + 1).toString().padStart(3, '0')}.png"), CREATE_NEW)
        output.buffered().use { if (!ImageIO.write(image, "png", it)) throw IOException("PNG") }
    }
    return target
}
