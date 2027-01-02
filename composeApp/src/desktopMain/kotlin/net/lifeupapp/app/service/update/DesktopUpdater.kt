package net.lifeupapp.app.service.update

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.base.Val
import net.lifeupapp.app.datasource.ApiService
import net.lifeupapp.app.datasource.ApiServiceImpl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

internal class DesktopUpdater(
    private val scope: CoroutineScope,
    updatesRoot: File,
    private val preferences: Preferences,
    private val client: OkHttpClient = OkHttpClientHolder.publicClient.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .build(),
    private val legacyCheck: suspend () -> ApiServiceImpl.LocalizedUpdateInfo? = {
        ApiService.instance.checkUpdate()
    },
    private val targetProvider: () -> DesktopTarget = { DesktopTarget.detect() },
    private val localeProvider: () -> Locale = { Locale.getDefault() },
    private val currentVersionCodeProvider: () -> Int = { resolveEffectiveVersionCode() },
    private val eligibilityProvider: (DesktopTarget) -> SelfUpdateEligibility = { target ->
        DesktopUpdateInstaller.canSelfUpdate(
            target = target,
            versionUnknown = resolveVersionUnknown(),
        )
    },
    private val testFeedProvider: () -> String? = {
        System.getProperty("lifeup.desktop.update.testFeed")
            ?: System.getenv("LIFEUP_DESKTOP_UPDATE_TEST_FEED")
    },
) {
    val updatesDir = updatesRoot

    var state by mutableStateOf<DesktopUpdateState>(DesktopUpdateState.Idle)
        private set

    var legacyUpdateInfo by mutableStateOf<ApiServiceImpl.LocalizedUpdateInfo?>(null)
        private set

    var autoApplyOnExit by mutableStateOf(preferences.getBoolean(PREF_AUTO_APPLY, true))
        private set

    private val mutex = Mutex()
    private var downloadJob: Job? = null

    fun setAutoApply(enabled: Boolean) {
        autoApplyOnExit = enabled
        preferences.putBoolean(PREF_AUTO_APPLY, enabled)
    }

    suspend fun check(manual: Boolean = false): DesktopUpdateState = mutex.withLock {
        val currentState = state
        if (currentState is DesktopUpdateState.Downloading && !manual) return currentState
        if (currentState is DesktopUpdateState.ReadyToRestart && !manual) return currentState
        if (manual && currentState is DesktopUpdateState.ReadyToRestart) return currentState

        val locale = localeProvider()
        val testFeed = testFeedProvider()?.takeIf { DesktopUpdateParser.isLoopbackUrl(it) }
        val allowLoopbackHttp = testFeed != null
        val target = targetProvider()
        val currentCode = currentVersionCodeProvider()

        if (state !is DesktopUpdateState.Downloading) state = DesktopUpdateState.Checking

        val manifest = fetchFirstManifest(DesktopUpdateParser.feedOrder(locale, testFeed))
        if (manifest == null) {
            if (testFeed == null) {
                val legacy = runCatching { legacyCheck() }.getOrNull()
                if (legacy != null) {
                    legacyUpdateInfo = legacy
                    if (legacy.versionCode > currentCode) {
                        val manualState = DesktopUpdateState.ManualOnly(
                            version = legacy.versionName?.takeIf { it.isNotBlank() },
                            versionCode = legacy.versionCode,
                            fallbackUrl = legacy.downloadWebsite,
                        )
                        state = manualState
                        return manualState
                    }
                    state = DesktopUpdateState.UpToDate
                    return DesktopUpdateState.UpToDate
                }
            }
            val failed = DesktopUpdateState.Failed(fallbackUrl = GITHUB_RELEASES_PAGE)
            state = failed
            return failed
        }

        if (manifest.versionCode <= currentCode) {
            cleanupOldVersions(keepVersion = null)
            state = DesktopUpdateState.UpToDate
            return DesktopUpdateState.UpToDate
        }

        val fallbackUrl = manifest.releaseUrl ?: GITHUB_RELEASES_PAGE
        val asset = manifest.assets[target.assetKey]
        val safeAssetName = target.expectedAssetName(manifest.version)
        val expectedSha = DesktopUpdateParser.normalizeSha256(asset?.sha256)
        val eligibility = eligibilityProvider(target)
        val candidates = DesktopUpdateParser.downloadCandidates(
            manifest = manifest,
            target = target,
            preferMirror = DesktopUpdateParser.preferChinaMirror(locale),
            allowLoopbackHttp = allowLoopbackHttp,
        )

        if (asset == null || safeAssetName == null || !DesktopUpdateParser.isSafeAssetName(asset.name, target, manifest.version) ||
            expectedSha == null || candidates.isEmpty() || eligibility !is SelfUpdateEligibility.Eligible
        ) {
            val manualState = DesktopUpdateState.ManualOnly(
                version = manifest.version,
                versionCode = manifest.versionCode,
                fallbackUrl = fallbackUrl,
            )
            state = manualState
            return manualState
        }

        val versionDir = File(updatesDir, manifest.version)
        val stagedFile = File(versionDir, safeAssetName)
        if (stagedFile.canonicalFile.parentFile != versionDir.canonicalFile) {
            val manualState = DesktopUpdateState.ManualOnly(manifest.version, manifest.versionCode, fallbackUrl)
            state = manualState
            return manualState
        }
        val cachedValid = withContext(Dispatchers.IO) {
            stagedFile.isFile && sha256Hex(stagedFile) == expectedSha
        }
        if (cachedValid) {
            cleanupOldVersions(keepVersion = manifest.version)
            val ready = DesktopUpdateState.ReadyToRestart(
                version = manifest.version,
                stagedFile = stagedFile,
                target = target,
                installLocation = eligibility.installLocation,
                fallbackUrl = fallbackUrl,
            )
            state = ready
            return ready
        }

        cleanupOldVersions(keepVersion = manifest.version)
        state = DesktopUpdateState.Downloading(manifest.version, progress = null, fallbackUrl = fallbackUrl)
        downloadJob?.cancel()
        val job = scope.launch {
            val ok = withContext(Dispatchers.IO) {
                downloadAndVerify(
                    candidates = candidates,
                    expectedAssetName = safeAssetName,
                    expectedSha256 = expectedSha,
                    versionDir = versionDir,
                    destFile = stagedFile,
                    onProgress = { progress ->
                        scope.launch {
                            if (state is DesktopUpdateState.Downloading) {
                                state = DesktopUpdateState.Downloading(manifest.version, progress, fallbackUrl)
                            }
                        }
                    }
                )
            }
            state = if (ok) {
                DesktopUpdateState.ReadyToRestart(
                    version = manifest.version,
                    stagedFile = stagedFile,
                    target = target,
                    installLocation = eligibility.installLocation,
                    fallbackUrl = fallbackUrl,
                )
            } else {
                DesktopUpdateState.ManualOnly(
                    version = manifest.version,
                    versionCode = manifest.versionCode,
                    fallbackUrl = fallbackUrl,
                )
            }
        }
        downloadJob = job
        return state
    }

    fun applyPendingOnExit(relaunch: Boolean): Boolean {
        val ready = state as? DesktopUpdateState.ReadyToRestart ?: return false
        if (!relaunch && !autoApplyOnExit) return false
        if (!ready.stagedFile.isFile) return false
        return DesktopUpdateInstaller.launchInstaller(
            stagedFile = ready.stagedFile,
            target = ready.target,
            installLocation = ready.installLocation,
            scriptDir = updatesDir,
            relaunch = relaunch,
            expectedVersion = ready.version,
        )
    }

    private suspend fun fetchFirstManifest(sources: List<FeedSource>): DesktopUpdateManifest? =
        withContext(Dispatchers.IO) {
            for (source in sources) {
                val body = try {
                    val req = Request.Builder().url(source.url).apply {
                        if (source.isGitHubApi) header("Accept", "application/vnd.github+json")
                    }.build()
                    client.newCall(req).execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        response.body?.string()
                    }
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                } ?: continue

                val parsed = if (source.isGitHubApi) {
                    DesktopUpdateParser.parseGitHubRelease(body)
                } else {
                    DesktopUpdateParser.parseManifest(body)
                        ?: DesktopUpdateParser.parseGitHubRelease(body)
                }
                if (parsed != null) return@withContext parsed
            }
            null
        }

    private fun downloadAndVerify(
        candidates: List<DownloadCandidate>,
        expectedAssetName: String,
        expectedSha256: String,
        versionDir: File,
        destFile: File,
        onProgress: (Float?) -> Unit,
    ): Boolean {
        versionDir.mkdirs()
        for (candidate in candidates) {
            val partFile = File(versionDir, "${expectedAssetName}.${candidate.format}.part")
            try {
                val req = Request.Builder().url(candidate.url).build()
                val downloaded = client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) return@use false
                    val body = response.body ?: return@use false
                    val total = body.contentLength()
                    var readTotal = 0L
                    var lastReported = -1
                    body.byteStream().use { input ->
                        partFile.outputStream().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                                readTotal += count
                                if (total > 0L) {
                                    val pct = ((readTotal * 100L) / total).toInt().coerceIn(0, 100)
                                    if (pct != lastReported) {
                                        lastReported = pct
                                        onProgress(pct / 100f)
                                    }
                                }
                            }
                        }
                    }
                    true
                }
                if (!downloaded) {
                    partFile.delete()
                    continue
                }

                val candidateTarget = if (candidate.format == "zip") {
                    val extracted = File(versionDir, expectedAssetName)
                    val ok = DesktopUpdateInstaller.extractSingleMsiFromZip(partFile, expectedAssetName, extracted)
                    partFile.delete()
                    if (!ok) {
                        extracted.delete()
                        continue
                    }
                    extracted
                } else {
                    partFile
                }

                val actualSha = sha256Hex(candidateTarget)
                if (actualSha != expectedSha256) {
                    candidateTarget.delete()
                    continue
                }

                if (candidateTarget != destFile) {
                    if (destFile.exists()) destFile.delete()
                    if (!candidateTarget.renameTo(destFile)) {
                        candidateTarget.copyTo(destFile, overwrite = true)
                        candidateTarget.delete()
                    }
                }
                return true
            } catch (e: CancellationException) {
                partFile.delete()
                throw e
            } catch (_: IOException) {
                partFile.delete()
            } catch (_: IllegalArgumentException) {
                partFile.delete()
            }
        }
        return false
    }

    private fun cleanupOldVersions(keepVersion: String?) {
        if (!updatesDir.isDirectory) return
        updatesDir.listFiles()?.forEach { entry ->
            if (entry.isDirectory && entry.name != keepVersion) {
                entry.deleteRecursively()
            }
        }
    }

    companion object {
        private const val PREF_AUTO_APPLY = "lifeup.desktop.autoApplyUpdateOnExit"

        internal fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun resolveTestFeed(): String? =
            (System.getProperty("lifeup.desktop.update.testFeed")
                ?: System.getenv("LIFEUP_DESKTOP_UPDATE_TEST_FEED"))
                ?.takeIf { DesktopUpdateParser.isLoopbackUrl(it) }

        private fun resolveVersionUnknown(): Boolean {
            if (resolveTestFeed() != null) {
                val override = System.getProperty("lifeup.desktop.test.version")
                    ?: System.getenv("LIFEUP_DESKTOP_TEST_VERSION")
                if (override != null && DesktopUpdateParser.versionCodeOf(override) != null) return false
            }
            return Val.AppVersion.isUnknown()
        }

        private fun resolveEffectiveVersionCode(): Int {
            if (resolveTestFeed() != null) {
                val override = System.getProperty("lifeup.desktop.test.version")
                    ?: System.getenv("LIFEUP_DESKTOP_TEST_VERSION")
                DesktopUpdateParser.versionCodeOf(override.orEmpty())?.let { return it }
            }
            return Val.versionCode
        }
    }
}
