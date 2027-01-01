package net.lifeupapp.app.ui.page.config

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.ConnectionStatus
import net.lifeupapp.app.ui.LinkState
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PairingArt(status: ConnectionStatus) {
    Column {
        Endpoint(Device.LIFEUP, stringResource(Res.string.link_app))
        ConnectionLink(stringResource(Res.string.link_provider), "Content Provider", status.provider)
        Endpoint(Device.CLOUD, stringResource(Res.string.link_cloud))
        ConnectionLink(stringResource(Res.string.link_lan), "HTTP", status.http)
        Endpoint(Device.DESKTOP, stringResource(Res.string.link_desktop))
    }
}

@Composable
private fun ConnectionLink(name: String, protocol: String, state: LinkState) {
    val palette = LocalAppPalette.current
    val neutral = state == LinkState.IDLE || state == LinkState.UNKNOWN
    val color = when {
        neutral -> palette.muted
        state == LinkState.CHECKING -> palette.accentInk
        state == LinkState.OK -> palette.success
        else -> palette.error
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Box(Modifier.width(AppDimens.iconMd).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val dash = if (neutral) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())) else null
                val gap = if (neutral) 0f else 11.dp.toPx()
                val ink = if (neutral) palette.secondaryLine else color
                drawLine(ink, Offset(center.x, 0f), Offset(center.x, center.y - gap), 2.dp.toPx(), pathEffect = dash)
                drawLine(ink, Offset(center.x, center.y + gap), Offset(center.x, size.height), 2.dp.toPx(), pathEffect = dash)
            }
            if (state == LinkState.CHECKING) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else if (!neutral) Icon(if (state == LinkState.OK) Icons.Default.Check else Icons.Default.Close, null,
                Modifier.size(18.dp).background(color, CircleShape).padding(2.dp), tint = palette.page)
        }
        Column(Modifier.weight(1f).padding(vertical = AppDimens.space8)) {
            Text(name, style = MaterialTheme.typography.body2)
            Text(protocol, style = MaterialTheme.typography.caption, color = palette.muted)
        }
        Text(stringResource(state.label), style = MaterialTheme.typography.caption, color = color)
    }
}

private enum class Device { LIFEUP, CLOUD, DESKTOP }

@Composable
private fun Endpoint(device: Device, name: String) {
    val palette = LocalAppPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Canvas(Modifier.size(AppDimens.iconMd)) {
            scale(size.width / 40f, pivot = Offset.Zero) {
                val ink = palette.ink
                val accent = palette.accent
                fun block(x: Int, y: Int, w: Int, h: Int, r: Int, color: Color) {
                    drawRoundRect(color, Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()), CornerRadius(r.toFloat()))
                }
                if (device == Device.DESKTOP) {
                    block(17, 29, 6, 5, 1, ink)
                    block(12, 33, 16, 2, 1, ink)
                    block(1, 6, 38, 24, 4, ink)
                    block(3, 8, 34, 19, 2, palette.page)
                    block(5, 10, 7, 15, 1, palette.accentSoft)
                    block(5, 12, 7, 4, 1, accent)
                    repeat(3) { block(15, 12 + 5 * it, 18 - 3 * it, 2, 1, if (it == 0) ink else palette.muted) }
                } else {
                    block(9, 1, 22, 38, 5, ink)
                    block(11, 3, 18, 34, 3, accent)
                    block(16, 2, 8, 3, 1, ink)
                    block(16, 34, 8, 1, 1, palette.onAccent)
                    if (device == Device.LIFEUP) {
                        drawLine(palette.onAccent, Offset(15f, 20f), Offset(19f, 24f), 2.5f, StrokeCap.Round)
                        drawLine(palette.onAccent, Offset(19f, 24f), Offset(25f, 16f), 2.5f, StrokeCap.Round)
                    } else {
                        drawCircle(palette.onAccent, 4.5f, Offset(20f, 19f))
                        block(13, 18, 14, 7, 4, palette.onAccent)
                    }
                }
            }
        }
        Text(name, style = MaterialTheme.typography.subtitle1)
    }
}
