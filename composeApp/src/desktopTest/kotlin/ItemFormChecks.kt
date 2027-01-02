@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
package net.lifeupapp.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface as Panel
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntSize
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.page.item.*
import net.lifeupapp.app.ui.theme.AppTheme
import net.lifeupapp.app.ui.theme.ThemeStyle
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.skia.Surface

private val formKey = ItemIdentity("169bc911-452a-463c-9e01-421c62bad610", 97, 123)
private val formSession = ShopSession(1, formKey.profile)
private val reminder = ComputerAction(ComputerKind.COUNTDOWN, "30")
private val voucher = ItemDraft(id = formKey.id, name = "Game voucher")

private suspend fun checkItemCommit() {
    val edit = ItemForm(voucher, formSession, formKey)
    val create = ItemForm(ItemDraft(), formSession)
    check(!edit.copy(key = null).canConfigure && !create.copy(session = ShopSession(1, null)).canConfigure)
    check(!edit.copy(actions = null).canConfigure)
    var writes = 0
    var binds = 0
    suspend fun save(
        form: ItemForm, draft: ItemDraft, reported: Long? = formKey.id,
        actual: ItemDraft = draft.copy(id = formKey.id), verify: () -> Unit = {},
        key: () -> ItemIdentity? = { formKey }, diskFailure: Boolean = false,
    ): StringResource = form.commit(draft, listOf(reminder), verify = { verify() }, write = {
        writes++
        buildMap {
            put("api_result", JsonPrimitive(true))
            if (reported != null) put("item_id", JsonPrimitive(reported))
        }
    }, read = { actual }, identity = { id, name ->
        check(id == formKey.id && name == draft.name)
        key()
    }, bind = { identity, actions ->
        check(identity == formKey && actions == listOf(reminder))
        if (diskFailure) error("Fixture disk unavailable")
        binds++
    })
    check(save(edit, voucher) == Res.string.shopx_saved && writes == 0 && binds == 1)
    val renamed = voucher.copy(name = "Break voucher")
    check(save(edit, renamed) == Res.string.shopx_saved && writes == 1 && binds == 2)
    val added = voucher.copy(id = null)
    check(save(create, added) == Res.string.shopx_saved && writes == 2 && binds == 3)
    check(runCatching { save(create, added, verify = { throw StaleShopItem() }) }.exceptionOrNull() is StaleShopItem)
    check(writes == 2)
    check(save(create, added, reported = null) == Res.string.item_desktop_unconfirmed)
    check(save(create, added, actual = voucher.copy(id = 10)) == Res.string.item_desktop_unconfirmed)
    check(save(edit, renamed, actual = voucher) == Res.string.item_desktop_unconfirmed)
    check(save(edit, renamed, key = { formKey.copy(createdAt = 456) }) == Res.string.item_desktop_unconfirmed)
    check(save(create, added, key = { formKey.copy(profile = "other") }) == Res.string.item_desktop_unconfirmed)
    var checks = 0
    check(save(create, added, key = { if (++checks == 1) formKey else null }) == Res.string.item_desktop_not_saved)
    check(save(create, added, diskFailure = true) == Res.string.item_desktop_not_saved)
    check(writes == 9 && binds == 3)
    suspend fun rejected(code: String) = create.commit(added, listOf(reminder), verify = {},
        write = { mapOf("api_result" to JsonPrimitive(false), "error_code" to JsonPrimitive(code)) },
        read = { error("Unexpected read") }, identity = { _, _ -> error("Unexpected lookup") },
        bind = { _, _ -> error("Rejected item must not be bound") })
    check(rejected("internal_error") == Res.string.item_desktop_unconfirmed)
    check(rejected("unknown") == Res.string.item_desktop_unconfirmed)
    check(runCatching { rejected("missing_required_parameter") }.exceptionOrNull() is IllegalArgumentException)
    val unlisted = voucher.copy(unlisted = true)
    val archived = ItemForm(unlisted, formSession)
    val edited = unlisted.copy(name = "Archived voucher")
    var identityLookups = 0
    for (source in listOf(edit, archived)) {
        val result = source.commit(edited, emptyList(), verify = {},
            write = { mapOf("api_result" to JsonPrimitive(true)) }, read = { edited },
            identity = { _, _ -> identityLookups++; null }, bind = { _, _ -> error("No binding") })
        check(result == Res.string.shopx_saved && identityLookups == 0)
    }
    check(runCatching { save(create, added.copy(unlisted = true)) }.exceptionOrNull() is IllegalArgumentException)
    check(writes == 9 && binds == 3)
    val withActions = edit.copy(actions = listOf(reminder))
    var removed = false
    suspend fun clear(current: ItemIdentity) = withActions.commit(voucher, emptyList(), verify = {},
        write = { error("Local removal must not submit a phone mutation") }, read = { error("No phone readback") },
        identity = { _, _ -> current }, bind = { key, actions -> removed = key == formKey && actions.isEmpty() })
    check(runCatching { clear(formKey.copy(createdAt = 456)) }.exceptionOrNull() is StaleShopItem && !removed)
    check(clear(formKey) == Res.string.shopx_saved && removed)
}

