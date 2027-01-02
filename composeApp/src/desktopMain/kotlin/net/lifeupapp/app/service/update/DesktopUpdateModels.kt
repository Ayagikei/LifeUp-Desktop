package net.lifeupapp.app.service.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.Locale

internal const val CN_UPDATE_MANIFEST_URL = "https://wiki.lifeupapp.fun/zh-cn/guide/desktop_latest.json"
internal const val GITHUB_LATEST_RELEASE_URL = "https://api.github.com/repos/Ayagikei/LifeUp-Desktop/releases/latest"
internal const val GITHUB_RELEASES_PAGE = "https://github.com/Ayagikei/LifeUp-Desktop/releases/latest"

internal enum class DesktopTarget(val assetKey: String, val supportsSelfUpdate: Boolean) {
    WINDOWS_X64("windows-x64", supportsSelfUpdate = true),
    MACOS_ARM64("macos-arm64", supportsSelfUpdate = true),
    MACOS_X64("macos-x64", supportsSelfUpdate = true),
    LINUX_X64("linux-x64", supportsSelfUpdate = false),
    UNSUPPORTED("unsupported", supportsSelfUpdate = false);

    fun expectedAssetName(version: String): String? {
        val cleaned = version.trim().removePrefix("v")
        return when (this) {
            WINDOWS_X64 -> "LifeUp-Desktop-$cleaned-windows.msi"
            MACOS_ARM64 -> "LifeUp-Desktop-$cleaned-macos-arm64.dmg"
            MACOS_X64 -> "LifeUp-Desktop-$cleaned-macos-x64.dmg"
            LINUX_X64 -> "lifeup-desktop_${cleaned}_amd64.deb"
            UNSUPPORTED -> null
        }
    }

    fun matchesAssetName(name: String): Boolean = when (this) {
        WINDOWS_X64 -> name.startsWith("LifeUp-Desktop-") && name.endsWith("-windows.msi")
        MACOS_ARM64 -> name.startsWith("LifeUp-Desktop-") && name.endsWith("-macos-arm64.dmg")
        MACOS_X64 -> name.startsWith("LifeUp-Desktop-") && name.endsWith("-macos-x64.dmg")
        LINUX_X64 -> name.startsWith("lifeup-desktop_") && name.endsWith("_amd64.deb")
        UNSUPPORTED -> false
    }

    companion object {
        fun detect(
            osName: String = System.getProperty("os.name").orEmpty(),
            osArch: String = System.getProperty("os.arch").orEmpty()
        ): DesktopTarget {
            val os = osName.lowercase(Locale.ROOT)
            val arch = osArch.lowercase(Locale.ROOT)
            val isArm64 = arch in setOf("aarch64", "arm64")
            val isX64 = arch in setOf("amd64", "x86_64", "x64")
            return when {
                os.startsWith("windows") && isX64 -> WINDOWS_X64
                os.startsWith("mac") || os.startsWith("darwin") -> when {
                    isArm64 -> MACOS_ARM64
                    isX64 -> MACOS_X64
                    else -> UNSUPPORTED
                }
                os.startsWith("linux") && isX64 -> LINUX_X64
                else -> UNSUPPORTED
            }
        }

        fun keyForAssetName(name: String): String? = entries.firstOrNull { it.matchesAssetName(name) }?.assetKey
    }
}

@Serializable
internal data class DesktopUpdateManifest(
    val schemaVersion: Int = 1,
    val version: String,
    val versionCode: Int,
    val tag: String = "v$version",
    val releaseUrl: String? = null,
    val releaseNotes: String? = null,
    val assets: Map<String, DesktopUpdateAsset> = emptyMap(),
)

@Serializable
internal data class DesktopUpdateAsset(
    val name: String,
    val url: String,
    val sha256: String,
    val size: Long = 0L,
    @SerialName("mirrorUrl") val mirrorUrl: String? = null,
    @SerialName("mirrorFormat") val mirrorFormat: String? = null,
)

internal data class DownloadCandidate(
    val url: String,
    val format: String, // "direct" or "zip"
)

internal sealed interface DesktopUpdateState {
    data object Idle : DesktopUpdateState
    data object Checking : DesktopUpdateState
    data object UpToDate : DesktopUpdateState
    data class Downloading(
        val version: String,
        val progress: Float?,
        val fallbackUrl: String?,
    ) : DesktopUpdateState
    data class ReadyToRestart(
        val version: String,
        val stagedFile: File,
        val target: DesktopTarget,
        val installLocation: File,
        val fallbackUrl: String?,
    ) : DesktopUpdateState
    data class ManualOnly(
        val version: String?,
        val versionCode: Int,
        val fallbackUrl: String?,
    ) : DesktopUpdateState
    data class Failed(
        val fallbackUrl: String?,
    ) : DesktopUpdateState
}

