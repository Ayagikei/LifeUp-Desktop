package net.lifeupapp.app.ui.page.config

import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskOutline
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.component.DeskField
import androidx.compose.desktop.ui.tooling.preview.Preview
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.connectionUrl
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.theme.AccentPresets
import net.lifeupapp.app.ui.theme.AppPalette
import net.lifeupapp.app.ui.theme.ThemeStyle
import net.lifeupapp.app.ui.theme.cardBorder
import net.lifeupapp.app.ui.ConnectionStatus
import net.lifeupapp.app.ui.theme.unimportantText
import net.lifeupapp.app.base.Val
import net.lifeupapp.app.service.MdnsServiceDiscovery
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.ScaffoldState
import net.lifeupapp.app.ui.Strings
import net.lifeupapp.app.ui.text.DesktopLanguage
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.ui.component.AppList
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.component.PageScaffold
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lifeupapp.app.ui.view.openDesktopLink

@Composable
fun ConfigScreen(modifier: Modifier = Modifier, startFocus: (() -> Unit)? = null) {
    val globalStore = AppStore.current
    val model = remember { ConfigStore(globalStore) }
    PageScaffold(modifier = modifier, title = { Text(stringResource(Res.string.module_settings)) }) {
        AppList {
            item {
                AppCard(contentPadding = PaddingValues(0.dp)) {
                    val status = globalStore.connectionStatus.takeIf { model.state.endpoint == globalStore.lastAttempt }
                        ?: ConnectionStatus.IDLE
                    val address = if (status == ConnectionStatus.ONLINE) {
                        stringResource(Res.string.desk_connected, globalStore.ip, globalStore.port)
                    } else null
                    val focus = startFocus.takeUnless { globalStore.isReadyToCall }
                    BoxWithConstraints {
                        val tint = MaterialTheme.colors.primary.copy(alpha = .07f)
                        if (maxWidth >= 720.dp) {
                            Row(Modifier.drawBehind { drawRect(tint, size = Size(size.width * .4f, size.height)) },
                                verticalAlignment = Alignment.CenterVertically) {
                                PairingIntro(status, address, focus, Modifier.weight(.4f))
                                ConnectionFields(model, Modifier.weight(.6f))
                            }
                        } else {
                            Column {
                                PairingIntro(status, address, focus, Modifier.fillMaxWidth().background(tint))
                                ConnectionFields(model, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
            item {
                val scope = rememberCoroutineScope()
                val scaffold = ScaffoldState.current
                val failure = stringResource(Res.string.desktop_link_failed)
                DesktopFeatures {
                    scope.launch {
                        val link = net.lifeupapp.app.ui.view.desktopLinks("https://github.com/Ayagikei/LifeUp-Desktop").single()
                        if (!withContext(Dispatchers.IO) { openDesktopLink(link) }) {
                            scaffold.snackbarHostState.showSnackbar(failure)
                        }
                    }
                }
            }
            item { AppearancePanel() }
            item {
                AppCard {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        net.lifeupapp.app.ui.component.CoverPicker(columns = if (maxWidth >= 620.dp) 4 else 2)
                    }
                }
            }
            item { AppCard { AboutPanel() } }
        }
    }

    // showing the select ip dialog
    if (model.state.isDialogShowing) {
        val scope = rememberCoroutineScope()
        DisposableEffect(globalStore) {
            globalStore.mdnsServiceDiscovery.start(scope)
            onDispose { globalStore.mdnsServiceDiscovery.stop() }
        }
        val config = globalStore.listServerInfo()
        SelectIpDialog(config, onIpSelected = {
            model.updateState { select(it.ip, it.port) }
        }) {
            model.updateState {
                this.copy(isDialogShowing = false)
            }
        }
    }
}

@Composable
internal fun DesktopFeatures(openRepository: () -> Unit) {
    val palette = LocalAppPalette.current
    AppCard(contentPadding = PaddingValues(20.dp)) {
        Subtitle(stringResource(Res.string.desktop_features))
        Spacer16dpH()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val focus: @Composable () -> Unit = {
                FeatureNote(Mark.Focus, stringResource(Res.string.desk_focus_here),
                    stringResource(Res.string.desktop_features_timer)) {
                    Text(stringResource(Res.string.desktop_features_reminder), color = palette.muted,
                        style = MaterialTheme.typography.caption)
                }
            }
            val effects: @Composable () -> Unit = {
                FeatureNote(Mark.Desktop, stringResource(Res.string.computer_editor_title),
                    stringResource(Res.string.desktop_features_items))
            }
            if (maxWidth >= 660.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Box(Modifier.weight(1f)) { focus() }
                    Box(Modifier.weight(1f)) { effects() }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    focus()
                    effects()
                }
            }
        }
        Spacer16dpH()
        Divider(color = palette.border)
        Spacer16dpH()
        FeatureNote(Mark.Link, stringResource(Res.string.desktop_customize),
            stringResource(Res.string.desktop_customize_body)) {
            DeskTextButton(openRepository) { Text(stringResource(Res.string.desktop_repo)) }
        }
    }
}

@Composable
private fun FeatureNote(mark: Mark, title: String, body: String, footer: @Composable () -> Unit = {}) {
    val palette = LocalAppPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).background(palette.accentSoft, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center) {
            Glyph(mark, tint = palette.accentInk)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.subtitle2)
            Text(body, style = MaterialTheme.typography.body2, color = palette.muted)
            footer()
        }
    }
}

