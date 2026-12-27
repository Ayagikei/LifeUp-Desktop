package net.lifeupapp.app.datasource.data

import kotlinx.serialization.Serializable

@Serializable
data class SkillGroup(
    val id: Long? = null,
    val content: String = "",
    val order: Int = 0,
    val collapsed: Boolean = false,
)
