package net.lifeupapp.app.ui.theme

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import java.nio.file.*
import javax.imageio.ImageIO
import javax.imageio.stream.FileImageInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class CoverImages(
    private val folder: Path = Paths.get(System.getProperty("user.home"), ".lifeup-desktop")
) {
    private val cover = folder.resolve("task-cover.png")

    suspend fun load(): ImageBitmap? = withContext(Dispatchers.IO) {
        if (!Files.isRegularFile(cover)) null else ImageIO.read(cover.toFile())?.toComposeImageBitmap()
    }

    suspend fun importImage(source: File): ImageBitmap = withContext(Dispatchers.IO) {
        val decoded = readPreview(source)
        val image = decoded.toComposeImageBitmap()
        Files.createDirectories(folder)
        val temp = Files.createTempFile(folder, "cover-", ".png")
        try {
            if (!ImageIO.write(decoded, "png", temp.toFile())) throw IOException("PNG writer unavailable")
            try {
                Files.move(temp, cover, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, cover, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
        image
    }

    // Subsample during decoding. A full-resolution photo is unnecessary for a desktop banner.
    private fun readPreview(file: File): BufferedImage = FileImageInputStream(file).use { stream ->
        val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: throw IOException("Unknown image format")
        try {
            reader.input = stream
            val scale = maxOf(1, reader.getWidth(0) / 2560, reader.getHeight(0) / 1440)
            reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(scale, scale, 0, 0) })
        } finally {
            reader.dispose()
        }
    }
}
