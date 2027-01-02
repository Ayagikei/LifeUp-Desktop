@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.Task
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.add.*
import net.lifeupapp.app.ui.theme.*
import net.lifeupapp.app.ui.view.ClickableTextWithUrl
import org.jetbrains.compose.resources.stringResource
import java.time.format.DateTimeFormatter

@Composable
internal fun QuestRow(
    item: TodoItem, now: Long, compact: Boolean, busy: Boolean,
    catalog: RewardCatalog, rewardsWidth: androidx.compose.ui.unit.Dp,
    matchedChild: Boolean, open: () -> Unit, complete: () -> Unit
) {
    val theme = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val task = item.task
    val rewards = remember(task) { task.rewards() }
    var expanded by remember(item.id, matchedChild) { mutableStateOf(matchedChild) }
    Column(
        Modifier.fillMaxWidth().background(if (hover || focused) theme.hover else theme.page)
            .then(if (focused) Modifier.border(2.dp, theme.accentInk) else Modifier)
            .pointerHoverIcon(PointerIcon.Hand).clickable(source, indication = null, enabled = !busy, onClick = open)
            .padding(start = 8.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
            TaskCheck(item, busy, complete)
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.text, style = MaterialTheme.typography.subtitle1,
                    textDecoration = if (item.isDone) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (item.isDone) theme.muted else theme.ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (task.notes.isNotBlank()) ClickableTextWithUrl(task.notes,
                    style = MaterialTheme.typography.body2.copy(color = theme.muted),
                    urlColor = theme.accentInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (task.taskType == 2) Text(stringResource(Res.string.taskx_negative),
                    style = MaterialTheme.typography.caption, color = theme.error)
                if (task.taskType == 4) Text(stringResource(Res.string.task_timed_phone),
                    style = MaterialTheme.typography.caption, color = theme.muted)
                val progress = task.countProgress
                if (progress != null || task.subTasks.isNotEmpty() || task.startTime > now) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (progress != null) {
                            val fraction = progress.currentCount.toFloat() / progress.targetCount.coerceAtLeast(1)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LinearProgressIndicator(fraction.coerceIn(0f, 1f),
                                    Modifier.width(82.dp).height(5.dp).clip(CircleShape), color = theme.accentInk,
                                    backgroundColor = theme.accentSoft)
                                Text("${progress.currentCount} / ${progress.targetCount}", style = MaterialTheme.typography.caption,
                                    color = theme.accentInk)
                            }
                        }
                        if (task.subTasks.isNotEmpty()) {
                            Row(Modifier.clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Glyph(Mark.List, modifier = Modifier.size(15.dp), tint = theme.muted)
                                Text("${task.subTasks.count { it.status == 1 }} / ${task.subTasks.size}",
                                    style = MaterialTheme.typography.caption, color = theme.muted)
                                Glyph(if (expanded) Mark.Up else Mark.Down,
                                    stringResource(if (expanded) Res.string.desk_ui_hide_sub else Res.string.desk_ui_subtask),
                                    Modifier.size(14.dp), theme.muted)
                            }
                        }
                        if (task.startTime > now) Text(stringResource(Res.string.taskx_start) + "  " + formatTime(task.startTime),
                            style = MaterialTheme.typography.caption, color = theme.muted)
                    }
                }
            }
            if (!compact) {
                TaskTiming(task, now, Modifier.width(155.dp))
                Box(Modifier.width(rewardsWidth).padding(end = 6.dp)) { RewardStrip(rewards, catalog) }
                Glyph(Mark.Next, null, Modifier.size(16.dp), if (hover) theme.accentInk else theme.muted)
                Spacer(Modifier.width(8.dp))
            }
        }
        if (compact) {
            FlowRow(Modifier.padding(start = 50.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.align(Alignment.CenterVertically)) { TaskTiming(task, now) }
                RewardStrip(rewards, catalog)
            }
        }
        if (expanded) {
            task.subTasks.forEach { sub ->
                Row(Modifier.fillMaxWidth().padding(start = 50.dp, top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Glyph(if (sub.status == 1) Mark.Check else Mark.Next, modifier = Modifier.size(14.dp),
                        tint = if (sub.status == 1) theme.accentInk else theme.muted)
                    val child = sub.rewards(task)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(sub.todo, color = theme.muted, style = MaterialTheme.typography.body2,
                            textDecoration = if (sub.status == 1) TextDecoration.LineThrough else TextDecoration.None)
                        if (compact) RewardStrip(child, catalog)
                    }
                    if (!compact) Box(Modifier.width(rewardsWidth + 24.dp)) { RewardStrip(child, catalog) }
                }
            }
        }
    }
}

