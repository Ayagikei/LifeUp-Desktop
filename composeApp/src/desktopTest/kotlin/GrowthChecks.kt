package net.lifeupapp.app

import kotlinx.serialization.json.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.page.achievement.*
import net.lifeupapp.app.ui.page.status.*
import net.lifeupapp.app.ui.page.synthesis.*

fun growthChecks() {
    check(conditionLabels.keys == ((0..20).toSet() - 2) + (500..524))
    check(!ConditionRow(2, 1).valid)
    check(!ConditionRow(500, 1, "0").valid)
    check(!ConditionRow(523).valid)
    check(!ConditionRow(13, null).valid)
    check(!ConditionRow(17, 0).valid)
    check(ConditionRow(520).valid && ConditionRow(524).valid)
    val rows = listOf(ConditionRow(0, 11, "2"), ConditionRow(13, 34, "3"), ConditionRow(20))
    val json = Json.parseToJsonElement(rows.conditionJson()).jsonArray
    check(json[0].jsonObject.getValue("related_id").jsonPrimitive.long == 11L)
    check(json[1].jsonObject.getValue("target").jsonPrimitive.int == 3)
    check("related_id" !in json[2].jsonObject)
    check(emptyList<ConditionRow>().conditionJson() == "[]")
    check(!listOf(ItemLine(12, "2"), ItemLine(12, "3")).validLines())
    check(!listOf(ItemLine(1, "2147483648")).validLines())
    val params = formulaParams(8, 0, listOf(ItemLine(1, "2"), ItemLine(2)), listOf(ItemLine(3))).toMap()
    check(params["category"] == "0" && params["id"] == "8")
    check(Json.parseToJsonElement(params.getValue("inputItems")).jsonArray.size == 2)
    check(params["outputItems"] == """[{"item_id":3,"amount":1}]""")
    val line = SynthesisItemInfo(1, "A", 2, 6, "")
    val formula = Synthesis(7, "", "", listOf(line), listOf(line.copy(itemId = 2)), 0, 3)
    check(formula.canCraft(3) && !formula.canCraft(4) && !formula.canCraft(0))
    check(!formula.copy(output = listOf(line.copy(amount = Int.MAX_VALUE))).canCraft(2))
    check(craftReceipt("""[{"item_id":3,"amount":6}]""", mapOf(3L to "A")) == "A × 6")
    check(craftReceipt("bad payload", emptyMap()) == null)
    check(actionSucceeded("deposit", "true") && !actionSucceeded("withdraw", "false"))
    check(!actionSucceeded("synthesize", "2") && !actionSucceeded("synthesis_formula", null))
    check(actionSucceeded("synthesis_formula", "0"))
    check(validSetting("atm_interest", "1.5") && !validSetting("atm_interest", "NaN"))
    check(!validSetting("line_of_credit", "1000000") && !validSetting("atm_balance", "1.5"))
    check(adjustmentParams("exp", "1", "test", null) == null)
    check(adjustmentParams("item", "1", "test", null) == null)
    check(adjustmentParams("exp", "1", "test", 0) == null)
    check(adjustmentParams("coin", "1", "  ", null) == null)
    check(adjustmentParams("coin", "0", "test", null) == null)
    check(adjustmentParams("coin", Long.MAX_VALUE.toString(), "test", null)?.toMap()?.get("number") == Long.MAX_VALUE.toString())
    check(adjustmentParams("exp", "2147483648", "test", 3) == null)
    check(adjustmentParams("exp", Int.MAX_VALUE.toString(), "test", 3)?.toMap()?.get("number") == Int.MAX_VALUE.toString())
    check(adjustmentParams("item", "1.5", "test", 3) == null)
    check(adjustmentParams("item", "2147483648", "test", 3) == null)
    check(adjustmentParams("item", "2", "test", 3)?.toMap()?.get("item_id") == "3")
    check(adjustmentParams("exp", "2", "test", 4)?.toMap()?.get("skills") == "4")
    check(levelProgress(25, 75) == 0.25f && levelProgress(0, 0).isFinite())
}
