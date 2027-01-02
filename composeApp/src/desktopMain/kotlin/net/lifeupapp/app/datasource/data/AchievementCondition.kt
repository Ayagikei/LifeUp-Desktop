package net.lifeupapp.app.datasource.data

import kotlinx.serialization.Serializable

@Serializable
data class AchievementCondition(
    val id: Long? = null,
    val type: Int = 0,
    val relatedId: Long = 0,
    val target: Int = 0,
    val current: Int = 0,
    val progress: Int = 0,
)
