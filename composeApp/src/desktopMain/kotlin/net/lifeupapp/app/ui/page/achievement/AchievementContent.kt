package net.lifeupapp.app.ui.page.achievement

import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.component.HeaderAdd
import net.lifeupapp.app.ui.component.HeaderRefresh
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.component.RowActionIcon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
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
import net.lifeupapp.app.ui.component.CategoryPicker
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
    modes: UnlockModes?,
    onClaimOne: (Achievement) -> Unit,
    onComplete: (Achievement) -> Unit,
    writing: Boolean,
    modifier: Modifier = Modifier,
    items: List<Achievement>,
    categories: List<AchievementCategory>,
    selectedCategory: AchievementCategory?,
    onItemClicked: (id: Long) -> Unit,
    onCategoryClicked: (Long) -> Unit,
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
        categories = CategoryPicker(
            selectedCategory?.name ?: StringText.module_achievements, selectedCategory?.id,
            categories.mapNotNull { c -> c.id?.let { CategoryOption(it, c.name) } },
            enabled = !claims.busy && !writing, onSelect = onCategoryClicked,
        ),
        actions = {
            val enabled = !claims.busy && !writing
            DeskTextButton(onAddCategoryClicked, enabled = enabled) { Text(stringResource(Res.string.growthx_lists)) }
            HeaderRefresh(stringResource(Res.string.growthx_refresh), onRefreshClick, enabled = enabled)
            HeaderAdd(stringResource(Res.string.achievement_add), onAddClicked, enabled = enabled && selectedCategory?.type == AchievementCategory.AchievementType.USER.type)
        },
        pageState = pageState,
        emptyText = stringResource(Res.string.empty_achievements)
    ) {
        Column {
            PageSearch(searchQuery, { searchQuery = it })
            AppList {
                if (items.any { it.isNormalAchievement() } && (searchQuery.isBlank() || claims.busy || claims.outcome != null)) {
                    item { AchievementHero(items, claims, onClaim, allowClaim = searchQuery.isBlank() && !writing) }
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
                        val enabled = !claims.busy && !writing
                        LaunchedEffect(modes, item.id) { modes?.resolve(item) }
                        AppCard(onClick = if (!enabled) null else ({ item.id?.takeIf { it > 0 }?.let(onItemClicked) })) {
                            AchievementRow(item, catalog, item.id?.let { modes?.get(it) }, enabled, onClaimOne, onComplete)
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
internal fun achievementStatus(item: Achievement): String =
    if (item.status == 1 && (item.unclaimedCount ?: 0) > 1) {
        stringResource(Res.string.ach_unclaimed_count, item.unclaimedCount ?: 0)
    } else stringResource(when (item.status) {
        1 -> Res.string.desk_earned
        2 -> Res.string.desk_claimed
        else -> Res.string.growthx_locked
    })

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AchievementRow(
    item: Achievement, catalog: RewardCatalog, mode: UnlockMode?, enabled: Boolean,
    onClaim: (Achievement) -> Unit, onComplete: (Achievement) -> Unit,
) {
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space12),
                verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                Text(achievementStatus(item), style = MaterialTheme.typography.caption, color = tone)
                if (mode == UnlockMode.MANUAL) Text(stringResource(Res.string.ach_manual_mode),
                    style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
                if (item.unlockedTime != null && item.unlockedTime != 0L) {
                    Text(dateTimeFormatter.format(item.unlockedTime),
                        style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
                }
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            if (mode == UnlockMode.AUTOMATIC) {
                Text("${item.progress}%", style = MaterialTheme.typography.subtitle1, color = tone)
                LinearProgressIndicator((item.progress / 100f).coerceIn(0f, 1f),
                    Modifier.width(92.dp).height(AppDimens.space4).clip(CircleShape),
                    color = if (item.status == 2) MaterialTheme.colors.success else LocalAppPalette.current.accentInk,
                    backgroundColor = MaterialTheme.colors.cardBorder)
            }
            if (item.canClaim()) {
                RowActionIcon(Mark.Gift, stringResource(Res.string.desk_claim), LocalAppPalette.current.accentInk, enabled) {
                    onClaim(item)
                }
            } else if (item.canComplete(mode)) {
                RowActionIcon(Mark.Trophy, stringResource(Res.string.desk_manual), LocalAppPalette.current.reward, enabled) {
                    onComplete(item)
                }
            }
        }
    }
}