internal suspend fun itemFormChecks() = withContext(Dispatchers.Main) {
    checkItemCommit()
    val surface = Surface.makeRasterN32Premul(600, 670)
    val host = TestScene(coroutineContext, IntSize(600, 670))
    val scene = host.scene
    val roots = host.roots
    suspend fun frame() {
        repeat(4) {
            host.render(surface.canvas.asComposeCanvas())
            delay(20)
        }
    }
    fun SemanticsNode.walk(): List<SemanticsNode> = listOf(this) + children.flatMap { it.walk() }
    fun nodes() = roots.flatMap { it.semanticsOwner.rootSemanticsNode.walk() }
    suspend fun click(resource: StringResource) {
        val label = getString(resource)
        val node = nodes().firstOrNull { node -> node.config.contains(SemanticsActions.OnClick) &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true }
        checkNotNull(node) { "Missing item form action: $label" }
        check(node.config[SemanticsActions.OnClick].action?.invoke() == true)
        frame()
    }
    suspend fun input(value: String) {
        val node = nodes().first { it.config.contains(SemanticsActions.SetText) }
        check(node.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(value)) == true)
        frame()
    }
    fun capture(name: String) {
        val dir = System.getenv("LIFEUP_DESKTOP_SCREENSHOTS") ?: return
        surface.makeImageSnapshot().use { image ->
            checkNotNull(image.encodeToData()).use { data -> File(dir, "$name.png").writeBytes(data.bytes) }
        }
    }
    var saved: Pair<ItemDraft, List<ComputerAction>>? = null
    var tested: ComputerAction? = null
    var cancelled = false
    suspend fun show(form: ItemForm, dark: Boolean) {
        scene.setContent {
            AppTheme(useDarkTheme = dark, style = if (dark) ThemeStyle.MODERN else ThemeStyle.JOURNAL) {
                Panel(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
                    ItemEditorContent(form, emptyList(), emptySet(), false, cancel = { cancelled = true },
                        onTest = { tested = it }, submit = { draft, actions -> saved = draft to actions }) { _, _, _, _ -> }
                }
            }
        }
        frame()
    }
    try {
        val legacySession = ShopSession(1, null)
        val setup = getString(Res.string.item_desktop_setup)
        fun visible(label: String) = nodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
        }
        val title = getString(Res.string.computer_editor_title)
        scene.setContent {
            AppTheme {
                TradeEffects(TradeSnapshot(legacySession, null, emptyList()), false)
                TradeEffects(TradeSnapshot(formSession, formKey, listOf(reminder)), true)
            }
        }
        frame()
        check(!visible(setup) && !visible(title))
        show(ItemForm(voucher, legacySession), false)
        check(!visible(setup))
        click(Res.string.computer_editor_title)
        check(visible(setup) && !visible(getString(Res.string.computer_editor_add)))
        capture("item-legacy")
        show(ItemForm(ItemDraft(), formSession), false)
        input(voucher.name)
        click(Res.string.computer_editor_title)
        click(Res.string.computer_editor_add)
        click(Res.string.computer_editor_countdown)
        input(reminder.target)
        click(Res.string.shopx_basic)
        click(Res.string.computer_editor_title)
        capture("item-create-desktop")
        click(Res.string.computer_editor_test)
        check(tested == reminder && saved == null)
        click(Res.string.cancel)
        check(cancelled && saved == null)
        val edit = ItemForm(voucher, formSession, formKey, listOf(reminder))
        show(edit, true)
        click(Res.string.computer_editor_title)
        input("45")
        capture("item-edit-desktop-dark")
        click(Res.string.item_save)
        check(saved == (voucher to listOf(reminder.copy(target = "45"))))
        check(edit.actions == listOf(reminder))
    } finally {
        host.close()
        surface.close()
    }
}
