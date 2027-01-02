package net.lifeupapp.app.ui.page.save.records

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.pie.PieChart
import com.patrykandpatrick.vico.compose.pie.PieChartHost
import com.patrykandpatrick.vico.compose.pie.PieSize
import com.patrykandpatrick.vico.compose.pie.data.PieChartModel
import com.patrykandpatrick.vico.compose.pie.rememberPieChart
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ExperienceChart(data: StatisticsActivity, stacked: Boolean) {
    val palette = LocalAppPalette.current
    val gain = palette.success
    val loss = palette.error
    ChartPanel(Mark.Stats, Res.string.stats_xp_net, data.netXp, data.expGained > 0 || data.expLost > 0, stacked, chart = {
        val model = remember(data) {
            CartesianChartModel(ColumnCartesianLayerModel.build {
                series(data.expGained)
                series(data.expLost)
            })
        }
        CartesianChartHost(
            chart = rememberCartesianChart(rememberColumnCartesianLayer(
                columnProvider = ColumnCartesianLayer.ColumnProvider.series(
                    rememberLineComponent(Fill(gain), 24.dp),
                    rememberLineComponent(Fill(loss), 24.dp),
                ),
                mergeMode = { ColumnCartesianLayer.MergeMode.Grouped(10.dp) },
            )),
            model = model,
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            modifier = Modifier.size(96.dp),
        )
    }) {
        LegendEntry(gain, Res.string.stats_xp_gain, data.expGained)
        LegendEntry(loss, Res.string.stats_xp_loss, data.expLost)
    }
}

@Composable
internal fun ItemSourcesChart(data: StatisticsActivity, stacked: Boolean) {
    val palette = LocalAppPalette.current
    val purchase = palette.coin
    val loot = palette.reward
    val other = palette.accentInk
    ChartPanel(Mark.Backpack, Res.string.stats_items_gained, data.itemsGained, data.itemsGained > 0, stacked, chart = {
        val model = remember(data) {
            PieChartModel.build(data.itemsPurchased, data.itemsFromLootBoxes, data.otherItems)
        }
        PieChartHost(
            chart = rememberPieChart(
                sliceProvider = PieChart.SliceProvider.series(
                    listOf(purchase, loot, other).map { PieChart.Slice(Fill(it)) }
                ),
                innerSize = PieSize.Inner.fixed(60.dp),
                spacing = 2.dp,
            ),
            model = model,
            modifier = Modifier.size(96.dp),
        )
    }) {
        LegendEntry(purchase, Res.string.stats_bought, data.itemsPurchased)
        LegendEntry(loot, Res.string.stats_loot, data.itemsFromLootBoxes)
        LegendEntry(other, Res.string.stats_other, data.otherItems)
    }
}

@Composable
private fun ChartPanel(
    mark: Mark, title: StringResource, total: Long, showChart: Boolean, stacked: Boolean,
    chart: @Composable () -> Unit, legend: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Glyph(mark, tint = LocalAppPalette.current.muted)
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.subtitle2)
        Text(total.toString(), style = MaterialTheme.typography.h6)
    }
    if (showChart && !stacked) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            chart()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) { legend() }
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            if (showChart) Box(Modifier.align(Alignment.CenterHorizontally)) { chart() }
            legend()
        }
    }
}

@Composable
private fun LegendEntry(color: Color, label: StringResource, value: Long) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.body2)
        Text(value.toString(), style = MaterialTheme.typography.subtitle2)
    }
}
