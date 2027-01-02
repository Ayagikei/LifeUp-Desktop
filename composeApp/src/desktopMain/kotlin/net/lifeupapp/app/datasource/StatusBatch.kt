package net.lifeupapp.app.datasource

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import net.lifeupapp.app.base.json
import net.lifeupapp.app.datasource.net.HttpResponse
import net.lifeupapp.app.datasource.net.HttpException
import net.lifeupapp.app.datasource.net.ApiError
import java.io.IOException

@Serializable
private data class ProviderReceipt(val url: String, val index: Int?, val state: String?, val result: JsonObject?)

internal data class StatusBatch(val balance: Result<Long>, val settings: Result<JsonObject>)

internal suspend fun ApiServiceImpl.readStatusBatch(): StatusBatch {
    // Only combine independent reads. Reward and purchase commands still get individual receipts.
    val urls = listOf(
        buildLifeUpUrl("query", listOf("key" to "coin")),
        buildLifeUpUrl("shop_settings", listOf("query" to "true")),
    )
    val response = postProvider(buildJsonObject {
        put("detailed", true)
        putJsonArray("urls") { urls.forEach { add(it) } }
    })
    return parseStatusBatch(response, urls)
}

internal fun parseStatusBatch(body: String, urls: List<String>): StatusBatch {
    val rows = json.decodeFromString<HttpResponse<List<ProviderReceipt>>>(body).dataOrThrow()
    fun result(index: Int): Result<JsonObject> {
        val row = rows.singleOrNull { it.index == index }
        val data = row?.result
        if (row?.url != urls[index] || row.state != "returned" || data == null ||
            (data["api_result"] as? JsonPrimitive)?.booleanOrNull != true
        ) return Result.failure(IOException())
        return Result.success(data)
    }
    val balance = result(0).getOrNull()?.get("value") as? JsonPrimitive
    return StatusBatch(balance?.longOrNull?.let { Result.success(it) } ?: Result.failure(HttpException(ApiError.MissingBalance)), result(1))
}
