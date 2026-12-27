package net.lifeupapp.app

import kotlinx.coroutines.runBlocking
import net.lifeupapp.app.datasource.data.Feelings
import net.lifeupapp.app.ui.page.feelings.JournalExport
import net.lifeupapp.app.ui.page.feelings.downloadJournalImage
import net.lifeupapp.app.ui.page.feelings.journalUploadName
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files

internal fun journalChecks() = runBlocking {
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
