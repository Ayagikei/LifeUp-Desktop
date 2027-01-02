package net.lifeupapp.app.ui.page.item

import net.lifeupapp.app.ui.component.DeskOutline
import net.lifeupapp.app.ui.component.DeskIconButton
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.component.DeskTextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.unit.dp
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.CancellationException
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.ui.component.DeskField
import net.lifeupapp.app.ui.component.NamePicker
import net.lifeupapp.app.ui.component.PickerOption
import net.lifeupapp.app.ui.component.SkillSelector
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.accentSoft
import net.lifeupapp.app.ui.theme.unimportantText
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal fun effectName(type: Int): StringResource = when (type) {
    1 -> Res.string.item_disable_use
    2 -> Res.string.shopx_gain_coin
    3 -> Res.string.shopx_lose_coin
    4 -> Res.string.shopx_gain_exp
    5 -> Res.string.shopx_lose_exp
    6 -> Res.string.shopx_craft
    7 -> Res.string.loot_title
    8 -> Res.string.shopx_countdown
    9 -> Res.string.shopx_url
    10 -> Res.string.shopx_feeling
    11 -> Res.string.shopx_coins
    12 -> Res.string.shopx_exp
    13 -> Res.string.shopx_gain_stock
    14 -> Res.string.shopx_lose_stock
    15 -> Res.string.shopx_change_stock
    16 -> Res.string.shopx_sound
    else -> Res.string.shopx_unknown
}

private fun <T> List<T>.replace(index: Int, new: T?) = toMutableList().apply {
    if (new == null) removeAt(index) else set(index, new)
}.toList()

@Composable
internal fun EffectsEditor(
    draft: ItemDraft, store: ShopStore, items: List<PickerOption>, originals: List<Effect>,
    remove: (Int) -> Unit, update: (List<Effect>) -> Unit,
) {
    val effects = draft.effects
    if (effects == null) {
        Text(stringResource(Res.string.shopx_keep))
        draft.id?.let { ReadOnlyLoot(store, items, it) }
        return
    }
    var expanded by remember { mutableStateOf(false) }
    val hasSpecial = effects.any { it.type == 6 || it.type == 7 }
    if (effects.isEmpty()) AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            Glyph(Mark.Info, tint = LocalAppPalette.current.accentInk)
            Text(stringResource(Res.string.shopx_plain), color = MaterialTheme.colors.unimportantText)
        }
    }
    effects.forEachIndexed { index, e ->
        key(index, e.type) {
            AppCard(contentPadding = PaddingValues(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EffectSymbol(e.type)
                    Spacer(Modifier.width(AppDimens.space12))
                    Text(stringResource(effectName(e.type)), Modifier.weight(1f), style = MaterialTheme.typography.subtitle1)
                    if (e.type == 1) {
                        DeskOutline({ remove(index) }) { Text(stringResource(Res.string.item_enable_use)) }
                    } else {
                        DeskIconButton({ remove(index) }) {
                            Glyph(Mark.Close, stringResource(Res.string.shopx_remove))
                        }
                    }
                }
                if (e.type != 1 && e.type != 10) {
                    Spacer(Modifier.height(AppDimens.space16))
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        EffectFields(e, store, items, originals.getOrNull(index)?.skills.orEmpty()) {
                            update(effects.replace(index, it))
                        }
                    }
                }
            }
        }
    }
    if (effects.none { it.type == 1 }) {
        Box {
            DeskOutline({ expanded = true }) {
                Glyph(Mark.Plus)
                Text(stringResource(Res.string.shopx_add_effect))
            }
            DropdownMenu(expanded, { expanded = false }) {
                listOf(11, 12, 15, 6, 7, 8, 9, 10, 16, 1).forEach { type ->
                    val available = when (type) {
                        1 -> effects.isEmpty()
                        6, 7 -> !hasSpecial
                        11 -> effects.none { it.coins }
                        10, 16 -> effects.none { it.type == type }
                        else -> true
                    }
                    if (available) DropdownMenuItem({
                        val effect = if (type == 7) Effect(type, rewards = listOf(Reward())) else Effect(type)
                        update(effects + effect)
                        expanded = false
                    }) {
                        EffectSymbol(type)
                        Spacer(Modifier.width(AppDimens.space8))
                        Text(stringResource(effectName(type)))
                    }
                }
            }
        }
    }
}

