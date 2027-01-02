package net.lifeupapp.app

import androidx.compose.ui.graphics.Color
import net.lifeupapp.app.ui.view.DesktopLink
import net.lifeupapp.app.ui.view.desktopLinks
import net.lifeupapp.app.ui.view.linkedText
import net.lifeupapp.app.ui.view.openDesktopLink
import java.io.IOException
import java.net.URI
import net.lifeupapp.app.ui.page.config.ConfigStore
import net.lifeupapp.app.ui.page.config.updateLink

internal fun desktopLinkChecks() {
    val note = "obsidian://open?vault=Work%20Notes&file=Inbox%2FA+B%23C"
    val web = "https://example.test/guide_(overview)?a=1&b=2#intro"
    val update = checkNotNull(updateLink("  $web  "))
    check(update.address == web && !openDesktopLink(update) { throw IOException("No browser") })
    for (bad in listOf(null, "", note, "//host", "https://host:0", "https:/missing", "file:///tmp", "ssh://host", "bad link",
            "https://user@host/", "https://bad:65536", "https://example.test/%")) check(updateLink(bad) == null)
    val config = ConfigStore.ConfigState(true, "mobile", "1234", "first")
    check(config.select("mobile", "1234").apiToken == "first")
    check(config.select("mobile", "1234", fromQr = true).apiToken.isEmpty())
    check(config.select("mobile", "5678").apiToken.isEmpty())
    val pasted = config.editAddress(" 192.168.1.7:13277 ")
    check(pasted.endpoint?.port == 13277 && pasted.apiToken.isEmpty())
    check(pasted.finishAddress().let { it.port == "13277" && it.address == "192.168.1.7" })
    val v6 = config.editAddress("[fd00::31]:13278").finishAddress()
    check(v6.address == "fd00::31" && v6.port == "13278")
    check(v6.endpoint.toString() == "http://[fd00::31]:13278/")
    check(config.editAddress("fd00::31").finishAddress().port == config.port)
    check(config.editAddress("mobile").apiToken == "first")
    for (value in listOf("address:0", "192.168.1.7:65536", "user@address:1122", "host:4321/path", "[bad]:1234")) {
        check(config.editAddress(value).endpoint == null) { value }
    }
    val switched = config.select("new-phone", "1234")
    check(switched.selected && switched.endpoint != config.endpoint && switched.apiToken.isEmpty() && !switched.isDialogShowing)
    val source = "📚 查看[今日笔记]($note)，然后阅读（$web）。"
    val links = desktopLinks(source)
    check(links.map { it.address } == listOf(note, web))
    check(links.first().needsPreview && links.first().canOpen)
    check(!links.last().needsPreview && links.last().canOpen)
    var selected: DesktopLink? = null
    val annotated = linkedText(source, links, Color.Blue) { selected = it }
    check(annotated.text == "📚 查看今日笔记，然后阅读（$web）。")
    check(selected == null)
    val spans = annotated.getLinkAnnotations(0, annotated.length)
    check(spans.size == 2)
    spans.forEachIndexed { index, span ->
        check(annotated.text.substring(span.start, span.end) == links[index].label)
        span.item.linkInteractionListener?.onClick(span.item)
        check(selected == links[index])
    }
    check(desktopLinks("[Open](obsidian://open?file=中文 日记(1))").single().address ==
        "obsidian://open?file=中文%20日记(1)")
    check(desktopLinks("Read[Note]($note)").single().label == "Note")
    check(desktopLinks("[other.test](https://example.test)").single().needsPreview)
    check(desktopLinks("($note).").single().address == note)
    check(desktopLinks("OBSIDIAN://open?file=Inbox").single().canOpen)
    check(desktopLinks("file:///etc/test javascript:alert(1) https://a@b invalid:// https://a/%zz").isEmpty())
    val opened = mutableListOf<URI>()
    for (scheme in listOf("file", "javascript", "shell", "data", "custom")) {
        val unsupported = desktopLinks("$scheme://host/path").single()
        check(!openDesktopLink(unsupported) { opened.add(it) })
    }
    check(opened.isEmpty())
    check(!openDesktopLink(links.first()) { throw IOException("No handler") })
    check(!openDesktopLink(links.last()) { throw UnsupportedOperationException() })
    check(openDesktopLink(links.first()) { opened.add(it) })
    check(opened.single().toString() == note)
}
