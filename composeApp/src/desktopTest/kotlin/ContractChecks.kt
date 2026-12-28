package net.lifeupapp.app

import kotlinx.serialization.json.*
import net.lifeupapp.app.base.json
import net.lifeupapp.app.datasource.BackupSelection
import net.lifeupapp.app.datasource.backupExtensions
import net.lifeupapp.app.datasource.data.Info
import net.lifeupapp.app.datasource.data.Task
import net.lifeupapp.app.datasource.data.TaskRepeatEndCondition
import net.lifeupapp.app.datasource.data.TaskCountProgress
import net.lifeupapp.app.ui.page.list.needsFreezeNotice
import net.lifeupapp.app.datasource.parseStatusBatch
import net.lifeupapp.app.ui.page.list.add.TaskDraft
import net.lifeupapp.app.ui.page.list.add.draft
import net.lifeupapp.app.ui.page.list.add.reminderMinutes
import net.lifeupapp.app.ui.page.list.add.reminderOffset
import net.lifeupapp.app.ui.page.list.confirmedTaskEdit
import net.lifeupapp.app.ui.page.status.statusError

internal fun contractChecks() {
    val legacy = """{"appVersion":1,"appVersionName":"1","apiVersion":7}"""
    check(json.decodeFromString<Info>(legacy).capabilities.isEmpty())
    val caps = setOf("edit_task.clear_repeat_end", "edit_task.auto_start", "edit_task.clear_background",
        "edit_task.clear_reminder", "task.relative_reminder", "task.edit_fields", "task.repeat_end_mode")
    val original = TaskDraft(name = "Read", frequency = 1, days = setOf(1, 3), cycles = "7", cycle = 4,
        reminder = 1801000000000L, start = 1800000000000L, localPicture = true, type = 1,
        typeKnown = true, scaleItems = true, proportional = true, target = "5")
    val removed = original.copy(cycles = "", reminder = null, start = null, localPicture = false)
    check(removed.params(original).isEmpty())
    val patch = removed.params(original, caps)
    check(patch.toMap() == mapOf("clear_repeat_end" to "true", "auto_start" to "true",
        "clear_reminder" to "true", "clear_background" to "true"))
    check(!confirmedTaskEdit(patch, mapOf("api_result" to JsonPrimitive(true))))
    check(confirmedTaskEdit(patch, buildJsonObject {
        put("repeat_end_enabled", false)
        put("reminder_enabled", false)
        put("background_enabled", false)
        put("auto_start", true)
    }))
    check(original.copy(cycles = "2").issue(original, caps) != null)
    check(original.copy(frequency = -1).params(original, caps) == listOf("frequency" to "-1"))
    check(original.copy(frequency = -1, cycles = "").params(original, caps).toMap()["clear_repeat_end"] == "true")
    check(original.copy(type = 0).params(original, caps) == listOf("task_type" to "0"))
    check(original.copy(scaleItems = false, proportional = false).params(original, caps).toMap() ==
        mapOf("is_affect_shop_reward" to "false", "enable_proportional_settlement" to "false"))
    check(reminderMinutes(90_000L) == "1.5")
    for (offset in listOf(0L, 1L, 500L, 59_999L, 60_000L, 90_000L, 10_330_123L, 1_800_000_000_000L)) {
        check(reminderOffset(reminderMinutes(offset), offset) == offset)
    }
    check(reminderOffset("1,25", 75_000) == 75_000L)
    for (bad in listOf("", "-1", "0.000001", "NaN", "2", "1e2", Long.MAX_VALUE.toString())) {
        check(reminderOffset(bad, 90_000L) == null)
    }
    val relative = original.copy(reminder = null, beforeStart = 0L)
    check(relative.params(original, caps) == listOf("reminder_before_start_ms" to "0"))
    check(relative.params(relative, caps).isEmpty())
    val timed = Task.builder { setName("Read"); setStartTime(1000) }.copy(
        taskType = 4, currentCycle = 2, isAutoStart = true, expectedFocusMinutes = 27,
        reminderBeforeDeadlineMillis = 0L, remindTime = 1000, deadline = 1000
    ).draft()
    check(timed.type == 4 && timed.target == "27" && timed.start == null && timed.cycle == 2)
    check(timed.beforeDeadline == 0L && timed.reminder == null && timed.params(timed, caps).isEmpty())
    val anchored = original.copy(start = null, startAtDeadline = true)
    check(anchored.copy(startAtDeadline = false).params(anchored, caps) == listOf("auto_start" to "true"))
    check(anchored.copy(deadline = 1800000123000L).params(anchored, caps) == listOf("deadline" to "1800000123000"))
    val scheduled = Task.builder { setName("Read") }.copy(
        frequency = 1, repeatEndCondition = TaskRepeatEndCondition("COUNT", "FREEZE", 5),
        countProgress = TaskCountProgress(2, 4),
    )
    check(scheduled.needsFreezeNotice(2, emptySet()))
    check(!scheduled.needsFreezeNotice(1, emptySet()))
    check(!scheduled.needsFreezeNotice(2, setOf("complete.freeze")))
    check(!scheduled.copy(currentCycle = 2).needsFreezeNotice(2, emptySet()))
    check(!scheduled.copy(frequency = 0).needsFreezeNotice(2, emptySet()))
    val host = "http://127.0.0.1:13276"
    check(backupExtensions(emptySet()) == listOf("lfbak"))
    check(backupExtensions(setOf("backup.options")) == listOf("lfbak"))
    check(backupExtensions(setOf("backup.import_legacy")) == listOf("lfbak", "db", "zip"))
    check(BackupSelection(false).url(host).query == "withMedia=false")
    val backup = BackupSelection(media = false, account = false, emoji = true)
    check(backup.url(host).queryParameter("includeEmojiImages") == "false")
    check(!backup.confirmed(buildJsonObject { put("backup_file_uri", "a") }))
    check(backup.confirmed(buildJsonObject {
        put("includeAccountSensitiveInfo", false)
        put("includeEmojiImages", false)
        put("withMedia", false)
    }))
    val response = """{"code":200,"message":"OK","data":[
        {"index":0,"url":"balance","state":"returned","result":{"api_result":true,"value":17}},
        {"index":1,"url":"settings","state":"failed","result":{"api_result":false}}
    ]}"""
    val urls = listOf("balance", "settings")
    val partial = parseStatusBatch(response, urls)
    check(partial.balance.getOrThrow() == 17L && partial.settings.isFailure)
    check(statusError(listOf(partial.balance, partial.settings)) != null)
    check(statusError(listOf(partial.balance, Result.success(emptyMap<String, String>()))) == null)
    check(parseStatusBatch(response, urls.reversed()).balance.isFailure)
    check(parseStatusBatch(response.replace("returned", "unknown"), urls).balance.isFailure)
}
