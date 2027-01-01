package net.lifeupapp.app

import kotlinx.coroutines.runBlocking
import net.lifeupapp.app.datasource.data.Feelings
import net.lifeupapp.app.ui.page.feelings.feelingCardBlocks
import net.lifeupapp.app.ui.page.feelings.feelingClipboardText
import net.lifeupapp.app.ui.page.list.share.Kind
import net.lifeupapp.app.ui.page.list.share.layoutCards
import net.lifeupapp.app.ui.page.list.share.saveImages
import net.lifeupapp.app.ui.theme.AppPalette
import net.lifeupapp.app.ui.theme.ThemeStyle
import java.nio.file.Files
import javax.imageio.ImageIO

internal fun feelingDetailChecks() {
    val body = "  第一行\r\n\n# [notes] 🪴\n  "
    val entry = Feelings(81, body, true, "Reading", 0L, listOf("private-photo"), 0, revision = "private-revision")
    check(feelingClipboardText(entry) == body)
    val blocks = feelingCardBlocks(entry, "Journal")
    check(blocks.map { it.text } == listOf("Reading", body))
    check(blocks.map { it.kind } == listOf(Kind.TITLE, Kind.NOTE))
    val anonymous = entry.copy(id = null, content = "", title = " ")
    check(feelingCardBlocks(anonymous, "Journal").single().text == "Journal")
    check(feelingClipboardText(anonymous).isEmpty())
    val directory = Files.createTempDirectory("lifeup-feeling-card-")
    try {
        runBlocking {
            val palette = AppPalette.resolve(ThemeStyle.JOURNAL, true)
            val date = "2026-08-18 09:30"
            val short = layoutCards(blocks, palette, date)
            val png = saveImages(directory, short).toFile()
            check(png.extension == "png" && ImageIO.read(png).width == 1080)
            val long = "感想🌿".repeat(620) + "末尾"
            val cards = layoutCards(feelingCardBlocks(entry.copy(content = long), "Journal"), palette, date)
            check(cards.pages.size > 1)
            val lines = cards.pages.flatten()
            check(lines.none { it.check != null || it.dim })
            check(lines.filter { it.kind == Kind.NOTE }.joinToString("") { it.text } == long)
        }
    } finally {
        directory.toFile().deleteRecursively()
    }
}
