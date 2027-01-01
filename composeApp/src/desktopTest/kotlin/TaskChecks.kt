package net.lifeupapp.app

import net.lifeupapp.app.base.json
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.page.list.add.*
import net.lifeupapp.app.ui.page.list.matchesQuery
import net.lifeupapp.app.ui.page.list.canHoldTasks
import net.lifeupapp.app.ui.page.list.subtaskFields
import net.lifeupapp.app.ui.page.list.incrementForCompletion
import net.lifeupapp.app.ui.page.history.HistoryCommand
import net.lifeupapp.app.ui.page.template.TaskTemplate
import net.lifeupapp.app.ui.page.list.add.editedTime
import net.lifeupapp.app.ui.page.template.forCreation
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

fun taskChecks() {
    check(TaskCategory.builder { setId(0) }.canHoldTasks())
    check(!TaskCategory.builder { setId(-1) }.canHoldTasks())
    check(!TaskCategory.builder { setId(7); setType(10) }.canHoldTasks())
    check(TaskCountProgress(3, 5).incrementForCompletion(2) == 2)
    check(TaskCountProgress(5, 5).incrementForCompletion(1) == 0)
    check(TaskCountProgress(6, 5).incrementForCompletion(1) == 0)
    val original = Task.builder {
        setName("Read")
        setItems(listOf(RewardItem(12, 2), RewardItem(31, 4)))
        setNotes("#Books")
        setSkillIds(listOf(7, 8))
        setFrequency(1)
        setDeadline(Long.MAX_VALUE)
        setCoin(10)
        setCoinVariable(3)
        setCountProgress(TaskCountProgress(1, 5))
        setRepeatEndCondition(TaskRepeatEndCondition("COUNT", "FREEZE", 12))
        setSubTasks(listOf(SubTask(2, 3, "Chapter one", 0, exp = 1)))
    }.copy(weekdays = "1,3,5")
    check(original.matchesQuery("#books") && original.matchesQuery("CHAPTER") && !original.matchesQuery("missing"))
    val draft = original.draft()
    val child = original.subTasks.single()
    check(subtaskFields(7, null, "A+B & C", "3") == listOf("main_id" to "7", "todo" to "A+B & C", "order" to "3"))
    val target = listOf("main_id" to "7", "edit_id" to "2")
    check(subtaskFields(7, child, child.todo, "-1") == target + ("order" to "-1"))
    check(subtaskFields(7, child, "Renamed", "0") == target + ("todo" to "Renamed"))
    check(subtaskFields(7, child, child.todo, "0").isEmpty())
    check(subtaskFields(7, null, " ", "1").isEmpty())
    check(subtaskFields(7, child, "Renamed", "2147483648").isEmpty())
    val refreshed = original.copy(subTasks = listOf(child.copy(order = -1))).draft()
    check(draft.copy(name = "Unsaved").params(refreshed) == listOf("todo" to "Unsaved"))
    check(draft.deadline == null && draft.max == "13" && draft.freezeAtEnd)
    check(draft.params(draft).isEmpty())
    val styled = draft.copy(picture = "https://example.org/background.png", opacity = 0.5f, lightNotes = true)
    check(styled.issue(draft) == null && styled.params(draft).toMap()["background_alpha"] == "0.5")
    check(styled.copy(picture = "file:///photo.png").issue(draft) != null)
    check(styled.copy(name = "Renamed").params(styled) == listOf("todo" to "Renamed"))
    val notes = "A+B & C=2? #资料\nhttps://example.com"
    val edit = draft.copy(notes = notes).params(draft)
    check(edit == listOf("notes" to notes))
    val url = ApiServiceImpl.buildLifeUpUrl("edit_task", edit)
    check("%23" in url && "%26" in url && "%2B" in url && "%0A" in url)
    val create = draft.params()
    check(create.filter { it.first == "skills" }.map { it.second } == listOf("7", "8"))
    val values = create.toMap()
    check(values["target_times"] == "5" && values["repeat_target_times"] == "12")
    check(values["weekdays"] == "1,3,5" && values["repeat_end_behavior"] == "1")
    check(values["items"] == """[{"item_id":12,"amount":2},{"item_id":31,"amount":4}]""")
    check(values["no_deadline"] == "true" && values["coin_var"] == "3")
    val clear = draft.copy(skills = emptySet(), rewards = emptyList(), days = emptySet()).params(draft).toMap()
    check(clear == mapOf("skills" to "", "items" to "[]", "weekdays" to "none"))
    scheduleChecks(draft)
    check(draft.copy(target = "0").issue(draft) != null)
    check(draft.copy(coins = "2147483648").issue(draft) != null)
    check(draft.copy(max = "9").issue(draft) != null)
    check(draft.copy(start = 10, deadline = 9).issue(draft) != null)
    check(draft.copy(rewards = listOf(ItemAmount(12, "0"))).issue(draft) != null)
    check(draft.copy(name = " ").issue(draft) != null)
    check(draft.copy(notes = "").params(draft) == listOf("notes" to ""))
    val utc = LocalDate.of(2026, 3, 8).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val west = ZoneId.of("America/Los_Angeles")
    check(selectedTime(utc, LocalTime.of(2, 30), west) == null)
    for (zone in listOf(west, ZoneId.of("Asia/Shanghai"))) {
        val time = LocalTime.of(23, 59)
        val local = checkNotNull(selectedTime(utc, time, zone))
        check(pickerDate(local, zone) == utc && localDateTime(local, zone).toLocalTime() == time)
        check(editedTime(utc, time, local + 13_452, zone) == local + 13_452)
        check(editedTime(utc, time.minusMinutes(1), local + 13_452, zone) == local - 60_000)
    }
    val template = json.decodeFromString<TaskTemplate>(
        """{"id":1,"name":"Study","template":{
            "categoryData":{"id":0},"input":{"contentText":"Read","remarkText":"#Books"},"frequency":1,
            "taskType":{"targetTimes":5},"repeatEnd":{"targetTimes":12,"behavior":1},
            "selectedSkillIds":[7,8],"coinData":{"coinNumber":10,"coinVariable":3},
            "ignoreDays":[4,0,1,0,1,0,1,1],"shopItemRewards":[{"itemId":12,"amount":2},{"itemId":31,"amount":4}]
        }}"""
    )
    check(template.draft() == draft)
    val timedTemplate = json.decodeFromString<TaskTemplate>(
        """{"id":2,"name":"Walk","template":{"input":{"contentText":"Walk the dog"},"deadline":{"date":1000},"frequency":7,
            "coinData":{"autoSumResult":39},"taskType":{"targetTimes":6,
            "enableProportionalSettlement":true,"isAffectShopReward":true},
            "shopItemRewards":[],"shopItemReward":{"itemId":91,"amount":3}}}"""
    )
    val day = LocalDate.of(2026, 12, 22)
    val uiLocale = java.util.Locale.getDefault()
    try {
        java.util.Locale.setDefault(java.util.Locale.GERMANY)
        val before = timedTemplate.forCreation(west, day).deadline
        java.util.Locale.setDefault(java.util.Locale.TAIWAN)
        check(timedTemplate.forCreation(west, day).deadline == before) { "Changing UI language moved the weekly deadline" }
    } finally {
        java.util.Locale.setDefault(uiLocale)
    }
    val applied = timedTemplate.forCreation(west, day, java.time.DayOfWeek.MONDAY)
    check(applied.name == "Walk the dog" && applied.issue(null) == null)
    check(applied.rewards == listOf(ItemAmount(91, "3")))
    check(localDateTime(applied.deadline!!, west).toLocalDate() == LocalDate.of(2026, 12, 27))
    val params = applied.params().toMap()
    check(params["coin"] == "39" && params["coin_var"] == "0" && applied.templateAutoCoins)
    check(params["is_affect_shop_reward"] == "true" && params["enable_proportional_settlement"] == "true")
    check("is_affect_shop_reward" !in applied.copy(type = 0).params().toMap())
    val data = checkNotNull(timedTemplate.template)
    val none = timedTemplate.copy(template = data.copy(deadline = data.deadline!!.copy(isNoDeadline = true)))
    check(none.forCreation(west, day).deadline == null)
    for ((frequency, expected) in listOf(1 to day, -4 to day.withDayOfMonth(31), -5 to day.withDayOfYear(365))) {
        val relative = timedTemplate.copy(template = data.copy(frequency = frequency)).forCreation(west, day)
        check(localDateTime(relative.deadline!!, west).toLocalDate() == expected)
    }
    check(HistoryCommand.UNDO.available(1) && !HistoryCommand.UNDO.available(2))
    check(HistoryCommand.COMPLETE.available(3) && !HistoryCommand.COMPLETE.available(1))
}

