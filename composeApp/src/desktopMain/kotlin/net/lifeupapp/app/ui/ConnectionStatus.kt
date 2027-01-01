package net.lifeupapp.app.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import net.lifeupapp.app.base.ResponseTimeout
import java.net.ConnectException
import java.net.NoRouteToHostException
import net.lifeupapp.app.datasource.ApiServiceImpl
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.net.ApiError
import net.lifeupapp.app.datasource.net.HttpException
import org.jetbrains.compose.resources.StringResource
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal enum class LinkState(val label: StringResource) {
    IDLE(Res.string.link_idle), CHECKING(Res.string.link_checking), UNKNOWN(Res.string.link_unknown),
    OK(Res.string.link_ok), READ_FAILED(Res.string.link_read_failed), NO_REPLY(Res.string.link_no_reply),
    PERMISSION(Res.string.link_permission), STOPPED(Res.string.link_stopped), MISSING(Res.string.link_missing),
    ADDRESS(Res.string.link_address), PORT(Res.string.link_port), TIMEOUT(Res.string.link_timeout),
    DENIED(Res.string.link_denied), BUSY(Res.string.link_busy), INVALID(Res.string.link_invalid)
}

// A failed HTTP request says nothing about the two apps on the phone.
internal enum class ConnectionStatus(
    val provider: LinkState, val http: LinkState, val title: StringResource, val advice: StringResource? = null,
) {
    IDLE(LinkState.IDLE, LinkState.IDLE, Res.string.desk_ui_no_phone),
    CHECKING(LinkState.UNKNOWN, LinkState.CHECKING, Res.string.desk_connecting),
    ONLINE(LinkState.OK, LinkState.OK, Res.string.connection_online),
    APP_ACCESS(LinkState.READ_FAILED, LinkState.OK, Res.string.link_app_title, Res.string.link_app_help),
    APP_READ(LinkState.READ_FAILED, LinkState.OK, Res.string.link_read_title, Res.string.link_read_help),
    PERMISSION(LinkState.PERMISSION, LinkState.OK, Res.string.link_permission_title, Res.string.link_permission_help),
    STOPPED(LinkState.STOPPED, LinkState.OK, Res.string.link_stopped_title, Res.string.link_stopped_help),
    MISSING(LinkState.MISSING, LinkState.OK, Res.string.link_missing_title, Res.string.link_missing_help),
    NETWORK(LinkState.UNKNOWN, LinkState.NO_REPLY, Res.string.link_network_title, Res.string.link_network_help),
    ADDRESS(LinkState.UNKNOWN, LinkState.ADDRESS, Res.string.link_address_title, Res.string.link_address_help),
    PORT(LinkState.UNKNOWN, LinkState.PORT, Res.string.link_port_title, Res.string.link_port_help),
    TIMEOUT(LinkState.UNKNOWN, LinkState.TIMEOUT, Res.string.link_timeout_title, Res.string.link_timeout_help),
    APP_TIMEOUT(LinkState.TIMEOUT, LinkState.OK, Res.string.link_app_timeout_title, Res.string.link_app_timeout_help),
    AUTH(LinkState.UNKNOWN, LinkState.DENIED, Res.string.link_auth_title, Res.string.link_auth_help),
    BUSY(LinkState.UNKNOWN, LinkState.BUSY, Res.string.link_busy_title, Res.string.link_busy_help),
    REPLY(LinkState.UNKNOWN, LinkState.INVALID, Res.string.link_reply_title, Res.string.link_reply_help),
    UNCONFIRMED(LinkState.UNKNOWN, LinkState.UNKNOWN, Res.string.desk_connection_issue, Res.string.link_uncertain_help);

    val canDiagnose get() = this == APP_ACCESS || this == APP_READ || this == TIMEOUT

    // /diagnostics does not touch the provider, so it can still reply if LifeUp is suspended.
    suspend fun diagnose(): ConnectionStatus {
        if (!canDiagnose) return this
        currentCoroutineContext().ensureActive()
        val result = try {
            ApiServiceImpl.read<JsonObject>(if (this == TIMEOUT) "/diagnostics" else "/lifeup_status")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        currentCoroutineContext().ensureActive()
        if (this == TIMEOUT) {
            return if ((result?.get("schemaVersion") as? JsonPrimitive)?.intOrNull == 1 &&
                (result?.get("cloudVersion") as? JsonPrimitive)?.intOrNull != null) APP_TIMEOUT else this
        }
        return when ((result?.get("status") as? JsonPrimitive)?.content) {
            "check_authorization" -> PERMISSION
            "not_running" -> STOPPED
            "not_installed" -> MISSING
            else -> this
        }
    }

    companion object {
        fun from(failure: Throwable?): ConnectionStatus = when (failure) {
            null -> ONLINE
            is HttpException -> when (failure.error) {
                ApiError.LifeUpNotRunning -> APP_ACCESS
                ApiError.MissingBalance, ApiError.UnknownError(10002) -> APP_READ
                ApiError.AuthenticationError -> AUTH
                ApiError.NetworkError -> NETWORK
                ApiError.UnknownError(503), ApiError.UnknownError(10003) -> BUSY
                else -> REPLY
            }
            is UnknownHostException, is NoRouteToHostException -> ADDRESS
            is ConnectException -> when {
                failure.cause is NoRouteToHostException -> ADDRESS
                generateSequence<Throwable>(failure) { it.cause }.any {
                    it.message?.contains("refused", ignoreCase = true) == true
                } -> PORT
                else -> NETWORK
            }
            is ResponseTimeout -> TIMEOUT
            is SocketException, is SocketTimeoutException -> NETWORK
            is SerializationException -> REPLY
            else -> UNCONFIRMED
        }
    }
}
