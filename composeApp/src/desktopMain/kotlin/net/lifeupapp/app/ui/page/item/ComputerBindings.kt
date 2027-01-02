package net.lifeupapp.app.ui.page.item

import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal class ComputerBindings(
    private val root: Path = Path.of(System.getProperty("user.home"), ".lifeup-desktop", "item-actions")
) {
    private fun file(key: ItemIdentity): Path {
        val uuid = UUID.fromString(key.profile)
        require(uuid.toString().equals(key.profile, ignoreCase = true) && key.id > 0 && key.createdAt > 0)
        return root.resolve(uuid.toString()).resolve("${key.id}-${key.createdAt}.json")
    }

    suspend fun read(key: ItemIdentity): List<ComputerAction> = withContext(Dispatchers.IO) {
        val content = try {
            Files.readString(file(key))
        } catch (_: NoSuchFileException) {
            return@withContext emptyList()
        }
        Json.decodeFromString<List<ComputerAction>>(content).also { validate(it) }
    }

    private fun validate(actions: List<ComputerAction>) {
        require(actions.distinctBy { it.kind }.size == actions.size && actions.all { it.valid() })
    }

    suspend fun save(key: ItemIdentity, actions: List<ComputerAction>, beforeCommit: () -> Unit = {}) = withContext(Dispatchers.IO) {
        validate(actions)
        val target = file(key)
        if (actions.isEmpty()) {
            beforeCommit()
            Files.deleteIfExists(target)
        } else {
            Files.createDirectories(target.parent)
            val tmp = Files.createTempFile(target.parent, "actions-", ".tmp")
            try {
                Files.writeString(tmp, Json.encodeToString(actions))
                beforeCommit()
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(tmp)
            }
        }
        Unit
    }
}