private fun scheduleChecks(weekly: TaskDraft) {
    val daily = TaskDraft(name = "Read", frequency = 1)
    check(daily.params().none { it.first == "start_time" || it.first == "weekdays" || it.first.startsWith("repeat_") })
    val allDays = (1..7).toSet()
    check("weekdays" !in daily.copy(days = allDays).params().toMap())
    check(weekly.copy(days = allDays).params(weekly) == listOf("weekdays" to "none"))
    check(weekly.copy(frequency = 7, days = emptySet()).params(weekly) == listOf("frequency" to "7"))
    val started = daily.copy(start = 1_800_000_000_000L)
    check(started.copy(days = setOf(7, 2)).params(started) == listOf("weekdays" to "2,7"))
    val dated = weekly.copy(cycles = "", end = 1_801_000_000_000L)
    check(dated.params(weekly).toMap() == mapOf("repeat_end_date" to "1801000000000", "repeat_end_behavior" to "1"))
    check(weekly.params(dated).toMap() == mapOf("repeat_target_times" to "12", "repeat_end_behavior" to "1"))
    check(dated.copy(freezeAtEnd = false).params(dated).toMap()["repeat_end_behavior"] == "0")
    check(dated.copy(end = null, freezeAtEnd = false).params(dated).isEmpty())
    val inactive = weekly.copy(frequency = 0)
    check(inactive.params(weekly) == listOf("frequency" to "0"))
    check(inactive.hasEndRule && !inactive.hasEnd)
    val resumed = inactive.copy(frequency = 7)
    check(resumed.hasEnd && resumed.params(inactive) == listOf("frequency" to "7"))
    check(!TaskDraft().hasEndRule && dated.copy(frequency = -1).hasEndRule)
}
