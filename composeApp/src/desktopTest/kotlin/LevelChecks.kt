package net.lifeupapp.app

import kotlinx.serialization.json.*
import net.lifeupapp.app.ui.page.status.*

fun levelChecks() {
    val raw = """[{"id":8,"levelStart":1,"levelEnd":2,"perLevelExp":300,"extra":{"active":true}},
        {"level_start":3,"level_end":2147483647,"per_level_exp":500000}]"""
    val book = readLevelBook(mapOf("custom" to JsonPrimitive(true), "levels" to JsonPrimitive(raw)))
    check(book.custom && book.rows.size == 2)
    val plan = planLevels(book.rows, 3)
    check(plan.startExp == 600 && plan.issue == null)
    check(planLevels(book.rows, 1).startExp == 0)
    check(planLevels(book.rows, 0).startExp == null)
    check(planLevels(book.rows, plan.count.toInt() + 1).startExp == null)
    val edited = book.rows.first().copy(exp = "201").encode()
    check(edited["extra"] == Json.parseToJsonElement("""{"active":true}"""))
    check(edited["id"]?.jsonPrimitive?.int == 8 && edited["perLevelExp"]?.jsonPrimitive?.int == 201)
    val alias = book.rows.last().copy(exp = "100").encode()
    check(alias["per_level_exp"] == alias["perLevelExp"])
    check(readLevelBook(mapOf("custom" to JsonPrimitive(true), "levels" to Json.parseToJsonElement(raw))) == book)
    val defaultEdit = listOf(book.rows.first().copy(exp = "201"), book.rows.last())
    val computed = planLevels(defaultEdit)
    val sent = computed.forSubmission(defaultEdit)
    val encoded = Json.parseToJsonElement(sent.fields().single().second).jsonArray
    check(encoded.last().jsonObject.getValue("level_end").jsonPrimitive.long == computed.count)
    check(encoded.last().jsonObject.getValue("levelEnd").jsonPrimitive.long == computed.count)
    check(readLevelBook(mapOf("custom" to JsonPrimitive(true), "levels" to encoded)).sameRules(sent))
    check(planLevels(sent.rows).count == computed.count)
    val beyond = listOf(LevelRange("1", "50", "1000000000"), LevelRange("51", "99", "20"))
    check(planLevels(beyond).forSubmission(beyond).rows == listOf(beyond.first().copy(end = "2")))
    check(levelProgress(123, -50) == 1f && levelProgress(123, 0) == 1f)
    val range = LevelRange("1", "10000", "2")
    check(planLevels(listOf(range)).issue == null)
    check(planLevels(listOf(range.copy(end = "10001"))).issue == RuleIssue.LIMIT)
    check(planLevels(listOf(range.copy(exp = "0"))).issue == RuleIssue.INVALID)
    check(planLevels(listOf(range.copy(exp = Int.MAX_VALUE.toString()))).issue == RuleIssue.EMPTY)
    check(planLevels(listOf(range, LevelRange("10002", "10003", "1"))).issue == RuleIssue.GAP)
    check(planLevels(listOf(range, LevelRange("10000", "10003", "1"))).issue == RuleIssue.GAP)
    check(walletTarget(10L, "-50") == -50L)
    check(walletTarget(10L, "0") == 0L)
    check(walletTarget(10L, "1.0") == null)
    check(walletTarget(null, "20") == null)
    check(walletTarget(-9000000000000000000L, "9000000000000000000") == null)
    check(walletTarget(0L, Long.MAX_VALUE.toString()) == null)
}
