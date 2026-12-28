package net.lifeupapp.app

import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.ui.component.PickerOption
import net.lifeupapp.app.ui.page.achievement.ConditionRow
import net.lifeupapp.app.ui.page.achievement.Relation
import net.lifeupapp.app.ui.page.achievement.conditionChoices
import net.lifeupapp.app.ui.page.status.hiddenForDisplay
import net.lifeupapp.app.ui.page.status.restoreFields
import net.lifeupapp.app.ui.page.status.skillDescriptionFields

internal fun skillContractChecks() {
    check(skillDescriptionFields("old", "", false) == null)
    check(skillDescriptionFields("old", "", true) == listOf("clear_desc" to "true"))
    check(skillDescriptionFields(null, "", true)?.isEmpty() == true)
    check(skillDescriptionFields("old", "old", true)?.isEmpty() == true)
    check(skillDescriptionFields("", "new", false) == listOf("desc" to "new"))
    val hidden = Skill(8L, "Focus", "old", "", 7, 1, 200, 1, 100, 200, 0, 3L, 1)
    check(hidden.restoreFields() == listOf("id" to "8", "status" to "0"))
    check(hidden.copy(id = null).restoreFields() == null)
    check(hidden.copy(id = 0L).restoreFields() == null)
    check(hidden.copy(status = null).restoreFields() == null)
    check(hidden.copy(status = 0).restoreFields() == null)
    check(hidden.copy(status = 0).hiddenForDisplay() == null)
    check(hidden.hiddenForDisplay() == hidden)
    val gallery = hidden.copy(icon = "https://images.example.test:443/focus.png")
    check(gallery.hiddenForDisplay()?.icon == "https://images.example.test/focus.png")
    val skills = mapOf(8L to hidden)
    val visible = listOf(PickerOption(9, "Strength"))
    val choices = mapOf(Relation.SKILL to visible)
    check(ConditionRow(13, 8).conditionChoices(choices, skills) == visible + PickerOption(8, hidden.name))
    check(ConditionRow(501, 8).conditionChoices(choices, skills) == visible + PickerOption(8, hidden.name))
    check(ConditionRow(13).conditionChoices(choices, skills) == visible)
    check(ConditionRow(13, 9).conditionChoices(choices, skills) == visible)
    check(ConditionRow(13, 10).conditionChoices(choices, skills) == visible)
    check(ConditionRow(0, 8).conditionChoices(choices, skills).isEmpty())
}
