package net.lifeupapp.app.datasource

import kotlinx.serialization.json.JsonElement
import net.lifeupapp.app.datasource.constants.ItemPurchaseResult
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.datasource.net.HttpResponse
import java.io.File

interface ApiService {

    companion object {
        val instance: ApiService
            get() = ApiServiceImpl
    }

    // TODO: throw http error
    suspend fun getTasks(categoryId: Long): HttpResponse<List<Task>>

    // TODO: throw http error
    suspend fun getTaskCategories(): HttpResponse<List<TaskCategory>>

    suspend fun completeTask(id: Long, count: Int? = null, countSetType: String? = null)

    suspend fun getCoin(): Result<Long>

    suspend fun getSkills(): List<Skill>

    fun getIconUrl(icon: String): String

    suspend fun getAchievementCategories(): List<AchievementCategory>

    suspend fun getAchievement(categoryId: Long): List<Achievement>

    suspend fun getShopItemCategories(includeHidden: Boolean = false): List<ShopCategory>

    suspend fun getShopItems(categoryId: Long): List<ShopItem>

    suspend fun getFeelings(offset: Int, limit: Int): List<Feelings>

    suspend fun getInfo(): Info

    suspend fun rawCall(api: String): JsonElement?

    suspend fun purchaseItem(id: Long?, price: Long, desc: String): ItemPurchaseResult

    suspend fun checkUpdate(): ApiServiceImpl.LocalizedUpdateInfo?

    suspend fun createOrUpdateFeeling(
        id: Long? = null,
        content: String? = null,
        time: Long? = null,
        isFavorite: Boolean? = null,
        relateType: Int? = null,
        relateId: Long? = null,
        imageUris: List<String>? = null
    ): Result<JsonElement?>

    suspend fun uploadFilesToUris(files: List<File>): List<String>

    suspend fun exportDataToDir(withMedia: Boolean): String

    suspend fun importData(file: File)

    suspend fun getHistory(offset: Int = 0, limit: Int = 50): List<Task>
    suspend fun getSynthesis(): List<Synthesis>
    suspend fun getSynthesisCategories(includeHidden: Boolean = false): List<SynthesisCategory>
    suspend fun getPomodoroRecords(offset: Int = 0, limit: Int = 50): List<PomodoroRecord>
    suspend fun getSkillGroups(): List<SkillGroup>
    suspend fun getAchievementConditions(achievementId: Long): List<AchievementCondition>
}
