package net.lifeupapp.app

import androidx.compose.desktop.ui.tooling.preview.Preview
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toArgb
import net.lifeupapp.app.ui.theme.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.ExperimentalUnitApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import lifeupdesktop.composeapp.generated.resources.*
import lifeupdesktop.composeapp.generated.resources.Res
import lifeupdesktop.composeapp.generated.resources.desk_data
import lifeupdesktop.composeapp.generated.resources.module_history
import lifeupdesktop.composeapp.generated.resources.module_synthesis
import lifeupdesktop.composeapp.generated.resources.module_pomodoro
import lifeupdesktop.composeapp.generated.resources.module_templates
import lifeupdesktop.composeapp.generated.resources.connection_online
import lifeupdesktop.composeapp.generated.resources.desk_ui_no_phone
import lifeupdesktop.composeapp.generated.resources.desk_balance_previous
import lifeupdesktop.composeapp.generated.resources.desk_connection_issue
import lifeupdesktop.composeapp.generated.resources.coins_count
import net.lifeupapp.app.base.navcontroller.NavController
import net.lifeupapp.app.base.navcontroller.NavigationHost
import net.lifeupapp.app.base.navcontroller.composable
import net.lifeupapp.app.base.navcontroller.rememberNavController
import net.lifeupapp.app.ui.component.DesktopShortcuts
import net.lifeupapp.app.ui.component.LocalApiCapabilities
import net.lifeupapp.app.ui.component.LocalDesktopShortcuts
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudEvents
import net.lifeupapp.app.ui.LocalCloudEvents
import net.lifeupapp.app.ui.ObserveCloudEvents
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.ScaffoldState
import net.lifeupapp.app.ui.page.Screen
import net.lifeupapp.app.ui.page.achievement.AchievementScreen
import net.lifeupapp.app.ui.page.config.ConfigScreen
import net.lifeupapp.app.ui.page.feelings.FeelingsScreen
import net.lifeupapp.app.ui.page.history.HistoryScreen
import net.lifeupapp.app.ui.page.item.ShopScreen
import net.lifeupapp.app.ui.page.list.TasksScreen
import net.lifeupapp.app.ui.page.pomodoro.PomodoroScreen
import net.lifeupapp.app.ui.page.save.SaveScreen
import net.lifeupapp.app.ui.page.status.StatusScreen
import net.lifeupapp.app.ui.page.synthesis.SynthesisScreen
import net.lifeupapp.app.ui.page.template.TemplateContent
import net.lifeupapp.app.ui.text.StringText
import net.lifeupapp.app.ui.shell.AppSidebar
import net.lifeupapp.app.ui.view.fakeDialog
import org.jetbrains.compose.resources.stringResource
import java.awt.Toolkit
import java.awt.event.WindowEvent
import javax.swing.UIManager
import kotlin.system.exitProcess

