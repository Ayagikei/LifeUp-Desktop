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
import net.lifeupapp.app.ui.page.history.HistoryRow
import net.lifeupapp.app.ui.page.history.HistoryCommand
import net.lifeupapp.app.ui.page.pomodoro.*
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toArgb
import net.lifeupapp.app.ui.theme.CoverStyle
import net.lifeupapp.app.ui.theme.desktopIcon
import net.lifeupapp.app.ui.text.DesktopLanguage
import net.lifeupapp.app.ui.page.config.LanguagePicker
import net.lifeupapp.app.ui.shell.AppSidebar
import net.lifeupapp.app.ui.view.PageState
import androidx.compose.ui.unit.IntSize
import org.jetbrains.skia.Surface
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.AppTheme
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.datasource.data.ShopItem
import net.lifeupapp.app.ui.page.item.*
import net.lifeupapp.app.ui.page.item.ProductCard
import net.lifeupapp.app.ui.page.item.artworkScale
import net.lifeupapp.app.ui.shell.SidebarPage
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Color
import net.lifeupapp.app.ui.page.item.ShopDialog
import net.lifeupapp.app.ui.page.item.ShopSection
import net.lifeupapp.app.ui.page.list.*
import net.lifeupapp.app.ui.page.achievement.*
import net.lifeupapp.app.ui.page.status.SkillDetail
import net.lifeupapp.app.ui.ConnectionStatus
import net.lifeupapp.app.ui.page.config.PairingIntro
import androidx.compose.foundation.background
import androidx.compose.material.MaterialTheme
import net.lifeupapp.app.ui.theme.ThemeStyle
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.datasource.PhoneRejection
import androidx.compose.material.Surface as Panel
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
    val zh = java.util.Locale.getDefault().language == "zh"
    fun sample(zhText: String, enText: String) = if (zh) zhText else enText
    val surface = Surface.makeRasterN32Premul(600, 670)
    val host = TestScene(coroutineContext, IntSize(600, 670))
    val scene = host.scene
    val roots = host.roots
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
            surface.canvas.clear(org.jetbrains.skia.Color.TRANSPARENT)
            host.render(surface.canvas.asComposeCanvas())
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
    val action = TaskAction(this)
    fun labels() = nodes().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
    fun visibleLabels() = roots.flatMap { it.semanticsOwner.unmergedRootSemanticsNode.descendants() }
        .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { label -> label.text } }
    fun labelBounds(label: String) = roots.flatMap { it.semanticsOwner.unmergedRootSemanticsNode.descendants() }
        .single { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true }
        .boundsInRoot
    fun snapshot(name: String) {
        val dir = System.getenv("LIFEUP_DESKTOP_SCREENSHOTS") ?: return
        surface.makeImageSnapshot().use { image ->
            checkNotNull(image.encodeToData()).use { data ->
                java.io.File(dir, "$name.png").writeBytes(data.bytes)
            }
        }
    }

    suspend fun checkInputsAndRewards() {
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
        scene.setContent {
            AppTheme { TaskEditor(draft, emptyList(), action, catalog = catalog, cancel = {}) {} }
        }
        fun inputs() = nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.EditableText)?.text }
        frame()
        val xp = getString(Res.string.desk_reward_exp, 24)
        check(visibleLabels().count { it == xp } == 1) { "Show the full XP once for all icons" }
        check("Focus" !in visibleLabels() && "Endurance" !in visibleLabels())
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

    }

    suspend fun checkSchedules() {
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
    }


    suspend fun checkCategoryModes() {
        // Both presentation modes use the same selection, including the synthetic "All" entry.
        val categories = listOf(CategoryOption(-1L, "All items"), CategoryOption(3L, "Books"))
        var category by mutableStateOf(categories.first())
        var useRail by mutableStateOf(true)
        var loadingLists by mutableStateOf(true)
        scene.setContent {
            AppTheme {
                val picker = CategoryPicker(category.name, category.id, categories, enabled = !loadingLists, smartHeading = "Smart") { id ->
                    category = categories.single { it.id == id }
                }
                if (useRail) CategoryRail(picker, Modifier.width(180.dp))
                else CategoryMenuTitle(picker, hasRail = false)
            }
        }
        frame()
        loadingLists = false
        frame()
        val row = nodes().first { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Books" } == true
        }.boundsInRoot.center
        scene.sendPointerEvent(PointerEventType.Move, row, type = PointerType.Mouse)
        delay(400)
        frame()
        scene.sendPointerEvent(PointerEventType.Press, row, type = PointerType.Mouse,
            buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
        frame()
        scene.sendPointerEvent(PointerEventType.Release, row, type = PointerType.Mouse,
            buttons = PointerButtons(), button = PointerButton.Primary)
        frame()
        check(category.id == 3L) { "Mouse click on category text was lost" }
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
    }


    suspend fun checkTimerPreview() {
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
    }


    suspend fun checkQuantity() {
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
    }


    suspend fun checkShopCards() {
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

    }

    suspend fun checkExportSettingsAndPreviews() {
        var export: Pair<String, Boolean>? = null
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colors.background).padding(24.dp)) {
                    Panel(Modifier.width(480.dp), shape = MaterialTheme.shapes.medium) {
                        net.lifeupapp.app.ui.page.feelings.ExportOptions({}) { pattern, fav -> export = pattern to fav }
                    }
                }
            }
        }
        frame()
        snapshot("export")
        click(getString(Res.string.feelings_export_group_by_month))
        click(getString(Res.string.routine_export_favorites))
        click(getString(Res.string.desk_export))
        check(export == ("yyyy-MM" to true))

        var language by mutableStateOf(DesktopLanguage.SYSTEM)
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colors.background).padding(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    AppCard { LanguagePicker(language, DesktopLanguage.SYSTEM) { language = it } }
                    FeedbackBanner(org.jetbrains.compose.resources.stringResource(Res.string.pc_tested), FeedbackTone.Info, floating = true) {}
                    Box(Modifier.fillMaxWidth().height(248.dp)) { ComputerReminder(null, 0) {} }
                }
            }
        }
        frame()
        click(getString(Res.string.desktop_language_system))
        click("English")
        check(language == DesktopLanguage.ENGLISH && getString(Res.string.desktop_language_restart) in labels())
        check(getString(Res.string.computer_runtime_done) in labels())
        // Let the dropdown exit before capturing the resulting settings state.
        kotlinx.coroutines.withTimeout(5000) {
            while (getString(Res.string.desktop_language_system) in labels()) frame()
        }
        snapshot("language")
        var repoOpened = false
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Panel(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
                    Box(Modifier.padding(20.dp)) { net.lifeupapp.app.ui.page.config.DesktopFeatures { repoOpened = true } }
                }
            }
        }
        frame()
        check(getString(Res.string.desk_focus_here) in labels() && getString(Res.string.computer_editor_title) in labels())
        check(getString(Res.string.desktop_features_items) in labels())
        snapshot("desktop-features")
        click(getString(Res.string.desktop_repo))
        check(repoOpened)
        val voucher = ShopItem.builder {
            setId(97); setName(sample("Steam 游戏券", "Steam game voucher")); setPrice(100); setOwnNumber(3); setStockNumber(-1)
            setDesc(sample("玩 30 分钟游戏，到点提醒我休息。", "Play for 30 minutes, then take a break."))
            System.getenv("LIFEUP_DESKTOP_TEST_ICON")?.let { setIconUri(it) }
        }.copy(effects = emptyList())
        val sampleActions = listOf(
            ComputerAction(ComputerKind.APP, when {
                System.getProperty("os.name").startsWith("Windows") -> "C:\\Program Files\\Steam\\Steam.exe"
                System.getProperty("os.name").startsWith("Mac") -> "/Applications/Steam.app"
                else -> "/usr/bin/steam"
            }),
            ComputerAction(ComputerKind.COUNTDOWN, "30")
        )
        val profile = "169bc911-452a-463c-9e01-421c62bad610"
        val sample = TradeSnapshot(ShopSession(1, profile), ItemIdentity(profile, 97L, 123), sampleActions)
        var darkEffects by mutableStateOf(false)
        var editingActions by mutableStateOf(false)
        var tried: ComputerAction? = null
        var used = 0
        val form = ItemForm(ItemDraft(id = voucher.id, name = voucher.name, price = "100"),
            sample.session, sample.key, sample.actions)
        scene.setContent {
            AppTheme(useDarkTheme = darkEffects, style = ThemeStyle.MODERN) {
                Panel(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
                    if (editingActions) {
                        ItemEditorContent(form, emptyList(), emptySet(), false, cancel = { editingActions = false },
                            onTest = { tried = it }, submit = { _, _ -> error("An unchanged draft must not save") }
                        ) { _, _, _, _ -> }
                    } else Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TradeEditor(ShopDialog.Trade(voucher, false), false, {},
                            effects = { preview, _ -> check(preview.effects.isNullOrEmpty()) },
                            computer = { TradeEffects(sample, false) }
                        ) { used = it }
                    }
                }
            }
        }
        frame()
        check(voucher.name in labels() && labels().any { it.contains("30") })
        if (voucher.icon.isNotBlank()) {
            // Load the optional fixture through the production image loader before capture.
            withContext(Dispatchers.IO) { net.lifeupapp.app.ui.view.loadImageBitmap(voucher.icon) }
            frame()
        }
        snapshot("steam-use")
        check(getString(Res.string.computer_editor_add) !in labels() && getString(Res.string.computer_editor_test) !in labels())
        editingActions = true
        frame()
        click(getString(Res.string.computer_editor_title))
        check(used == 0)
        snapshot("steam-editor")
        darkEffects = true
        frame()
        snapshot("steam-editor-dark")
        click(getString(Res.string.computer_editor_test))
        check(tried == sampleActions.first() && used == 0)
        click(getString(Res.string.cancel))
        check(form.actions == sampleActions && !editingActions && used == 0)
        frame()
        snapshot("steam-use-dark")
        click(getString(Res.string.btn_use))
        check(used == 1)
        for (status in ConnectionStatus.entries) {
            val dark = status in setOf(ConnectionStatus.ONLINE, ConnectionStatus.BUSY)
            scene.setContent {
                AppTheme(useDarkTheme = dark, style = if (dark) ThemeStyle.JOURNAL else ThemeStyle.MODERN) {
                    Panel(Modifier.fillMaxSize()) {
                        Box(Modifier.padding(16.dp)) {
                            AppCard(Modifier.width(320.dp), contentPadding = PaddingValues(0.dp)) {
                                val address = if (status == ConnectionStatus.ONLINE)
                                    org.jetbrains.compose.resources.stringResource(Res.string.desk_connected, "192.0.2.1", "13276")
                                else null
                                PairingIntro(status, address, if (address == null) ({}) else null,
                                    Modifier.fillMaxWidth().background(MaterialTheme.colors.primary.copy(alpha = .07f)))
                            }
                        }
                    }
                }
            }
            frame()
            check("Content Provider" in labels() && "HTTP" in labels())
            check(getString(status.provider.label) in labels() && getString(status.http.label) in labels())
            status.advice?.let { check(getString(it) in labels()) }
            if (status == ConnectionStatus.ONLINE) check(getString(Res.string.desk_focus_without_phone) !in labels())
            snapshot("connection-${status.name.lowercase()}")
        }
        val journal = Feelings(15, sample("今天没看配速，沿着河一直跑到了桥下。\n\n回程放慢脚步，才发现路边的桂花开了。",
            "I left my watch at home and ran all the way to the bridge.\n\nWalking back, I noticed the first blossoms along the river."), true,
            sample("傍晚的河堤", "An evening by the river"), 1790935200000L, emptyList(), 2)
        var edited = false
        var shared = false
        var selectedFeeling: Feelings? = null
        scene.setContent {
            AppTheme(useDarkTheme = false, style = ThemeStyle.JOURNAL) {
                net.lifeupapp.app.ui.page.feelings.FeelingsContent(
                    items = listOf(journal), onItemClicked = { selectedFeeling = it },
                    onEditClicked = { edited = true }, onFavoriteClicked = { error("Unexpected favorite write") },
                    onDeleteClicked = { error("Unexpected deletion") }, onExportClicked = {},
                    onRefreshClick = {}, onAttachmentClicked = {}, onAddClicked = {},
                    pageState = net.lifeupapp.app.ui.view.PageState.Content,
                )
            }
        }
        frame()
        click(journal.title)
        check(selectedFeeling == journal && !edited)
        scene.setContent {
            AppTheme(useDarkTheme = false, style = ThemeStyle.JOURNAL) {
                Panel(Modifier.height(460.dp)) { net.lifeupapp.app.ui.page.feelings.FeelingDetail(journal, { edited = true }, {}, { shared = true }) }
            }
        }
        frame()
        check(journal.content in labels() && getString(Res.string.feeling_detail_copy) in labels())
        val favorite = getString(Res.string.utilityui_fav)
        check(nodes().none { it.config.contains(SemanticsActions.OnClick) &&
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(favorite) == true })
        snapshot("feeling")
        click(getString(Res.string.desk_editing))
        click(getString(Res.string.feeling_detail_share))
        check(edited && shared)
        scene.setContent {
            AppTheme(useDarkTheme = false, style = ThemeStyle.JOURNAL) {
                Panel(Modifier.height(590.dp)) { net.lifeupapp.app.ui.page.feelings.FeelingSharePreview(journal, false) {} }
            }
        }
        kotlinx.coroutines.withTimeout(15000L) {
            do { frame() } while (nodes().none {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(journal.title) == true
            })
        }
        snapshot("feeling-share")
    }

    suspend fun checkRecordRows() {
        val first = Task.builder { setId(12); setStatus(1); setName(sample("午间散步", "Lunchtime walk")) }
        val second = first.copy(id = 13L, status = 2, name = sample("阅读二十页", "Read twenty pages"))
        val actions = mutableListOf<HistoryCommand>()
        val start = 1_798_848_000_000L
        val directory = java.nio.file.Files.createTempDirectory("desktop-row-check")
        try {
            val file = FocusFile(directory.resolve("focus.json"))
            val local = LocalFocusRecord(start, start + 1500000, 1500000)
            file.write(FocusJournal(entries = listOf(FocusEntry(local), FocusEntry(local.copy(endTime = start + 20000, duration = 20000)))))
            val store = DesktopFocusStore(this, { null }, file)
            kotlinx.coroutines.withTimeout(6000) { while (store.journal == null) delay(10) }
            for (theme in listOf("light", "dark", "narrow")) {
                val dark = theme != "light"
                val narrow = theme == "narrow"
                scene.setContent {
                    AppTheme(useDarkTheme = dark) {
                        val width = if (narrow) 372.dp else 600.dp
                        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                            androidx.compose.ui.unit.Density(1f, if (narrow) 1.2f else 1f)) {
                            Column(Modifier.width(width).fillMaxHeight().background(LocalAppPalette.current.desk).padding(12.dp)) {
                                listOf(first, second).forEachIndexed { i, task ->
                                    AppCard(group = CardGroup(i == 0, i == 1, 66.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                                        HistoryRow(task, if (i == 0) "12:30" else "10:00", false, null, "") { actions += it }
                                    }
                                }
                                listOf(1.0, 2.5, 12.0, 0.0).forEachIndexed { i, reward ->
                                    Spacer(Modifier.height(10.dp))
                                    val duration = (i + 1) * 1500000L
                                    RecordCard(PomodoroRecord(i + 1L, start, start + duration, duration, reward),
                                        null, true, {}, {})
                                }
                            }
                        }
                    }
                }
                frame()
                snapshot("row-rewards-$theme")
                check(listOf("+1", "+2.5", "+12").all { it in visibleLabels() })
                check("+0" !in visibleLabels())
                check(getString(Res.string.tmx_paid, "2.5") in descriptions())
                check(getString(Res.string.history_undo) in descriptions())
                check(getString(Res.string.taskx_complete) in descriptions())
                actions.clear()
                click(getString(Res.string.history_undo))
                click(getString(Res.string.taskx_complete))
                check(actions == listOf(HistoryCommand.UNDO, HistoryCommand.COMPLETE))
                if (narrow) continue
                scene.setContent {
                    AppTheme(useDarkTheme = dark) {
                        Column(Modifier.fillMaxSize().background(LocalAppPalette.current.desk)) {
                            DesktopFocus(store, emptyList(), false, false, true) {}
                        }
                    }
                }
                frame()
                snapshot("row-local-$theme")
                check(getString(Res.string.desk_focus_short) in labels())
                check(getString(Res.string.desk_focus_stored) !in labels())
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    suspend fun checkTaskAndAchievementDetails() {
        val skill = Skill.builder {
            setId(72); setType(1); setName(sample("力量", "Strength")); setLevel(6); setExp(940)
            setCurrentLevelExp(140); setUntilNextLevelExp(60); setDesc("每一次锻炼都会带来成长。")
        }
        val attributes = SkillDirectory(this, { listOf(skill, skill.copy(id = 84, name = sample("耐力", "Endurance"), type = 4)) })
        attributes.request().await().getOrThrow()
        val rewards = RewardCatalog(this, directory = attributes)
        val task = Task.builder {
            setId(5); setName(sample("沿河慢跑", "Riverside run")); setNotes(sample("热身后，按舒服的节奏跑 3 公里。", "Warm up, then run an easy 3 km."))
            setExp(24); setCoin(12); setSkillIds(listOf(72, 84))
        }.copy(isFrozen = false, subTasks = listOf(SubTask(7, 1, sample("热身五分钟", "Warm up for five minutes"), 0, exp = 0)))
        val example = task.copy(name = "做运动", notes = "", skillIds = listOf(72), exp = 200, coin = 5L, subTasks = emptyList())
        renderHome(rewards, listOf(
            example.copy(name = sample("写完报告", "Finish the report"),
                notes = sample("整理访谈记录，补上最后一张图表。", "Review interviews and add the final chart."),
                skillIds = emptyList(), coin = 45, exp = 25),
            example.copy(name = sample("喝水", "Drink water"), countProgress = TaskCountProgress(5, 8), coin = 8, exp = 12),
            task,
            example.copy(name = sample("午间拉伸", "Lunchtime stretch"), exp = 10),
            example.copy(name = sample("读一章小说", "Read a chapter"), skillIds = emptyList(), exp = 15, coin = 10),
            example.copy(name = sample("整理旅行照片", "Sort trip photos"), skillIds = emptyList(), exp = 10, coin = 15),
            example.copy(name = sample("睡前写日记", "Write in my journal"), skillIds = emptyList(), exp = 12, coin = 6)
        ), zh)
        for (legacy in listOf(true, false)) {
            val shown = if (legacy) example.copy(skillIds = emptyList()) else example
            scene.setContent {
                AppTheme(useDarkTheme = false, style = ThemeStyle.MODERN) {
                    Panel(Modifier.fillMaxSize()) {
                        Column(Modifier.padding(16.dp)) {
                            AppCard { QuestRow(TodoItem(5, shown.name, shown, detailed = shown), 0, true, false,
                                rewards, 240.dp, false, {}, {}) }
                        }
                    }
                }
            }
            frame()
            val hasStrength = roots.flatMap { it.semanticsOwner.unmergedRootSemanticsNode.descendants() }.any { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { skill.name in it } == true
            }
            check(hasStrength == !legacy)
            snapshot(if (legacy) "skill-before" else "skill-after")
        }
        var phase by mutableStateOf(0)
        val reason = "该事项尚未到开始时间！"
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Panel {
                    TaskViewport(Modifier, phase == 2, feedback = {
                        TaskFeedback(phase == 1, if (phase == 2) Res.string.taskx_saved else null,
                            when (phase) {
                                3 -> PhoneRejection(reason)
                                4 -> java.io.IOException("timeout")
                                else -> null
                            }, true) { phase = 0 }
                    }) {
                        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Spacer(Modifier.height(48.dp))
                            AppCard { QuestRow(TodoItem(5, task.name, task, detailed = task), 0, true, phase == 1,
                                rewards, 240.dp, false, {}, {}) }
                        }
                    }
                }
            }
        }
        frame()
        val originalRow = labelBounds(task.name)
        for (step in 1..4) {
            phase = step
            frame()
            check(labelBounds(task.name) == originalRow)
            if (step == 3) {
                check(reason in visibleLabels() && getString(Res.string.taskx_failed) !in visibleLabels())
                snapshot("notice")
            }
            if (step == 4) check(getString(Res.string.taskx_failed) in visibleLabels())
        }
        click(getString(Res.string.desk_ui_dismiss))
        check(phase == 0 && labelBounds(task.name) == originalRow)
        val daily = TaskCategory.builder { setId(105); setType(10); setName("今日计划") }
        val regular = TaskCategory.builder { setId(0); setName("运动") }
        val smart = listOf(daily.copy(id = -1, type = 0, name = "所有委托"), daily, daily.copy(id = 109, type = 20, name = "进行中"))
        check(taskViews(smart) == listOf(TaskView.ALL, TaskView.DAY))
        check(TaskView.DAY.source(smart) == daily && !daily.canHoldTasks() && regular.canHoldTasks())
        check(taskViews(listOf(daily.copy(status = 1))) == listOf(TaskView.ALL))
        val lists = TaskStore.TaskState(categories = listOf(regular), smartCategories = smart,
            archivedCategories = listOf(regular.copy(id = 8, status = 1, name = "去年计划")))
        var changed: Pair<Long?, Boolean?>? = null
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Panel { TaskListManager(lists, action, {}) { _, id, hidden, _, done -> changed = id to hidden; done() } }
            }
        }
        frame()
        check(smart.all { it.name in visibleLabels() })
        snapshot("lists")
        click(getString(Res.string.category_unarchive))
        check(changed == (8L to false))
        click(getString(Res.string.category_add))
        input("学习")
        click(getString(Res.string.task_save))
        check(changed == (null to null))
        scene.setContent {
            AppTheme(ThemeStyle.JOURNAL, useDarkTheme = false) {
                Panel(Modifier.fillMaxSize()) {
                    Box(Modifier.padding(20.dp)) { TaskDetailsBody(task, rewards, regular.name, action) }
                }
            }
        }
        frame()
        check(getString(Res.string.task_freeze) in visibleLabels() && getString(Res.string.task_add_subtask) !in visibleLabels())
        snapshot("task")
        var taskType by mutableStateOf(2)
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Panel { TaskDetailsBody(task.copy(taskType = taskType), rewards, regular.name, action) }
            }
        }
        frame()
        check(getString(Res.string.taskx_complete) !in visibleLabels() && getString(Res.string.taskx_penalty) in visibleLabels())
        taskType = 4
        frame()
        check(getString(Res.string.taskx_complete) !in visibleLabels() && getString(Res.string.task_timed_phone) in visibleLabels())
        var stale by mutableStateOf(true)
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Panel(Modifier.fillMaxSize()) {
                    Box(Modifier.padding(20.dp)) { EditSubtasks(task, action, rewards, {}, stale) }
                }
            }
        }
        frame()
        val addChild = getString(Res.string.task_add_subtask)
        fun addDisabled() = nodes().single { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == addChild } == true
        }.config.contains(SemanticsProperties.Disabled)
        check(addDisabled())
        stale = false
        frame()
        check(!addDisabled())
        snapshot("children")
        val art = ImageBitmap(240, 120)
        val coverPaint = Paint()
        coverPaint.color = Color(0xFF288D84)
        Canvas(art).drawRect(0f, 0f, 240f, 120f, coverPaint)
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Panel(Modifier.fillMaxSize()) {
                    Box(Modifier.padding(20.dp)) {
                        net.lifeupapp.app.ui.page.item.FittedArtwork("Wide cover", art, 180.dp)
                    }
                }
            }
        }
        frame()
        val artPixels = surface.makeImageSnapshot().use { image ->
            org.jetbrains.skia.Bitmap.makeFromImage(image)
        }
        artPixels.use {
            check(it.getColor(20, 20) == it.getColor(0, 0))
            check(it.getColor(110, 20) == it.getColor(110, 109) && it.getColor(110, 20) != it.getColor(0, 0))
            check(it.getColor(110, 110) == it.getColor(0, 0))
        }
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Panel { TaskEditor(task.draft(), listOf(regular), action, taskId = 5, editingTask = task,
                    catalog = rewards, cancel = {}) {} }
            }
        }
        frame()
        check(getString(Res.string.template_browse) in visibleLabels() && getString(Res.string.template_save_draft) in visibleLabels())
        snapshot("editor")
        var skillEdited = false
        scene.setContent {
            AppTheme(useDarkTheme = true) {
                Panel(Modifier.fillMaxSize()) { Box(Modifier.padding(20.dp)) { SkillDetail(skill, emptyList()) { skillEdited = true } } }
            }
        }
        frame()
        check(listOf("140 / 200", "60", "940").all { it in visibleLabels() })
        snapshot("skill")
        click(getString(Res.string.growthx_edit))
        check(skillEdited)
        val badge = Achievement.builder {
            setId(8); setName("清晨的第一步"); setDesc("在日出之前完成第一次晨跑。"); setExp(30); setCoin(20)
        }.copy(skills = listOf(72))
        var claimed = false
        var marked = false
        scene.setContent {
            AppTheme(useDarkTheme = false) {
                Panel(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppCard { AchievementRow(badge, rewards, UnlockMode.MANUAL, true, {}, { marked = true }) }
                        AppCard { AchievementRow(badge.copy(name = "跑步习惯", progress = 60), rewards, UnlockMode.AUTOMATIC, true, {}, {}) }
                        AppCard { AchievementRow(badge.copy(name = "初次挑战", status = 1), rewards, UnlockMode.MANUAL, true, { claimed = true }, {}) }
                    }
                }
            }
        }
        frame()
        check(visibleLabels().filter { it.endsWith("%") } == listOf("60%"))
        snapshot("achievements")
        check(getString(Res.string.desk_manual) in descriptions())
        check(getString(Res.string.desk_claim) in descriptions())
        click(getString(Res.string.desk_manual))
        click(getString(Res.string.desk_claim))
        check(marked && claimed)
        scene.setContent {
            AppTheme(ThemeStyle.JOURNAL, useDarkTheme = false) {
                Panel(Modifier.fillMaxSize()) {
                    AchievementDetails(badge, emptyList(), emptyMap(), rewards, {}, {})
                }
            }
        }
        frame()
        check(getString(Res.string.desk_manual) !in visibleLabels() && getString(Res.string.desk_claim) !in visibleLabels())
        check(getString(Res.string.desk_manual) !in descriptions() && getString(Res.string.desk_claim) !in descriptions())
        snapshot("achievement")
    }

    try {
        checkInputsAndRewards()
        checkSchedules()
        checkCategoryModes()
        checkTimerPreview()
        checkQuantity()
        checkShopCards()
        checkExportSettingsAndPreviews()
        checkRecordRows()
        checkTaskAndAchievementDetails()
    } finally {
        host.close()
        surface.close()
    }
}

