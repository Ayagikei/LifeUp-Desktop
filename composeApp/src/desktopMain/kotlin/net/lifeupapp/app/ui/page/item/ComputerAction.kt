package net.lifeupapp.app.ui.page.item

import kotlinx.serialization.Serializable

@Serializable
internal enum class ComputerKind { APP, WEB, LINK, FILE, MESSAGE, COUNTDOWN, SHORTCUT, WEBHOOK }

@Serializable
internal data class ComputerAction(val kind: ComputerKind, val target: String)

// A database-only import can retain preferences and reuse a numeric item ID.
internal data class ItemIdentity(val profile: String, val id: Long, val createdAt: Long)