@ExperimentalUnitApi
@Composable
@Preview
fun app(window: java.awt.Window? = null, closing: Boolean = false, close: (Boolean) -> Unit = {}) {
    val coroutineScope: CoroutineScope = rememberCoroutineScope()
    val globalStore = remember { AppStoreImpl(coroutineScope) }
    var unsaved by remember { mutableStateOf(false) }
    LaunchedEffect(closing) {
        if (closing) {
            if (globalStore.desktopFocus.flush()) close(true)
            else {
                unsaved = true
                close(false)
            }
        }
    }
    val shortcuts = LocalDesktopShortcuts.current ?: remember { DesktopShortcuts() }
    AppTheme(style = globalStore.themeStyle, accentArgb = globalStore.accentArgb) {
        if (unsaved) {
            AlertDialog(
                onDismissRequest = { unsaved = false },
                title = { Text(stringResource(Res.string.desk_focus_unsaved)) },
                text = { Text(stringResource(Res.string.desk_focus_exit_explain)) },
                confirmButton = {
                    net.lifeupapp.app.ui.component.DeskButton({
                        coroutineScope.launch { if (globalStore.desktopFocus.flush()) close(true) }
                    }) { Text(stringResource(Res.string.tmx_retry)) }
                },
                dismissButton = {
                    net.lifeupapp.app.ui.component.DeskTextButton({ close(true) }) {
                        Text(stringResource(Res.string.desk_focus_discard_exit), color = MaterialTheme.colors.error)
                    }
                    net.lifeupapp.app.ui.component.DeskOutline({ unsaved = false }) {
                        Text(stringResource(Res.string.cancel))
                    }
                }
            )
        }
        val palette = LocalAppPalette.current
        val cover = globalStore.coverStyle
        val accent = if (contrast(palette.accent, androidx.compose.ui.graphics.Color.White) >= 3f) palette.accent
            else AppPalette.resolve(globalStore.themeStyle, false).accent
        val brand = remember(cover, accent) { desktopIcon(cover, accent.toArgb()) }
        LaunchedEffect(window, brand) { if (window != null) setDesktopIcon(window, brand) }
        val scaffoldState: ScaffoldState = rememberScaffoldState()
        val timer = globalStore.desktopFocus.journal?.timer
        var wasRunning by remember { mutableStateOf(false) }
        val timerDone = stringResource(Res.string.desk_focus_finished)
        LaunchedEffect(timer?.running) {
            if (wasRunning && timer?.active == false && globalStore.desktopFocus.completedCountdown) {
                wasRunning = false
                scaffoldState.snackbarHostState.showSnackbar(timerDone)
            }
            wasRunning = timer?.running == true
        }

        val navController by rememberNavController(
            startDestination =
                if (globalStore.ip.isNotBlank()) {
                    Screen.Tasks.route
                } else {
                    Screen.Config.route
                }
        )
        var selectedItem by remember { mutableStateOf(if (globalStore.ip.isNotBlank()) 0 else 10) }

        CompositionLocalProvider(
            LocalDesktopShortcuts provides shortcuts,
            AppStore provides globalStore,
            LocalCloudEvents provides remember(net.lifeupapp.app.base.OkHttpClientHolder.generation) { CloudEvents() },
            LocalApiCapabilities provides globalStore.cloudInfo?.capabilities.orEmpty(),
            ScaffoldState provides scaffoldState,
        ) {
            val destinations = listOf(
                StringText.module_tasks,
                stringResource(Res.string.module_history),
                StringText.module_status,
                StringText.module_shop,
                StringText.module_achievements,
                stringResource(Res.string.module_synthesis),
                StringText.module_feelings,
                stringResource(Res.string.module_pomodoro),
                stringResource(Res.string.module_templates),
                stringResource(Res.string.desk_data),
                StringText.module_settings
            )
            val disconnected = stringResource(lifeupdesktop.composeapp.generated.resources.Res.string.desk_opening)
            fun go(index: Int) {
                if (index != 10 && index != 7 && !globalStore.isReadyToCall) {
                    coroutineScope.launch { scaffoldState.snackbarHostState.showSnackbar(disconnected) }
                    navController.navigate(Screen.Config.route)
                    selectedItem = 10
                    return
                }
                selectedItem = index
                when (index) {
                    0 -> navController.navigate(Screen.Tasks.route)
                    1 -> navController.navigate(Screen.History.route)
                    2 -> navController.navigate(Screen.Status.route)
                    3 -> navController.navigate(Screen.Shop.route)
                    4 -> navController.navigate(Screen.Achievements.route)
                    5 -> navController.navigate(Screen.Synthesis.route)
                    6 -> navController.navigate(Screen.Feelings.route)
                    7 -> navController.navigate(Screen.Pomodoro.route)
                    8 -> navController.navigate(Screen.Templates.route)
                    9 -> navController.navigate(Screen.Save.route)
                    10 -> navController.navigate(Screen.Config.route)
                }
            }
            LaunchedEffect(globalStore.connecting, globalStore.isReadyToCall, selectedItem) {
                if (selectedItem != 7 && !globalStore.isReadyToCall && !globalStore.connecting) go(10)
                if (globalStore.isReadyToCall && selectedItem !in setOf(2, 3, 7, 10)) globalStore.refreshWalletOnNavigation()
            }
            Scaffold(
                scaffoldState = scaffoldState,
                backgroundColor = MaterialTheme.colors.background,
                modifier = Modifier.onPreviewKeyEvent { event ->
                    if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (shortcuts.handle(event)) return@onPreviewKeyEvent true
                    val key = event.key
                    val digit = when (key) {
                        androidx.compose.ui.input.key.Key.One -> 0
                        androidx.compose.ui.input.key.Key.Two -> 1
                        androidx.compose.ui.input.key.Key.Three -> 2
                        androidx.compose.ui.input.key.Key.Four -> 3
                        androidx.compose.ui.input.key.Key.Five -> 4
                        androidx.compose.ui.input.key.Key.Six -> 5
                        androidx.compose.ui.input.key.Key.Seven -> 6
                        androidx.compose.ui.input.key.Key.Eight -> 7
                        androidx.compose.ui.input.key.Key.Nine -> 8
                        androidx.compose.ui.input.key.Key.Zero -> 9
                        else -> null
                    }
                    when {
                        (event.isCtrlPressed || event.isMetaPressed) && digit != null -> {
                            go(digit)
                            true
                        }
                        (event.isCtrlPressed || event.isMetaPressed) && (key == androidx.compose.ui.input.key.Key.Comma) -> {
                            go(10)
                            true
                        }
                        else -> false
                    }
                }
            ) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    var collapsed by remember { mutableStateOf(false) }
                    val compact = maxWidth < 856.dp
                    val shortWindow = maxHeight < 820.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val showGrowth = !compact && !collapsed && globalStore.isReadyToCall
                    ObserveCloudEvents(showGrowth)
                    LaunchedEffect(showGrowth, selectedItem) {
                        if (showGrowth && selectedItem != 2) globalStore.skillDirectory.request()
                    }
                    Row(Modifier.fillMaxSize()) {
                        AppSidebar(
                            brand = remember(brand) { brand.toComposeImageBitmap() },
                            pixel = cover.pixel,
                            dense = shortWindow,
                            timer = globalStore.desktopFocus.journal?.timer,
                            collapsed = compact || collapsed,
                            onCollapse = if (compact) null else ({ collapsed = !collapsed }),
                            title = StringText.appName,
                            items = destinations,
                            selectedItem = selectedItem,
                            coinValue = globalStore.coinValue,
                            highlights = globalStore.skillDirectory.highest,
                            connected = globalStore.coinValue != null && !globalStore.connectionIssue,
                            connectionLabel = stringResource(when {
                                globalStore.connectionIssue -> Res.string.desk_connection_issue
                                globalStore.coinValue != null -> Res.string.connection_online
                                else -> Res.string.desk_ui_no_phone
                            }),
                            coinLabel = globalStore.coinValue?.let {
                                stringResource(if (globalStore.connectionIssue) Res.string.desk_balance_previous
                                    else Res.string.coins_count, it)
                            } ?: "—",
                            onItemSelected = { index -> go(index) }
                        )
                        Box(Modifier.fillMaxSize()) {
                            if (selectedItem == 10 || selectedItem == 7 || globalStore.isReadyToCall) {
                                CustomNavigationHost(navController) { go(7) }
                            } else {
                                androidx.compose.material.CircularProgressIndicator(Modifier.align(Alignment.Center))
                            }
                        }
                    }
                }
            }

            val dialogStatus = globalStore.dialogStatus
            if (dialogStatus != null) {
                fakeDialog(dialogStatus)
            }
        }
    }
}


