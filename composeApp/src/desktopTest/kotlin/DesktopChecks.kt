package net.lifeupapp.app

import java.io.IOException
import lifeupdesktop.composeapp.generated.resources.desktop_language
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Feelings
import net.lifeupapp.app.ui.component.NoteTags
import net.lifeupapp.app.ui.connectionUrl
import net.lifeupapp.app.ui.page.feelings.JournalExport

fun main() = runBlocking {
    val languages = net.lifeupapp.app.ui.text.DesktopLanguage.entries
    check(languages.map { it.tag }.distinct().size == 15)
    for (language in languages) check(net.lifeupapp.app.ui.text.DesktopLanguage.from(language.tag) == language)
    check(net.lifeupapp.app.ui.text.DesktopLanguage.from("unknown").resolve(java.util.Locale.FRANCE) == java.util.Locale.FRANCE)
    System.getenv("LIFEUP_DESKTOP_TEST_LOCALE")?.let {
        java.util.Locale.setDefault(net.lifeupapp.app.ui.text.DesktopLanguage.from(it).resolve(java.util.Locale.getDefault()))
    }
    val requested = java.util.Locale.getDefault()
    try {
        for (language in languages.drop(1)) {
            java.util.Locale.setDefault(language.resolve(requested))
            val label = org.jetbrains.compose.resources.getString(lifeupdesktop.composeapp.generated.resources.Res.string.desktop_language)
            check(label.isNotBlank() && (label != "Language" || language.tag == "en")) { "Missing language: ${language.tag}" }
        }
    } finally {
        java.util.Locale.setDefault(requested)
    }
    println("PASS: system fallback and 14 desktop translations")
    pagingChecks()
    println("PASS: paging on scroll, local filters, end of data and refresh")
    val api = ApiServiceImpl
    val current = """{"versionCode":102001,"localeInfo":{"en":{"downloadWebsite":"https://example.org/en"},"zh":{"downloadWebsite":"https://example.org/zh"}}}"""
    check(api.parseUpdate(current, java.util.Locale.TAIWAN).downloadWebsite == "https://example.org/zh")
    check(api.parseUpdate(current, java.util.Locale.GERMANY).downloadWebsite == "https://example.org/en")
    val future = """{"versionCode":201000,"localeInfo":{"en":{"downloadWebsite":"https://example.org/en"},"zh_cn":{"versionName":"2.1","downloadWebsite":""}}}"""
    val matched = api.parseUpdate(future, java.util.Locale.CHINA)
    check(matched.versionName == "2.1" && matched.versionCode > 200000 && matched.downloadWebsite == "https://example.org/en")
    check(runCatching { api.parseUpdate("{}", java.util.Locale.US) }.isFailure)
    val empty = net.lifeupapp.app.ui.page.feelings.FeelingsStore.FeelingsState().loadFailed()
    check(empty.pageState is net.lifeupapp.app.ui.view.PageState.Error && !empty.failed)
    println("PASS: localized update metadata, English fallback and initial page failures")
    val refused = """{"code":200,"message":"success","data":[{"url":"lifeup://api/item","result":{"api_result":false,"error_message":"not allowed"}}]}"""
    check(runCatching { api.parseBatchResults(refused) }.exceptionOrNull()?.message == "not allowed")
    val codeOnly = refused.replace("\"error_message\":\"not allowed\"", "\"error_message\":\"  \",\"error_code\":\"not_started\"")
    check(runCatching { api.parseBatchResults(codeOnly) }.exceptionOrNull()?.message == "not_started")
    val missing = refused.replace("\"api_result\":false,", "")
    check(runCatching { api.parseBatchResults(missing) }.exceptionOrNull() !is net.lifeupapp.app.datasource.PhoneRejection)
    check(api.parseBatchResults(refused.replace("false", "true")).single().apiResult.apiResult)
    check(connectionUrl("127.0.0.1", "65536") == null)
    check(connectionUrl("localhost", "13276")?.port == 13276)
    check(connectionUrl("https://example.org", "123") == null)
    val notes = "A #工作\n#工作 #Work https://example.org/#x C#"
    check(NoteTags.read(notes) == listOf("工作", "Work"))
    check(NoteTags.change(notes, "工作", "读书") == "A #读书\n#读书 #Work https://example.org/#x C#")
    check(NoteTags.change("正文", null, "资料") == "正文 #资料")
    check(NoteTags.change(notes, null, "Work") == notes)
    check(!NoteTags.valid("a,b") && !NoteTags.valid("x y"))
    check(NoteTags.change("#工作 #读书", "读书", "") == "#工作 ")
    val dir = Files.createTempDirectory("journal-check").toFile()
    val entries = (1L..101L).map { Feelings(it, "entry-$it", it % 2 == 0L, "title", 1000L, listOf("a.webp"), 2) }
    val later = empty.appendPage(entries, entries.size).loadFailed()
    check(later.pageState == net.lifeupapp.app.ui.view.PageState.Content && later.feelings == entries && later.failed)
    val calls = mutableListOf<Int>()
    val exporter = JournalExport({ offset, limit -> calls.add(offset); entries.drop(offset).take(limit) },
        { _, file -> file.writeText("image") })
    val first = exporter.write(dir, "yyyy", true) {}
    val markdown = first.listFiles()!!.single { it.extension == "md" }.readText()
    check(calls == listOf(0, 50, 100) && "entry-100" in markdown && "entry-101" !in markdown)
    check("![](attachments/image-1.webp)" in markdown && first.resolve("attachments/image-1.webp").isFile)
    check(exporter.write(dir, "yyyy", false) {} != first)
    val broken = JournalExport({ _, _ -> throw IOException("offline") }, { _, _ -> })
    check(runCatching { broken.write(dir, "yyyy", false) {} }.exceptionOrNull() is IOException)
    println("PASS: transport, connection, tags, journal pagination, favorites and files")
    journalChecks()
    println("PASS: journal uploads, attachment types and collision-free export")
    computerRuntimeChecks()
    println("PASS: local computer actions and isolated loopback webhooks")
    itemActionChecks()
    println("PASS: archive bindings, guarded item use and action dispatch")
    shopChecks()
    println("PASS: shop")
    achievementChecks()
    println("PASS: achievement conditions, skill selection, batch claims, stale records and lost replies")
    rewardChecks()
    println("PASS: top attributes, shared reads, phone switching, reward catalogs, retry, search and previews")
    taskChecks()
    println("PASS: tasks")
    growthChecks()
    println("PASS: growth")
    recordChecks()
    println("PASS: records")
    timerChecks()
    println("PASS: timer")
    cloudEventChecks()
    println("PASS: event replay and reconnect")
    contractChecks()
    println("PASS: capabilities, task changes and backup preferences")
    historyContractChecks()
    println("PASS: history search")
    templateContractChecks()
    println("PASS: templates")
    levelChecks()
    println("PASS: levels")
    appearanceChecks()
    println("PASS: contrast, due dates, local cover import and replacement")
    desktopLinkChecks()
    println("PASS: desktop links and URI dispatch")
    feelingDetailChecks()
    println("PASS: feeling text, private metadata and paginated share cards")
    shareChecks()
    println("PASS: Markdown TODO and paginated PNG sharing")
    desktopTimerChecks()
    println("PASS: desktop focus transitions, sleep and pause")
    focusJournalChecks()
    println("PASS: local journal, sleep recovery, sync retry, lost reply and duplicate taps")
    networkChecks()
    timerLaunchChecks()
    println("PASS: guarded remote timer launch and readback")
    println("PASS: loopback read budget, no repeated writes, authentication and icon caching")
    qrChecks()
    mdnsChecks()
    println("PASS: QR encoding, mDNS lifecycle and network changes")
    statsOverviewChecks()
    println("PASS: responsive statistics, exact tomatoes, date-independent totals and empty periods")
    itemFormChecks()
    println("PASS: create and edit local effects, profile switches, cancellation and receipts")
    componentChecks()
    println("PASS: Compose tags, picker, filters, menus, task editor tabs, validation and live reward preview")
    desktopUpdateChecks()
    println("PASS: desktop auto-update routing, SHA-256 verification, ZIP safety and fallbacks")
}
