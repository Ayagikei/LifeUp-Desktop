package net.lifeupapp.app.ui.view

import java.awt.Desktop
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException

internal data class DesktopLink(
    val start: Int,
    val end: Int,
    val label: String,
    val uri: URI,
) {
    val address get() = uri.toString()
    val web get() = uri.scheme.lowercase() in webSchemes
    val canOpen get() = web || uri.scheme.lowercase() in appSchemes
    val needsPreview get() = !web || label != address
}

private val webSchemes = setOf("http", "https")
private val appSchemes = setOf(
    "obsidian", "logseq", "notion", "bear", "craftdocs", "zotero", "todoist", "ticktick", "things", "things3"
)
private val linkStart = Regex("""(?:\[([^\[\]\r\n]+)]\(|(?<![A-Za-z0-9+.-]))[A-Za-z][A-Za-z0-9+.-]*://""")
private const val terminators = "<>\"‘’“”【】（）《》「」『』，。！、；：？…"
private const val trailing = ".,!:;?'"

// Keep the original indices separate from the displayed label. Never decode query strings or '+'.
internal fun desktopLinks(text: String): List<DesktopLink> = buildList {
    var cursor = 0
    while (cursor < text.length) {
        val match = linkStart.find(text, cursor) ?: break
        val title = match.groupValues[1]
        val markdown = title.isNotEmpty()
        val start = match.range.first
        val urlStart = if (markdown) start + title.length + 3 else start
        var end = match.range.last + 1
        var parentheses = 0
        var brackets = 0
        while (end < text.length) {
            val c = text[end]
            if (c.isISOControl() || (!markdown && (c.isWhitespace() || c in terminators))) break
            when (c) {
                '(' -> parentheses++
                ')' -> if (parentheses == 0) break else parentheses--
                '[' -> brackets++
                ']' -> if (brackets == 0) break else brackets--
            }
            end++
        }
        cursor = end
        if (markdown) {
            if (text.getOrNull(end) != ')') continue
            cursor++
        } else {
            while (end > urlStart && text[end - 1] in trailing) end--
        }
        val address = text.substring(urlStart, end).replace(" ", "%20")
        val uri = try {
            URI(address)
        } catch (_: URISyntaxException) {
            continue
        }
        if (uri.rawAuthority.isNullOrBlank() || uri.rawAuthority.contains('@')) continue
        add(DesktopLink(start, if (markdown) cursor else end, title.ifBlank { address }, uri))
    }
}

internal fun openDesktopLink(link: DesktopLink, browse: (URI) -> Unit = { uri ->
    if (!Desktop.isDesktopSupported()) throw UnsupportedOperationException()
    val desktop = Desktop.getDesktop()
    if (!desktop.isSupported(Desktop.Action.BROWSE)) throw UnsupportedOperationException()
    desktop.browse(uri)
}): Boolean {
    if (!link.canOpen) return false
    return try {
        browse(link.uri)
        true
    } catch (_: IOException) {
        false
    } catch (_: UnsupportedOperationException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }
}