@Composable
internal fun EffectSymbol(type: Int) {
    val mark = when (type) {
        2, 3, 11 -> Mark.Wallet
        4, 5, 12 -> Mark.Stats
        6 -> Mark.Craft
        7 -> Mark.Gift
        8 -> Mark.Focus
        10 -> Mark.Journal
        13, 14, 15 -> Mark.Store
        else -> null
    }
    Box(Modifier.size(34.dp).background(MaterialTheme.colors.accentSoft, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center) {
        val tint = LocalAppPalette.current.accentInk
        if (mark != null) Glyph(mark, tint = tint)
        else Icon(when (type) {
            1 -> Icons.Default.Lock
            9 -> Icons.Default.Share
            16 -> Icons.Default.PlayArrow
            else -> Icons.Default.Star
        }, null, Modifier.size(18.dp), tint)
    }
}

@Composable
private fun EffectFields(
    e: Effect, store: ShopStore, items: List<PickerOption>, originalSkills: List<Long>, change: (Effect) -> Unit,
) {
    if (e.experience) SkillPicker(e, store, originalSkills, change)
    if (e.stock || e.type == 6) {
        Text(stringResource(if (e.stock) Res.string.shopx_target else Res.string.shopx_output))
        EffectItemPicker(store, items, e.target) { change(e.copy(target = it)) }
    }
    when (e.type) {
        6, 8 -> EffectNumber(
            if (e.type == 6) Res.string.shopx_required else Res.string.shopx_seconds,
            e.min, invalid = (e.min.toIntOrNull() ?: 0) <= 0
        ) { change(e.copy(min = it)) }
        7 -> {
            LootFields(e.rewards, items, store) { change(e.copy(rewards = it)) }
            if (!e.validWeights) Text(stringResource(Res.string.shopx_weights), color = MaterialTheme.colors.error)
        }
        9 -> {
            Field(Res.string.shopx_link, e.text, invalid = !e.valid) { change(e.copy(text = it)) }
            Toggle(Res.string.shopx_web, e.webView) { change(e.copy(webView = it)) }
        }
        16 -> {
            val sounds = remember(store.items) {
                store.items.flatMap { item ->
                    item.effects?.let { readEffects(kotlinx.serialization.json.JsonArray(it)) }.orEmpty()
                }.filter { it.type == 16 }.distinctBy { it.text }
            }
            if (sounds.isNotEmpty()) {
                NamePicker(
                    sounds.mapIndexed { index, sound -> PickerOption(index.toLong(), sound.soundName ?: sound.text) },
                    sounds.indexOfFirst { it.text == e.text }.takeIf { it >= 0 }?.toLong(),
                    { id -> id?.let { change(sounds[it.toInt()]) } }, allowClear = false
                )
            }
            if ("item.upload_media" in store.capabilities) {
                MarketFilePicker(e.soundFile, sound = true) { file ->
                    change(e.copy(text = file?.name.orEmpty(), soundFile = file))
                }
            }
            if (e.soundFile == null) Field(Res.string.shopx_file, e.text, invalid = !e.valid) {
                change(e.copy(text = it))
            }
            Field(Res.string.shopx_display, e.soundName.orEmpty()) { change(e.copy(soundName = it.ifBlank { null })) }
        }
        1, 10 -> Unit
        else -> {
            if (e.signed) Text(stringResource(Res.string.shopx_signed),
                style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                Field(Res.string.shopx_min, e.min, Modifier.weight(1f), !e.validRange) { change(e.copy(min = it)) }
                Field(Res.string.shopx_max, e.max, Modifier.weight(1f), !e.validRange) { change(e.copy(max = it)) }
            }
            if (!e.validRange) Text(stringResource(Res.string.shopx_bad_range), color = MaterialTheme.colors.error)
            Toggle(Res.string.shopx_require, e.limit == true) { change(e.copy(limit = it)) }
        }
    }
}

// Toggling a skill off and on must restore the phone's order, including repeated IDs.
internal fun Effect.withSelectedSkills(selected: Set<Long>, original: List<Long> = skills) =
    copy(skills = original.filter { it in selected } + (selected - original.toSet()))

@Composable
private fun SkillPicker(effect: Effect, store: ShopStore, original: List<Long>, change: (Effect) -> Unit) {
    val directory = store.skillDirectory
    var attempt by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(directory, attempt) {
        loading = true
        try {
            directory.request(refresh = attempt > 0).join()
        } finally {
            loading = false
        }
    }
    val skills = directory.byId.values.filter { (it.id ?: 0) > 0 }
    Text(stringResource(Res.string.shopx_skills))
    SkillSelector(skills, effect.skills.toSet(), original.toSet()) { change(effect.withSelectedSkills(it, original)) }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    else if (directory.failed || skills.isEmpty()) {
        DeskTextButton({ attempt++ }) { Text(stringResource(Res.string.shopx_reload_skills)) }
    }
}

@Composable
internal fun effectItemName(store: ShopStore, id: Long?): String {
    if (id == null) return stringResource(Res.string.shopx_unknown)
    return store.itemsById[id]?.name?.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.desk_picker_unknown_item, id.toString())
}