@Composable
private fun TaskCheck(item: TodoItem, busy: Boolean, complete: () -> Unit) {
    val theme = LocalAppPalette.current
    val canEdit = !busy && !item.isDone && item.task.isFrozen != true && item.task.taskType != 4
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val name = when {
        item.task.taskType == 2 -> stringResource(Res.string.taskx_penalty) + " " + item.text
        item.task.countProgress != null -> stringResource(Res.string.taskx_record) + " " + item.text
        else -> stringResource(Res.string.desk_ui_done, item.text)
    }
    Box(Modifier.size(44.dp).semantics { contentDescription = if (canEdit) name else item.text }
        .clip(CircleShape)
        .toggleable(item.isDone, source, null, enabled = canEdit, role = Role.Checkbox) { complete() }
        .background(if (hover || focus) theme.accentSoft else Color.Transparent), contentAlignment = Alignment.Center) {
        val edge = when {
            item.isDone || hover || focus -> theme.accentInk
            !canEdit -> theme.secondaryLine
            else -> lerp(theme.muted, theme.page, .23f)
        }
        Box(Modifier.size(21.dp).clip(CircleShape).border(1.7.dp, edge, CircleShape)
            .background(if (item.isDone) theme.accentInk else Color.Transparent), contentAlignment = Alignment.Center) {
            if (item.isDone || hover && canEdit) Glyph(Mark.Check, modifier = Modifier.size(15.dp),
                tint = if (item.isDone) theme.page else theme.accentInk, weight = 2.4f)
        }
    }
}

@Composable
private fun TaskTiming(task: Task, now: Long, modifier: Modifier = Modifier) {
    val theme = LocalAppPalette.current
    val repeat = task.schemeFrequency ?: task.frequency
    val deadline = task.deadline.realDate()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (task.isFrozen == true) {
            Detail(Mark.Snow, stringResource(Res.string.taskx_frozen), theme.muted)
        } else if (deadline != null) {
            val end = localDateTime(deadline)
            val today = localDateTime(now).toLocalDate()
            val date = when (end.toLocalDate()) {
                today -> stringResource(Res.string.desk_ui_now)
                today.plusDays(1) -> stringResource(Res.string.desk_ui_tomorrow)
                else -> end.format(DateTimeFormatter.ofPattern(if (end.year == today.year) "MM/dd" else "yyyy/MM/dd"))
            }
            val time = if (end.hour == 23 && end.minute == 59) "" else " " + end.format(DateTimeFormatter.ofPattern("HH:mm"))
            val past = deadline < now && task.status != 1
            val label = if (past) stringResource(Res.string.desk_ui_late) + " " + date else date
            Detail(Mark.Calendar, label + time, when {
                past -> theme.error
                end.toLocalDate() == today -> theme.accentInk
                else -> theme.muted
            })
        } else if (repeat == 0) {
            Text(stringResource(Res.string.desk_ui_nodue), style = MaterialTheme.typography.caption, color = theme.muted)
        }
        if (repeat != 0) {
            val days = remember(task.weekdays) { task.weekdays.split(",").mapNotNull { it.toIntOrNull() }.toSet() }
            Detail(Mark.Repeat, getFrequencyText(repeat, days), theme.muted)
        }
    }
}

@Composable
private fun Detail(icon: Mark, label: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, null, Modifier.size(15.dp), color)
        Text(label, style = MaterialTheme.typography.caption, color = color)
    }
}
