package net.lifeupapp.app.ui.component

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

internal enum class FeedbackTone { Info, Busy, Error, Success }

@Composable
internal fun FeedbackBanner(
    label: String, tone: FeedbackTone, floating: Boolean = false, dismiss: (() -> Unit)? = null,
) {
    val colors = LocalAppPalette.current
    val color = when (tone) {
        FeedbackTone.Info, FeedbackTone.Busy -> colors.accentInk
        FeedbackTone.Error -> colors.error
        FeedbackTone.Success -> colors.success
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small,
        color = lerp(colors.page, color, .09f), contentColor = color,
        elevation = if (floating) 4.dp else 0.dp) {
        Row(Modifier.heightIn(min = 46.dp).padding(horizontal = AppDimens.space12, vertical = AppDimens.space4),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tone == FeedbackTone.Busy) CircularProgressIndicator(Modifier.size(16.dp), color = color, strokeWidth = 2.dp)
            else Glyph(if (tone == FeedbackTone.Success) Mark.Check else Mark.Info)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.body2,
                maxLines = if (floating) 4 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
            if (tone != FeedbackTone.Busy && dismiss != null) DeskIconButton(dismiss) {
                Glyph(Mark.Close, stringResource(Res.string.desk_ui_dismiss))
            }
        }
    }
}

@Composable
internal fun FeedbackHost(state: SnackbarHostState) {
    // Keep Material's queue, timeout and accessibility announcements, not its stock surface.
    SnackbarHost(state, Modifier.padding(AppDimens.space24).widthIn(max = 560.dp)) {
        FeedbackBanner(it.message, FeedbackTone.Info, floating = true, dismiss = it::dismiss)
    }
}
