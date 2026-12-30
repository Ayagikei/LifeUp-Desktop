@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
package net.lifeupapp.app

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import net.lifeupapp.app.ui.page.pomodoro.DesktopTimer
import net.lifeupapp.app.ui.page.pomodoro.DesktopTimerPanel
import net.lifeupapp.app.ui.page.pomodoro.TimerMode
import net.lifeupapp.app.ui.page.pomodoro.TimerModes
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
import net.lifeupapp.app.ui.page.item.ProductCard
import net.lifeupapp.app.ui.page.item.artworkScale
import net.lifeupapp.app.ui.shell.SidebarPage
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Color
import net.lifeupapp.app.ui.page.item.ShopDialog
import net.lifeupapp.app.ui.page.item.ShopSection
import net.lifeupapp.app.ui.page.list.TaskAction
import net.lifeupapp.app.ui.page.list.add.*
import org.jetbrains.compose.resources.getString

private fun SemanticsNode.descendants(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.descendants() }

internal suspend fun componentChecks() = withContext(Dispatchers.Main) {
    checkCatalogNavigation()
    checkIconPadding()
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

        // Both presentation modes use the same selection, including the synthetic "All" entry.
        val categories = listOf(CategoryOption(-1L, "All items"), CategoryOption(3L, "Books"))
        var category by mutableStateOf(categories.first())
        var useRail by mutableStateOf(true)
        scene.setContent {
            AppTheme {
                val picker = CategoryPicker(category.name, category.id, categories) { id ->
                    category = categories.single { it.id == id }
                }
                if (useRail) CategoryRail(picker, Modifier.width(180.dp))
                else CategoryMenuTitle(picker, hasRail = false)
            }
        }
        frame()
        click("Books")
        check(category.id == 3L)
        useRail = false
        frame()
        check("Books" in labels() && "All items" !in labels())
        click("Books")
        click("All items")
        check(category.id == -1L)

        // A large list uses the searchable popup with a lazy viewport, even in a narrow window.
        val many = categories + (10L..80L).map { CategoryOption(it, "Gift $it") }
        scene.setContent {
            AppTheme {
                CategoryMenuTitle(CategoryPicker(category.name, category.id, many) { id ->
                    category = many.single { it.id == id }
                }, hasRail = false)
            }
        }
        frame()
        click("All items")
        input("no matches")
        check(getString(Res.string.desk_no_match) in labels())
        input("gift 68")
        click("Gift 68")
        check(category.id == 68L)

        var mode by mutableStateOf(TimerMode.DOWN)
        scene.setContent { AppTheme { TimerModes(mode) { mode = it } } }
        frame()
        val down = getString(Res.string.module_pomodoro)
        val up = getString(Res.string.pomodoro_count_up)
        fun textNode(label: String) = nodes().single {
            it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true
        }
        check(textNode(down).config[SemanticsProperties.Selected])
        check(textNode(down).config[SemanticsActions.RequestFocus].action?.invoke() == true)
        frame()
        scene.sendKeyEvent(KeyEvent(Key.DirectionRight, KeyEventType.KeyDown))
        frame()
        check(mode == TimerMode.UP && textNode(up).config[SemanticsProperties.Selected])
        check(textNode(up).config[SemanticsProperties.Focused])
        scene.sendKeyEvent(KeyEvent(Key.DirectionLeft, KeyEventType.KeyDown))
        frame()
        check(mode == TimerMode.DOWN && textNode(down).config[SemanticsProperties.Focused])

        // A 600 dp tall window leaves 524 dp below the title. The idle dial must fit
        // together with the full rule and both actions, even when a task is linked.
        var preview by mutableStateOf(DesktopTimer())
        var phoneRunning by mutableStateOf(false)
        var openedPhone = false
        var panelHeight by mutableStateOf(524.dp)
        scene.setContent {
            AppTheme {
                Box(Modifier.size(600.dp, panelHeight)) {
                    DesktopTimerPanel(preview, emptyList(), phoneRunning, { openedPhone = true }, {}, { _, _ -> })
                }
            }
        }
        suspend fun checkPreviewFits(timer: DesktopTimer) {
            preview = timer
            frame()
            val overflow = nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) }
                .maxOf { it.maxValue() }
            check(overflow == 0f) { "Timer preview overflows by $overflow px in a short window" }
        }

        checkPreviewFits(DesktopTimer())
        checkPreviewFits(DesktopTimer(label = "Review", taskId = 1L, taskName = "Reading"))
        checkPreviewFits(DesktopTimer(mode = TimerMode.UP))
        phoneRunning = true
        checkPreviewFits(DesktopTimer())
        panelHeight = 364.dp
        checkPreviewFits(DesktopTimer())
        check(textNode(getString(Res.string.pomodoro_start)).config.contains(SemanticsProperties.Disabled))
        click(getString(Res.string.desk_focus_open))
        check(openedPhone)

        val quantityLabel = getString(Res.string.formula_amount)
        val plus = getString(Res.string.desk_quantity_plus, quantityLabel)
        val minus = getString(Res.string.desk_quantity_minus, quantityLabel)
        var quantity by mutableStateOf("1")
        var limit by mutableStateOf(2)
        scene.setContent {
            AppTheme { QuantityField(quantityLabel, quantity, limit, enabled = true, invalid = false) { quantity = it } }
        }
        frame()
        fun disabled(label: String) = nodes().single {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
        }.config.contains(SemanticsProperties.Disabled)
        check(disabled(minus))
        click(plus)
        check(quantity == "2" && disabled(plus))
        click(minus)
        check(quantity == "1")
        check(nodes().single { it.config.contains(SemanticsActions.SetText) }
            .config[SemanticsActions.RequestFocus].action?.invoke() == true)
        frame()
        scene.sendKeyEvent(KeyEvent(Key.DirectionUp, KeyEventType.KeyDown))
        frame()
        check(quantity == "2")
        scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyDown))
        frame()
        check(quantity == "1")
        limit = Int.MAX_VALUE
        input(Int.MAX_VALUE.toString())
        check(quantity == Int.MAX_VALUE.toString() && disabled(plus))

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

        // A wrapped stock label must not consume the price or the purchase action.
        val stocked = unlisted.copy(unlist = false, ownNumber = 102110, stockNumber = 1111032, price = 15360000L,
            desc = "[Notes](obsidian://open?file=Tea)")
        scene.setContent {
            AppTheme {
                Row(Modifier.width(202.dp).height(IntrinsicSize.Max)) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        ProductCard(stocked, ShopSection.SHOP, false, false) { opened = it }
                    }
                }
            }
        }
        frame()
        val purchase = getString(Res.string.btn_purchase)
        val price = labelBounds(stocked.price.toString())
        val buy = labelBounds(purchase)
        check(buy.height >= 18f && price.height >= 18f) { "Clipped purchase action: $buy, price: $price" }
        check(price.bottom <= buy.top || price.right <= buy.left)
        click(purchase)
        check(opened == ShopDialog.Trade(stocked, buy = true))

        // Right-clicking the description should offer both actions without following the link.
        val noteLink = labelBounds("Notes").center
        scene.sendPointerEvent(PointerEventType.Press, noteLink, type = PointerType.Mouse,
            buttons = PointerButtons(isSecondaryPressed = true), button = PointerButton.Secondary)
        frame()
        scene.sendPointerEvent(PointerEventType.Release, noteLink, type = PointerType.Mouse,
            buttons = PointerButtons(), button = PointerButton.Secondary)
        frame()
        check(getString(Res.string.desktop_link_copy) in labels())
        click(getString(Res.string.shopx_edit))
        check(opened == ShopDialog.Edit(stocked, stocked.categoryId))
    } finally {
        scene.close()
        surface.close()
    }
}

