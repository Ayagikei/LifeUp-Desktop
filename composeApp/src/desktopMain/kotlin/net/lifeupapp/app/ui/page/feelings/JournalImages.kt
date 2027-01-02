package net.lifeupapp.app.ui.page.feelings

import java.io.File
import java.nio.file.Files
import java.util.UUID

internal data class JournalImageUpdate(
    val uris: List<String>?, val append: Boolean, val removed: List<String> = emptyList()
)

// Resending an unchanged attachment list would remove photos added on the phone since editing began.
internal fun journalImageUpdate(
    original: List<String>?, kept: List<String>, uploaded: List<String>,
    canPatch: Boolean = false,
): JournalImageUpdate? = when {
    original.orEmpty() == kept && uploaded.isEmpty() -> null
    original != null && original == kept -> JournalImageUpdate(uploaded, append = true)
    original != null && canPatch -> {
        // Match occurrences, including repeated copies of the same URI.
        var next = 0
        val removed = original.filter { uri ->
            if (kept.getOrNull(next) == uri) {
                next++
                false
            } else true
        }
        // The phone removes the first matching occurrences. For A,B,A → A,B that would leave B,A.
        val pending = removed.groupingBy { it }.eachCount().toMutableMap()
        val afterRemoval = original.filter { uri ->
            val remaining = pending[uri] ?: return@filter true
            if (remaining == 1) pending.remove(uri) else pending[uri] = remaining - 1
            false
        }
        if (afterRemoval == kept) JournalImageUpdate(uploaded.ifEmpty { null }, true, removed)
        else JournalImageUpdate(kept + uploaded, false)
    }
    else -> JournalImageUpdate(kept + uploaded, append = false)
}

internal fun journalUploadName(file: File): String =
    "photo-${UUID.randomUUID()}.${file.imageExtension(file.name)}"

internal fun downloadJournalImage(
    directory: File,
    stem: String,
    uri: String,
    download: (String, File) -> Unit
): File {
    val temp = Files.createTempFile(directory.toPath(), "photo-", ".part").toFile()
    try {
        download(uri, temp)
        val target = directory.resolve("$stem.${temp.imageExtension(uri)}")
        return Files.move(temp.toPath(), target.toPath()).toFile()
    } finally {
        temp.delete()
    }
}

// Android can store the original bytes under a .webp name.
private fun File.imageExtension(source: String): String {
    val header = inputStream().use { it.readNBytes(12) }.toString(Charsets.ISO_8859_1)
    return when {
        header.startsWith("\u0089PNG\r\n\u001a\n") -> "png"
        header.startsWith("\u00ff\u00d8\u00ff") -> "jpg"
        header.startsWith("GIF87a") || header.startsWith("GIF89a") -> "gif"
        header.startsWith("RIFF") && header.startsWith("WEBP", 8) -> "webp"
        header.startsWith("ftyp", 4) && header.substring(8) in setOf("heic", "heix", "hevc", "hevx") -> "heic"
        else -> source.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()
            .takeIf { it in setOf("png", "jpg", "jpeg", "webp", "gif", "heic") } ?: "jpg"
    }
}
