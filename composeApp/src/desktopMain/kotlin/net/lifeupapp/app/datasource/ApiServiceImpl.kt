package net.lifeupapp.app.datasource

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.base.SessionGuard
import net.lifeupapp.app.base.ResponseTimeout
import net.lifeupapp.app.base.json
import net.lifeupapp.app.datasource.constants.ItemPurchaseResult
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.datasource.net.*
import net.lifeupapp.app.ui.page.feelings.journalUploadName
import net.lifeupapp.app.utils.logger
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.*

internal class PhoneRejection(reason: String) : IOException(reason)

object ApiServiceImpl : ApiService {

    private val log = this.logger

    private val okHttpClient
        get() = OkHttpClientHolder.okHttpClient

    // Check the transport before accepting the Cloud envelope, even if an error page contains valid JSON.
    private fun responseText(request: Request, client: OkHttpClient): String =
        client.newCall(request).execute().use { response ->
            when (response.code) {
                401, 403 -> throw HttpException(ApiError.AuthenticationError)
                422 -> throw HttpException(ApiError.UnknownError(response.code))
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body?.string().orEmpty()
        }

    private suspend inline fun <reified T> readEnvelope(path: String): HttpResponse<T> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(OkHttpClientHolder.host + path).build()
            json.decodeFromString(responseText(request, okHttpClient))
        }

    internal suspend inline fun <reified T> read(path: String): T = readEnvelope<T>(path).dataOrThrow()

    override suspend fun getTasks(categoryId: Long): HttpResponse<List<Task>> =
        readEnvelope("/tasks/$categoryId?withSubTasks=true")

    override suspend fun getTaskCategories(): HttpResponse<List<TaskCategory>> = readEnvelope("/tasks_categories")

    override suspend fun completeTask(id: Long, count: Int?, countSetType: String?) {
        return withContext(Dispatchers.IO) {
            val params = mutableListOf("id" to id.toString(), "ui" to "false")
            if (count != null) {
                params += "count" to count.toString()
                params += "count_set_type" to (countSetType ?: "relative")
            }
            callApiWithResult("complete", params)
        }
    }

    internal fun readBalanceBody(response: okhttp3.Response): String = try {
        response.body?.string().orEmpty()
    } catch (e: java.net.SocketTimeoutException) {
        // Response bodies are consumed after OkHttp's network interceptors return.
        throw ResponseTimeout(e)
    }

