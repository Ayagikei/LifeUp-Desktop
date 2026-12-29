package net.lifeupapp.app

import kotlinx.coroutines.runBlocking
import net.lifeupapp.app.datasource.data.Achievement
import net.lifeupapp.app.datasource.data.Feelings
import net.lifeupapp.app.ui.page.feelings.FeelingsStore.FeelingsState
import net.lifeupapp.app.ui.page.feelings.add.canLinkFeeling
import net.lifeupapp.app.ui.page.feelings.JournalExport
import net.lifeupapp.app.ui.page.feelings.JournalImageUpdate
import net.lifeupapp.app.ui.page.feelings.journalImageUpdate
import net.lifeupapp.app.ui.page.feelings.journalEditFields
import net.lifeupapp.app.ui.page.feelings.downloadJournalImage
import net.lifeupapp.app.ui.page.feelings.journalUploadName
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files

internal fun journalChecks() = runBlocking {
    val kept = listOf("content://photo/old")
    val added = listOf("content://photo/new")
    check(journalImageUpdate(kept, kept, emptyList()) == null)
    check(journalImageUpdate(null, emptyList(), emptyList()) == null)
    check(journalImageUpdate(null, emptyList(), added) == JournalImageUpdate(added, false))
    check(journalImageUpdate(kept, kept, added) == JournalImageUpdate(added, true))
    check(journalImageUpdate(emptyList(), emptyList(), added) == JournalImageUpdate(added, true))
    check(journalImageUpdate(kept, emptyList(), emptyList()) == JournalImageUpdate(emptyList(), false))
    check(journalImageUpdate(kept, emptyList(), added) == JournalImageUpdate(added, false))
    check(journalImageUpdate(kept, emptyList(), added, true) == JournalImageUpdate(added, true, kept))
    check(journalImageUpdate(kept + kept, kept, emptyList(), true) == JournalImageUpdate(null, true, kept))
    check(journalImageUpdate(kept, emptyList(), emptyList(), true) == JournalImageUpdate(null, true, kept))
    val photos = listOf("A", "B", "A")
    check(journalImageUpdate(photos, listOf("A", "B"), added, true) ==
        JournalImageUpdate(listOf("A", "B") + added, false))
    check(journalImageUpdate(photos, listOf("B", "A"), emptyList(), true) ==
        JournalImageUpdate(null, true, listOf("A")))
    val current = Feelings(1L, "note", false, "same", 123L, kept, 3, 42L, 7, revision = "r")
    val flags = setOf("feeling.edit_fields")
    val achievement = Achievement.builder { setId(42L) }
    check(achievement.canLinkFeeling() && !achievement.copy(type = 1).canLinkFeeling())
    check(!achievement.copy(secretMasked = true).canLinkFeeling())
    check(!achievement.copy(secret = true).canLinkFeeling() && achievement.copy(secret = true, status = 1).canLinkFeeling())
    val unresolved = journalEditFields(current.copy(type = 1), "edited", 123L, null, null, null, flags)
    check(unresolved.type == null && unresolved.target == null && unresolved.content == "edited")
    val firstPage = FeelingsState().appendPage(listOf(current, current.copy(id = 2L)), 2)
    val overlap = firstPage.appendPage(listOf(current.copy(id = 2L), current.copy(id = 3L)), 2)
    check(overlap.feelings.map { it.id } == listOf(1L, 2L, 3L) && overlap.nextOffset == 4 && overlap.hasMore)
    val repeated = overlap.appendPage(listOf(current, current), 2)
    check(repeated.feelings == overlap.feelings && repeated.nextOffset == 6 && repeated.hasMore)
    val anonymous = current.copy(id = null)
    val end = repeated.appendPage(listOf(anonymous, anonymous, current.copy(id = 4L), current.copy(id = 4L)), 5)
    check(end.feelings.map { it.id } == listOf(1L, 2L, 3L, null, null, 4L) && end.nextOffset == 10 && !end.hasMore)
    val unchanged = journalEditFields(current, "note", 123L, 3, 42L, 7, flags)
    check(unchanged.content == null && unchanged.type == null && unchanged.target == null)
    check(unchanged.usageCount == null && unchanged.expectedRevision == null)
    val count = journalEditFields(current, "note", 123L, null, null, 8, flags)
    check(count.usageCount == 8 && count.target == null && count.expectedRevision == "r")
    val sameName = journalEditFields(current.copy(type = 0), "note", 123L, 0, 43L, null, flags)
    check(sameName.target == 43L && sameName.type == 0 && sameName.expectedRevision == "r")
    val clear = journalEditFields(current, "note", 123L, 2, null, null, flags)
    check(clear.target == 0L && clear.type == 2)
    val old = journalEditFields(current, "edited", 123L, null, null, 8, emptySet())
    check(old.content == "edited" && old.usageCount == null && old.expectedRevision == null)
    val dir = Files.createTempDirectory("journal-images").toFile()
    try {
        val images = mapOf(
            "png" to "\u0089PNG\r\n\u001a\n",
            "jpg" to "\u00ff\u00d8\u00ff",
            "gif" to "GIF89a",
            "webp" to "RIFF1234WEBP",
            "heic" to "1234ftypheic"
        ).mapValues { it.value.toByteArray(Charsets.ISO_8859_1) }
        val originals = listOf("first", "second").map { folder ->
            dir.resolve(folder).apply { mkdir() }.resolve("private.webp").apply {
                writeBytes(images.getValue("png"))
            }
        }
        val names = (originals + originals.first()).map(::journalUploadName)
        check(names.distinct().size == 3 && names.all { it.matches(Regex("photo-[0-9a-f-]+[.]png")) })
        check(originals.all { it.readBytes().contentEquals(images.getValue("png")) })
        val uris = images.keys.map { "$it.webp" } + "unknown.exe"
        val entry = Feelings(1L, "entry", false, "", 1000L, uris + uris.first(), 2)
        var downloads = 0
        val exporter = JournalExport({ _, _ -> listOf(entry) }) { uri, file ->
            downloads++
            file.writeBytes(images[uri.substringBefore('.')] ?: byteArrayOf(0))
        }
        val root = exporter.write(dir, "yyyy", false) {}
        val markdown = root.listFiles()!!.single { it.extension == "md" }.readText()
        check(downloads == uris.size)
        images.entries.forEachIndexed { index, (extension, bytes) ->
            val path = "attachments/image-${index + 1}.$extension"
            check("![]($path)" in markdown && root.resolve(path).readBytes().contentEquals(bytes))
        }
        check("attachments/image-6.jpg" in markdown && ".exe" !in markdown)
        val existing = dir.resolve("existing.png").apply { writeText("original") }
        val error = runCatching {
            downloadJournalImage(dir, "existing", "a.webp") { _, file -> file.writeBytes(images.getValue("png")) }
        }.exceptionOrNull()
        check(error is FileAlreadyExistsException && existing.readText() == "original")
        check(dir.walk().none { it.extension == "part" })
    } finally {
        dir.deleteRecursively()
    }
}
