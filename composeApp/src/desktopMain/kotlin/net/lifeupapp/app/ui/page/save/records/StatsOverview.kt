package net.lifeupapp.app.ui.page.save.records

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.base.SessionGuard
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.view.rememberLoadedImage
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun StatsOverview(data: Summary, session: Long = OkHttpClientHolder.generation) {
    // The phone replaces the contents at the same URI. Share one load per report, not a URL cache.
    val icon = data.coinIconUri?.takeIf { session == OkHttpClientHolder.generation }
    val customCoin = if (icon == null) null else key(icon, session) {
        rememberLoadedImage { loadCoinIcon(icon, session) }
    }
    val palette = LocalAppPalette.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth / LocalDensity.current.fontScale
        val pairs = if (width >= 520.dp) 2 else 1
        val tiles = when {
            width >= 720.dp -> 4
            width >= 224.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            MetricGrid(2, pairs, palette.accentSoft) { index ->
                if (index == 0) {
                    Heading(Mark.Tasks, Res.string.recx_rate)
                    val completed = stringResource(Res.string.recx_completed)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(data.completionLabel, Modifier.weight(1f), style = MaterialTheme.typography.h5, color = palette.accentInk)
                        Text("${data.tasksCompleted} / ${data.tasksTotal}", Modifier.semantics { contentDescription = completed },
                            style = MaterialTheme.typography.subtitle2, color = palette.muted)
                    }
                    Spacer(Modifier.weight(1f))
                    if (data.tasksTotal > 0) {
                        LinearProgressIndicator(
                            progress = data.taskCompleteRate.toFloat().coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth().height(AppDimens.space8)
                                .clip(RoundedCornerShape(AppDimens.radiusChip)),
                            color = palette.accentInk, backgroundColor = palette.secondaryLine,
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                        Box(Modifier.weight(1f)) { Heading(Mark.Focus, Res.string.stats_focus_time) }
                        Text(stringResource(Res.string.recx_focus), Modifier.widthIn(max = this@BoxWithConstraints.maxWidth / pairs / 3),
                            style = MaterialTheme.typography.body2, color = palette.muted)
                        Text(data.focusCount.toString(), style = MaterialTheme.typography.subtitle2)
                    }
                    val minutes = data.pomodoroMinutes
                    val duration = if (minutes < 60) stringResource(Res.string.cycle_minutes, minutes)
                        else stringResource(Res.string.stats_hours_minutes, minutes / 60, minutes % 60)
                    Text(duration, style = MaterialTheme.typography.h5, color = palette.accentInk)
                }
            }
            MetricGrid(4, tiles, palette.field) { index ->
                val (label, value) = when (index) {
                    0 -> Res.string.tomatoes_title to data.tomatoLabel
                    1 -> Res.string.module_feelings to data.feelingsCount.toString()
                    2 -> Res.string.stats_spending to data.coinPurchaseConsumed.toString()
                    else -> Res.string.recx_interest to data.interestChanged.toString()
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                    if (index < 2) {
                        Glyph(if (index == 0) Mark.Tomato else Mark.Journal, tint = palette.muted)
                    } else {
                        Image(customCoin?.let { BitmapPainter(it) } ?: painterResource(Res.drawable.ic_coin),
                            null, Modifier.size(AppDimens.iconSm))
                    }
                    Text(value, style = MaterialTheme.typography.h6, color = if (index >= 2) palette.coin else palette.ink)
                }
                Text(stringResource(label), style = MaterialTheme.typography.body2, color = palette.muted)
            }
            data.activity?.let { activity ->
                MetricGrid(2, pairs, palette.field) { index ->
                    val stacked = width / pairs < 300.dp
                    if (index == 0) ExperienceChart(activity, stacked) else ItemSourcesChart(activity, stacked)
                }
                MetricGrid(4, tiles, palette.field) { index ->
                    val (label, count) = when (index) {
                        0 -> Res.string.stats_consumed to activity.consumed
                        1 -> Res.string.stats_used to activity.itemsUsed
                        2 -> Res.string.stats_materials to activity.itemsInSynthesis
                        else -> Res.string.stats_boxes to activity.boxesOpened
                    }
                    Detail(label, count.toString())
                }
            }
            Divider(color = palette.border)
            if (width >= 600.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space24)) {
                    Heading(Mark.Calendar, Res.string.recx_all)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        Detail(Res.string.recx_using, data.usingDays.toString(), compact = true)
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        Detail(Res.string.recx_companion, data.companionDays.toString(), compact = true)
                    }
                }
            } else {
                Heading(Mark.Calendar, Res.string.recx_all)
                Detail(Res.string.recx_using, data.usingDays.toString())
                Detail(Res.string.recx_companion, data.companionDays.toString())
            }
        }
    }
}

@Composable
private fun MetricGrid(count: Int, columns: Int, background: Color, cell: @Composable ColumnScope.(Int) -> Unit) {
    repeat(count / columns) { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            repeat(columns) { column ->
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(background, RoundedCornerShape(AppDimens.radiusButton))
                        .padding(AppDimens.space12),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.space4),
                ) { cell(row * columns + column) }
            }
        }
    }
}

@Composable
private fun Heading(icon: Mark, label: StringResource) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Glyph(icon, modifier = Modifier.size(AppDimens.iconSm), tint = LocalAppPalette.current.accentInk)
        Text(stringResource(label), style = MaterialTheme.typography.subtitle2)
    }
}

@Composable
private fun Detail(label: StringResource, value: String, compact: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Text(stringResource(label), Modifier.weight(1f, fill = !compact), style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
        Text(value, style = MaterialTheme.typography.subtitle2)
    }
}

internal fun loadCoinIcon(uri: String, session: Long): ImageBitmap? {
    if (!uri.startsWith("content://") || session != OkHttpClientHolder.generation || OkHttpClientHolder.host.isBlank()) return null
    val url = ApiServiceImpl.getIconUrl(uri)
    return OkHttpClientHolder.readFile(url, SessionGuard(session), ::loadImageBitmap)
        .takeIf { session == OkHttpClientHolder.generation }
}
