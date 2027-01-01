package net.lifeupapp.app.ui.page.achievement

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.Achievement
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AchievementHero(items: List<Achievement>, claims: AchievementClaims, onClaim: () -> Unit, allowClaim: Boolean) {
    val palette = LocalAppPalette.current
    val normal = remember(items) { items.filter { it.isNormalAchievement() } }
    if (normal.isEmpty()) return
    val unlocked = normal.count { it.status == 1 || it.status == 2 }
    val pending = normal.pendingIds().size
    val fraction = unlocked.toFloat() / normal.size
    val percent = remember(fraction) {
        java.text.NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }.format(fraction.toDouble())
    }
    val panel = lerp(palette.page, palette.accentSoft, .7f)
    Surface(color = panel, shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, lerp(palette.border, palette.accent, .18f))) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val progress = @Composable {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(64.dp).background(palette.page, CircleShape), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(fraction, Modifier.fillMaxSize().clearAndSetSemantics {},
                            color = palette.accentInk, strokeWidth = 5.dp, backgroundColor = palette.secondaryLine)
                        Glyph(Mark.Trophy, modifier = Modifier.size(28.dp), tint = palette.accentInk)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(Res.string.focusui_unlocked), color = palette.muted,
                            style = MaterialTheme.typography.body2)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("$unlocked / ${normal.size}", style = MaterialTheme.typography.h5, color = palette.ink)
                            Text(percent, color = palette.accentInk,
                                style = MaterialTheme.typography.subtitle2, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            val rewards: @Composable (Modifier, Boolean) -> Unit = { modifier, showIcons ->
                Row(modifier, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (pending > 0 && (allowClaim || claims.busy)) {
                        if (showIcons) {
                            Row(horizontalArrangement = Arrangement.spacedBy((-7).dp), modifier = Modifier.clearAndSetSemantics {}) {
                                normal.asSequence().filter { it.canClaim() }.take(3).forEach { reward ->
                                    Box(Modifier.size(38.dp).background(palette.page, CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        AchievementIcon(reward, Modifier.size(28.dp))
                                    }
                                }
                            }
                        }
                        Text(stringResource(Res.string.focusui_pending, pending), Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.body2, color = palette.ink)
                        val hint = stringResource(Res.string.desk_ach_claim_scope)
                        DeskButton(onClaim, enabled = !claims.busy) {
                            Glyph(Mark.Gift, hint, modifier = Modifier.size(18.dp))
                            Text(if (claims.busy) stringResource(Res.string.desk_ach_claiming,
                                (claims.checked + 1).coerceAtMost(claims.total), claims.total) else stringResource(Res.string.desk_ach_redeem))
                        }
                    } else if (pending == 0 && unlocked > 0) {
                        Glyph(Mark.Check, tint = palette.accentInk)
                        Text(stringResource(Res.string.desk_ach_all), color = palette.accentInk,
                            style = MaterialTheme.typography.subtitle2)
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val showIcons = maxWidth >= 690.dp * LocalDensity.current.fontScale
                val showClaimed = maxWidth >= 390.dp * LocalDensity.current.fontScale
                if (pending > 0 && maxWidth < 540.dp * LocalDensity.current.fontScale) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        progress()
                        rewards(Modifier.fillMaxWidth(), false)
                    }
                } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f)) { progress() }
                    if (showClaimed) rewards(Modifier, showIcons)
                }
            }
            claims.outcome?.let { result ->
                Divider(color = palette.secondaryLine)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (result.confirmed > 0) Text(stringResource(Res.string.desk_ach_result, result.confirmed),
                            style = MaterialTheme.typography.body2, color = palette.accentInk)
                        if (result.skipped > 0) Text(stringResource(Res.string.desk_ach_skipped, result.skipped),
                            style = MaterialTheme.typography.body2, color = palette.muted)
                        if (result.unconfirmed > 0) Text(stringResource(Res.string.desk_ach_unknown, result.unconfirmed),
                            style = MaterialTheme.typography.body2, color = palette.error)
                    }
                    DeskIconButton(claims::clear) {
                        Glyph(Mark.Close, stringResource(Res.string.desk_ach_clear), tint = palette.muted)
                    }
                }
            }
        }
    }
}
