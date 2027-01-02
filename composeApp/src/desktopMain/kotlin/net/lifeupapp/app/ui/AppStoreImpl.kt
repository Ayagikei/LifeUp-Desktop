package net.lifeupapp.app.ui

import androidx.compose.material.ScaffoldState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.ApiService
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.service.MdnsServiceDiscovery
import net.lifeupapp.app.ui.theme.ThemeStyle
import net.lifeupapp.app.ui.theme.CoverStyle
import net.lifeupapp.app.ui.theme.CoverImages
import androidx.compose.ui.graphics.ImageBitmap
import java.io.IOException
import net.lifeupapp.app.ui.text.Localization
import net.lifeupapp.app.ui.text.DesktopLanguage
import net.lifeupapp.app.ui.text.StringText
import net.lifeupapp.app.utils.ifNullOrBlank
import net.lifeupapp.app.utils.logger
import okhttp3.HttpUrl
import java.io.File
import java.util.prefs.Preferences

class AppStoreImpl(
    private val coroutineScope: CoroutineScope
) {


    val resourceDir
        get() = System.getenv("APPDATA").ifNullOrBlank {
            System.getProperty("compose.application.resources.dir")
        }.ifNullOrBlank {
            System.getProperty("user.dir")
        }


    val cacheDir
        get() = File(resourceDir + File.separator + "LifeUp Desktop" + File.separator + "cache").also {
            if (it.exists().not()) {
                it.mkdirs()
            }
        }

    private val apiService = ApiService.instance

    var strings = initStrings()
        private set


    var dialogStatus: DialogStatus? by mutableStateOf(null)
        private set

    var updateInfo by mutableStateOf<ApiServiceImpl.LocalizedUpdateInfo?>(null)
    internal val updater by lazy {
        net.lifeupapp.app.service.update.DesktopUpdater(
            scope = coroutineScope,
            updatesRoot = net.lifeupapp.app.service.update.DesktopUpdateInstaller.defaultUpdatesDir(),
            preferences = preferences,
        )
    }
    var onRequestRestartForUpdate: (() -> Unit)? = null

    var coinValue: Long? by mutableStateOf(null)
        private set

    var cloudInfo by mutableStateOf<net.lifeupapp.app.datasource.data.Info?>(null)
        private set

    private val preferences = Preferences.userRoot()
    internal val startupLanguage = DesktopLanguage.from(preferences.get(DesktopLanguage.preference, ""))
    internal var language by mutableStateOf(startupLanguage)
        private set

    internal fun selectLanguage(value: DesktopLanguage) {
        preferences.put(DesktopLanguage.preference, value.tag)
        language = value
    }

    var ip by mutableStateOf(preferences.get("ip", ""))
    var port by mutableStateOf(preferences.get("port", "13276"))
    var apiToken by mutableStateOf(preferences.get("apiToken", ""))
        private set

    var themeStyle by mutableStateOf(
        ThemeStyle.entries.find { it.name == preferences.get("themeStyle", ThemeStyle.MODERN.name) }
            ?: ThemeStyle.MODERN
    )
        private set

    fun updateThemeStyle(style: ThemeStyle) {
        themeStyle = style
        preferences.put("themeStyle", style.name)
    }

    var coverStyle by mutableStateOf(CoverStyle.load(preferences))
        private set

    fun updateCover(style: CoverStyle) {
        style.save(preferences)
        coverStyle = style
        coverIssue = null
    }

    private val covers = CoverImages()
    var coverImage by mutableStateOf<ImageBitmap?>(null)
        private set
    var coverIssue by mutableStateOf<org.jetbrains.compose.resources.StringResource?>(null)
        private set
    var savingCover by mutableStateOf(false)
        private set

    fun importCover(source: File) {
        if (savingCover) return
        savingCover = true
        coverIssue = null
        coroutineScope.launch {
            try {
                coverImage = covers.importImage(source)
                updateCover(CoverStyle.IMAGE)
            } catch (_: IOException) {
                coverIssue = Res.string.desk_cover_error
            } catch (_: SecurityException) {
                coverIssue = Res.string.desk_cover_error
            } finally {
                savingCover = false
            }
        }
    }

    suspend fun loadCover() {
        if (coverImage != null || savingCover) return
        val result = try {
            covers.load()
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
        if (coverImage != null || savingCover) return
        coverImage = result
        if (result == null && coverStyle == CoverStyle.IMAGE) coverIssue = Res.string.desk_cover_missing
    }

    var accentArgb by mutableStateOf(preferences.getInt("accentArgb", 0))
        private set

    fun updateAccent(argb: Int) {
        accentArgb = argb
        preferences.putInt("accentArgb", argb)
    }

    var isReadyToCall by mutableStateOf(false)
        private set

    internal var connectionStatus by mutableStateOf(ConnectionStatus.IDLE)
        private set
    val connecting get() = connectionStatus == ConnectionStatus.CHECKING
    internal val desktopFocus = net.lifeupapp.app.ui.page.pomodoro.DesktopFocusStore(
        coroutineScope, endpoint = { if (isReadyToCall) "$ip:$port" else null },
        capabilities = { cloudInfo?.capabilities.orEmpty() }
    )
    internal val skillDirectory = net.lifeupapp.app.ui.component.SkillDirectory(coroutineScope, fetch = {
        ApiServiceImpl.getSkills(includeHidden = "skill.include_hidden" in cloudInfo?.capabilities.orEmpty())
    })
    internal val manualAdds = net.lifeupapp.app.ui.page.pomodoro.ManualAddsByPhone()
    internal var lastAttempt by mutableStateOf<HttpUrl?>(null)
        private set
    val connectionIssue get() = connectionStatus.advice != null
    private var statusJob: Job? = null
    private var checkJob: Job? = null
    private var walletJob: Job? = null
    internal val mdnsServiceDiscovery = MdnsServiceDiscovery()
    private var coinReadAt: Long? = null

    private fun initStrings(): StringText {
        return Localization.get()
    }

    init {
        if (ip.isNotBlank() && apiToken.all { it.code in 32..126 }) connect(ip, port, apiToken)

        coroutineScope.launch {
            var retryDelay = 15 * 60_000L
            while (true) {
                val result = updater.check(manual = false)
                updater.legacyUpdateInfo?.let { updateInfo = it }
                if (result !is net.lifeupapp.app.service.update.DesktopUpdateState.Failed) {
                    // Success, check for updates every 3 hours
                    retryDelay = 1000L * 60 * 60 * 3 // 3 hours
                } else {
                    // Failure, retry with increasing delay
                    retryDelay *= 2 // Double the delay time
                    if (retryDelay > 1000L * 60 * 60 * 3) {
                        retryDelay = 1000L * 60 * 60 * 3
                    }
                }
                delay(retryDelay)
            }
        }
    }

    fun listServerInfo(): List<MdnsServiceDiscovery.IpAndPort> {
        return mdnsServiceDiscovery.ipAndPorts.values.toList()
    }


    suspend fun checkUpdateAwait(): ApiServiceImpl.LocalizedUpdateInfo? {
        return try {
            apiService.checkUpdate()?.also { updateInfo = it }
        } catch (_: IOException) {
            null
        } catch (_: kotlinx.serialization.SerializationException) {
            null
        }
    }

    fun connect(address: String, portText: String, token: String) {
        val endpoint = connectionUrl(address, portText) ?: return
        checkJob?.cancel()
        statusJob?.cancel()
        desktopFocus.setAuto(false)
        walletJob?.cancel()
        skillDirectory.disconnect()
        lastAttempt = endpoint
        isReadyToCall = false
        connectionStatus = ConnectionStatus.CHECKING
        coinValue = null
        coinReadAt = null
        cloudInfo = null
        OkHttpClientHolder.connect(endpoint, token.trim())
        checkJob = coroutineScope.launch {
            try {
                val value = apiService.getCoin().getOrThrow()
                ensureActive()
                ip = endpoint.host
                port = endpoint.port.toString()
                apiToken = token.trim()
                preferences.put("ip", ip)
                preferences.put("port", port)
                preferences.put("apiToken", apiToken)
                coinValue = value
                coinReadAt = System.nanoTime()
                val info = runCatching { apiService.getInfo() }.getOrNull()
                ensureActive()
                cloudInfo = info
                isReadyToCall = true
                connectionStatus = ConnectionStatus.ONLINE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                reportConnection(e)
            }
        }
    }

    private fun reportConnection(failure: Throwable?) {
        statusJob?.cancel()
        val status = ConnectionStatus.from(failure)
        connectionStatus = status
        // Show the original result immediately. A slow optional probe must not delay wallet reads.
        if (status.canDiagnose) {
            statusJob = coroutineScope.launch { connectionStatus = status.diagnose() }
        }
    }

    fun refreshWalletOnNavigation() {
        if (walletJob?.isActive == true) return
        val last = coinReadAt
        if (last == null || System.nanoTime() - last >= 10_000_000_000L) fetchCoin()
    }

    internal fun refreshRewards() {
        fetchCoin()
        skillDirectory.afterReward()
    }

    fun fetchCoin() {
        if (isReadyToCall) refreshWallet()
    }

    // The sidebar and the status page share this read. A failure on another panel (e.g. skills)
    // must not cancel it, and a slower pre-mutation balance must never replace a newer one.
    internal fun refreshWallet(read: suspend () -> Result<Long> = apiService::getCoin): Deferred<Result<Long>> {
        walletJob?.cancel()
        return coroutineScope.async {
            val result = read()
            ensureActive()
            reportConnection(result.exceptionOrNull())
            coinReadAt = if (result.isSuccess) System.nanoTime() else null
            result.onSuccess { coinValue = it }
        }.also { walletJob = it }
    }
}

internal fun connectionUrl(address: String, portText: String): HttpUrl? {
    val port = portText.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    return try {
        HttpUrl.Builder().scheme("http").host(address.trim()).port(port).build()
    } catch (_: IllegalArgumentException) {
        null
    }
}

val AppStore = compositionLocalOf<AppStoreImpl> {
    error("AppStore is missing")
}

val ScaffoldState = compositionLocalOf<ScaffoldState> { error("ScaffoldState error") }

val Strings: StringText
    get() = Localization.get()
