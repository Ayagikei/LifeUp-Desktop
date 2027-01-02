package net.lifeupapp.app.ui.component

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.LocalAppPalette

@Composable
internal fun EditorPane(
    page: Int = 0,
    header: (@Composable () -> Unit)? = null,
    footer: @Composable ColumnScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit
) {
    val scroll = key(page) { rememberScrollState() }
    Column(Modifier.fillMaxSize()) {
        if (header != null) Box(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp)) { header() }
        Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp), content = body)
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
        Divider(color = LocalAppPalette.current.border)
        Surface(color = MaterialTheme.colors.surface) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), content = footer)
        }
    }
}
