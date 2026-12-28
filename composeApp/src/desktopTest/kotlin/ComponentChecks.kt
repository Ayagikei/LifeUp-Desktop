@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
package net.lifeupapp.app

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.PlatformRootForTest
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeSceneContext
import androidx.compose.ui.unit.IntSize
import org.jetbrains.skia.Surface
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.AppTheme
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.datasource.data.ShopItem
import net.lifeupapp.app.ui.page.item.Merchandise
import net.lifeupapp.app.ui.page.item.ShopDialog
import net.lifeupapp.app.ui.page.item.ShopSection
import net.lifeupapp.app.ui.page.list.TaskAction
import net.lifeupapp.app.ui.page.list.add.*
import org.jetbrains.compose.resources.getString

private fun SemanticsNode.descendants(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.descendants() }

internal suspend fun componentChecks() = withContext(Dispatchers.Main) {
    var note by mutableStateOf("Read")
    var selected by mutableStateOf<Long?>(null)
    val choices = (1L..60L).map { PickerOption(it, "Reward $it") }
    val roots = mutableSetOf<PlatformRootForTest>()
    val context = object : ComposeSceneContext {
        override val platformContext = object : PlatformContext by PlatformContext.Empty {
            override val rootForTestListener = object : PlatformContext.RootForTestListener {
                override fun onRootForTestCreated(root: PlatformRootForTest) { roots.add(root) }
                override fun onRootForTestDisposed(root: PlatformRootForTest) { roots.remove(root) }
            }
        }
    }
    val surface = Surface.makeRasterN32Premul(600, 670)
    val scene = CanvasLayersComposeScene(density = Density(1f), size = IntSize(600, 670),
        coroutineContext = coroutineContext, composeSceneContext = context)
    scene.setContent {
        AppTheme {
            Column {
                TagEditor(note, { note = it })
                NamePicker(choices, selected, { selected = it })
            }
        }
    }
    suspend fun frame() {
        repeat(3) {
            scene.render(surface.canvas.asComposeCanvas(), System.nanoTime())
            delay(20)
        }
    }
    fun nodes() = roots.flatMap { it.semanticsOwner.rootSemanticsNode.descendants() }
    suspend fun click(label: String) {
        val target = nodes().firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true)
        }
        checkNotNull(target) { "Missing action $label" }
        check(target.config[SemanticsActions.OnClick].action?.invoke() == true)
        frame()
    }
    suspend fun input(value: String, index: Int = 0) {
        val node = nodes().filter { it.config.contains(SemanticsActions.SetText) }[index]
        check(node.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(value)) == true)
        frame()
    }
    try {
        frame()
        input("旅行")
        click(getString(Res.string.desk_add))
        check(note == "Read #旅行")
        click("#旅行")
        input("阅读")
        click(getString(Res.string.desk_apply))
        check(note == "Read #阅读")
        click(getString(Res.string.desk_remove_tag, "阅读"))
        check(NoteTags.read(note).isEmpty() && note.trim() == "Read")
        click(getString(Res.string.desk_choose))
        input("Reward 60", 1)
        click("Reward 60")
        check(selected == 60L)
        click(getString(Res.string.desk_clear))
        check(selected == null)
        val skills = (1L..30L).map { id -> Skill.builder { setId(id); setName("Attribute $id") } }
        var checked by mutableStateOf(setOf(1L))
        var showRewards by mutableStateOf(false)
        scene.setContent {
            AppTheme {
                Column {
                    SkillSelector(skills, checked) { checked = it }
                    DeskCheckbox("Show rewards", showRewards) { showRewards = it }
                }
            }
        }
        frame()
        input("attribute 28")
        click("Attribute 28")
        check(checked == setOf(1L, 28L))
        click("Show rewards")
        check(showRewards)
        var search by mutableStateOf("")
        var tab by mutableStateOf(0)
        var renamed = false
        var removed = false
        val keys = DesktopShortcuts()
        scene.setContent {
            AppTheme {
                CompositionLocalProvider(LocalDesktopShortcuts provides keys) {
                    Column {
                        PageSearch(search, { search = it })
                        SegmentedChoice(listOf("Shop", "Inventory"), tab, { tab = it })
                        EditActions("Rename", "Remove", { renamed = true }, { removed = true })
                    }
                }
            }
        }
        frame()
        check(keys.search != null)
        input("apple")
        check(search == "apple")
        click(getString(Res.string.desk_ui_clear))
        check(search.isEmpty())
        click("Inventory")
        check(tab == 1)
        click(getString(Res.string.desk_more))
        click("Rename")
        check(renamed && !removed)
        click(getString(Res.string.desk_more))
        click("Remove")
        check(removed)

        val catalog = RewardCatalog(this, {
            listOf(Skill.builder { setId(1); setName("Focus") }, Skill.builder { setId(2); setName("Endurance") })
        }, { listOf(ShopItem.builder { setId(4); setName("Tea") }) })
        val draft = TaskDraft(name = "Morning run", exp = "24", skills = setOf(1L, 2L),
            coins = "10", max = "16", rewards = listOf(ItemAmount(4, "2")))
        val action = TaskAction(this)
        scene.setContent {
            AppTheme { TaskEditor(draft, emptyList(), action, catalog = catalog, cancel = {}) {} }
        }
        fun labels() = nodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
        fun inputs() = nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.EditableText)?.text }
        frame()
        val xp = getString(Res.string.desk_reward_exp, 24)
        fun visibleLabels() = roots.flatMap { it.semanticsOwner.unmergedRootSemanticsNode.descendants() }
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { label -> label.text } }
        check(visibleLabels().count { it == xp } == 1) { "Show the full XP once for all icons" }
        check("Focus" !in visibleLabels() && "Endurance" !in visibleLabels())
        fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        check(descriptions().any { "Focus" in it && "Endurance" in it && "24" in it })
        input("Evening run")
        input("DraftTag", 2)
        click(getString(Res.string.task_details_rewards))
        check("Focus" in labels() && "Endurance" in labels() && "Tea" in labels())
        check(visibleLabels().count { it == xp } == 1)
        check("10–16" in labels() && getString(Res.string.desk_reward_x, 2) in labels())
        click("Focus")
        check(descriptions().none { "Focus" in it && "Endurance" in it })
        click("Focus")
        check(descriptions().any { "Focus" in it && "Endurance" in it })
        click(getString(Res.string.desk_reward_remove, "Tea"))
        check("Tea" !in labels())
        click(getString(Res.string.desk_picker_add_item))
        click("Tea")
        check(getString(Res.string.desk_reward_x, 1) in labels())
        input("8", 1)
        check(getString(Res.string.taskx_coin_error) in labels() && "10–8" !in labels())
        click(getString(Res.string.taskx_schedule))
        click(getString(Res.string.desk_background))
        check(getString(Res.string.desk_tag_pending) in labels())
        click(getString(Res.string.desk_tag_pending))
        check("Evening run" in inputs() && "DraftTag" in inputs())
        click(getString(Res.string.desk_add))
        check(inputs().any { "#DraftTag" in it })
        click(getString(Res.string.taskx_coin_error))
        check(getString(Res.string.desk_tag_pending) !in labels())
        check("8" in inputs())
        input("19", 1)
        check("10–19" in labels() && getString(Res.string.taskx_coin_error) !in labels())

        val dormant = TaskDraft(name = "Read", frequency = 0, cycles = "7")
        var schedule by mutableStateOf(dormant)
        scene.setContent { AppTheme { Column { Schedule(schedule, dormant) { schedule = it } } } }
        frame()
        check(getString(Res.string.schedule_rule_kept) in labels())
        schedule = dormant.copy(frequency = -1)
        frame()
        check(getString(Res.string.schedule_unlimited_rule) in labels())
        check(getString(Res.string.schedule_rule_kept) !in labels())
        schedule = dormant.copy(frequency = 7)
        frame()
        check(getString(Res.string.schedule_clear_phone) in labels())
        click(getString(Res.string.taskx_after, "7"))
        check(getString(Res.string.schedule_never) !in labels())
        check(getString(Res.string.taskx_end) in labels())

        val current = dormant.copy(frequency = 1, start = 1801000000000L)
        schedule = current
        scene.setContent {
            CompositionLocalProvider(LocalApiCapabilities provides setOf("edit_task.clear_repeat_end", "edit_task.auto_start")) {
                AppTheme { Column { Schedule(schedule, current) { schedule = it } } }
            }
        }
        frame()
        check(getString(Res.string.schedule_clear_phone) !in labels())
        click(getString(Res.string.desk_start_reset))
        check(schedule.start == null)
        click(getString(Res.string.taskx_after, "7"))
        click(getString(Res.string.schedule_never))
        check(!schedule.hasEndRule && schedule.frequency == 1)

        val relative = current.copy(frequency = 13, beforeDeadline = 90_000L, reminder = null, deadline = 1802000000000L)
        schedule = relative
        var flags by mutableStateOf(emptySet<String>())
        scene.setContent {
            CompositionLocalProvider(LocalApiCapabilities provides flags) {
                AppTheme { Column { Schedule(schedule, relative) { schedule = it } } }
            }
        }
        frame()
        val interval = getString(Res.string.task_details_frequency_custom, 13)
        check("13" in interval && interval in labels())
        val reminder = getString(Res.string.desk_reminder_due_time, "1.5")
        val none = getString(Res.string.desk_reminder_none)
        check(reminder in labels() && none !in labels())
        check(getString(Res.string.desk_reminder_preserved) in labels())
        check(schedule.copy(notes = "only notes").params(relative, flags) == listOf("notes" to "only notes"))
        flags = setOf("edit_task.clear_reminder")
        frame()
        click(reminder)
        click(none)
        check(!schedule.hasReminder && schedule.params(relative, flags) == listOf("clear_reminder" to "true"))
        click(none)
        click(reminder)
        check(schedule == relative)
        flags = setOf("task.relative_reminder")
        frame()
        click(reminder)
        check(none !in labels())

        val unlisted = ShopItem.builder { setId(7); setName("Tea"); setOwnNumber(2) }.copy(unlist = true)
        var opened: ShopDialog? = null
        var relisting by mutableStateOf(false)
        scene.setContent {
            AppTheme {
                Row(Modifier.width(220.dp).height(IntrinsicSize.Max)) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Merchandise(unlisted, ShopSection.INVENTORY, false, relisting) { opened = it }
                    }
                }
            }
        }
        frame()
        val relist = getString(Res.string.market_relist)
        check(relist !in visibleLabels())
        relisting = true
        frame()
        fun labelBounds(label: String) = roots.flatMap { it.semanticsOwner.unmergedRootSemanticsNode.descendants() }
            .single { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true }
            .boundsInRoot
        check(labelBounds(relist).top > labelBounds("Tea").bottom) { "Keep the relist action below the artwork" }
        val use = getString(Res.string.btn_use)
        check(labelBounds(use).height >= labelBounds(relist).height && labelBounds(use).top > labelBounds(relist).bottom)
        click(relist)
        check(opened == ShopDialog.Relist(unlisted))
        click(getString(Res.string.btn_use))
        check(opened == ShopDialog.Trade(unlisted, buy = false))
    } finally {
        scene.close()
        surface.close()
    }
}