internal object DesktopUpdateParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val versionRegex = Regex("""^(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)$""")
    private val sha256Regex = Regex("""^[0-9a-f]{64}$""")
    private val loopbackHosts = setOf("127.0.0.1", "localhost", "::1", "[::1]")
    private val trustedDownloadHosts = setOf(
        "github.com",
        "lifeupcdnpic.cdn.dfyun.com.cn",
    )

    fun isSafeAssetName(name: String, target: DesktopTarget, version: String): Boolean {
        if (name.contains('/') || name.contains('\\') || name.contains("..")) return false
        return name == target.expectedAssetName(version)
    }

    fun versionCodeOf(version: String): Int? {
        val cleaned = version.trim().removePrefix("v")
        val match = versionRegex.matchEntire(cleaned) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        val patch = match.groupValues[3].toIntOrNull() ?: return null
        return major * 100000 + minor * 1000 + patch
    }

    fun normalizeSha256(raw: String?): String? {
        val hex = raw?.trim()?.lowercase(Locale.ROOT)?.removePrefix("sha256:") ?: return null
        return hex.takeIf { sha256Regex.matches(it) }
    }

    fun preferChinaMirror(locale: Locale = Locale.getDefault()): Boolean {
        val lang = locale.language.lowercase(Locale.ROOT)
        if (lang != "zh") return false
        val script = locale.script.lowercase(Locale.ROOT)
        val country = locale.country.uppercase(Locale.ROOT)
        return script == "hans" || country == "CN" || (script.isEmpty() && country.isEmpty())
    }

    fun isLoopbackUrl(raw: String?): Boolean {
        val url = raw?.trim()?.toHttpUrlOrNull() ?: return false
        return url.host.lowercase(Locale.ROOT) in loopbackHosts && url.username.isEmpty() && url.password.isEmpty()
    }

    fun isAllowedDownloadUrl(raw: String?, allowLoopbackHttp: Boolean = false): Boolean {
        val url = raw?.trim()?.toHttpUrlOrNull() ?: return false
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return false
        val host = url.host.lowercase(Locale.ROOT)
        if (url.scheme.equals("https", ignoreCase = true) && host in trustedDownloadHosts) return true
        return allowLoopbackHttp && url.scheme.equals("http", ignoreCase = true) && host in loopbackHosts
    }

    fun windowsMirrorUrl(version: String): String {
        val cleaned = version.trim().removePrefix("v")
        return "https://lifeupcdnpic.cdn.dfyun.com.cn/download/windows/stable/LifeUp-Desktop-$cleaned-windows.zip"
    }

    fun feedOrder(locale: Locale, testFeed: String? = null): List<FeedSource> {
        val normalizedTest = testFeed?.trim()?.takeIf { isLoopbackUrl(it) }
        if (normalizedTest != null) {
            return listOf(FeedSource(normalizedTest, isGitHubApi = false, isTestFeed = true))
        }
        val cn = FeedSource(CN_UPDATE_MANIFEST_URL, isGitHubApi = false)
        val gh = FeedSource(GITHUB_LATEST_RELEASE_URL, isGitHubApi = true)
        return if (preferChinaMirror(locale)) listOf(cn, gh) else listOf(gh, cn)
    }

    fun downloadCandidates(
        manifest: DesktopUpdateManifest,
        target: DesktopTarget,
        preferMirror: Boolean,
        allowLoopbackHttp: Boolean = false,
    ): List<DownloadCandidate> {
        val asset = manifest.assets[target.assetKey] ?: return emptyList()
        if (!isSafeAssetName(asset.name, target, manifest.version)) return emptyList()
        if (normalizeSha256(asset.sha256) == null) return emptyList()
        val direct = asset.url.takeIf { isAllowedDownloadUrl(it, allowLoopbackHttp) }
            ?.let { DownloadCandidate(it, "direct") }
        val explicitMirror = asset.mirrorUrl?.takeIf { isAllowedDownloadUrl(it, allowLoopbackHttp) }
            ?.let { DownloadCandidate(it, asset.mirrorFormat?.lowercase(Locale.ROOT).takeIf { f -> f == "zip" } ?: "direct") }
        val derivedMirror = if (explicitMirror == null && target == DesktopTarget.WINDOWS_X64 && !allowLoopbackHttp) {
            windowsMirrorUrl(manifest.version).takeIf { isAllowedDownloadUrl(it, false) }
                ?.let { DownloadCandidate(it, "zip") }
        } else null
        val mirror = explicitMirror ?: derivedMirror
        return if (preferMirror) listOfNotNull(mirror, direct) else listOfNotNull(direct, mirror)
    }

    fun parseManifest(body: String): DesktopUpdateManifest? = runCatching {
        val parsed = json.decodeFromString<DesktopUpdateManifest>(body)
        val code = versionCodeOf(parsed.version) ?: return null
        if (parsed.versionCode != code) return null
        parsed.copy(
            version = parsed.version.trim().removePrefix("v"),
            assets = parsed.assets.mapValues { (_, asset) ->
                asset.copy(sha256 = normalizeSha256(asset.sha256).orEmpty())
            }
        )
    }.getOrNull()

    fun parseGitHubRelease(body: String): DesktopUpdateManifest? = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val tag = root.string("tag_name") ?: return null
        val version = tag.removePrefix("v")
        val code = versionCodeOf(version) ?: return null
        val releaseUrl = root.string("html_url") ?: GITHUB_RELEASES_PAGE
        val notes = root.string("body")
        val rawAssets: JsonArray = root["assets"]?.jsonArray ?: JsonArray(emptyList())
        val assets = linkedMapOf<String, DesktopUpdateAsset>()
        for (element in rawAssets) {
            val obj = element.jsonObject
            val name = obj.string("name") ?: continue
            val key = DesktopTarget.keyForAssetName(name) ?: continue
            val downloadUrl = obj.string("browser_download_url") ?: continue
            val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L
            val sha256 = normalizeSha256(obj.string("digest")).orEmpty()
            assets[key] = DesktopUpdateAsset(
                name = name,
                url = downloadUrl,
                sha256 = sha256,
                size = size,
            )
        }
        DesktopUpdateManifest(
            schemaVersion = 1,
            version = version,
            versionCode = code,
            tag = tag,
            releaseUrl = releaseUrl,
            releaseNotes = notes,
            assets = assets,
        )
    }.getOrNull()

    private fun JsonObject.string(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
}

internal data class FeedSource(
    val url: String,
    val isGitHubApi: Boolean,
    val isTestFeed: Boolean = false,
)
