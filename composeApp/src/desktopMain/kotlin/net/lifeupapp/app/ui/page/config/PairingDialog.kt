package net.lifeupapp.app.ui.page.config

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.service.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource
import java.io.IOException
import java.net.Inet4Address

@Composable
internal fun PairingDialog(close: () -> Unit, received: (MdnsServiceDiscovery.IpAndPort) -> Unit) {
    var refresh by remember { mutableStateOf(0) }
    var addresses by remember(refresh) { mutableStateOf<List<Inet4Address>?>(null) }
    var selected by remember(refresh) { mutableStateOf(0) }
    LaunchedEffect(refresh) { addresses = withContext(Dispatchers.IO) { localLanAddresses() } }
    Dialog(stringResource(Res.string.desk_pair_title), close) {
        val options = addresses
        val address = options?.getOrNull(selected)
        val colors = LocalAppPalette.current
        var code by remember(address, refresh) { mutableStateOf<String?>(null) }
        var failed by remember(address, refresh) { mutableStateOf(false) }
        var seconds by remember(address, refresh) { mutableStateOf(PAIR_SECONDS) }
        LaunchedEffect(address, refresh) {
            if (address == null) return@LaunchedEffect
            try {
                val result = DesktopPairing(address).listen { code = it }
                if (result == null) seconds = 0 else received(result)
            } catch (_: IOException) {
                failed = true
            } catch (_: SecurityException) {
                failed = true
            }
        }
        LaunchedEffect(code) {
            if (code != null) while (seconds > 0) {
                delay(1000)
                seconds = (seconds - 1).coerceAtLeast(0)
            }
        }
        AppCard(contentPadding = PaddingValues(24.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(Res.string.desk_pair_title), style = MaterialTheme.typography.h6)
                Text(stringResource(Res.string.desk_pair_help), style = MaterialTheme.typography.body2)
                if (!options.isNullOrEmpty()) {
                    Text(stringResource(Res.string.desk_pair_local), color = colors.muted, style = MaterialTheme.typography.caption)
                    if (options.size == 1) Text(options.first().hostAddress)
                    else SegmentedChoice(options.map { it.hostAddress }, selected, { selected = it })
                }
                when {
                    failed -> Text(stringResource(Res.string.desk_pair_error), color = colors.error)
                    options?.isEmpty() == true -> Text(stringResource(Res.string.desk_pair_none))
                    seconds == 0 -> Text(stringResource(Res.string.desk_pair_expired))
                    code == null -> CircularProgressIndicator(Modifier.size(26.dp))
                    else -> {
                        PairingQr(requireNotNull(code), stringResource(Res.string.desk_pair_title), Modifier.size(270.dp))
                        Text(stringResource(Res.string.desk_pair_wait, seconds), color = colors.accentInk)
                    }
                }
                Text(stringResource(Res.string.desk_pair_info), color = colors.muted, style = MaterialTheme.typography.body2)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DeskTextButton(close) { Text(stringResource(Res.string.cancel)) }
                    DeskOutline({ refresh++ }) { Text(stringResource(Res.string.desk_pair_retry)) }
                }
            }
        }
    }
}
