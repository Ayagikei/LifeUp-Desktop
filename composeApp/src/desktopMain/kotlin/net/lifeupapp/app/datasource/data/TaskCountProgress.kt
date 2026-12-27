package net.lifeupapp.app.datasource.data

import kotlinx.serialization.Serializable

@Serializable
data class TaskCountProgress(
    val currentCount: Int,
    val targetCount: Int
)
