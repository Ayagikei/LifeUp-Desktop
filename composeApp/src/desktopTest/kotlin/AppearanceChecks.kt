package net.lifeupapp.app

import androidx.compose.ui.graphics.Color
import java.io.IOException
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId
import javax.imageio.ImageIO
import net.lifeupapp.app.datasource.data.Task
import net.lifeupapp.app.ui.component.pixelScene
import net.lifeupapp.app.ui.page.list.*
import net.lifeupapp.app.ui.theme.*

internal suspend fun appearanceChecks() {
    for (style in ThemeStyle.entries) for (dark in listOf(true, false)) {
        val base = AppPalette.resolve(style, dark)
        for (palette in listOf(base) + (AccentPresets + listOf(Color.White, Color.Black)).map(base::withAccent)) {
            check(contrast(palette.accentInk, palette.accentSoft) >= 4.5f)
            check(contrast(palette.accentInk, palette.page) >= 4.5f)
            check(contrast(palette.buttonFill, palette.onAccent) >= 4.5f)
            check(contrast(palette.muted, palette.page) >= 4.5f)
            check(palette.toColors().secondary == palette.accentInk) { "Selection controls must follow the accent" }
        }
    }
    val zone = ZoneId.of("Asia/Shanghai")
    val now = Instant.parse("2026-12-27T15:59:00Z").toEpochMilli()
    val task = Task.builder { setName("Read"); setDeadline(now - 1) }
    val item = TodoItem(task = task, detailed = task)
    check(item.matchesFilter(TaskFilter.OVERDUE, now, zone))
    check(item.matchesFilter(TaskFilter.TODAY, now, zone))
    check(!item.copy(task = task.copy(deadline = now + 60_000)).matchesFilter(TaskFilter.TODAY, now, zone))
    check(!item.copy(isDone = true).matchesFilter(TaskFilter.OVERDUE, now, zone))
    val frozen = item.copy(task = task.copy(isFrozen = true))
    check(frozen.matchesFilter(TaskFilter.FROZEN, now, zone) && !frozen.matchesFilter(TaskFilter.TODAY, now, zone))
    val dir = Files.createTempDirectory("desktop-cover-check")
    val source = dir.resolve("source.png").toFile()
    val covers = CoverImages(dir)
    try {
        check(covers.load() == null)
        check(ImageIO.write(pixelScene(false), "png", source))
        val original = covers.importImage(source)
        Files.delete(source.toPath())
        check(CoverImages(dir).load()?.width == original.width)
        source.writeText("broken")
        check(runCatching { covers.importImage(source) }.exceptionOrNull() is IOException)
        check(covers.load()?.width == original.width)
        check(ImageIO.write(desktopIcon(CoverStyle.CITY, 0, 128), "png", source))
        check(covers.importImage(source).width == 128 && covers.load()?.width == 128)
    } finally {
        dir.toFile().deleteRecursively()
    }
}