@Composable
fun CustomNavigationHost(
    navController: NavController, startFocus: (() -> Unit)? = null
) {
    NavigationHost(navController) {
        composable(Screen.Tasks.route) { TasksScreen() }
        composable(Screen.History.route) { HistoryScreen() }
        composable(Screen.Status.route) { StatusScreen() }
        composable(Screen.Shop.route) { ShopScreen() }
        composable(Screen.Achievements.route) { AchievementScreen() }
        composable(Screen.Synthesis.route) { SynthesisScreen() }
        composable(Screen.Feelings.route) { FeelingsScreen() }
        composable(Screen.Pomodoro.route) { PomodoroScreen() }
        composable(Screen.Templates.route) { TemplateContent() }
        composable(Screen.Save.route) { SaveScreen() }
        composable(Screen.Config.route) { ConfigScreen(startFocus = startFocus) }
    }.build()
}


@OptIn(ExperimentalUnitApi::class, ExperimentalComposeUiApi::class)
fun main() {
    var lastError: Throwable? by mutableStateOf(null)

    application(exitProcessOnExit = false) {
        if (System.getProperty("os.name").startsWith("Windows")) {
            // To fix the window crash issue: https://github.com/JetBrains/compose-jb/issues/610
            System.setProperty("skiko.renderApi", "OPENGL")
        }
        // get native dialog UI
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())

        CompositionLocalProvider(
            LocalWindowExceptionHandlerFactory provides WindowExceptionHandlerFactory { window ->
                WindowExceptionHandler {
                    lastError = it
                    window.dispatchEvent(WindowEvent(window, WindowEvent.WINDOW_CLOSING))
                    // throw it
                    throw it
                }
            }
        ) {
            // sum better window size
            val screenSize = Toolkit.getDefaultToolkit().screenSize
            val width = screenSize.width
            val height = screenSize.height
            val windowWidth = minOf(1180, (width * 0.88).toInt())
            val windowHeight = minOf(860, (height * 0.87).toInt())

            val shortcuts = remember { DesktopShortcuts() }
            var closing by remember { mutableStateOf(false) }
            Window(
                onPreviewKeyEvent = shortcuts::handle,
                onCloseRequest = { closing = true },
                title = "LifeUp",
                state = rememberWindowState(
                    position = WindowPosition(alignment = Alignment.Center),
                    size = DpSize(windowWidth.dp, windowHeight.dp)
                )
            ) {
                LaunchedEffect(window) { window.minimumSize = java.awt.Dimension(640, 480) }
                CompositionLocalProvider(LocalDesktopShortcuts provides shortcuts) { app(window, closing) { if (it) exitApplication() else closing = false } }
            }
        }
    }

    // friendly error report
    // refer to: https://github.com/JetBrains/compose-jb/issues/663 && https://github.com/JetBrains/compose-jb/issues/1764
    if (lastError != null) {
        singleWindowApplication(
            state = WindowState(width = 200.dp, height = Dp.Unspecified),
            exitProcessOnExit = false
        ) {
            Text(
                lastError?.stackTraceToString() ?: "Unknown error",
                Modifier.padding(8.dp).verticalScroll(
                    rememberScrollState()
                )
            )
        }
        exitProcess(1)
    } else {
        exitProcess(0)
    }
}

