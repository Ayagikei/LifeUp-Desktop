package net.lifeupapp.app

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import net.lifeupapp.app.ui.page.save.records.*
import java.io.IOException
import java.nio.file.Files
import net.lifeupapp.app.ui.page.save.writeBackup
import java.time.ZoneId
import net.lifeupapp.app.ui.component.pickerDay
import net.lifeupapp.app.ui.component.pickerMillis

fun recordChecks() {
    val dir = Files.createTempDirectory("backup-transfer-check")
    try {
        val existing = Files.writeString(dir.resolve("existing.lfbak"), "old")
        val failed = runCatching { writeBackup(dir) { file ->
            Files.writeString(file, "truncated")
            throw IOException("interrupted")
        } }.exceptionOrNull()
        check(failed is IOException && failed.message == "interrupted")
        check(runCatching { writeBackup(dir) { 0L } }.isFailure)
        check(dir.toFile().listFiles()!!.single().toPath() == existing)
        val output = writeBackup(dir) { file -> Files.writeString(file, "complete"); 8L }
        check(output.fileName.toString().endsWith(".lfbak") && Files.readString(output) == "complete")
        check(Files.readString(existing) == "old")
    } finally {
        dir.toFile().deleteRecursively()
    }
    val zone = ZoneId.of("America/New_York")
    val spring = checkNotNull(RecordRange.parse("2026-03-08", "2026-03-08", zone))
    val autumn = checkNotNull(RecordRange.parse("2026-11-01", "2026-11-01", zone))
    for (range in listOf(spring, autumn)) {
        val day = pickerDay(range.first.pickerMillis())
        check(RecordRange.parse(day.toString(), day.toString(), zone) == range)
    }
    check(spring.end - spring.start + 1 == 23 * 3600000L)
    check(autumn.end - autumn.start + 1 == 25 * 3600000L)
    check(RecordRange.parse("2026-02-30", "2026-03-03", zone) == null)
    check(RecordRange.parse("2026-02-02", "2026-02-01", zone) == null)
    val args = "time_range_start=${spring.start}&time_range_end=${spring.end}"
    check(ReportRequest(RecordKind.Overview, spring).path(0, 1) == "/statistics?$args")
    check(ReportRequest(RecordKind.Overview, spring, includeFocusStart = true).path(0, 1) ==
        "/statistics?$args&include_start=true")
    check(ReportRequest(RecordKind.Levels, spring).path(0, 1) == "/level_defines")
    // The phone defaults to the first task date or the last 30 days when both bounds are omitted.
    val before = System.currentTimeMillis()
    val all = ReportRequest(RecordKind.Overview, null)
    val allPath = all.path(0, 1)
    val prefix = "/statistics?time_range_start=${Long.MIN_VALUE}&time_range_end="
    check(allPath.startsWith(prefix)) { "All time must include records before the first task" }
    check(allPath.removePrefix(prefix).toLong() in before..System.currentTimeMillis())
    check(all.path(0, 20) == allPath) { "Preview and export must use the same end time" }
    mapOf(
        RecordKind.Coins to "/coin_records", RecordKind.Experience to "/exp_records",
        RecordKind.Steps to "/step_records", RecordKind.Inventory to "/inventory_records",
    ).forEach { (kind, path) ->
        check(ReportRequest(kind, spring).path(20, 21) == "$path?offset=20&limit=21&$args")
        check(ReportRequest(kind, null).path(0, 200) == "$path?offset=0&limit=200")
    }
    val coin = Json.decodeFromString<CoinEntry>(
        """{"value":4294967296,"isDecrease":true,"totalValue":5,"resCode":1,"content":null}"""
    )
    check(delta(coin.value, coin.isDecrease) == "-4294967296")
    check(delta(-7, true) == "-7" && delta(3, false) == "+3")
    check(Json.decodeFromString<ExperienceEntry>(
        """{"value":1,"isDecrease":false,"totalValue":5,"resCode":1,"skillIds":[4],"relatedAttributes":[]}"""
    ).skillIds == listOf(4L))
    check(Json.decodeFromString<StepEntry>(
        """{"dailyStepCount":18,"totalStepCount":112,"isGotReward":false,"isUserInput":true}"""
    ).dailyStepCount == 18L)
    check(Json.decodeFromString<InventoryEntry>(
        """{"changeNumber":4,"isDecrease":false,"resCode":1,"itemName":"Tea"}"""
    ).itemName == "Tea")
    check(Json.decodeFromString<LevelRules>(
        """{"custom":true,"levels":[{"levelStart":1,"levelEnd":5,"perLevelExp":120}]}"""
    ).levels.single().perLevelExp == 120)
    val previous = Json.decodeFromString<Summary>(
        """{"tomatoes":3,"pomodoroMinutes":75,"focusCount":3,"tasksCompleted":2,"tasksTotal":4,
           "taskCompleteRate":0.5,"feelingsCount":1,"usingDays":80,"companionDays":100,
           "interestChanged":-12,"coinPurchaseConsumed":45}"""
    )
    check(previous.taskCompleteRate == 0.5 && previous.activity == null)
    val summary = Json.decodeFromString<Summary>(
        """{"tomatoes":3,"pomodoroMinutes":75,"focusCount":3,"tasksCompleted":2,"tasksTotal":4,
           "taskCompleteRate":0.5,"feelingsCount":1,"usingDays":80,"companionDays":100,
           "interestChanged":-12,"coinPurchaseConsumed":45,"activity":{"expGained":3000000000,
           "expLost":10,"itemsGained":4,"itemsPurchased":2,"itemsFromLootBoxes":1,
           "itemsUsed":1,"itemsInSynthesis":2,"boxesOpened":3}}"""
    )
    check(summary == previous.copy(activity = StatisticsActivity(3000000000, 10, 4, 2, 1, 1, 2, 3)))
    check(markdownCell("a|b\r\n<x>") == "a\\|b<br>&lt;x&gt;")
    runBlocking {
        val calls = mutableListOf<Int>()
        val output = StringBuilder()
        output.writeLedger(true, { offset, limit ->
            calls.add(offset)
            val rows = (offset until minOf(offset + limit, 400)).map { listOf("Row $it") }
            ReportPage(listOf("Title"), rows, firstId = offset.toLong())
        })
        check(calls == listOf(0, 200, 400))
        check(output.lines().count { "Row " in it } == 400)
        val repeated = ReportPage(listOf("Title"), List(200) { listOf("row") }, firstId = 1)
        try {
            StringBuilder().writeLedger(true, { offset, _ -> check(offset <= 200); repeated })
            error("Expected repeated-page error")
        } catch (_: IOException) {
            // A legacy server repeating page one must not generate an unbounded export.
        }
    }
}
