package net.lifeupapp.app.datasource

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.base.json
import net.lifeupapp.app.datasource.constants.ItemPurchaseResult
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.datasource.net.*
import net.lifeupapp.app.ui.page.feelings.journalUploadName
import net.lifeupapp.app.utils.logger
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException
import java.util.*

object ApiServiceImpl : ApiService {

    private val log = this.logger

    private val okHttpClient
        get() = OkHttpClientHolder.okHttpClient

    override suspend fun getTasks(categoryId: Long): HttpResponse<List<Task>> {
        return withContext(Dispatchers.IO) {
            val request =
                Request.Builder().url(OkHttpClientHolder.host + "/tasks/${categoryId}?withSubTasks=true").build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString(response.body?.string() ?: "")
        }
    }

    override suspend fun getTaskCategories(): HttpResponse<List<TaskCategory>> {
        return withContext(Dispatchers.IO) {
            val request =
                Request.Builder().url(OkHttpClientHolder.host + "/tasks_categories").build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString(response.body?.string() ?: "")
        }
    }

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
                            response.body?.string() ?: ""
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
                Result.failure(HttpException(ApiError.NetworkError))
            }
        }
    }

    override suspend fun getCoin(): Result<Long> = try {
        makeRequest("/coin") { response ->
            (response.data?.get("value") as? JsonPrimitive)?.longOrNull
                ?: throw kotlinx.serialization.SerializationException("Missing coin balance")
        }
    } catch (e: kotlinx.serialization.SerializationException) {
        Result.failure(e)
    }

    override suspend fun getSkills(): List<Skill> {
        return withContext(Dispatchers.IO) {
            val request = Request.Builder().url(OkHttpClientHolder.host + "/skills").build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<List<Skill>>>(response.body?.string() ?: "")
                .dataOrThrow()
        }
    }

    override suspend fun getAchievementCategories(): List<AchievementCategory> {
        return withContext(Dispatchers.IO) {
            val request =
                Request.Builder().url(OkHttpClientHolder.host + "/achievement_categories").build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<List<AchievementCategory>>>(
                response.body?.string() ?: ""
            ).dataOrThrow()
        }
    }

    override suspend fun getAchievement(categoryId: Long): List<Achievement> {
        return withContext(Dispatchers.IO) {
            val request =
                Request.Builder().url(OkHttpClientHolder.host + "/achievements/${categoryId}")
                    .build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<List<Achievement>>>(response.body?.string() ?: "")
                .dataOrThrow()
        }
    }

    override suspend fun getShopItemCategories(includeHidden: Boolean): List<ShopCategory> {
        return withContext(Dispatchers.IO) {
            val url = (OkHttpClientHolder.host + "/items_categories").toHttpUrl().newBuilder()
                .addQueryParameter("include_hidden", includeHidden.toString())
                .build()
            val response = okHttpClient.newCall(Request.Builder().url(url).build()).execute()
            json.decodeFromString<HttpResponse<List<ShopCategory>>>(response.body?.string() ?: "")
                .dataOrThrow()
        }
    }

    override suspend fun getShopItems(categoryId: Long): List<ShopItem> {
        return withContext(Dispatchers.IO) {
            val request =
                Request.Builder().url(OkHttpClientHolder.host + "/items/${categoryId}").build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<List<ShopItem>>>(response.body?.string() ?: "")
                .dataOrThrow()
        }
    }

    override suspend fun getFeelings(offset: Int, limit: Int): List<Feelings> {
        return withContext(Dispatchers.IO) {
            val url = (OkHttpClientHolder.host + "/feelings").toHttpUrl().newBuilder()
                .addQueryParameter("offset", offset.toString())
                .addQueryParameter("limit", limit.toString())
                .build()

            val request = Request.Builder().url(url).build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<List<Feelings>>>(response.body?.string() ?: "")
                .dataOrThrow()
        }
    }

    override suspend fun getInfo(): Info {
        return withContext(Dispatchers.IO) {
            val request = Request.Builder().url(OkHttpClientHolder.host + "/info").build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<Info>>(response.body?.string() ?: "").dataOrThrow()
        }
    }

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
                throw IOException(entry.result["error_message"]?.jsonPrimitive?.contentOrNull
                    ?: entry.result["error_code"]?.jsonPrimitive?.contentOrNull ?: "LifeUp")
            }
        }
        return batch
    }

    private suspend fun provider(url: String): List<ApiBatchResult> = withContext(Dispatchers.IO) {
        val endpoint = (OkHttpClientHolder.host + "/api/contentprovider").toHttpUrl().newBuilder()
            .addQueryParameter("url", url).build()
        OkHttpClientHolder.singleRequestClient.newCall(Request.Builder().url(endpoint).build()).execute().use { response ->
            if (response.code == 401 || response.code == 403) throw HttpException(ApiError.AuthenticationError)
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            parseBatchResults(response.body?.string())
        }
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
                    val jsonText = response.body?.string()
                    jsonText?.let {
                        val updateInfo = json.decodeFromString<UpdateInfoMap>(it)
                        val locale = Locale.getDefault()
                        val bestMatchedUpdateInfo =
                            updateInfo.localeInfo["${locale.language.lowercase()}_${locale.country.lowercase()}"]
                                ?: updateInfo.localeInfo[locale.language.lowercase()]
                                ?: updateInfo.localeInfo["en"]

                        return@let LocalizedUpdateInfo(
                            versionCode = updateInfo.versionCode,
                            downloadUrl = updateInfo.downloadUrl,
                            versionName = bestMatchedUpdateInfo?.versionName ?: "",
                            releaseNotes = bestMatchedUpdateInfo?.releaseNotes ?: "",
                            downloadWebsite = bestMatchedUpdateInfo?.downloadWebsite?.takeIf { it.isNotBlank() }
                                ?: updateInfo.localeInfo["en"]?.downloadWebsite
                        )
                    }
                } else {
                    null
                }
            }
        }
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
    ): Result<JsonElement?> {
        val params = arrayListOf<Pair<String, String>>()

        id?.let { params.add("id" to it.toString()) }
        content?.let { params.add("content" to it) }
        time?.let { params.add("time" to it.toString()) }
        isFavorite?.let { params.add("is_favorite" to it.toString()) }
        relateType?.let { params.add("relate_type" to it.toString()) }
        relateId?.let { params.add("relate_id" to it.toString()) }
        imageUris?.let { uris ->
            if (uris.isEmpty()) params.add("image_uris" to "")
            uris.forEach { uri ->
                params.add("image_uris" to uri)
            }
        }

        return callApi("feeling", params)
    }

    override suspend fun uploadFilesToUris(files: List<File>): List<String> {
        return withContext(Dispatchers.IO) {
            val url = (OkHttpClientHolder.host + "/files/upload").toHttpUrl()
            val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
            files.forEach {
                builder.addFormDataPart(
                    "file",
                    journalUploadName(it),
                    it.asRequestBody("application/octet-stream".toMediaType())
                )
            }
            val request = Request.Builder().url(url).post(builder.build()).build()
            val response = OkHttpClientHolder.singleRequestClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<List<String>>>(response.body?.string() ?: "")
                .dataOrThrow()
        }
    }

    override suspend fun exportDataToDir(withMedia: Boolean): String {
        return withContext(Dispatchers.IO) {
            val url = (OkHttpClientHolder.host + "/data/export").toHttpUrl().newBuilder()
                .addQueryParameter(
                    "withMedia",
                    withMedia.toString()
                ).build()
            val request = Request.Builder().url(url).get().build()
            val response = OkHttpClientHolder.singleRequestClient.newCall(request).execute()
            val data =
                json.decodeFromString<HttpResponse<JsonObject>>(response.body?.string() ?: "")
                    .dataOrThrow()
            // 从 JsonElement 获取 “backup_file_uri” string 类型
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
            val url = (OkHttpClientHolder.host + "/data/import").toHttpUrl()
            val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
            file.let {
                builder.addFormDataPart(
                    "file",
                    it.name,
                    it.asRequestBody("application/octet-stream".toMediaType())
                )
            }
            val request = Request.Builder().url(url).post(builder.build()).build()
            val response = OkHttpClientHolder.singleRequestClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<JsonElement?>>(response.body?.string() ?: "")
                .successOrThrow()
        }
    }

    override suspend fun getHistory(offset: Int, limit: Int): List<Task> {
        return withContext(Dispatchers.IO) {
            val url = (OkHttpClientHolder.host + "/history").toHttpUrl().newBuilder()
                .addQueryParameter("offset", offset.toString())
                .addQueryParameter("limit", limit.toString())
                .build()
            val response = okHttpClient.newCall(Request.Builder().url(url).build()).execute()
            json.decodeFromString<HttpResponse<List<Task>>>(response.body?.string() ?: "").dataOrThrow()
        }
    }

    override suspend fun getSynthesis(): List<Synthesis> {
        return withContext(Dispatchers.IO) {
            val request = Request.Builder().url(OkHttpClientHolder.host + "/synthesis").build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<List<Synthesis>>>(response.body?.string() ?: "").dataOrThrow()
        }
    }

    override suspend fun getSynthesisCategories(includeHidden: Boolean): List<SynthesisCategory> {
        return withContext(Dispatchers.IO) {
            val url = (OkHttpClientHolder.host + "/synthesis_categories").toHttpUrl().newBuilder()
                .addQueryParameter("include_hidden", includeHidden.toString())
                .build()
            val response = okHttpClient.newCall(Request.Builder().url(url).build()).execute()
            json.decodeFromString<HttpResponse<List<SynthesisCategory>>>(response.body?.string() ?: "").dataOrThrow()
        }
    }

    override suspend fun getPomodoroRecords(offset: Int, limit: Int): List<PomodoroRecord> {
        return withContext(Dispatchers.IO) {
            val url = (OkHttpClientHolder.host + "/pomodoro_records").toHttpUrl().newBuilder()
                .addQueryParameter("offset", offset.toString())
                .addQueryParameter("limit", limit.toString())
                .build()
            val response = okHttpClient.newCall(Request.Builder().url(url).build()).execute()
            json.decodeFromString<HttpResponse<List<PomodoroRecord>>>(response.body?.string() ?: "").dataOrThrow()
        }
    }

    override suspend fun getSkillGroups(): List<SkillGroup> {
        return withContext(Dispatchers.IO) {
            val request = Request.Builder().url(OkHttpClientHolder.host + "/skill_groups").build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<List<SkillGroup>>>(response.body?.string() ?: "").dataOrThrow()
        }
    }

    override suspend fun getAchievementConditions(achievementId: Long): List<AchievementCondition> {
        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(OkHttpClientHolder.host + "/achievement_conditions/$achievementId")
                .build()
            val response = okHttpClient.newCall(request).execute()
            json.decodeFromString<HttpResponse<List<AchievementCondition>>>(response.body?.string() ?: "").dataOrThrow()
        }
    }


    suspend fun callApiWithResult(
        api: String,
        params: List<Pair<String, String>> = emptyList()
    ): ApiResult = callApiBatch(api, params).single().apiResult

    suspend fun callApiBatch(
        api: String,
        params: List<Pair<String, String>> = emptyList()
    ): List<ApiBatchResult> = provider(buildLifeUpUrl(api, params))

    internal suspend inline fun <reified T> read(path: String): T = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(OkHttpClientHolder.host + path).build()
        OkHttpClientHolder.okHttpClient.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 403) throw HttpException(ApiError.AuthenticationError)
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            json.decodeFromString<HttpResponse<T>>(response.body?.string().orEmpty()).dataOrThrow()
        }
    }

    suspend fun getAllItems(): List<ShopItem> = read("/items")
    suspend fun getAllTasks(): List<Task> = read("/tasks?withSubTasks=true")
    suspend fun getAllAchievements(): List<Achievement> = read("/achievements")
}