@Composable
internal fun PairingIntro(
    status: ConnectionStatus, address: String?, startFocus: (() -> Unit)?, modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    Column(modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(Res.string.desk_phone), style = MaterialTheme.typography.h6)
        PairingArt(status)
        when {
            status.advice != null -> Column(Modifier.fillMaxWidth().background(palette.page, MaterialTheme.shapes.small)
                .padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(status.title), style = MaterialTheme.typography.subtitle2, color = palette.error)
                Text(stringResource(status.advice), style = MaterialTheme.typography.body2)
            }
            address != null -> Text(address, style = MaterialTheme.typography.body2, color = palette.success)
            status == ConnectionStatus.IDLE -> Text(stringResource(Res.string.desk_connect_help), style = MaterialTheme.typography.body2)
        }
        if (startFocus != null) DeskOutline(startFocus) { Text(stringResource(Res.string.desk_focus_without_phone)) }
    }
}

@Composable
private fun ConnectionFields(model: ConfigStore, modifier: Modifier) {
    val globalStore = AppStore.current
    val state = model.state
    val current = globalStore.isReadyToCall && state.endpoint == connectionUrl(globalStore.ip, globalStore.port)
    val valid = state.endpoint != null && state.apiToken.trim().all { it.code in 32..126 }
    var help by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf(false) }
    if (pairing) PairingDialog({ pairing = false }) { endpoint ->
        model.updateState { select(endpoint.ip, endpoint.port, fromQr = true) }
        pairing = false
    }
    Column(modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Subtitle(stringResource(Res.string.utilityui_details), Modifier.weight(1f))
            DeskTextButton({ pairing = true }) { Text(stringResource(Res.string.desk_pair_title)) }
            Spacer(Modifier.width(6.dp))
            DeskOutline(onClick = { model.updateState { copy(isDialogShowing = true) } }) {
                Icon(Icons.Default.Search, null, Modifier.size(17.dp))
                Text(Strings.auto_detect)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DeskField(state.address, {
                model.updateState { editAddress(it) }
            }, Modifier.weight(1.7f).onFocusChanged { focus ->
                if (!focus.isFocused) model.updateState { finishAddress() }
            }, singleLine = true, label = { Text(Strings.ip_address) })
            DeskField(state.port, { model.updateState { copy(port = it, selected = false, apiToken = if (port != it) "" else apiToken) } },
                Modifier.weight(1f), singleLine = true, label = { Text(Strings.server_port) })
        }
        if (state.selected && !current) {
            val message = if (globalStore.isReadyToCall) Res.string.desk_endpoint_ready else Res.string.desk_pair_found
            Text(stringResource(message, "${state.address}:${state.port}"), color = LocalAppPalette.current.accentInk,
                style = MaterialTheme.typography.caption)
        }
        DeskField(state.apiToken, { model.updateState { copy(apiToken = it) } },
            Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            label = { Text(stringResource(Res.string.desk_password)) })
        Text(stringResource(Res.string.utilityui_privacy), style = MaterialTheme.typography.caption,
            color = MaterialTheme.colors.unimportantText)
        if (state.address.isNotEmpty() && !valid) {
            Text(stringResource(Res.string.desk_bad_address), color = MaterialTheme.colors.error, style = MaterialTheme.typography.body2)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            DeskButton(onClick = model::connect, enabled = valid && !globalStore.connecting) {
                Text(stringResource(when {
                    globalStore.connecting -> Res.string.desk_connecting
                    state.endpoint == globalStore.lastAttempt && globalStore.connectionIssue -> Res.string.desk_connection_retry
                    else -> Res.string.desk_connect
                }))
            }
            DeskTextButton(onClick = { help = !help }) {
                Text(stringResource(Res.string.troubleshooting))
                Icon(if (help) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
            }
        }
        if (help) Text(stringResource(Res.string.troubleshooting_body), style = MaterialTheme.typography.body2)
    }
}