    private suspend fun <T> makeRequest(
        path: String,
        transform: (HttpResponse<JsonObject>) -> T
    ): Result<T> {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(OkHttpClientHolder.host + path).build()
                val response = okHttpClient.newCall(request).execute()

                response.use { when (response.code) {
                    401, 403 -> Result.failure(HttpException(ApiError.AuthenticationError))
                    200 -> {
                        val httpResponse = json.decodeFromString<HttpResponse<JsonObject>>(
                            readBalanceBody(response)
                        )

                        when (httpResponse.code) {
                            HttpResponse.SUCCESS -> Result.success(transform(httpResponse))
                            HttpResponse.ERROR -> Result.failure(HttpException(ApiError.ServerError(httpResponse.message)))
                            HttpResponse.LIFEUP_NOT_RUNNING -> Result.failure(HttpException(ApiError.LifeUpNotRunning))
                            else -> Result.failure(HttpException(ApiError.UnknownError(httpResponse.code)))
                        }
                    }

                    else -> Result.failure(HttpException(ApiError.UnknownError(response.code)))
                } }
            } catch (e: IOException) {
                Result.failure(e)
            }
        }
    }

    override suspend fun getCoin(): Result<Long> = try {
        makeRequest("/coin") { response ->
            (response.data?.get("value") as? JsonPrimitive)?.longOrNull
                // Cloud returns a successful empty object when the provider returns no bundle.
                ?: throw HttpException(ApiError.MissingBalance)
        }
    } catch (e: HttpException) {
        Result.failure(e)
    } catch (e: kotlinx.serialization.SerializationException) {
        Result.failure(e)
    }

    override suspend fun getSkills(): List<Skill> = getSkills(includeHidden = false)

    suspend fun getSkills(includeHidden: Boolean): List<Skill> =
        read(if (includeHidden) "/skills?include_hidden=true" else "/skills")

    override suspend fun getAchievementCategories(): List<AchievementCategory> = read("/achievement_categories")

    override suspend fun getAchievement(categoryId: Long): List<Achievement> = read("/achievements/$categoryId")

    override suspend fun getShopItemCategories(includeHidden: Boolean): List<ShopCategory> =
        read<List<ShopCategory>>("/items_categories?include_hidden=$includeHidden").filter { (it.id ?: -1) >= 0 }

    override suspend fun getShopItems(categoryId: Long): List<ShopItem> = read("/items/$categoryId")

    override suspend fun getFeelings(offset: Int, limit: Int): List<Feelings> =
        read("/feelings?offset=$offset&limit=$limit")

    override suspend fun getInfo(): Info = read("/info")

    override suspend fun purchaseItem(id: Long?, price: Long, desc: String): ItemPurchaseResult {
        return withContext(Dispatchers.IO) {
            val params = listOfNotNull(
                id?.let { "id" to it.toString() },
                "purchase_quantity" to "1"
            )

            val apiResult = callApiWithResult("purchase_item", params)

            val resultCode = apiResult.getValueAs("result") { it.jsonPrimitive.int }
                ?: throw IllegalStateException("No result code found in API response")

            val purchaseResult = ItemPurchaseResult.fromCode(resultCode)

            purchaseResult
        }
    }

    internal fun parseBatchResults(body: String?): List<ApiBatchResult> {
        val batch = json.decodeFromString<HttpResponse<List<ApiBatchResult>>>(body.orEmpty()).dataOrThrow()
        if (batch.isEmpty()) throw IOException("Missing response from LifeUp")
        batch.forEach { entry ->
            if (!entry.apiResult.apiResult) {
                val reason = sequenceOf("error_message", "error_code").mapNotNull { key ->
                    (entry.result[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                }.firstOrNull()
                if (reason != null && entry.result.containsKey("api_result")) throw PhoneRejection(reason)
                throw IOException("Missing result from LifeUp")
            }
        }
        return batch
    }

    private suspend fun provider(url: String): List<ApiBatchResult> =
        parseBatchResults(postProvider(buildJsonObject { put("url", url) }))

    internal suspend fun postProvider(payload: JsonObject): String = postScheme("/api/contentprovider", payload)

    private suspend fun postScheme(path: String, payload: JsonObject, guard: SessionGuard? = null): String =
        withContext(Dispatchers.IO) {
            fun checkConnection() {
                if (guard != null && guard.generation != OkHttpClientHolder.generation) throw IOException("Connection changed")
            }
            checkConnection()
            // A second round of URL encoding can exceed Cloud's request-line limit even for short notes.
            val body = payload.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder().url(OkHttpClientHolder.host + path).post(body)
                .tag(SessionGuard::class.java, guard).build()
            responseText(request, OkHttpClientHolder.singleRequestClient).also { checkConnection() }
        }

    internal suspend fun shopRequest(
        method: String, params: List<Pair<String, String>>, generation: Long,
    ): Map<String, JsonElement> {
        val url = buildLifeUpUrl(method, params)
        val body = postScheme("/api/contentprovider", buildJsonObject { put("url", url) }, SessionGuard(generation))
        val entry = json.decodeFromString<HttpResponse<List<ApiBatchResult>>>(body).dataOrThrow().singleOrNull()
        if (entry == null || entry.url != url) throw IOException("Unexpected shop receipt")
        return entry.result
    }

    // Null means only that Cloud accepted an Activity launch, never that a timer started.
    internal suspend fun timerRequest(
        params: List<Pair<String, String>>, generation: Long, revalidate: suspend () -> Boolean = { false },
    ): ApiResult? {
        val guard = SessionGuard(generation)
        val url = buildLifeUpUrl("pomodoro_timer", params)
        val payload = buildJsonObject { put("url", url) }
        val body = postScheme("/api/contentprovider", payload, guard)
        val entry = Json.decodeFromString<HttpResponse<List<ApiBatchResult>>>(body).dataOrThrow().singleOrNull()
        if (entry == null || entry.url != url) throw IOException("Unexpected timer receipt")
        val result = entry.result
        if (result["api_result"] == JsonPrimitive(true) && "error_code" !in result) return entry.apiResult
        // Android checks this before task selection or starting a service. Never infer it from text.
        val fields = params.toMap()
        val blocked = result["api_result"] == JsonPrimitive(false) &&
            result["error_code"] == JsonPrimitive("background_start_not_allowed") &&
            result.keys.all { it in setOf("api_result", "error_code", "error_message") } &&
            ("error_message" !in result || (result["error_message"] as? JsonPrimitive)?.isString == true)
        val guardedStart = fields["action"] == "start" && fields.size == params.size &&
            fields.keys.all { it in setOf("action", "mode", "stage", "expected_session_id") } &&
            !fields["expected_session_id"].isNullOrBlank() && fields["expected_session_id"] != "null" &&
            when (fields["mode"]) {
                "countdown" -> fields["stage"] in setOf(null, "work", "short_break", "long_break")
                "count_up" -> "stage" !in fields
                else -> false
            }
        if (!blocked || !guardedStart || !revalidate()) {
            val message = (result["error_message"] ?: result["error_code"]) as? JsonPrimitive
            if (result["api_result"] == JsonPrimitive(false) && message?.contentOrNull != null) {
                throw PhoneRejection(if (blocked) "background_start_not_allowed" else message.content)
            }
            throw IOException("Unexpected timer result")
        }
        val launch = postScheme("/api", payload, guard)
        if (Json.decodeFromString<HttpResponse<String>>(launch).dataOrThrow() != "success") {
            throw IOException("Unexpected launch response")
        }
        return null
    }

    override suspend fun rawCall(api: String): JsonElement = JsonArray(provider(api).map {
        buildJsonObject {
            put("url", it.url)
            put("result", JsonObject(it.result))
        }
    })

    override fun getIconUrl(icon: String): String {
        if (icon.isBlank()) return ""
        // Android returns gallery URLs as HTTPS and grants Cloud access to local content URIs.
        if (icon.startsWith("https://", ignoreCase = true)) {
            return icon.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }
                ?.toString().orEmpty()
        }
        return cloudFileUrl(icon)
    }

    private fun cloudFileUrl(icon: String): String {
        val host = OkHttpClientHolder.host
        val url = (host).toHttpUrl().newBuilder()
            .addPathSegment("files")
            .addPathSegment(icon)
            .build()
        return url.toString()
    }

    @Serializable
    data class UpdateInfoMap(
        val versionCode: Int,
        val downloadUrl: String?,
        val localeInfo: Map<String, UpdateInfo>
    )

    @Serializable
    data class UpdateInfo(
        val versionName: String?,
        val downloadUrl: String?,
        val releaseNotes: String?,
        val downloadWebsite: String?
    )

    data class LocalizedUpdateInfo(
        val versionCode: Int,
        val versionName: String?,
        val downloadUrl: String?,
        val releaseNotes: String?,
        val downloadWebsite: String?
    )

    private const val UPDATE_URL = "http://cdn.lifeupapp.fun/version/version.json"


    override suspend fun checkUpdate(): LocalizedUpdateInfo? {
        return withContext(Dispatchers.IO) {
            val request = Request.Builder().url(UPDATE_URL).build()
            val response = try {
                OkHttpClientHolder.publicClient.newCall(request).execute()
            } catch (ignore: IOException) {
                // failed to check update
                return@withContext null
            }
            response.use {
                if (response.isSuccessful) {
                    response.body?.string()?.let { parseUpdate(it, Locale.getDefault()) }
                } else {
                    null
                }
            }
        }
    }

    internal fun parseUpdate(body: String, locale: Locale): LocalizedUpdateInfo {
        val update = json.decodeFromString<UpdateInfoMap>(body)
        val fallback = update.localeInfo["en"]
        val match = update.localeInfo["${locale.language.lowercase()}_${locale.country.lowercase()}"]
            ?: update.localeInfo[locale.language.lowercase()]
            ?: fallback
        return LocalizedUpdateInfo(
            versionCode = update.versionCode,
            downloadUrl = update.downloadUrl,
            versionName = match?.versionName.orEmpty(),
            releaseNotes = match?.releaseNotes.orEmpty(),
            downloadWebsite = match?.downloadWebsite?.takeIf { it.isNotBlank() } ?: fallback?.downloadWebsite
        )
    }

    fun buildLifeUpUrl(api: String, params: List<Pair<String, String>>): String {
        val lifeUpUrlBuilder = HttpUrl.Builder()
            .scheme("http")
            .host("api")
            .apply { api.split('/').filter { it.isNotEmpty() }.forEach(::addPathSegment) }

        params.forEach { (key, value) ->
            lifeUpUrlBuilder.addQueryParameter(key, value)
        }

        return lifeUpUrlBuilder.build().toString().replaceFirst("http", "lifeup")
    }

    suspend fun callApi(
        api: String,
        params: List<Pair<String, String>> = emptyList()
    ): Result<JsonElement?> = try {
        Result.success(rawCall(buildLifeUpUrl(api, params)))
    } catch (e: IOException) {
        Result.failure(e)
    } catch (e: HttpException) {
        Result.failure(e)
    } catch (e: kotlinx.serialization.SerializationException) {
        Result.failure(e)
    }

    override suspend fun createOrUpdateFeeling(
        id: Long?,
        content: String?,
        time: Long?,
        isFavorite: Boolean?,
        relateType: Int?,
        relateId: Long?,
        imageUris: List<String>?
    ): Result<JsonElement?> = sendFeeling(id, content, time, relateType, relateId, imageUris, isFavorite)

    internal suspend fun sendFeeling(
        id: Long?, content: String?, time: Long?, relateType: Int?, relateId: Long?,
        imageUris: List<String>?, isFavorite: Boolean? = null, appendImages: Boolean = false,
        removeImages: List<String> = emptyList(), usageCount: Int? = null,
        expectedRevision: String? = null, expectedImageRevision: String? = null,
    ): Result<JsonElement?> {
        val params = arrayListOf<Pair<String, String>>()

        id?.let { params.add("id" to it.toString()) }
        content?.let { params.add("content" to it) }
        time?.let { params.add("time" to it.toString()) }
        isFavorite?.let { params.add("is_favorite" to it.toString()) }
        relateType?.let { params.add("relate_type" to it.toString()) }
        relateId?.let { params.add("relate_id" to it.toString()) }
        usageCount?.let { params.add("usage_count" to it.toString()) }
        expectedRevision?.let { params.add("expected_revision" to it) }
        expectedImageRevision?.let { params.add("expected_image_revision" to it) }
        removeImages.forEach { params.add("remove_image_uris" to it) }
        imageUris?.let { uris ->
            if (appendImages) params.add("image_uris_update_mode" to "append")
            if (uris.isEmpty()) params.add("image_uris" to "")
            uris.forEach { uri ->
                params.add("image_uris" to uri)
            }
        }

        return callApi("feeling", params)
    }

    override suspend fun uploadFilesToUris(files: List<File>): List<String> =
        uploadFiles(files, ::journalUploadName)

    suspend fun uploadMarketFile(file: File): String =
        uploadFiles(listOf(file)) { "upload-${UUID.randomUUID()}.${it.extension.lowercase(Locale.ROOT)}" }.single()

    private suspend fun uploadFiles(files: List<File>, name: (File) -> String): List<String> {
        return withContext(Dispatchers.IO) {
            val url = (OkHttpClientHolder.host + "/files/upload").toHttpUrl()
            val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
            files.forEach {
                builder.addFormDataPart(
                    "file",
                    name(it),
                    it.asRequestBody("application/octet-stream".toMediaType())
                )
            }
            val request = Request.Builder().url(url).post(builder.build()).build()
            val body = responseText(request, OkHttpClientHolder.singleRequestClient)
            json.decodeFromString<HttpResponse<List<String>>>(body).dataOrThrow()
        }
    }

    override suspend fun exportDataToDir(withMedia: Boolean): String =
        exportBackup(BackupSelection(withMedia))

    internal suspend fun exportBackup(selection: BackupSelection): String {
        return withContext(Dispatchers.IO) {
            val url = selection.url(OkHttpClientHolder.host)
            val request = Request.Builder().url(url).get().build()
            val body = responseText(request, OkHttpClientHolder.singleRequestClient)
            val data = json.decodeFromString<HttpResponse<JsonObject>>(body).dataOrThrow()
            if (!selection.confirmed(data)) throw IOException("Unconfirmed export options")
            val backupFileUri = data.getValue("backup_file_uri").jsonPrimitive.content
            if (backupFileUri.isBlank()) {
                throw IllegalStateException("backup_file_uri is null or blank")
            } else {
                return@withContext cloudFileUrl(backupFileUri)
            }
        }
    }

    override suspend fun importData(file: File) {
        withContext(Dispatchers.IO) {
            val payload = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", file.name, file.asRequestBody("application/octet-stream".toMediaType()))
                .build()
            val request = Request.Builder().url(OkHttpClientHolder.host + "/data/import").post(payload).build()
            val body = responseText(request, OkHttpClientHolder.singleRequestClient)
            json.decodeFromString<HttpResponse<JsonElement?>>(body).successOrThrow()
        }
    }

    override suspend fun getHistory(offset: Int, limit: Int): List<Task> =
        getHistory(offset, limit, null, false, null, null, null)

    internal fun historyUrl(
        host: String, offset: Int, limit: Int, query: String?, rewards: Boolean,
        start: Long?, end: Long?, before: Task?
    ): HttpUrl = (host + "/history").toHttpUrl().newBuilder().apply {
        val cursorId = before?.id
        addQueryParameter("offset", if (cursorId == null) offset.toString() else "0")
        addQueryParameter("limit", limit.toString())
        if (!query.isNullOrBlank()) {
            addQueryParameter("q", query.trim())
            if (rewards) addQueryParameter("include_rewards", "true")
        }
        start?.let { addQueryParameter("time_range_start", it.toString()) }
        end?.let { addQueryParameter("time_range_end", it.toString()) }
        if (before != null && cursorId != null) {
            addQueryParameter("before_time", before.endTime.toString())
            addQueryParameter("before_id", cursorId.toString())
        }
    }.build()

    internal suspend fun getHistory(
        offset: Int, limit: Int, query: String?, rewards: Boolean,
        start: Long?, end: Long?, before: Task?
    ): List<Task> {
        return withContext(Dispatchers.IO) {
            val url = historyUrl(OkHttpClientHolder.host, offset, limit, query, rewards, start, end, before)
            val body = responseText(Request.Builder().url(url).build(), okHttpClient)
            json.decodeFromString<HttpResponse<List<Task>>>(body).dataOrThrow()
        }
    }

    override suspend fun getSynthesis(): List<Synthesis> = read("/synthesis")

    override suspend fun getSynthesisCategories(includeHidden: Boolean): List<SynthesisCategory> =
        read<List<SynthesisCategory>>("/synthesis_categories?include_hidden=$includeHidden").filter { (it.id ?: -1) >= 0 }

    override suspend fun getPomodoroRecords(offset: Int, limit: Int): List<PomodoroRecord> =
        read("/pomodoro_records?offset=$offset&limit=$limit")

    override suspend fun getSkillGroups(): List<SkillGroup> = read("/skill_groups")

    override suspend fun getAchievementConditions(achievementId: Long): List<AchievementCondition> =
        read("/achievement_conditions/$achievementId")

    suspend fun callApiWithResult(
        api: String,
        params: List<Pair<String, String>> = emptyList()
    ): ApiResult = callApiBatch(api, params).single().apiResult

    suspend fun callApiBatch(
        api: String,
        params: List<Pair<String, String>> = emptyList()
    ): List<ApiBatchResult> = provider(buildLifeUpUrl(api, params))

    suspend fun getAllItems(): List<ShopItem> = read("/items")
    suspend fun getAllTasks(): List<Task> = read("/tasks?withSubTasks=true")
    suspend fun getAllAchievements(): List<Achievement> = read("/achievements")
}
