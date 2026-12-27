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
import kotlinx.coroutines.CancellationException
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.ui.component.NamePicker
import net.lifeupapp.app.ui.component.PickerOption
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
    draft: ItemDraft, store: ShopStore, items: List<PickerOption>, update: (List<Effect>) -> Unit,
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
                        DeskOutline({ update(effects.replace(index, null)) }) { Text(stringResource(Res.string.item_enable_use)) }
                    } else {
                        DeskIconButton({ update(effects.replace(index, null)) }) {
                            Glyph(Mark.Close, stringResource(Res.string.shopx_remove))
                        }
                    }
                }
                if (e.type != 1 && e.type != 10) {
                    Spacer(Modifier.height(AppDimens.space16))
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        EffectFields(e, store, items) { update(effects.replace(index, it)) }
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
private fun EffectFields(e: Effect, store: ShopStore, items: List<PickerOption>, change: (Effect) -> Unit) {
    if (e.experience) SkillPicker(e, store, change)
    if (e.stock || e.type == 6) {
        Text(stringResource(if (e.stock) Res.string.shopx_target else Res.string.shopx_output))
        NamePicker(items, e.target, { change(e.copy(target = it)) }, allowClear = false)
    }
    when (e.type) {
        6, 8 -> Field(
            if (e.type == 6) Res.string.shopx_required else Res.string.shopx_seconds,
            e.min, invalid = (e.min.toIntOrNull() ?: 0) <= 0
        ) { change(e.copy(min = it)) }
        7 -> {
            LootFields(e.rewards, items) { change(e.copy(rewards = it)) }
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
            Field(Res.string.shopx_file, e.text, invalid = !e.valid) { change(e.copy(text = it)) }
            Field(Res.string.shopx_display, e.soundName.orEmpty()) { change(e.copy(soundName = it.ifBlank { null })) }
        }
        1, 10 -> Unit
        else -> {
            if (e.signed) Text(stringResource(Res.string.shopx_signed),
                style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
            Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                Field(Res.string.shopx_min, e.min, Modifier.weight(1f), !e.validRange) { change(e.copy(min = it)) }
                Field(Res.string.shopx_max, e.max, Modifier.weight(1f), !e.validRange) { change(e.copy(max = it)) }
            }
            if (!e.validRange) Text(stringResource(Res.string.shopx_bad_range), color = MaterialTheme.colors.error)
            Toggle(Res.string.shopx_require, e.limit == true) { change(e.copy(limit = it)) }
        }
    }
}

@Composable
private fun SkillPicker(effect: Effect, store: ShopStore, change: (Effect) -> Unit) {
    var attempt by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        if (store.skills == null) {
            loading = true
            store.fetchSkills()
            loading = false
        }
    }
    val skills = store.skills.orEmpty()
    Text(stringResource(Res.string.shopx_skills))
    effect.skills.forEachIndexed { index, id ->
        DeskTextButton({ change(effect.copy(skills = effect.skills.replace(index, null))) }) {
            Text(skills.find { it.id == id }?.name ?: stringResource(Res.string.shopx_unknown))
            Spacer(Modifier.width(AppDimens.space8))
            Text(stringResource(Res.string.shopx_remove))
        }
    }
    if (loading) LinearProgressIndicator()
    else if (skills.isEmpty()) {
        DeskTextButton({ attempt++ }) { Text(stringResource(Res.string.shopx_reload_skills)) }
    } else {
        NamePicker(skills.filterNot { it.id in effect.skills }, null, { id ->
            if (id != null) change(effect.copy(skills = effect.skills + id))
        }, allowClear = false)
    }
}

@Composable
private fun LootFields(rewards: List<Reward>, items: List<PickerOption>, update: (List<Reward>) -> Unit) {
    val total = rewards.filterNot { it.fixed }.sumOf { (it.weight.toIntOrNull() ?: 0).toLong() }
    rewards.forEachIndexed { index, reward ->
        fun edit(value: Reward) = update(rewards.replace(index, value))
        Divider(Modifier.padding(vertical = AppDimens.space8))
        NamePicker(items, reward.id, { edit(reward.copy(id = it)) }, allowClear = false)
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
            Field(Res.string.formula_amount, reward.amount, Modifier.weight(1f), (reward.amount.toIntOrNull() ?: 0) <= 0) {
                edit(reward.copy(amount = it))
            }
            if (!reward.fixed) {
                Field(Res.string.loot_probability, reward.weight, Modifier.weight(1f), (reward.weight.toIntOrNull() ?: -1) < 0) {
                    edit(reward.copy(weight = it))
                }
            }
        }
        Toggle(Res.string.shopx_fixed, reward.fixed) { edit(reward.withFixed(it)) }
        if (!reward.fixed && total > 0 && reward.valid) {
            Text(stringResource(Res.string.shopx_weight, reward.weight, total.toString()))
        }
        if (reward.id != null && rewards.count { it.id == reward.id && it.amount.toIntOrNull() == reward.amount.toIntOrNull() } > 1) {
            Text(stringResource(Res.string.shopx_duplicate), color = MaterialTheme.colors.error)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            DeskTextButton({ update(rewards.replace(index, null)) }) {
                Text(stringResource(Res.string.loot_remove), color = MaterialTheme.colors.error)
            }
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
            val name = items.find { it.id == reward.id }?.name ?: stringResource(Res.string.shopx_unknown)
            val kind = if (reward.fixed) stringResource(Res.string.shopx_fixed)
            else stringResource(Res.string.loot_probability) + " " + reward.weight
            Text(stringResource(Res.string.shopx_reward, name, reward.amount, kind))
        }
    }
}
