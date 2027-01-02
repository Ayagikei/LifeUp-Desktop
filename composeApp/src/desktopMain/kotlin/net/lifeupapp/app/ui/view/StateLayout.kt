package net.lifeupapp.app.ui.view

import androidx.compose.foundation.layout.*
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.Res
import lifeupdesktop.composeapp.generated.resources.empty_tasks
import lifeupdesktop.composeapp.generated.resources.desk_fail
import lifeupdesktop.composeapp.generated.resources.desk_loading
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

sealed class PageState {
    data object Loading : PageState()
    data object Empty : PageState()
    data class Error(val message: String) : PageState()
    data object Content : PageState()
}

@Composable
fun StateLayout(
    state: PageState,
    modifier: Modifier = Modifier,
    emptyText: String = stringResource(Res.string.empty_tasks),
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        when (state) {
            PageState.Content -> content()
            else -> {
                val palette = LocalAppPalette.current
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    val color = if (state is PageState.Error) palette.error else palette.muted
                    val message = when (state) {
                        PageState.Loading -> {
                            CircularProgressIndicator(Modifier.size(28.dp), color = palette.accentInk, strokeWidth = 3.dp)
                            stringResource(Res.string.desk_loading)
                        }
                        is PageState.Error -> {
                            Glyph(Mark.Info, modifier = Modifier.size(30.dp), tint = color)
                            stringResource(Res.string.desk_fail)
                        }
                        else -> emptyText
                    }
                    Text(message, color = color, style = MaterialTheme.typography.body1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
