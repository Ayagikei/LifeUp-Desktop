package net.lifeupapp.app.ui.component

import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageHeader(
    title: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = pageGutter).padding(top = 22.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(Modifier.heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
            ProvideTextStyle(MaterialTheme.typography.h5, title)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            actions()
        }
    }
}
