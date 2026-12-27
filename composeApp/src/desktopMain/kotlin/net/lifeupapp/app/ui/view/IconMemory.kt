package net.lifeupapp.app.ui.view

import androidx.compose.ui.graphics.ImageBitmap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.FutureTask
import java.util.concurrent.ExecutionException

// Share decoded bitmaps, never HTTP bodies or credentials. A connection change isolates the cache.
internal class IconMemory(
    private val maxBytes: Long = Runtime.getRuntime().maxMemory() / 32,
    private val clock: () -> Long = System::nanoTime,
) {
    private data class Key(val session: Long, val url: String)
    private class Entry(val image: ImageBitmap, val loaded: Long) {
        val bytes = image.width.toLong() * image.height * 4
    }
    private val cached = LinkedHashMap<Key, Entry>(16, .75f, true)
    private var bytes = 0L
    private val loading = ConcurrentHashMap<Key, FutureTask<ImageBitmap>>()

    fun get(session: Long, url: String, decode: () -> ImageBitmap): ImageBitmap {
        val key = Key(session, url)
        val future = loading.computeIfAbsent(key) {
            FutureTask {
                synchronized(cached) {
                    val found = cached[key]
                    if (found != null && clock() - found.loaded < 60_000_000_000L) return@FutureTask found.image
                }
                val value = Entry(decode(), clock())
                synchronized(cached) {
                    bytes -= cached.remove(key)?.bytes ?: 0
                    if (value.bytes <= maxBytes) {
                        cached[key] = value
                        bytes += value.bytes
                    }
                    val iterator = cached.entries.iterator()
                    while (bytes > maxBytes && iterator.hasNext()) {
                        bytes -= iterator.next().value.bytes
                        iterator.remove()
                    }
                }
                value.image
            }
        }
        future.run()
        try {
            return future.get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } finally {
            if (future.isDone) loading.remove(key, future)
        }
    }
}