@Composable
private fun AppearancePanel() {
    val store = AppStore.current
    AppCard {
        LanguagePicker(store.language, store.startupLanguage, store::selectLanguage)
        Spacer16dpH()
        Subtitle(stringResource(Res.string.appearance))
        Spacer8dpH()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (style in listOf(ThemeStyle.MODERN, ThemeStyle.JOURNAL)) {
                ThemeChoice(style, store.themeStyle == style, Modifier.weight(1f)) { store.updateThemeStyle(style) }
            }
        }
        Spacer8dpH()
        Text(stringResource(Res.string.utilityui_dark), style = MaterialTheme.typography.caption,
            color = MaterialTheme.colors.unimportantText)
        Spacer16dpH()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Subtitle(stringResource(Res.string.theme_accent), Modifier.weight(1f))
            DeskTextButton(onClick = { store.updateAccent(0) }) { Text(stringResource(Res.string.desk_reset)) }
        }
        AccentRow(store.accentArgb, MaterialTheme.colors.primary, { store.updateAccent(it) },
            stringResource(Res.string.theme_accent_custom))
    }
}

@Composable
internal fun LanguagePicker(selected: DesktopLanguage, active: DesktopLanguage, select: (DesktopLanguage) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val system = stringResource(Res.string.desktop_language_system)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Subtitle(stringResource(Res.string.desktop_language), Modifier.weight(1f))
        Box {
            DeskOutline({ expanded = true }) {
                Text(selected.nativeName.ifEmpty { system })
                net.lifeupapp.app.ui.component.Glyph(net.lifeupapp.app.ui.component.Mark.Down)
            }
            DropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 348.dp)) {
                DesktopLanguage.entries.forEach { option ->
                    DropdownMenuItem({
                        expanded = false
                        select(option)
                    }) {
                        Text(option.nativeName.ifEmpty { system }, Modifier.weight(1f))
                        if (option == selected) net.lifeupapp.app.ui.component.Glyph(net.lifeupapp.app.ui.component.Mark.Check)
                    }
                }
            }
        }
    }
    if (selected != active) Text(stringResource(Res.string.desktop_language_restart),
        style = MaterialTheme.typography.body2, color = LocalAppPalette.current.accentInk)
}

