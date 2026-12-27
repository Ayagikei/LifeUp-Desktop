package net.lifeupapp.app.ui.shell

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.sp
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

private val marks = listOf(
    Mark.Tasks, Mark.History, Mark.Stats, Mark.Store, Mark.Trophy, Mark.Craft,
    Mark.Journal, Mark.Focus, Mark.Templates, Mark.Reports, Mark.Settings
)

@Composable
internal fun AppSidebar(
    timer: DesktopTimer?,
    brand: ImageBitmap, pixel: Boolean, dense: Boolean, title: String, items: List<String>, selectedItem: Int, coinValue: Long?,
    highlights: List<Skill>, connected: Boolean, connectionLabel: String, coinLabel: String,
    collapsed: Boolean, onCollapse: (() -> Unit)?, onItemSelected: (Int) -> Unit,
) {
    val colors = LocalAppPalette.current
    val width = if (collapsed) AppDimens.sidebarCompact else AppDimens.sidebarWidth
    Row(Modifier.width(width).fillMaxHeight().background(colors.sidebar)) {
        Column(Modifier.weight(1f).padding(horizontal = if (collapsed) 11.dp else 14.dp)) {
            Row(
                Modifier.fillMaxWidth().height(if (collapsed || dense) 58.dp else 78.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start
            ) {
                if (!collapsed || onCollapse == null) {
                    Image(brand, title,
                        Modifier.padding(start = if (collapsed) 0.dp else 7.dp).size(34.dp))
                }
                if (!collapsed) {
                    Text("LifeUp", Modifier.padding(start = 11.dp).weight(1f), fontSize = 22.sp,
                        fontWeight = FontWeight.Bold, color = colors.ink)
                }
                if (onCollapse != null) DeskIconButton(onCollapse) {
                    Glyph(Mark.Sidebar, stringResource(if (collapsed) Res.string.desk_ui_expand else Res.string.desk_ui_collapse))
                }
            }
            val groups = listOf(
                Res.string.desk_daily to listOf(0, 1, 8, 7, 6),
                Res.string.desk_growth to listOf(2, 4, 3, 5),
                Res.string.desk_tools to listOf(9, 10)
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val scroll = rememberScrollState()
                Column(Modifier.fillMaxWidth().verticalScroll(scroll).selectableGroup()) {
                    groups.forEachIndexed { groupIndex, (label, indices) ->
                        if (collapsed) {
                            if (groupIndex != 0) Divider(Modifier.padding(horizontal = 9.dp, vertical = 6.dp), color = colors.border)
                        } else {
                            Text(stringResource(label), style = MaterialTheme.typography.caption,
                                fontWeight = FontWeight.Medium, color = colors.muted,
                                modifier = Modifier.padding(start = 13.dp, top = if (groupIndex == 0) 4.dp else if (dense) 8.dp else 15.dp, bottom = if (dense) 4.dp else 8.dp))
                        }
                        indices.forEach { i ->
                            NavigationItem(items[i], i, selectedItem == i, collapsed, pixel, dense, if (i == 7) timer else null) { onItemSelected(i) }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                if (scroll.maxValue > 0 && scroll.maxValue != Int.MAX_VALUE) {
                    VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                }
            }
            if (collapsed || coinValue == null) Divider(color = colors.border)
            Column(Modifier.padding(vertical = if (dense) 5.dp else 9.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (coinValue != null && !collapsed) {
                    SidebarGrowth(coinLabel, highlights, dense) { onItemSelected(2) }
                    Spacer(Modifier.height(if (dense) 3.dp else 6.dp))
                }
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                        .pointerHoverIcon(PointerIcon.Hand).clickable { onItemSelected(10) }.padding(10.dp),
                    horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Glyph(Mark.Phone, if (collapsed) connectionLabel else null, Modifier.size(19.dp),
                        if (connected) colors.success else colors.muted)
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
private fun NavigationItem(label: String, index: Int, selected: Boolean, compact: Boolean, pixel: Boolean, dense: Boolean, timer: DesktopTimer?, onClick: () -> Unit) {
    val colors = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val shape = RoundedCornerShape(10.dp)
    val activeInk = colors.accentInk
    val hotkey = if (index == 10) "," else ((index + 1) % 10).toString()
    val prefix = if (System.getProperty("os.name").startsWith("Mac")) "⌘" else "Ctrl+"
    TooltipArea(tooltip = {
        Surface(shape = MaterialTheme.shapes.small, color = colors.ink, contentColor = colors.page) {
            Text("$label    $prefix$hotkey", Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.caption)
        }
    }, delayMillis = 550) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
                .clip(shape).background(when {
                    selected -> colors.accentSoft
                    hovered -> colors.hover
                    else -> colors.sidebar
                }).then(if (focused) Modifier.border(2.dp, activeInk, shape) else Modifier)
                .pointerHoverIcon(PointerIcon.Hand)
                .selectable(selected, source, null, role = Role.Tab, onClick = onClick)
                .heightIn(min = if (compact || dense) 36.dp else 42.dp).padding(horizontal = if (compact) 4.dp else 13.dp, vertical = if (dense) 5.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (compact) Arrangement.Center else Arrangement.spacedBy(13.dp),
        ) {
            Glyph(marks[index], if (compact) label else null, Modifier.size(20.dp),
                if (selected) activeInk else colors.muted, if (selected) 2.1f else 1.75f, pixel = pixel)
            if (!compact) Text(label, modifier = Modifier.weight(1f), color = if (selected) activeInk else colors.ink,
                style = MaterialTheme.typography.body1, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (!compact && timer?.active == true) RunningTime(timer)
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