private fun checkCatalogNavigation() {
    val pages = SidebarPage.groups.flatMap { it.second }
    check(pages.size == SidebarPage.entries.size && pages.toSet() == SidebarPage.entries.toSet())
    check(pages.map { it.screen.route }.distinct().size == pages.size)
    check(pages.map { it.key }.distinct().size == pages.size)
    check(pages.indexOf(SidebarPage.Inventory) == pages.indexOf(SidebarPage.Shop) + 1)
    val shortcuts = DesktopShortcuts()
    var page: SidebarPage? = null
    shortcuts.navigate = { page = it }
    check(!shortcuts.handle(KeyEvent(Key.B, KeyEventType.KeyDown)))
    check(shortcuts.handle(KeyEvent(Key.B, KeyEventType.KeyDown, isCtrlPressed = true)))
    check(page == SidebarPage.Inventory)
    check(shortcuts.handle(KeyEvent(Key.Four, KeyEventType.KeyDown, isMetaPressed = true)))
    check(page == SidebarPage.Shop)
    check(shortcuts.handle(KeyEvent(Key.Eight, KeyEventType.KeyDown, isCtrlPressed = true)))
    check(page == SidebarPage.Pomodoro)
    check(shortcuts.handle(KeyEvent(Key.Comma, KeyEventType.KeyDown, isMetaPressed = true)))
    check(page == SidebarPage.Settings)
}

private fun checkIconPadding() {
    fun swatch(verticalInset: Float): ImageBitmap {
        val bitmap = ImageBitmap(64, 64)
        Canvas(bitmap).drawRect(8f, verticalInset, 56f, 64f - verticalInset, Paint().apply { color = Color.Black })
        return bitmap
    }
    // The same art with or without exported margins should occupy the same height.
    check(artworkScale(swatch(0f)) * 64 == artworkScale(swatch(4f)) * 56)
    check(artworkScale(swatch(8f)) == 1f)
    check(artworkScale(ImageBitmap(64, 64)) == 1f)
}