@Composable
private fun AboutPanel() {
    val globalStore = AppStore.current
    val coroutineScope = rememberCoroutineScope()
    val updater = globalStore.updater
    Subtitle(Strings.base_version)
    Spacer8dpH()
    Text(
        text = if (Val.AppVersion.isUnknown()) stringResource(Res.string.desk_ui_local)
            else stringResource(Res.string.desk_ui_desktop_version, Val.AppVersion.version),
        color = MaterialTheme.colors.unimportantText,
        style = MaterialTheme.typography.body2
    )
    globalStore.cloudInfo?.let { info ->
        Spacer8dpH()
        Text(
            stringResource(Res.string.desk_versions, info.appVersionName, info.cloudVersionName ?: "—"),
            color = MaterialTheme.colors.unimportantText,
            style = MaterialTheme.typography.body2
        )
    }
    Spacer8dpH()
    val scaffoldState = ScaffoldState.current
    val openFailure = stringResource(Res.string.desk_update_open_failed)
    val checkFailure = stringResource(Res.string.desk_error)
    val openFallback: (String?) -> Unit = { raw ->
        val link = updateLink(raw)
        if (link != null) {
            coroutineScope.launch {
                val opened = withContext(Dispatchers.IO) { openDesktopLink(link) }
                if (!opened) scaffoldState.snackbarHostState.showSnackbar(openFailure)
            }
        }
    }
    when (val updateState = updater.state) {
        is net.lifeupapp.app.service.update.DesktopUpdateState.Checking -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(stringResource(Res.string.desk_update_checking), style = MaterialTheme.typography.body2,
                    color = MaterialTheme.colors.unimportantText)
            }
        }
        is net.lifeupapp.app.service.update.DesktopUpdateState.Downloading -> {
            val pct = updateState.progress?.let { (it * 100f).toInt().coerceIn(0, 100) }
            val label = if (pct != null) {
                stringResource(Res.string.desk_update_downloading_progress, updateState.version, pct)
            } else {
                stringResource(Res.string.desk_update_downloading, updateState.version)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
                if (updateState.progress != null) {
                    LinearProgressIndicator(progress = updateState.progress, modifier = Modifier.fillMaxWidth(0.6f))
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(0.6f))
                }
                if (updateLink(updateState.fallbackUrl) != null) {
                    DeskTextButton(onClick = { openFallback(updateState.fallbackUrl) }) {
                        Text(stringResource(Res.string.desk_update_open_page))
                    }
                }
            }
        }
        is net.lifeupapp.app.service.update.DesktopUpdateState.ReadyToRestart -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(Res.string.desk_update_ready, updateState.version),
                    style = MaterialTheme.typography.body2,
                    color = LocalAppPalette.current.accentInk
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DeskButton(onClick = { globalStore.onRequestRestartForUpdate?.invoke() }) {
                        Text(stringResource(Res.string.desk_update_restart))
                    }
                    if (updateLink(updateState.fallbackUrl) != null) {
                        DeskTextButton(onClick = { openFallback(updateState.fallbackUrl) }) {
                            Text(stringResource(Res.string.desk_update_open_page))
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = updater.autoApplyOnExit,
                        onCheckedChange = { updater.setAutoApply(it) },
                    )
                    Text(
                        stringResource(Res.string.desk_update_auto_exit),
                        style = MaterialTheme.typography.caption,
                        color = MaterialTheme.colors.unimportantText
                    )
                }
            }
        }
        is net.lifeupapp.app.service.update.DesktopUpdateState.ManualOnly -> {
            val link = updateLink(updateState.fallbackUrl)
            if (link != null) {
                DeskButton(onClick = { openFallback(updateState.fallbackUrl) }) {
                    Text(Strings.about_update_button)
                }
            } else {
                Text(stringResource(Res.string.desk_update_unavailable), color = MaterialTheme.colors.error)
                DeskOutline(
                    onClick = {
                        coroutineScope.launch {
                            val result = updater.check(manual = true)
                            updater.legacyUpdateInfo?.let { globalStore.updateInfo = it }
                            if (result is net.lifeupapp.app.service.update.DesktopUpdateState.Failed) {
                                scaffoldState.snackbarHostState.showSnackbar(checkFailure)
                            } else if (result is net.lifeupapp.app.service.update.DesktopUpdateState.UpToDate) {
                                scaffoldState.snackbarHostState.showSnackbar(Strings.getAboutMessageNoUpdate())
                            }
                        }
                    }
                ) { Text(Strings.about_check_updates_button) }
            }
        }
        is net.lifeupapp.app.service.update.DesktopUpdateState.Idle,
        is net.lifeupapp.app.service.update.DesktopUpdateState.UpToDate,
        is net.lifeupapp.app.service.update.DesktopUpdateState.Failed -> {
            DeskOutline(
                onClick = {
                    coroutineScope.launch {
                        val result = updater.check(manual = true)
                        updater.legacyUpdateInfo?.let { globalStore.updateInfo = it }
                        if (result is net.lifeupapp.app.service.update.DesktopUpdateState.Failed) {
                            scaffoldState.snackbarHostState.showSnackbar(checkFailure)
                        } else if (result is net.lifeupapp.app.service.update.DesktopUpdateState.UpToDate) {
                            scaffoldState.snackbarHostState.showSnackbar(Strings.getAboutMessageNoUpdate())
                        }
                    }
                }
            ) {
                Text(Strings.about_check_updates_button)
            }
        }
    }
    Spacer16dpH()
    Subtitle(Strings.license)
    Spacer8dpH()
    Text(
        Strings.license_desc,
        color = MaterialTheme.colors.unimportantText,
        style = MaterialTheme.typography.body2
    )
}

/**
 * Dialog for showing discovered ips
 */