@Composable
internal fun EffectItemArt(store: ShopStore, id: Long?) {
    val item = store.itemsById[id]
    MerchandiseArt(item?.name.orEmpty(), item?.icon.orEmpty(), 26.dp, Modifier.size(26.dp).clearAndSetSemantics {})
}

@Composable
private fun EffectItemPicker(
    store: ShopStore, items: List<PickerOption>, selected: Long?, modifier: Modifier = Modifier, change: (Long?) -> Unit,
) {
    val options = if (selected != null && selected !in store.itemsById) {
        items + PickerOption(selected, effectItemName(store, selected))
    } else items
    NamePicker(options, selected, change, modifier, allowClear = false, leading = { EffectItemArt(store, it) })
}

@Composable
private fun EffectNumber(label: StringResource, text: String, invalid: Boolean, change: (String) -> Unit) {
    val title = stringResource(label)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Text(title, Modifier.weight(1f), color = if (invalid) MaterialTheme.colors.error else LocalAppPalette.current.ink)
        DeskField(text, change, Modifier.width(116.dp).semantics { contentDescription = title },
            textStyle = MaterialTheme.typography.body2.copy(textAlign = TextAlign.Center), isError = invalid, singleLine = true)
    }
}

@Composable
private fun LootFields(
    rewards: List<Reward>, items: List<PickerOption>, store: ShopStore, update: (List<Reward>) -> Unit,
) {
    val total = rewards.filterNot { it.fixed }.sumOf { (it.weight.toIntOrNull() ?: 0).toLong() }
    rewards.forEachIndexed { index, reward ->
        fun edit(value: Reward) = update(rewards.replace(index, value))
        Divider(Modifier.padding(vertical = AppDimens.space8))
        val name = effectItemName(store, reward.id)
        val controls = @Composable {
            val quantity = stringResource(Res.string.desk_picker_quantity, name)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("×", Modifier.clearAndSetSemantics {}, color = LocalAppPalette.current.muted)
                DeskField(reward.amount, { edit(reward.copy(amount = it)) },
                    Modifier.width(88.dp).semantics { contentDescription = quantity },
                    textStyle = MaterialTheme.typography.body2.copy(textAlign = TextAlign.Center),
                    isError = (reward.amount.toIntOrNull() ?: 0) <= 0, singleLine = true)
                DeskIconButton({ update(rewards.replace(index, null)) }, Modifier.height(AppDimens.controlHeight)) {
                    Glyph(Mark.Close, stringResource(Res.string.desk_reward_remove, name))
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth < 350.dp * LocalDensity.current.fontScale
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EffectItemPicker(store, items, reward.id, Modifier.weight(1f)) { edit(reward.copy(id = it)) }
                    if (!narrow) controls()
                }
                if (narrow) controls()
            }
        }
        Toggle(Res.string.shopx_fixed, reward.fixed) { edit(reward.withFixed(it)) }
        if (!reward.fixed) {
            EffectNumber(Res.string.loot_probability, reward.weight, (reward.weight.toIntOrNull() ?: -1) < 0) {
                edit(reward.copy(weight = it))
            }
        }
        if (!reward.fixed && total > 0 && reward.valid) {
            Text(stringResource(Res.string.shopx_weight, reward.weight, total.toString()))
        }
        if (reward.id != null && rewards.count { it.id == reward.id && it.amount.toIntOrNull() == reward.amount.toIntOrNull() } > 1) {
            Text(stringResource(Res.string.shopx_duplicate), color = MaterialTheme.colors.error)
        }
    }
    DeskOutline({ update(rewards + Reward()) }) { Text(stringResource(Res.string.loot_add)) }
}

@Composable
private fun ReadOnlyLoot(store: ShopStore, items: List<PickerOption>, id: Long) {
    var rewards by remember { mutableStateOf<List<Reward>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        try {
            rewards = store.readLoot(id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    if (failed) Text(stringResource(Res.string.shopx_loot_unavailable))
    if (!rewards.isNullOrEmpty()) AppCard {
        Text(stringResource(Res.string.loot_title))
        rewards.orEmpty().forEach { reward ->
            val name = items.find { it.id == reward.id }?.name
                ?: effectItemName(store, reward.id)
            val kind = if (reward.fixed) stringResource(Res.string.shopx_fixed)
            else stringResource(Res.string.loot_probability) + " " + reward.weight
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EffectItemArt(store, reward.id)
                Text(stringResource(Res.string.shopx_reward, name, reward.amount, kind))
            }
        }
    }
}
