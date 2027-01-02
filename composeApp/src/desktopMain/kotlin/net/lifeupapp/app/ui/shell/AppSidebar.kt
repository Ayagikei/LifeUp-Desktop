package net.lifeupapp.app.ui.shell

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.*
import androidx.compose.ui.graphics.ImageBitmap
import net.lifeupapp.app.ui.page.pomodoro.DesktopTimer
import net.lifeupapp.app.ui.page.pomodoro.TimerMode
import net.lifeupapp.app.ui.page.pomodoro.durationText
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AppSidebar(
    timer: DesktopTimer?,
    brand: ImageBitmap, pixel: Boolean, dense: Boolean, title: String, selectedItem: SidebarPage, coinValue: Long?,
    highlights: List<Skill>, connected: Boolean, connectionLabel: String, coinLabel: String,
    collapsed: Boolean, onCollapse: (() -> Unit)?,
    onItemSelected: (SidebarPage) -> Unit,
    updateReady: Boolean = false,
) {
    val colors = LocalAppPalette.current
    val width = if (collapsed) AppDimens.sidebarCompact else AppDimens.sidebarWidth
    Row(Modifier.width(width).fillMaxHeight().background(colors.sidebar)) {
        Column(Modifier.weight(1f)) {
            val edge = AppDimens.sidebarInset
            HeadingSpace {
                Row(
                    Modifier.fillMaxWidth().padding(start = if (collapsed) 0.dp else edge * 2,
                        end = if (collapsed) 0.dp else edge),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start
                ) {
                    if (!collapsed || onCollapse == null) Image(brand, title, Modifier.size(AppDimens.brandSize))
                    if (!collapsed) {
                        Text("LifeUp", Modifier.padding(start = 10.dp).weight(1f),
                            style = MaterialTheme.typography.wordmark, color = colors.ink)
                    }
                    if (onCollapse != null) DeskIconButton(onCollapse) {
                        Glyph(Mark.Sidebar, stringResource(if (collapsed) Res.string.desk_ui_expand else Res.string.desk_ui_collapse))
                    }
                }
            }
            val groups = SidebarPage.groups
            val hiddenGroups = remember { mutableStateListOf<Int>() }
            LaunchedEffect(selectedItem, collapsed) {
                hiddenGroups.remove(groups.indexOfFirst { selectedItem in it.second })
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = edge)) {
                val scroll = rememberScrollState()
                Column(Modifier.fillMaxWidth().verticalScroll(scroll).selectableGroup()) {
                    groups.forEachIndexed { groupIndex, (label, pages) ->
                        if (collapsed) {
                            if (groupIndex != 0) Divider(Modifier.padding(horizontal = 9.dp, vertical = 6.dp), color = colors.border)
                        } else {
                            if (groupIndex > 0) Spacer(Modifier.height(if (dense) AppDimens.space8 else AppDimens.space16))
                            val expanded = groupIndex !in hiddenGroups
                            Row(
                                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable(role = Role.Button) {
                                        if (expanded) hiddenGroups.add(groupIndex) else hiddenGroups.remove(groupIndex)
                                    }.padding(horizontal = edge).heightIn(min = 24.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(stringResource(label), style = MaterialTheme.typography.caption,
                                    color = colors.muted, fontWeight = FontWeight.Medium)
                                Glyph(if (expanded) Mark.Down else Mark.Next,
                                    stringResource(if (expanded) Res.string.growthx_collapsed else Res.string.growthx_expand),
                                    Modifier.size(14.dp), colors.muted)
                            }
                            Spacer(Modifier.height(AppDimens.space4))
                        }
                        if (collapsed || groupIndex !in hiddenGroups) pages.forEach { page ->
                            NavigationItem(page, selectedItem == page, collapsed, pixel, dense,
                                if (page == SidebarPage.Pomodoro) timer else null,
                                showBadge = updateReady && page == SidebarPage.Settings) { onItemSelected(page) }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                if (scroll.maxValue > 0 && scroll.maxValue != Int.MAX_VALUE) {
                    VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                }
            }
            if (collapsed || coinValue == null) Divider(color = colors.border)
            Column(Modifier.padding(horizontal = edge, vertical = if (dense) 5.dp else 9.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (coinValue != null && !collapsed) {
                    SidebarGrowth(coinLabel, highlights, dense) { onItemSelected(SidebarPage.Status) }
                    Spacer(Modifier.height(if (dense) 3.dp else 6.dp))
                }
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                        .pointerHoverIcon(PointerIcon.Hand).clickable { onItemSelected(SidebarPage.Settings) }.padding(horizontal = if (collapsed) 0.dp else edge, vertical = 10.dp),
                    horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.spacedBy(AppDimens.space12),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Glyph(Mark.Phone, if (collapsed) connectionLabel else null, Modifier.size(AppDimens.sidebarIcon),
                        if (collapsed && connected) colors.success else colors.muted)
                    if (!collapsed) {
                        Text(connectionLabel, Modifier.weight(1f), style = MaterialTheme.typography.body2, color = colors.muted)
                        Box(Modifier.size(8.dp).background(if (connected) colors.success else colors.muted, CircleShape))
                    }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(colors.border))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavigationItem(
    page: SidebarPage, selected: Boolean, compact: Boolean, pixel: Boolean, dense: Boolean,
    timer: DesktopTimer?, showBadge: Boolean = false, onClick: () -> Unit,
) {
    val region = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) { if (selected) region.bringIntoView() }
    val label = stringResource(page.label)
    val colors = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val shape = RoundedCornerShape(10.dp)
    val activeInk = colors.accentInk
    val hotkey = page.shortcut
    val prefix = if (System.getProperty("os.name").startsWith("Mac")) "⌘" else "Ctrl+"
    TooltipArea(tooltip = {
        Surface(shape = MaterialTheme.shapes.small, color = colors.ink, contentColor = colors.page) {
            Text("$label    $prefix$hotkey", Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.caption)
        }
    }, delayMillis = 550) {
        Row(
            modifier = Modifier.fillMaxWidth().bringIntoViewRequester(region).padding(vertical = 1.dp)
                .clip(shape).background(when {
                    selected -> colors.accentSoft
                    hovered -> colors.hover
                    else -> colors.sidebar
                }).then(if (focused) Modifier.border(2.dp, activeInk, shape) else Modifier)
                .pointerHoverIcon(PointerIcon.Hand)
                .selectable(selected, source, null, role = Role.Tab, onClick = onClick)
                .heightIn(min = if (compact || dense) 36.dp else AppDimens.controlHeight).padding(horizontal = if (compact) 4.dp else AppDimens.sidebarInset, vertical = if (dense) 5.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (compact) Arrangement.Center else Arrangement.spacedBy(AppDimens.space12),
        ) {
            Glyph(page.icon, if (compact) label else null, Modifier.size(AppDimens.sidebarIcon),
                if (selected) activeInk else colors.muted, if (selected) 2.1f else 1.75f, pixel = pixel)
            if (!compact) Text(label, modifier = Modifier.weight(1f), color = if (selected) activeInk else colors.ink,
                style = MaterialTheme.typography.body1, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (!compact && timer?.active == true) RunningTime(timer)
            else if (!compact && showBadge) Box(Modifier.size(7.dp).background(colors.accent, CircleShape))
        }
    }
}

@Composable
private fun RunningTime(timer: DesktopTimer) {
    val elapsed by produceState(timer.elapsed(System.currentTimeMillis()), timer) {
        do {
            value = timer.elapsed(System.currentTimeMillis())
            if (timer.running) delay(1000)
        } while (timer.running)
    }
    val remaining = (timer.target - elapsed).coerceAtLeast(0)
    val value = if (timer.mode == TimerMode.UP) elapsed else remaining + (1000 - remaining % 1000) % 1000
    val text = if (timer.running) durationText(value) else stringResource(Res.string.tmx_paused)
    Text(text, style = MaterialTheme.typography.caption, color = LocalAppPalette.current.accentInk)
}