@Composable
internal fun SelectIpDialog(
    ips: List<MdnsServiceDiscovery.IpAndPort>,
    onIpSelected: (MdnsServiceDiscovery.IpAndPort) -> Unit,
    onCloseClicked: () -> Unit
) {
    Dialog(
        title = Strings.auto_detect_dialog_title,
        onCloseRequest = onCloseClicked,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(stringResource(Res.string.desk_pair_search))
            }
            if (ips.isEmpty()) Text(Strings.auto_detect_dialog_empty_desc, color = LocalAppPalette.current.muted)
            ips.forEach {
                DeskTextButton(onClick = {
                    onIpSelected(it)
                }) {
                    Text(it.toString())
                }
            }
        }
    }
}


@Composable
private fun AccentRow(
    selected: Int,
    fallback: androidx.compose.ui.graphics.Color,
    onPick: (Int) -> Unit,
    customLabel: String,
) {
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val current = if (selected == 0) fallback.toArgb() else selected
        AccentPresets.forEach { color ->
            val argb = color.toArgb()
            val on = current == argb
            val label = stringResource(Res.string.utilityui_color, "#%08X".format(argb).removeRange(1, 3))
            Box(
                Modifier
                    .padding(vertical = 4.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = label }
                    .border(
                        width = if (on) 2.dp else 1.dp,
                        color = if (on) MaterialTheme.colors.onSurface else MaterialTheme.colors.unimportantText,
                        shape = CircleShape
                    )
                    .selectable(on, role = Role.RadioButton) { onPick(argb) }
                    .padding(4.dp).background(color, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (on) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colors.onPrimary)
            }
        }
        DeskOutline(
            onClick = {
                val start = java.awt.Color(current, true)
                javax.swing.SwingUtilities.invokeLater {
                    val picked = javax.swing.JColorChooser.showDialog(null, customLabel, start)
                    if (picked != null) onPick(picked.rgb)
                }
            }
        ) {
            if (selected != 0 && AccentPresets.none { it.toArgb() == current }) {
                Box(Modifier.size(18.dp).background(MaterialTheme.colors.primary, CircleShape)
                    .border(1.dp, MaterialTheme.colors.unimportantText, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colors.onPrimary)
                }
            }
            Text(customLabel)
        }
    }
}

@Composable
private fun ThemeChoice(style: ThemeStyle, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colors
    val palette = AppPalette.resolve(style, dark = !colors.isLight)
    val shape = MaterialTheme.shapes.small
    Row(
        modifier.clip(shape).background(if (selected) colors.primary.copy(alpha = .05f) else colors.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) LocalAppPalette.current.accentInk else colors.cardBorder, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.size(68.dp, 48.dp).clip(shape).background(palette.desk).border(1.dp, palette.border, shape)) {
            Column(Modifier.width(21.dp).fillMaxHeight().background(palette.sidebar).padding(4.dp)) {
                Box(Modifier.size(7.dp).background(palette.accent, CircleShape))
                Spacer4dpH()
                Box(Modifier.fillMaxWidth().height(6.dp).background(palette.accentSoft, shape))
            }
            Column(Modifier.padding(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.width(22.dp).height(4.dp).background(palette.ink, shape))
                repeat(2) {
                    Row(Modifier.fillMaxWidth().height(12.dp).background(palette.page, shape).padding(3.dp)) {
                        Box(Modifier.size(6.dp).background(palette.accent, CircleShape))
                        Box(Modifier.padding(start = 4.dp).width(19.dp).height(4.dp).background(palette.border, shape))
                    }
                }
            }
        }
        Text(stringResource(if (style == ThemeStyle.MODERN) Res.string.theme_modern else Res.string.theme_journal),
            modifier = Modifier.weight(1f), style = MaterialTheme.typography.subtitle2)
        if (selected) Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp), tint = LocalAppPalette.current.accentInk)
    }
}

@Composable
fun Subtitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.subtitle1)
}

@Composable
fun Spacer24dpH() {
    Spacer(Modifier.height(24.dp))
}


@Composable
fun Spacer16dpH() {
    Spacer(Modifier.height(16.dp))
}

@Composable
fun Spacer16dpW() {
    Spacer(Modifier.width(16.dp))
}

@Composable
fun Spacer4dpH() {
    Spacer(Modifier.height(4.dp))
}

@Composable
fun Spacer8dpH() {
    Spacer(Modifier.height(8.dp))
}

@Composable
fun Spacer8dpWH() {
    Spacer(Modifier.size(8.dp))
}


@Preview
@Composable
fun configContentPreview() {
    ConfigScreen()
}
