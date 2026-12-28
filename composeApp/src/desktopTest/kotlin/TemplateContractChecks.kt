package net.lifeupapp.app

import kotlinx.serialization.json.JsonPrimitive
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
}
