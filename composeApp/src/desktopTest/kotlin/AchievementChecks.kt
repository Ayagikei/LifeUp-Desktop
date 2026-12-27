package net.lifeupapp.app

import net.lifeupapp.app.ui.page.achievement.*

internal fun achievementChecks() {
    check(achievementSkillParams(8, emptySet()) == null)
    check(achievementSkillParams(8, null)?.isEmpty() == true)
    check(achievementSkillParams(8, setOf(3L, 7L, 3L)) == listOf("skills" to "3", "skills" to "7"))
    check(achievementSkillParams(0, setOf(3L))?.isEmpty() == true)
    check(achievementSkillParams(0, emptySet())?.isEmpty() == true)
    check(achievementSkillParams(-1, emptySet())?.isEmpty() == true)

    for (type in conditionLabels.keys) {
        val row = ConditionRow(type, 11L, "0")
        check(row.valid == (type !in 500..515)) { "Unexpected zero target rule for $type" }
        check(row.copy(target = "-1").valid)
        check(!row.copy(target = "").valid)
        check(!row.copy(target = "2147483648").valid)
    }
    check(listOf(ConditionRow(516, target = "0")).conditionJson() == """[{"type":516,"target":0}]""")
    check(listOf(ConditionRow(513, target = "-3")).conditionJson() == """[{"type":513,"target":-3}]""")
    check(runCatching { listOf(ConditionRow(515, target = "0")).conditionJson() }.exceptionOrNull() is IllegalArgumentException)
}
