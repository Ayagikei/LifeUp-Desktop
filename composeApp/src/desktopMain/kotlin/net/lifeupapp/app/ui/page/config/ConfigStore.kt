package net.lifeupapp.app.ui.page.config

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.connectionUrl
import net.lifeupapp.app.ui.view.DesktopLink
import java.net.URI
import java.net.URISyntaxException

private val cloudAddress = Regex("""(\[[0-9a-fA-F.:]+]|[a-zA-Z0-9._-]+):([0-9]+)""")

internal class ConfigStore(
    private val globalStore: AppStoreImpl
) {

    var state: ConfigState by mutableStateOf(
        ConfigState(
            isDialogShowing = false,
            address = globalStore.ip,
            port = globalStore.port,
            apiToken = globalStore.apiToken
        )
    )
        private set

    data class ConfigState(
        val isDialogShowing: Boolean,
        val address: String,
        val port: String,
        val apiToken: String,
        val selected: Boolean = false
    ) {
        private val combined get() = cloudAddress.matchEntire(address.trim())?.destructured?.let { (host, value) ->
            connectionUrl(host, value)
        }
        val endpoint get() = combined ?: connectionUrl(address, port)

        fun editAddress(value: String) = copy(
            address = value, selected = false, apiToken = if (value == address) apiToken else ""
        )

        // Split a copied IP:port when editing ends so typing a port does not move the cursor mid-entry.
        fun finishAddress(): ConfigState {
            val value = combined ?: return this
            return copy(address = value.host, port = value.port.toString())
        }

        fun select(host: String, portText: String, fromQr: Boolean = false) = copy(
            isDialogShowing = false,
            address = host,
            port = portText,
            apiToken = if (!fromQr && host == address && portText == port) apiToken else "",
            selected = true
        )
    }

    fun updateState(block: ConfigState.() -> ConfigState) {
        state = state.block()
    }

    fun connect() {
        updateState { finishAddress().copy(selected = false) }
        globalStore.connect(state.address, state.port, state.apiToken)
    }
}

internal fun updateLink(raw: String?): DesktopLink? {
    val address = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val uri = try {
        URI(address)
    } catch (_: URISyntaxException) {
        return null
    }
    if (!uri.isAbsolute || uri.host == null || uri.userInfo != null || uri.port == 0 || uri.port > 65535) return null
    return DesktopLink(0, address.length, address, uri).takeIf { it.web }
}
