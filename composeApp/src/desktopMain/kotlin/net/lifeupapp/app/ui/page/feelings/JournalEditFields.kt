package net.lifeupapp.app.ui.page.feelings

import net.lifeupapp.app.datasource.data.Feelings

internal data class JournalEditFields(
    val content: String?, val time: Long?, val type: Int?, val target: Long?,
    val usageCount: Int?, val expectedRevision: String?
)

internal fun journalEditFields(
    entry: Feelings?, content: String, time: Long, type: Int?, target: Long?,
    usageCount: Int?, capabilities: Set<String>
): JournalEditFields {
    val canEdit = "feeling.edit_fields" in capabilities
    val text = content.takeUnless { entry?.content == it }
    val date = time.takeUnless { entry?.time == it }
    val relation = type?.takeUnless { canEdit && entry?.type == it && (it == 2 || entry.relateId == target) }
    val id = when (relation) {
        null -> null
        2 -> 0L
        else -> target
    }
    val count = usageCount?.takeIf {
        canEdit && (type ?: entry?.type) == 3 && (relation != null || entry?.usageCount != it)
    }
    val changed = text != null || date != null || relation != null || count != null
    return JournalEditFields(text, date, relation, id, count, entry?.revision?.takeIf { canEdit && changed })
}
