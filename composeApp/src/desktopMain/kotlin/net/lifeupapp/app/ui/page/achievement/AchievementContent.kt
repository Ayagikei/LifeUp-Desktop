package net.lifeupapp.app.ui.page.achievement

import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.component.DeskIconButton
import androidx.compose.foundation.background
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.Achievement
import net.lifeupapp.app.datasource.data.AchievementCategory
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.ui.component.AppList
import net.lifeupapp.app.ui.component.CategoryMenuTitle
import net.lifeupapp.app.ui.component.CategoryOption
import net.lifeupapp.app.ui.component.PageSearch
import net.lifeupapp.app.ui.component.MetaChip
import net.lifeupapp.app.ui.component.RewardStrip
import net.lifeupapp.app.ui.component.RewardCatalog
import net.lifeupapp.app.ui.component.rewards
import net.lifeupapp.app.ui.component.PageScaffold
import net.lifeupapp.app.ui.text.Localization.dateTimeFormatter
import net.lifeupapp.app.ui.text.StringText
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.cardBorder
import net.lifeupapp.app.ui.theme.success
import net.lifeupapp.app.ui.theme.unimportantText
import net.lifeupapp.app.ui.view.AsyncImage
import net.lifeupapp.app.ui.view.PageState
import net.lifeupapp.app.ui.view.loadImageBitmap
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AchievementContent(
    catalog: RewardCatalog,
    modifier: Modifier = Modifier,
    categoryExpanded: Boolean,
    items: List<Achievement>,
    categories: List<AchievementCategory>,
    selectedCategory: AchievementCategory?,
    onItemClicked: (id: Long) -> Unit,
    onCategoryClicked: (Long) -> Unit,
    onCategoryExpended: () -> Unit,
    onCategoryDismissed: () -> Unit,
    onRefreshClick: () -> Unit,
    onAddClicked: () -> Unit,
    onAddCategoryClicked: () -> Unit,
    pageState: PageState
) {
    var searchQuery by remember { mutableStateOf("") }
    val visible = remember(items, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) items else items.filter { it.name.contains(q, ignoreCase = true) || it.desc.contains(q, ignoreCase = true) }
    }
    PageScaffold(
        modifier = modifier,
        title = {
            CategoryMenuTitle(
                selectedId = selectedCategory?.id,
                label = selectedCategory?.name ?: StringText.module_achievements,
                expanded = categoryExpanded,
                options = categories.mapNotNull { c -> c.id?.let { CategoryOption(it, c.name) } },
                onExpand = onCategoryExpended,
                onDismiss = onCategoryDismissed,
                onSelect = onCategoryClicked
            )
        },
        actions = {
            DeskButton(onAddClicked, enabled = selectedCategory?.type == AchievementCategory.AchievementType.USER.type) {
                Icon(Icons.Default.Add, null, Modifier.size(AppDimens.iconSm))
                Spacer(Modifier.width(AppDimens.space4))
                Text(stringResource(Res.string.achievement_add))
            }
            DeskTextButton(onAddCategoryClicked) { Text(stringResource(Res.string.growthx_lists)) }
            DeskIconButton(onRefreshClick) { Icon(Icons.Default.Refresh, stringResource(Res.string.growthx_refresh)) }
        },
        pageState = pageState,
        emptyText = stringResource(Res.string.empty_achievements)
    ) {
        Column {
            PageSearch(searchQuery, { searchQuery = it })
            AppList {
                if (items.any { it.isNormalAchievement() }) item { AchievementSummary(items) }
                if (visible.isEmpty()) item { Text(stringResource(if (items.isEmpty()) Res.string.empty_achievements else Res.string.growthx_no_match)) }
                items(visible) { item ->
                    if (item.isNormalAchievement()) {
                        AppCard(onClick = { item.id?.takeIf { it > 0 }?.let(onItemClicked) }) {
                            AchievementRow(item, catalog)
                        }
                    } else {
                        Text(item.name, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievementSummary(items: List<Achievement>) {
    val achievements = remember(items) { items.filter { it.isNormalAchievement() } }
    val unlocked = achievements.count { it.status == 1 || it.status == 2 }
    val pending = achievements.count { it.status == 1 }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                    Text(stringResource(Res.string.focusui_unlocked), Modifier.weight(1f), style = MaterialTheme.typography.subtitle2)
                    Text("$unlocked / ${achievements.size}", style = MaterialTheme.typography.h6)
                }
                LinearProgressIndicator(unlocked.toFloat() / achievements.size,
                    Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                    backgroundColor = MaterialTheme.colors.cardBorder)
            }
            if (pending > 0) MetaChip(stringResource(Res.string.focusui_pending, pending))
        }
    }
}

@Composable
private fun AchievementRow(item: Achievement, catalog: RewardCatalog) {
    val tone = when (item.status) {
        1 -> LocalAppPalette.current.accentInk
        2 -> MaterialTheme.colors.success
        else -> MaterialTheme.colors.unimportantText
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        key(item.iconUri) {
            AsyncImage(
                condition = item.iconUri.isNotBlank(),
                load = { loadImageBitmap(item.iconUri) },
                painterFor = { remember { BitmapPainter(it) } },
                contentDescription = item.name,
                modifier = Modifier.size(48.dp),
                onError = {
                    val palette = LocalAppPalette.current
                    val symbol = if (item.status == 1) Mark.Gift else Mark.Trophy
                    val color = if (item.status == 2) palette.coin else tone
                    Box(Modifier.size(48.dp).background(color.copy(alpha = .11f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Glyph(symbol, modifier = Modifier.size(25.dp), tint = color)
                    }
                }
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
            Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold)
            if (item.desc.isNotBlank()) {
                Text(item.desc, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
            }
            RewardStrip(item.rewards(), catalog, Modifier.padding(vertical = 3.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                Text(stringResource(when (item.status) {
                    1 -> Res.string.desk_earned
                    2 -> Res.string.desk_claimed
                    else -> Res.string.growthx_locked
                }), style = MaterialTheme.typography.caption, color = tone)
                if (item.unlockedTime != null && item.unlockedTime != 0L) {
                    Text(dateTimeFormatter.format(item.unlockedTime),
                        style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
                }
            }
        }
        Column(Modifier.width(92.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            Text("${item.progress}%", style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold, color = tone)
            LinearProgressIndicator((item.progress / 100f).coerceIn(0f, 1f),
                Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = if (item.status == 2) MaterialTheme.colors.success else LocalAppPalette.current.accentInk,
                backgroundColor = MaterialTheme.colors.cardBorder)
        }
    }
}
