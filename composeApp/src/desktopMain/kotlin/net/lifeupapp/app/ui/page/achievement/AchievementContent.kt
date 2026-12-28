package net.lifeupapp.app.ui.page.achievement

import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.component.DeskIconButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.foundation.Image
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
import net.lifeupapp.app.ui.component.RewardStrip
import net.lifeupapp.app.ui.component.RewardRetry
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
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AchievementContent(
    catalog: RewardCatalog,
    claims: AchievementClaims,
    onClaim: () -> Unit,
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
    val hiddenLabel = stringResource(Res.string.ach_hidden)
    val visible = remember(items, searchQuery, catalog.items, catalog.skillLabels, hiddenLabel) {
        val q = searchQuery.trim()
        if (q.isEmpty()) items else items.filter {
            if (it.secretMasked == true) hiddenLabel.contains(q, ignoreCase = true)
            else it.name.contains(q, ignoreCase = true) || it.desc.contains(q, ignoreCase = true) || catalog.matches(it.rewards(), q)
        }
    }
    PageScaffold(
        modifier = modifier,
        title = {
            CategoryMenuTitle(
                selectedId = selectedCategory?.id,
                label = selectedCategory?.name ?: StringText.module_achievements,
                expanded = categoryExpanded,
                options = categories.mapNotNull { c -> c.id?.let { CategoryOption(it, c.name) } },
                onExpand = { if (!claims.busy) onCategoryExpended() },
                onDismiss = onCategoryDismissed,
                onSelect = onCategoryClicked
            )
        },
        actions = {
            DeskButton(onAddClicked, enabled = !claims.busy && selectedCategory?.type == AchievementCategory.AchievementType.USER.type) {
                Icon(Icons.Default.Add, null, Modifier.size(AppDimens.iconSm))
                Spacer(Modifier.width(AppDimens.space4))
                Text(stringResource(Res.string.achievement_add))
            }
            DeskTextButton(onAddCategoryClicked, enabled = !claims.busy) { Text(stringResource(Res.string.growthx_lists)) }
            DeskIconButton(onRefreshClick, enabled = !claims.busy) { Icon(Icons.Default.Refresh, stringResource(Res.string.growthx_refresh)) }
        },
        pageState = pageState,
        emptyText = stringResource(Res.string.empty_achievements)
    ) {
        Column {
            PageSearch(searchQuery, { searchQuery = it })
            AppList {
                if (items.any { it.isNormalAchievement() } && (searchQuery.isBlank() || claims.busy || claims.outcome != null)) {
                    item { AchievementHero(items, claims, onClaim, allowClaim = searchQuery.isBlank()) }
                }
                if (catalog.itemError || catalog.skillError) item { RewardRetry(catalog) }
                if (visible.isEmpty()) item { Text(stringResource(if (items.isEmpty()) Res.string.empty_achievements else Res.string.growthx_no_match)) }
                items(visible) { item ->
                    if (item.secretMasked == true) {
                        AppCard {
                            Text(hiddenLabel, style = MaterialTheme.typography.subtitle1)
                            Text(stringResource(Res.string.ach_hidden_help), style = MaterialTheme.typography.body2)
                        }
                    } else if (item.isNormalAchievement()) {
                        AppCard(onClick = if (claims.busy) null else ({ item.id?.takeIf { it > 0 }?.let(onItemClicked) })) {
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
internal fun AchievementIcon(item: Achievement?, modifier: Modifier) {
    val icon = item?.iconUri.orEmpty()
    key(icon) {
        AsyncImage(condition = icon.isNotBlank(), load = { loadImageBitmap(icon) },
            painterFor = { remember(it) { BitmapPainter(it) } }, contentDescription = item?.name.orEmpty(),
            modifier = modifier.clip(MaterialTheme.shapes.small),
            onError = {
                Image(painterResource(Res.drawable.ic_badge_v2_circle),
                    null, modifier)
            })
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
        AchievementIcon(item, Modifier.size(48.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
            Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold)
            if (item.desc.isNotBlank()) {
                Text(item.desc, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
            }
            RewardStrip(item.rewards(), catalog, Modifier.padding(vertical = 3.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                val label = if (item.status == 1 && (item.unclaimedCount ?: 0) > 1) {
                    stringResource(Res.string.ach_unclaimed_count, item.unclaimedCount ?: 0)
                } else stringResource(when (item.status) {
                    1 -> Res.string.desk_earned
                    2 -> Res.string.desk_claimed
                    else -> Res.string.growthx_locked
                })
                Text(label, style = MaterialTheme.typography.caption, color = tone)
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
