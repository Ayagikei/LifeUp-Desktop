@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package net.lifeupapp.app.ui.component

import SkillIcon
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.theme.*
import net.lifeupapp.app.ui.view.AsyncImage
import net.lifeupapp.app.ui.view.loadImageBitmap
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun RewardPill(
    text: String, tone: Color, modifier: Modifier = Modifier, icon: (@Composable RowScope.() -> Unit)? = null
) = NamedPill(null, text, tone, modifier, icon)

@Composable
private fun NamedPill(
    name: String?, value: String, tone: Color, modifier: Modifier = Modifier,
    icon: (@Composable RowScope.() -> Unit)? = null
) {
    val palette = LocalAppPalette.current
    val background = lerp(palette.page, tone, if (palette.isLight) .105f else .18f)
    val ink = remember(tone, background, palette.ink) { legible(tone, background, palette.ink) }
    var truncated by remember(name, value) { mutableStateOf(false) }
    val body = @Composable {
        Row(
            modifier.background(background, RoundedCornerShape(14.dp)).semantics(mergeDescendants = true) {}
                .padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            CompositionLocalProvider(LocalContentColor provides ink) {
                icon?.invoke(this)
                if (name != null) {
                    Text(name, Modifier.weight(1f, fill = false), color = ink,
                        style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { truncated = it.hasVisualOverflow })
                }
                Text(value, color = ink, style = MaterialTheme.typography.caption, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (name == null) body() else TooltipArea(tooltip = {
        if (truncated) Surface(shape = MaterialTheme.shapes.small, color = palette.ink, contentColor = palette.page) {
            Text(name, Modifier.widthIn(max = 360.dp).padding(10.dp), style = MaterialTheme.typography.body2)
        }
    }, delayMillis = 350) { body() }
}

@Composable
private fun ExperiencePill(reward: Rewards, catalog: RewardCatalog) {
    val palette = LocalAppPalette.current
    val xp = stringResource(Res.string.desk_reward_exp, reward.exp)
    val ids = reward.skillIds.distinct()
    if (ids.isEmpty()) {
        // Legacy tasks may expose XP without attribute ids. Do not imply a specific attribute.
        RewardPill(xp, palette.reward)
        return
    }
    val skills = ids.map { catalog.skillLabels[it] }
    val missing = stringResource(Res.string.desk_reward_unavailable)
    val separator = stringResource(Res.string.desk_reward_separator)
    val names = skills.joinToString(if (separator == ",") ", " else separator) {
        it?.name?.takeIf(String::isNotBlank) ?: missing
    }
    val description = stringResource(
        if (ids.size == 1) Res.string.desk_reward_one else Res.string.desk_reward_each,
        names, reward.exp
    )
    TooltipArea(tooltip = {
        Surface(shape = MaterialTheme.shapes.small, color = palette.ink, contentColor = palette.page) {
            Text(description, Modifier.widthIn(max = 360.dp).padding(10.dp), style = MaterialTheme.typography.body2)
        }
    }, delayMillis = 350) {
        // Reserve the amount first, so adding icons never squeezes out the shared XP value.
        RewardPill(xp, palette.reward, Modifier.clearAndSetSemantics { contentDescription = description }) {
            FlowRow(Modifier.weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                skills.forEachIndexed { index, skill ->
                    key(ids[index], skill?.icon) {
                        val size = Modifier.size(23.dp).clip(CircleShape)
                        if (skill != null && (skill.icon.isNotBlank() || skill.type in 1..6)) {
                            SkillIcon(skill, size)
                        } else {
                            val tone = skill?.color?.takeIf { it != 0 }?.let { Color(it).copy(alpha = 1f) }
                            Glyph(Mark.Stats, modifier = size.padding(1.dp),
                                tint = tone?.let { legible(it, palette.page, palette.ink) } ?: palette.reward)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RewardStrip(reward: Rewards, catalog: RewardCatalog, modifier: Modifier = Modifier) {
    if (reward.empty) return
    val palette = LocalAppPalette.current
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (reward.exp != 0) ExperiencePill(reward, catalog)
        if (reward.coins != 0L || reward.variable != 0L) {
            RewardPill(reward.coinLabel, palette.coin) {
                Image(painterResource(Res.drawable.ic_coin), stringResource(Res.string.coin), Modifier.size(16.dp))
            }
        }
        reward.items.forEach { rewardItem ->
            val item = catalog.items[rewardItem.itemId]
            val label = item?.name?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.desk_reward_item)
            val amount = stringResource(Res.string.desk_reward_x, rewardItem.itemCount)
            NamedPill(label, amount, palette.accentInk) {
                val url = item?.icon.orEmpty()
                key(url) {
                    AsyncImage(condition = url.isNotBlank(), load = { loadImageBitmap(url) },
                        painterFor = { remember(it) { BitmapPainter(it) } },
                        contentDescription = label, modifier = Modifier.size(17.dp).clip(CircleShape).clearAndSetSemantics {},
                        onError = { Glyph(Mark.Gift, modifier = Modifier.size(16.dp)) })
                }
            }
        }
    }
}

@Composable
internal fun RewardRetry(catalog: RewardCatalog) {
    if (catalog.skillError || catalog.itemError) {
        DeskTextButton(catalog::retry) { Text(stringResource(Res.string.taskx_retry_rewards)) }
    }
}
