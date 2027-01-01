package net.lifeupapp.app.ui.page.template

import net.lifeupapp.app.ui.component.NoteTags
import net.lifeupapp.app.ui.page.list.add.TaskDraft

// TaskTemplateScheme.buildTemplateFromParams accepts only a subset of add_task.
// Never send an id, a replacement snapshot, or add_task-only fields to this endpoint.
private val templateFields = setOf(
    "todo", "notes", "words", "category", "importance", "difficulty", "frequency", "weekdays",
    "deadline", "start_time", "remind_time", "coin", "coin_var", "exp", "skills", "task_type",
    "target_times", "expected_focus_minutes",
    "repeat_end_mode", "repeat_end_behavior", "repeat_target_times", "repeat_end_date",
)

// Project before both validation and params(): the task serializer parses item amounts eagerly.
internal fun TaskDraft.templateProjection() = copy(
    rewards = emptyList(), picture = "", localPicture = false, cycle = null,
    beforeStart = null, beforeDeadline = null, startAtDeadline = false,
    reminder = reminder.takeIf { beforeStart == null && beforeDeadline == null },
)

internal fun TaskDraft.createTemplateFields(name: String, capabilities: Set<String>): List<Pair<String, String>> {
    val projected = templateProjection()
    if (name.isBlank() || projected.issue(null, capabilities) != null) return emptyList()
    return buildList {
        add("method" to "create")
        add("name" to name)
        addAll(projected.params(capabilities = capabilities).filter { it.first in templateFields })
        if (type == 0) add("task_type" to "0")
        if (type == 1) {
            add("is_affect_shop_reward" to scaleItems.toString())
            add("enable_proportional_settlement" to proportional.toString())
        }
    }
}

// Overlay configured values only. The current draft owns edit permissions, cycle progress,
// backgrounds and settings that this version of the phone did not send.
internal fun TaskTemplate.copyInto(
    current: TaskDraft, preview: PhonePreview?, categories: Set<Long>, editing: Boolean, capabilities: Set<String>,
    hadOffset: Boolean = current.beforeStart != null || current.beforeDeadline != null,
): TaskDraft {
    val source = if (preview == null) forCreation() else draft()
    val data = template
    val notes = (preview?.notes ?: source.notes).ifBlank { current.notes }
    val canChangeType = !editing || (current.typeKnown && !current.team && "task.edit_fields" in capabilities)
    val type = data?.taskType
    val knownType = type != null && (type.normal != null || type.penalty == true || type.timed == true || type.targetTimes != null)
    val copyType = knownType && canChangeType
    val copyTarget = copyType || (knownType && current.type == source.type)
    val copyCoins = data?.coinData?.let { it.unset != true } == true
    val coins = preview?.coin ?: source.coins.toLongOrNull() ?: 0L
    val max = if (preview?.coin == null) source.max else preview.variable?.takeIf { it != 0L }?.let { (coins + it).toString() }.orEmpty()
    val deadline = when {
        current.team -> current.deadline
        preview == null -> source.deadline
        else -> preview.deadlineMillis
    }
    val start = preview?.startMillis?.takeIf {
        !current.team && data?.startTime != null && data.startTime.isDefaultStartTime != true
    }
    val copyFrequency = !current.team && data?.frequency != null
    val copyEnd = !current.team && source.hasEnd
    val reminder = data?.remindTime?.takeUnless { it.isNoRemind == true }
    val relative = "task.relative_reminder" in capabilities
    val beforeStart = if (relative && reminder?.beforeStartTime == true) reminder.time ?: 0L else null
    val beforeDeadline = if (relative && reminder?.beforeDeadline == true && deadline != null) reminder.time ?: 0L else null
    // A resolved template offset is not a fixed reminder for the team's own dates.
    val offset = reminder?.beforeStartTime == true || reminder?.beforeDeadline == true
    val fixed = when {
        offset && (current.team || relative) -> null
        offset -> preview?.reminderMillis
        else -> preview?.reminderMillis ?: reminder?.time
    }
    val canEditReminder = !editing || relative || !hadOffset
    val copyReminder = canEditReminder && (fixed != null || beforeStart != null || beforeDeadline != null)
    return current.copy(
        name = (preview?.todo ?: source.name).ifBlank { current.name },
        notes = NoteTags.read(current.notes).fold(notes) { text, tag -> NoteTags.change(text, null, tag) },
        words = source.words.ifBlank { current.words },
        category = source.category?.takeIf { it in categories } ?: current.category,
        importance = source.importance ?: current.importance,
        difficulty = source.difficulty ?: current.difficulty,
        type = if (copyType) source.type else current.type,
        target = if (copyTarget) source.target else current.target,
        scaleItems = if (copyType && source.type == 1) type?.isAffectShopReward ?: current.scaleItems else current.scaleItems,
        proportional = if (copyType && source.type == 1) type?.enableProportionalSettlement ?: current.proportional else current.proportional,
        coins = if (copyCoins) coins.toString() else current.coins,
        max = if (copyCoins) max else current.max,
        templateAutoCoins = if (copyCoins) source.templateAutoCoins else current.templateAutoCoins,
        exp = if (data?.expData?.value != null) source.exp else current.exp,
        skills = source.skills.ifEmpty { current.skills },
        rewards = source.rewards.ifEmpty { current.rewards },
        frequency = if (copyFrequency) source.frequency else current.frequency,
        days = if (copyFrequency) source.days else current.days,
        cycles = if (copyEnd) source.cycles else current.cycles,
        end = if (copyEnd) source.end else current.end,
        freezeAtEnd = if (copyEnd) source.freezeAtEnd else current.freezeAtEnd,
        deadline = deadline ?: current.deadline,
        start = start ?: current.start,
        startAtDeadline = start == null && current.startAtDeadline,
        reminder = if (copyReminder) fixed else current.reminder,
        beforeStart = if (copyReminder) beforeStart else current.beforeStart,
        beforeDeadline = if (copyReminder) beforeDeadline else current.beforeDeadline,
    )
}
