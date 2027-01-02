package net.lifeupapp.app

import kotlinx.serialization.json.JsonPrimitive
import net.lifeupapp.app.datasource.PhoneRejection
import net.lifeupapp.app.ui.page.list.add.ItemAmount
import net.lifeupapp.app.ui.page.list.add.TaskDraft
import net.lifeupapp.app.ui.page.template.*
import java.time.Instant

internal fun templateContractChecks() {
    val original = TaskTemplate(42L, "Study", todo = "Read", notes = "Notes")
    val update = listOf("method" to "update", "id" to "42")
    check(templateChangeFields(original, true, "Study", "Review", "Notes") == update + ("todo" to "Review"))
    check(templateChangeFields(original, true, "Study", "Read", "") == update + ("notes" to ""))
    check(templateChangeFields(original, false, "New", "Review", "") == update + ("name" to "New"))
    check(templateChangeFields(original, true, "Study", "Read", "Notes").isEmpty())
    check(!supportsPhoneCreation(emptySet()))
    check(!supportsPhoneCreation(setOf("task_template.preview")))
    check(supportsPhoneCreation(setOf("task_template.preview", "task_template.apply")))
    check(templateCommand("apply", original.id) == listOf("method" to "apply", "id" to "42"))
    val preview = phonePreview(mapOf(
        "todo" to JsonPrimitive("Review"),
        "time_zone" to JsonPrimitive("America/New_York"),
        "deadline" to JsonPrimitive(Instant.parse("2026-03-08T07:30:00Z").toEpochMilli()),
        "remind_time" to JsonPrimitive(Instant.parse("2026-03-08T06:30:00Z").toEpochMilli().toString()),
        "subtask_count" to JsonPrimitive(2)
    ))
    check(preview.deadline == "2026-03-08 03:30" && preview.reminder == "2026-03-08 01:30")
    check(preview.subtasks == 2 && preview.start == null)
    val cached = original.draft().copy(coins = "12", max = "18", templateAutoCoins = true)
    check(preview.rewards(cached).coinLabel == "12–18")
    val refreshed = phonePreview(mapOf(
        "todo" to JsonPrimitive("Review"), "time_zone" to JsonPrimitive("UTC"),
        "subtask_count" to JsonPrimitive(0), "coin" to JsonPrimitive(21), "coin_var" to JsonPrimitive(0),
    ))
    check(refreshed.rewards(cached).coinLabel == "21")
    val returned = decodeTemplate(JsonPrimitive("""{"id":42,"name":"Study","template":{
        "input":{"contentText":"Review","remarkText":""},"taskType":{"normal":true}}}"""))
    val listed = returned.copy(template = checkNotNull(returned.template).copy(taskType = TemplateData.Type(penalty = true)))
    check(resolveSelection(listed, Result.success(returned), refreshed) == null) // Same ID and title, different type.
    check(resolveSelection(listed, Result.success(returned), null) == null)
    check(resolveSelection(returned, Result.success(returned.copy()), refreshed.copy(notes = "New")) == null)
    check(resolveSelection(returned.copy(), Result.success(returned), refreshed) === returned)
    val timeout = java.io.IOException("timeout")
    check(runCatching { resolveSelection(listed, Result.failure(timeout), refreshed) }.exceptionOrNull() === timeout)
    val unsupported = PhoneRejection("Unknown method: get")
    check(runCatching { resolveSelection(listed, Result.failure(unsupported), refreshed) }.exceptionOrNull() === unsupported)
    check(resolveSelection(original, Result.failure(unsupported), null) == original)
    check(resolveSelection(listed, Result.failure(PhoneRejection("Template not found: 42")), refreshed) == null)
    val capabilities = setOf("task.relative_reminder", "task.repeat_end_mode", "task.edit_fields")
    val draft = TaskDraft(name = "Read", notes = "Notes #书 #work", words = "Done!", category = 9,
        type = 1, target = "5", proportional = true, scaleItems = true, importance = 3, difficulty = 2,
        frequency = 1, days = setOf(4, 1), cycles = "10", freezeAtEnd = true, beforeDeadline = 60000,
        start = 100, deadline = 200, skills = setOf(8, 9), exp = "7", coins = "4", max = "8",
        rewards = listOf(ItemAmount(88)), picture = "https://example.org/image")
    val fields = draft.createTemplateFields("Study", capabilities)
    val values = fields.toMap()
    check(values["method"] == "create" && values["name"] == "Study" && values["todo"] == draft.name)
    check(values["notes"] == draft.notes && values["words"] == draft.words && values["category"] == "9")
    check(values["importance"] == "3" && values["difficulty"] == "2" && values["frequency"] == "1")
    check(values["weekdays"] == "1,4" && values["start_time"] == "100" && values["deadline"] == "200")
    check(values["repeat_target_times"] == "10" && values["repeat_end_behavior"] == "1" && values["repeat_end_mode"] == "0")
    check(values["task_type"] == "1" && values["target_times"] == "5" && values["is_affect_shop_reward"] == "true")
    check(values["enable_proportional_settlement"] == "true" && values["exp"] == "7")
    check(values["coin"] == "4" && values["coin_var"] == "4")
    check(fields.filter { it.first == "skills" }.map { it.second } == listOf("8", "9"))
    check(values.keys.none { it in setOf("id", "from_task_id", "items", "background_url", "reminder_before_deadline_ms", "remind_time") })
    check(draft.createTemplateFields(" ", capabilities).isEmpty())
    check(draft.copy(coins = "invalid").createTemplateFields("Study", capabilities).isEmpty())
    val incomplete = draft.copy(picture = "https://", rewards = listOf(ItemAmount(88, "")), cycle = 11)
    check(incomplete.issue(null, capabilities) != null && incomplete.createTemplateFields("Study", capabilities) == fields)
    check(incomplete.copy(target = "").createTemplateFields("Study", capabilities).isEmpty())
    val off = draft.copy(scaleItems = false, proportional = false).createTemplateFields("Study", capabilities)
    for (key in listOf("is_affect_shop_reward", "enable_proportional_settlement")) {
        check(fields.single { it.first == key }.second == "true")
        check(off.single { it.first == key }.second == "false")
    }
    val flags = off.toMap()
    val count = original.copy(template = TemplateData(taskType = TemplateData.Type(normal = false, targetTimes = 5,
        isAffectShopReward = flags.getValue("is_affect_shop_reward").toBooleanStrict(),
        enableProportionalSettlement = flags.getValue("enable_proportional_settlement").toBooleanStrict())))
    val counted = count.copyInto(draft, null, emptySet(), false, capabilities)
    check(!counted.scaleItems && !counted.proportional)
    val locked = count.copyInto(draft, null, emptySet(), true, emptySet())
    check(locked.scaleItems && locked.proportional)
    val timed = TaskDraft(name = "Focus", type = 4, target = "25", reminder = 300)
        .createTemplateFields("Timed", capabilities).toMap()
    check(timed["expected_focus_minutes"] == "25" && timed["remind_time"] == "300" && "no_deadline" !in timed)

    val sparse = original.copy(notes = "New #work #read").copyInto(draft, null, emptySet(), true, capabilities)
    check(sparse == draft.copy(notes = "New #work #read #书"))
    val source = original.copy(template = TemplateData(
        categoryData = TemplateData.Category(5), taskType = TemplateData.Type(timed = true, expectedFocusMinutes = 30),
        coinData = TemplateData.Coin(autoSumResult = 10), startTime = TemplateData.Start(isDefaultStartTime = false),
        remindTime = TemplateData.Reminder(time = 5000, beforeDeadline = true)))
    val resolved = preview.copy(startMillis = 123, coin = 21, variable = 4)
    val edited = source.copyInto(draft, resolved, emptySet(), true, capabilities)
    check(edited.type == draft.type && edited.target == draft.target && edited.category == draft.category)
    check(edited.picture == draft.picture && edited.rewards == draft.rewards && edited.notes == draft.notes)
    check(edited.start == 123L && edited.deadline == Instant.parse("2026-03-08T07:30:00Z").toEpochMilli())
    check(edited.beforeDeadline == 5000L && edited.reminder == null)
    check(edited.coins == "21" && edited.max == "25" && edited.templateAutoCoins)
    val created = source.copyInto(TaskDraft(), resolved, setOf(5L), false, emptySet())
    check(created.type == 4 && created.target == "30" && created.category == 5L)
    check(created.reminder == resolved.reminderMillis && created.beforeDeadline == null)
    check(source.copyInto(draft, null, emptySet(), true, capabilities).start == draft.start)

    val team = draft.copy(team = true, typeKnown = true, cycle = 8, start = null, startAtDeadline = true)
    val schedule = original.copy(template = checkNotNull(source.template).copy(
        frequency = 7, repeatEnd = TemplateData.End(targetTimes = 2), coinData = null))
    val teamPreview = resolved.copy(todo = draft.name, notes = draft.notes)
    val copied = schedule.copyInto(team, teamPreview, emptySet(), true, capabilities)
    check(copied == team.copy(beforeDeadline = 5000L))
    check(copied.issue(team, capabilities) == null)
    check(copied.params(team, capabilities) == listOf("reminder_before_deadline_ms" to "5000"))
    val noDeadline = team.copy(deadline = null, beforeDeadline = null, reminder = 123)
    check(schedule.copyInto(noDeadline, teamPreview, emptySet(), true, capabilities) == noDeadline)
    check(schedule.copyInto(team, teamPreview, emptySet(), true, emptySet()) == team)
    val fixed = schedule.copy(template = checkNotNull(schedule.template).copy(remindTime = TemplateData.Reminder(time = 999)))
    check(fixed.copyInto(team, null, emptySet(), true, emptySet()).beforeDeadline == team.beforeDeadline)
    val cleared = team.copy(beforeDeadline = null)
    check(!fixed.copyInto(cleared, null, emptySet(), true, emptySet(), hadOffset = true).hasReminder)
}
