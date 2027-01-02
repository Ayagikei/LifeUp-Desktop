package net.lifeupapp.app

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.service.update.CN_UPDATE_MANIFEST_URL
import net.lifeupapp.app.service.update.DesktopTarget
import net.lifeupapp.app.service.update.DesktopUpdateInstaller
import net.lifeupapp.app.service.update.DesktopUpdateParser
import net.lifeupapp.app.service.update.DesktopUpdateState
import net.lifeupapp.app.service.update.DesktopUpdater
import net.lifeupapp.app.service.update.GITHUB_LATEST_RELEASE_URL
import net.lifeupapp.app.service.update.SelfUpdateEligibility
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale
import java.util.prefs.Preferences
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

suspend fun desktopUpdateChecks() {
    // 1. Target detection
    check(DesktopTarget.detect("Windows 11", "amd64") == DesktopTarget.WINDOWS_X64)
    check(DesktopTarget.detect("Mac OS X", "aarch64") == DesktopTarget.MACOS_ARM64)
    check(DesktopTarget.detect("Mac OS X", "x86_64") == DesktopTarget.MACOS_X64)
    check(DesktopTarget.detect("Linux", "amd64") == DesktopTarget.LINUX_X64)
    check(DesktopTarget.detect("Linux", "aarch64") == DesktopTarget.UNSUPPORTED)

    // 2. Version code parsing
    check(DesktopUpdateParser.versionCodeOf("2.0.0") == 200000)
    check(DesktopUpdateParser.versionCodeOf("v2.1.3") == 201003)
    check(DesktopUpdateParser.versionCodeOf("2.100.0") == null)
    check(DesktopUpdateParser.versionCodeOf("bad") == null)

    // 3. Locale routing and feed ordering
    check(DesktopUpdateParser.preferChinaMirror(Locale.SIMPLIFIED_CHINESE))
    check(DesktopUpdateParser.preferChinaMirror(Locale.forLanguageTag("zh-Hans-SG")))
    check(!DesktopUpdateParser.preferChinaMirror(Locale.TRADITIONAL_CHINESE))
    check(!DesktopUpdateParser.preferChinaMirror(Locale.US))
    check(DesktopUpdateParser.feedOrder(Locale.CHINA).map { it.url } == listOf(CN_UPDATE_MANIFEST_URL, GITHUB_LATEST_RELEASE_URL))
    check(DesktopUpdateParser.feedOrder(Locale.US).map { it.url } == listOf(GITHUB_LATEST_RELEASE_URL, CN_UPDATE_MANIFEST_URL))
    // Non-loopback test feed override must be ignored!
    check(DesktopUpdateParser.feedOrder(Locale.US, "http://evil.example.com/feed.json").first().url == GITHUB_LATEST_RELEASE_URL)
    check(DesktopUpdateParser.feedOrder(Locale.US, "http://127.0.0.1:8080/feed.json").single().isTestFeed)

    // 4. GitHub release parsing & derived Windows mirror
    val dummySha = "a".repeat(64)
    val ghJson = """
        {
          "tag_name": "v2.0.1",
          "html_url": "https://github.com/Ayagikei/LifeUp-Desktop/releases/tag/v2.0.1",
          "body": "Release notes",
          "assets": [
            {"name":"LifeUp-Desktop-2.0.1-windows.msi","size":100,"browser_download_url":"https://github.com/Ayagikei/LifeUp-Desktop/releases/download/v2.0.1/LifeUp-Desktop-2.0.1-windows.msi","digest":"sha256:$dummySha"},
            {"name":"LifeUp-Desktop-2.0.1-macos-arm64.dmg","size":200,"browser_download_url":"https://github.com/Ayagikei/LifeUp-Desktop/releases/download/v2.0.1/LifeUp-Desktop-2.0.1-macos-arm64.dmg","digest":"sha256:$dummySha"}
          ]
        }
    """.trimIndent()
    val parsedGh = checkNotNull(DesktopUpdateParser.parseGitHubRelease(ghJson))
    check(parsedGh.version == "2.0.1" && parsedGh.versionCode == 200001)
    check(parsedGh.assets.size == 2)
    val cnWinCandidates = DesktopUpdateParser.downloadCandidates(parsedGh, DesktopTarget.WINDOWS_X64, preferMirror = true)
    check(cnWinCandidates.size == 2)
    check(cnWinCandidates[0].url.startsWith("https://lifeupcdnpic.cdn.dfyun.com.cn/") && cnWinCandidates[0].format == "zip")
    check(cnWinCandidates[1].url.startsWith("https://github.com/") && cnWinCandidates[1].format == "direct")
    val usWinCandidates = DesktopUpdateParser.downloadCandidates(parsedGh, DesktopTarget.WINDOWS_X64, preferMirror = false)
    check(usWinCandidates[0].url.startsWith("https://github.com/"))

    // 5. Reject HTTP download URLs AND untrusted HTTPS hosts AND traversal asset names
    val insecureJson = """
        {"schemaVersion":1,"version":"2.0.1","versionCode":200001,"assets":{"macos-arm64":{"name":"LifeUp-Desktop-2.0.1-macos-arm64.dmg","url":"http://example.org/app.dmg","sha256":"$dummySha"}}}
    """.trimIndent()
    val parsedInsecure = checkNotNull(DesktopUpdateParser.parseManifest(insecureJson))
    check(DesktopUpdateParser.downloadCandidates(parsedInsecure, DesktopTarget.MACOS_ARM64, preferMirror = false, allowLoopbackHttp = false).isEmpty())
    val untrustedHttpsJson = """
        {"schemaVersion":1,"version":"2.0.1","versionCode":200001,"assets":{"macos-arm64":{"name":"LifeUp-Desktop-2.0.1-macos-arm64.dmg","url":"https://evil.example.org/LifeUp-Desktop-2.0.1-macos-arm64.dmg","sha256":"$dummySha"}}}
    """.trimIndent()
    val parsedUntrusted = checkNotNull(DesktopUpdateParser.parseManifest(untrustedHttpsJson))
    check(DesktopUpdateParser.downloadCandidates(parsedUntrusted, DesktopTarget.MACOS_ARM64, preferMirror = false, allowLoopbackHttp = false).isEmpty())
    val traversalAssetJson = """
        {"schemaVersion":1,"version":"2.0.1","versionCode":200001,"assets":{"macos-arm64":{"name":"../../evil.dmg","url":"https://github.com/Ayagikei/LifeUp-Desktop/releases/download/v2.0.1/evil.dmg","sha256":"$dummySha"}}}
    """.trimIndent()
    val parsedTraversal = checkNotNull(DesktopUpdateParser.parseManifest(traversalAssetJson))
    check(DesktopUpdateParser.downloadCandidates(parsedTraversal, DesktopTarget.MACOS_ARM64, preferMirror = false, allowLoopbackHttp = false).isEmpty())
    check(!DesktopUpdateParser.isSafeAssetName("../LifeUp-Desktop-2.0.1-macos-arm64.dmg", DesktopTarget.MACOS_ARM64, "2.0.1"))
    check(DesktopUpdateParser.isSafeAssetName("LifeUp-Desktop-2.0.1-macos-arm64.dmg", DesktopTarget.MACOS_ARM64, "2.0.1"))
    check(DesktopUpdateInstaller.defaultUpdatesDir("Mac OS X", "/Users/test").path == "/Users/test/Library/Caches/LifeUp Desktop/updates")
    check(DesktopUpdateInstaller.defaultUpdatesDir("Windows 11", "C:\\Users\\test", localAppData = "C:\\Users\\test\\AppData\\Local").path.endsWith("LifeUp Desktop/updates"))
    check(DesktopUpdateInstaller.defaultUpdatesDir("Linux", "/home/test", xdgCacheHome = "/home/test/.cache").path == "/home/test/.cache/lifeup-desktop/updates")

    // 6. Self-update eligibility checks
    val tempRoot = Files.createTempDirectory("lifeup-update-check-").toFile()
    try {
        check(DesktopUpdateInstaller.canSelfUpdate(DesktopTarget.MACOS_ARM64, versionUnknown = true, appPath = "/Applications/LifeUp Desktop.app") is SelfUpdateEligibility.Ineligible)
        check(DesktopUpdateInstaller.canSelfUpdate(DesktopTarget.LINUX_X64, versionUnknown = false, appPath = "/usr/bin/lifeup") is SelfUpdateEligibility.Ineligible)
        check(DesktopUpdateInstaller.canSelfUpdate(DesktopTarget.MACOS_ARM64, versionUnknown = false, appPath = "/Volumes/LifeUp Desktop/LifeUp Desktop.app/Contents/MacOS/LifeUp Desktop") is SelfUpdateEligibility.Ineligible)
        check(DesktopUpdateInstaller.canSelfUpdate(DesktopTarget.MACOS_ARM64, versionUnknown = false, appPath = "/private/var/folders/abc/AppTranslocation/xyz/d/LifeUp Desktop.app/Contents/MacOS/LifeUp Desktop") is SelfUpdateEligibility.Ineligible)
        val fakeApp = File(tempRoot, "LifeUp Desktop.app").apply { mkdirs() }
        val fakeBin = File(fakeApp, "Contents/MacOS/LifeUp Desktop").apply { parentFile.mkdirs(); writeText("bin") }
        val readOnly = DesktopUpdateInstaller.canSelfUpdate(
            DesktopTarget.MACOS_ARM64, versionUnknown = false, appPath = fakeBin.absolutePath, writableCheck = { false }
        )
        check(readOnly is SelfUpdateEligibility.Ineligible)
        val writable = DesktopUpdateInstaller.canSelfUpdate(
            DesktopTarget.MACOS_ARM64, versionUnknown = false, appPath = fakeBin.absolutePath, writableCheck = { true }
        )
        check(writable is SelfUpdateEligibility.Eligible && writable.installLocation == fakeApp)

        // 7. ZIP extraction with Zip Slip protection
        val msiBytes = "fake-msi-payload".toByteArray()
        val goodZip = File(tempRoot, "good.zip")
        ZipOutputStream(goodZip.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("LifeUp-Desktop-2.0.1-windows.msi"))
            zos.write(msiBytes)
            zos.closeEntry()
        }
        val extracted = File(tempRoot, "out.msi")
        check(DesktopUpdateInstaller.extractSingleMsiFromZip(goodZip, "LifeUp-Desktop-2.0.1-windows.msi", extracted))
        check(extracted.readBytes().contentEquals(msiBytes))
        val badZip = File(tempRoot, "slip.zip")
        ZipOutputStream(badZip.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("../LifeUp-Desktop-2.0.1-windows.msi"))
            zos.write(msiBytes)
            zos.closeEntry()
        }
        check(!DesktopUpdateInstaller.extractSingleMsiFromZip(badZip, "LifeUp-Desktop-2.0.1-windows.msi", File(tempRoot, "bad.msi")))

        // 8. Loopback end-to-end updater checks (success, sha mismatch, legacy fallback)
        val payloadBytes = "fake-dmg-installer-content".toByteArray()
        val payloadSha = MessageDigest.getInstance("SHA-256").digest(payloadBytes).joinToString("") { "%02x".format(it) }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        var feedMode = "ok"
        server.createContext("/feed.json") { ex ->
            val body = when (feedMode) {
                "ok" -> """{"schemaVersion":1,"version":"2.0.1","versionCode":200001,"releaseUrl":"https://example.org/release","assets":{"macos-arm64":{"name":"LifeUp-Desktop-2.0.1-macos-arm64.dmg","url":"http://127.0.0.1:$port/app.dmg","sha256":"$payloadSha","size":${payloadBytes.size}}}}"""
                "badsha" -> """{"schemaVersion":1,"version":"2.0.1","versionCode":200001,"releaseUrl":"https://example.org/release","assets":{"macos-arm64":{"name":"LifeUp-Desktop-2.0.1-macos-arm64.dmg","url":"http://127.0.0.1:$port/app.dmg","sha256":"${"0".repeat(64)}","size":${payloadBytes.size}}}}"""
                else -> ""
            }
            val code = if (body.isEmpty()) 500 else 200
            val out = body.toByteArray()
            ex.sendResponseHeaders(code, out.size.toLong())
            ex.responseBody.use { it.write(out) }
        }
        server.createContext("/app.dmg") { ex ->
            ex.sendResponseHeaders(200, payloadBytes.size.toLong())
            ex.responseBody.use { it.write(payloadBytes) }
        }
        server.start()
        try {
            val prefs = Preferences.userRoot().node("lifeup-desktop-update-test-${System.nanoTime()}")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                val cacheOk = File(tempRoot, "cache-ok/updates")
                val updaterOk = DesktopUpdater(
                    scope = scope,
                    updatesRoot = cacheOk,
                    preferences = prefs,
                    targetProvider = { DesktopTarget.MACOS_ARM64 },
                    localeProvider = { Locale.US },
                    currentVersionCodeProvider = { 200000 },
                    eligibilityProvider = { SelfUpdateEligibility.Eligible(fakeApp) },
                    testFeedProvider = { "http://127.0.0.1:$port/feed.json" },
                )
                updaterOk.check(manual = true)
                withTimeout(5000) {
                    while (updaterOk.state is DesktopUpdateState.Downloading || updaterOk.state is DesktopUpdateState.Checking) {
                        delay(25)
                    }
                }
                val ready = updaterOk.state as? DesktopUpdateState.ReadyToRestart
                check(ready != null && ready.version == "2.0.1" && ready.stagedFile.isFile) { "Expected ReadyToRestart, got ${updaterOk.state}" }
                // Second check reuses verified cache file without re-downloading.
                val second = updaterOk.check(manual = true)
                check(second is DesktopUpdateState.ReadyToRestart)

                // Bad SHA must delete staged file and fall back to ManualOnly.
                feedMode = "badsha"
                val cacheBad = File(tempRoot, "cache-bad/updates")
                val updaterBad = DesktopUpdater(
                    scope = scope,
                    updatesRoot = cacheBad,
                    preferences = prefs,
                    targetProvider = { DesktopTarget.MACOS_ARM64 },
                    localeProvider = { Locale.US },
                    currentVersionCodeProvider = { 200000 },
                    eligibilityProvider = { SelfUpdateEligibility.Eligible(fakeApp) },
                    testFeedProvider = { "http://127.0.0.1:$port/feed.json" },
                )
                updaterBad.check(manual = true)
                withTimeout(5000) {
                    while (updaterBad.state is DesktopUpdateState.Downloading || updaterBad.state is DesktopUpdateState.Checking) {
                        delay(25)
                    }
                }
                val manual = updaterBad.state as? DesktopUpdateState.ManualOnly
                check(manual != null && manual.fallbackUrl == "https://example.org/release") { "Expected ManualOnly, got ${updaterBad.state}" }
                check(!File(cacheBad, "2.0.1/LifeUp-Desktop-2.0.1-macos-arm64.dmg").exists())

                // When HTTPS feed fails and testFeed is null, falls back to legacy HTTP info (manual only).
                val legacyUpdater = DesktopUpdater(
                    scope = scope,
                    updatesRoot = File(tempRoot, "cache-legacy/updates"),
                    preferences = prefs,
                    client = okhttp3.OkHttpClient.Builder().addInterceptor {
                        throw java.io.IOException("blocked")
                    }.build(),
                    legacyCheck = {
                        ApiServiceImpl.LocalizedUpdateInfo(
                            versionCode = 200005,
                            versionName = "2.0.5",
                            downloadUrl = null,
                            releaseNotes = null,
                            downloadWebsite = "https://wiki.lifeupapp.fun/zh-cn/index.html#/guide/api_desktop",
                        )
                    },
                    targetProvider = { DesktopTarget.MACOS_ARM64 },
                    localeProvider = { Locale.CHINA },
                    currentVersionCodeProvider = { 200000 },
                    eligibilityProvider = { SelfUpdateEligibility.Eligible(fakeApp) },
                    testFeedProvider = { null },
                )
                val legacyState = legacyUpdater.check(manual = true)
                check(legacyState is DesktopUpdateState.ManualOnly && legacyState.versionCode == 200005)
            } finally {
                scope.cancel()
                runCatching { prefs.removeNode() }
            }
        } finally {
            server.stop(0)
        }
    } finally {
        tempRoot.deleteRecursively()
    }
}
