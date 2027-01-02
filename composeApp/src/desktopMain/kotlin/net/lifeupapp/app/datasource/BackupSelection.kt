package net.lifeupapp.app.datasource

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Null keeps the original request for older versions without an options receipt. */
internal data class BackupSelection(val media: Boolean, val account: Boolean? = null, val emoji: Boolean? = null) {
    fun url(host: String) = "$host/data/export".toHttpUrl().newBuilder()
        .addQueryParameter("withMedia", media.toString())
        .apply {
            account?.let { addQueryParameter("includeAccountSensitiveInfo", it.toString()) }
            emoji?.let { addQueryParameter("includeEmojiImages", (media && it).toString()) }
        }.build()

    fun confirmed(data: JsonObject): Boolean {
        if (account == null && emoji == null) return true
        fun flag(key: String) = (data[key] as? JsonPrimitive)?.booleanOrNull
        return flag("withMedia") == media &&
            flag("includeAccountSensitiveInfo") == (account ?: true) &&
            flag("includeEmojiImages") == (media && emoji == true)
    }
}

internal fun backupExtensions(capabilities: Set<String>): List<String> =
    if ("backup.import_legacy" in capabilities) listOf("lfbak", "db", "zip") else listOf("lfbak")
