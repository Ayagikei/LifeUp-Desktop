package net.lifeupapp.app

import kotlinx.coroutines.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.add.*
import net.lifeupapp.app.ui.theme.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import java.io.IOException

internal suspend fun rewardChecks() = withContext(Dispatchers.Main) {
    var now = 0L
    var loads = 0
    val opening = CompletableDeferred<Unit>()
    val directory = SkillDirectory(this, {
        loads++
        opening.await()
        listOf(Skill.builder { setId(1); setLevel(19); setOrder(3) },
            Skill.builder { setId(2); setLevel(22); setOrder(4) },
            Skill.builder { setId(3); setLevel(19); setOrder(1) },
            Skill.builder { setId(4); setLevel(1); setExp(6000) },
            Skill.builder { setId(5); setLevel(100); setName("Hidden skill") }.copy(status = 1))
    }, { now })
    val rewards = RewardCatalog(this, directory = directory)
    val session = directory.request()
    rewards.request(true, false)
    check(directory.request() === session)
    opening.complete(Unit)
    session.await().getOrThrow()
    check(loads == 1 && rewards.skills.size == 4)
    check(5L !in rewards.skills && rewards.skillLabels[5L]?.name == "Hidden skill")
    check(rewards.matches(Rewards(3, listOf(5L), 0, 0, emptyList()), "hidden"))
    check(directory.highest.map { it.id } == listOf(2L, 3L, 1L))
    check(directory.request() === session)
    now = 61_000_000_000L
    directory.request().await().getOrThrow()
    check(loads == 2)
    directory.afterReward()
    directory.request().await().getOrThrow()
    check(loads == 3)
    directory.disconnect()
    check(directory.highest.isEmpty() && rewards.skills.isEmpty() && rewards.skillLabels.isEmpty())
    val old = CompletableDeferred<Unit>()
    var calls = 0
    val late = SkillDirectory(this, {
        val n = ++calls
        if (n == 1) withContext(NonCancellable) { old.await() }
        listOf(Skill.builder { setId(1); setLevel(n) })
    })
    val before = late.request()
    yield()
    late.invalidate()
    late.request(refresh = true).await().getOrThrow()
    old.complete(Unit)
    before.join()
    check(late.highest.single().level == 2 && calls == 2)
    val task = Task.builder {
        setId(42)
        setName("Morning run")
        setSkillIds(listOf(72, 10))
        setExp(24)
        setCoin(10)
        setCoinVariable(6)
        setItemId(23)
        setItemAmount(3)
    }
    val legacy = task.rewards()
    check(legacy.coinLabel == "10–16" && legacy.items == listOf(RewardItem(23, 3)))
    check(legacy.exp == 24 && legacy.skillIds == listOf(72L, 10L))
    val modern = task.copy(items = listOf(RewardItem(23, 1), RewardItem(92, 4)))
    check(modern.rewards().items == modern.items)
    check(modern.draft().rewardPreview() == modern.rewards())
    check(modern.draft().copy(skills = emptySet()).rewardPreview() == modern.rewards().copy(exp = 0, skillIds = emptyList()))
    val sub = SubTask(4, 1, "warm up", 0, exp = 8, coin = 3, coinVariable = 15)
    check(sub.rewards(task) == Rewards(8, listOf(72, 10), 3, 0, emptyList()))
    check(Task.builder {}.rewards().empty)
    check(Task.builder { setItemId(2) }.rewards().items.single().itemCount == 1)
    var skillCalls = 0
    var itemCalls = 0
    val gate = CompletableDeferred<Unit>()
    val catalog = RewardCatalog(this, {
        skillCalls++
        gate.await()
        if (skillCalls == 1) throw IOException("offline")
        listOf(Skill.builder { setId(10); setName("力量") }, Skill.builder { setId(72); setName("Running") })
    }, {
        itemCalls++
        listOf(ShopItem.builder { setId(23); setName("Tea") })
    })
    repeat(10) { catalog.request(needSkills = true, needItems = false) }
    suspend fun waitUntil(done: () -> Boolean) = withTimeout(3000) { while (!done()) delay(5) }
    waitUntil { skillCalls == 1 }
    check(itemCalls == 0 && !catalog.itemsLoaded)
    catalog.request(true, true)
    gate.complete(Unit)
    waitUntil { catalog.skillError && catalog.items.isNotEmpty() }
    check(catalog.matches(task, "tea") && !catalog.matches(task, "力量"))
    catalog.retry()
    waitUntil { catalog.skills.size == 2 }
    val family = task.copy(subTasks = listOf(sub.copy(items = listOf(RewardItem(23, 2)))))
    check(catalog.childMatches(family, "tea") && catalog.childMatches(family, "warm"))
    check(catalog.childMatches(family, "力量") && !catalog.childMatches(family, ""))
    check(!catalog.childMatches(task, "tea"))
    check(catalog.itemsLoaded && catalog.matches(modern.draft().rewardPreview(), "tEA"))
    val childOnly = family.copy(exp = 0, itemId = 0)
    check(!catalog.matches(childOnly.rewards(), "力量"))
    check(catalog.matchesChild(childOnly, childOnly.subTasks.single(), "力量"))
    check(catalog.matches(childOnly, "力量") && catalog.matches(childOnly, "tea"))
    check(!catalog.matchesChild(childOnly, sub.copy(exp = 0), "Running"))
    check(catalog.matches(task,"力量") && catalog.matches(task,"runNiNg"))
    check(catalog.matches(task.copy(itemId = 0, subTasks = listOf(sub.copy(items = modern.items))), "Tea"))
    check(!catalog.skillError && skillCalls == 2 && itemCalls == 1)
    repeat(10) { catalog.request(true, true) }
    yield()
    check(skillCalls == 2 && itemCalls == 1)
    for (theme in ThemeStyle.entries) for (dark in listOf(true,false)) {
        val palette = AppPalette.resolve(theme,dark)
        for (tone in AccentPresets + listOf(Color.Black, Color.White, Color.Yellow, palette.reward, palette.coin)) {
            val background = lerp(palette.page, tone, if (dark) .18f else .105f)
            check(contrast(legible(tone, background, palette.ink), background) >= 4.5f)
        }
    }
}
