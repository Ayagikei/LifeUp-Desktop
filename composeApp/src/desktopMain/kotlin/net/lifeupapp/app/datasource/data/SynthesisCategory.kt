package net.lifeupapp.app.datasource.data

import kotlinx.serialization.Serializable

@Serializable
data class SynthesisCategory(
    val id: Long?,
    val name: String,
    val isAsc: Boolean = false,
    val sort: String = "",
    val order: Int = 0,
    val hidden: Boolean = false,
)
