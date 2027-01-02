package net.lifeupapp.app.ui.component

import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette

@Composable
internal fun DetailSection(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    AppCard {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            if (title != null) Text(title, style = MaterialTheme.typography.subtitle1)
            content()
        }
    }
}

@Composable
internal fun DetailFact(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
        Text(value, Modifier.weight(2f), style = MaterialTheme.typography.body2, textAlign = TextAlign.End)
    }
}
