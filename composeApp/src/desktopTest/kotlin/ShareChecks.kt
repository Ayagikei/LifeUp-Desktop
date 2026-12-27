package net.lifeupapp.app

import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.runBlocking
import net.lifeupapp.app.datasource.data.SubTask
import net.lifeupapp.app.datasource.data.Task
import net.lifeupapp.app.datasource.data.TaskCountProgress
import net.lifeupapp.app.ui.page.list.TodoItem
import net.lifeupapp.app.ui.page.list.share.*
import net.lifeupapp.app.ui.theme.AppPalette
import net.lifeupapp.app.ui.theme.ThemeStyle
import net.lifeupapp.app.ui.theme.withAccent
import java.awt.datatransfer.DataFlavor
import java.nio.file.Files
import javax.imageio.ImageIO

internal fun shareChecks() {
    val task = Task.builder {
        setId(813245761L)
        setName("读书 📖")
        setNotes("私人备注\n<script> & #秘密")
        setSubTasks(listOf(SubTask(11, 44, "序章", 1, exp = 1), SubTask(12, 44, "正文", 0, exp = 1)))
    }
    val first = TodoItem(813245761, task.name, task, false, task)
    val other = task.copy(subTasks = emptyList(), countProgress = TaskCountProgress(3, 3))
    val second = TodoItem(42, "整理[照片]", other, true, other)
    val list = listOf(first, second)
    val blocks = shareBlocks("周末", list, false)
    val text = shareMarkdown(blocks)
    check(text == "# 周末\n\n- [ ] 读书 📖\n  - [x] 序章\n  - [ ] 正文\n- [x] 整理\\[照片\\] (3/3)\n"
        .replace("(3/3)", "\\(3/3\\)"))
    check("私人备注" !in text && "813245761" !in text)
    check(blocks.none { it.kind == Kind.NOTE })
    val visible = shareMarkdown(shareBlocks("x\n# y", listOf(first), true))
    check("  > 私人备注" in visible && "&lt;script&gt; &amp; \\#秘密" in visible)
    check("\n# y" !in visible)
    val long = "很长的任务🧑🏽‍🎨学习绘画✨".repeat(125) + "末尾"
    val notes = "无空格".repeat(280) + "最后的备注"
    val extended = first.copy(text = long, task = task.copy(notes = notes))
    val directory = Files.createTempDirectory("lifeup-share-check-")
    try {
        val md = saveMarkdown(directory, text)
        check(saveMarkdown(directory, visible) != md && md.toFile().readText() == text)
        runBlocking {
            val palette = AppPalette.resolve(ThemeStyle.MODERN, false)
            val cards = layoutCards(shareBlocks(long, listOf(extended), true), palette)
            check(cards.pages.size > 1 && cards.pages.none { it.isEmpty() })
            val lines = cards.pages.flatten()
            fun original(kind: Kind) = lines.filter { it.kind == kind }.joinToString("") { it.text }
            check(original(Kind.TITLE) == long && original(Kind.TASK) == long && original(Kind.NOTE) == notes)
            check(lines.mapNotNull { it.check } == listOf(false, true, false))
            check(lines.all { it.y + it.height <= 1388 && it.x + (it.layout?.advance ?: 0f) < 1080 })
            check(lines.none { it.text.endsWith("‍") || it.text.startsWith("‍") })
            val folder = saveImages(directory, cards)
            check(folder.toFile().listFiles()!!.size == cards.pages.size)
            val small = layoutCards(blocks, palette)
            val png = saveImages(directory, small)
            val image = ImageIO.read(png.toFile())
            check(image.width == 1080 && image.height >= 520)
            for (tone in listOf(palette, palette.withAccent(androidx.compose.ui.graphics.Color(0xFF7C3AED)),
                    AppPalette.resolve(ThemeStyle.JOURNAL, true))) {
                val styled = layoutCards(blocks, tone)
                val bitmap = styled.draw(0)
                for (line in styled.pages.first().filter { it.check == true }) {
                    val side = if (line.kind == Kind.TASK) 34 else 27
                    val x = line.x - side - 18
                    val y = line.y + (line.height - side) / 2
                    check(bitmap.getRGB(x + side / 2, y + 4) == tone.accentInk.toArgb()) {
                        "The task image must use the selected accent for checked boxes"
                    }
                }
            }
            check(ClipboardPng(image).getTransferData(DataFlavor.imageFlavor) === image)
        }
    } finally {
        directory.toFile().deleteRecursively()
    }
}