private fun checkCatalogNavigation() {
    val pages = SidebarPage.groups.flatMap { it.second }
    check(SidebarPage.Templates !in pages)
    val destinations = pages + SidebarPage.Templates
    check(destinations.size == SidebarPage.entries.size && destinations.toSet() == SidebarPage.entries.toSet())
    check(destinations.map { it.screen.route }.distinct().size == destinations.size)
    check(destinations.map { it.key }.distinct().size == destinations.size)
    check(pages.indexOf(SidebarPage.Inventory) == pages.indexOf(SidebarPage.Shop) + 1)
    val shortcuts = DesktopShortcuts()
    var page: SidebarPage? = null
    shortcuts.navigate = { page = it }
    check(!shortcuts.handle(KeyEvent(Key.B, KeyEventType.KeyDown)))
    check(shortcuts.handle(KeyEvent(Key.Nine, KeyEventType.KeyDown, isMetaPressed = true)))
    check(page == SidebarPage.Templates)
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

private suspend fun renderHome(catalog: RewardCatalog, tasks: List<Task>, zh: Boolean) {
    val dir = System.getenv("LIFEUP_DESKTOP_SCREENSHOTS") ?: return
    val size = IntSize(1360, 850)
    val host = TestScene(kotlin.coroutines.coroutineContext, size)
    val scene = host.scene
    val categories = (if (zh) listOf("所有任务", "今天", "本周", "工作", "运动", "读书", "生活")
        else listOf("All tasks", "Today", "This week", "Work", "Exercise", "Books", "Home")).mapIndexed { i, title ->
        TaskCategory.builder { setId(if (i < 3) -i - 1L else i.toLong()); setName(title) }
    }
    val day = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault())
    val rows = tasks.mapIndexed { i, task ->
        val id = i + 1L
        val deadline = day.plusHours(listOf(23L, 23L, 43L, 37L, 46L, 68L, 71L)[i]).toInstant()
        val entry = task.copy(id = id, deadline = deadline.toEpochMilli())
        TodoItem(id, entry.name, entry, detailed = entry)
    }
    try {
        Surface.makeRasterN32Premul(size.width, size.height).use { surface ->
            scene.setContent {
                AppTheme(useDarkTheme = false, style = ThemeStyle.MODERN) {
                    Row(Modifier.fillMaxSize().background(MaterialTheme.colors.background)) {
                        val cover = CoverStyle.ALPINE
                        val accent = MaterialTheme.colors.primary
                        AppSidebar(null, remember { desktopIcon(cover, accent.toArgb()).toComposeImageBitmap() },
                            true, false, net.lifeupapp.app.ui.text.StringText.appName, SidebarPage.Tasks,
                            1280, catalog.skills.values.toList(), true,
                            org.jetbrains.compose.resources.stringResource(ConnectionStatus.ONLINE.title),
                            org.jetbrains.compose.resources.stringResource(Res.string.coins_count, 1280), false, {}, {})
                        TaskContent(Modifier.weight(1f), cover, null, categories, categories.first(), rows,
                            catalog, {}, {}, false, {}, {}, {}, {}, PageState.Content)
                    }
                }
            }
            repeat(4) {
                host.render(surface.canvas.asComposeCanvas())
                delay(40)
            }
            surface.makeImageSnapshot().use { image ->
                checkNotNull(image.encodeToData()).use { java.io.File(dir, "tasks.png").writeBytes(it.bytes) }
            }
        }
    } finally {
        host.close()
    }
}
