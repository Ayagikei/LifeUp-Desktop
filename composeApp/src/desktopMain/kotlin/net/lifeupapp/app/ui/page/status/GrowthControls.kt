package net.lifeupapp.app.ui.page.status

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.LocalAppPalette
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import net.lifeupapp.app.ui.AppStoreImpl
import kotlinx.serialization.json.*
import org.jetbrains.compose.resources.StringResource

internal suspend fun <T> request(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

internal fun actionSucceeded(api: String, result: String?) = when (api) {
    "deposit", "withdraw" -> result == "true"
    "synthesize", "synthesis_formula", "shop_settings" -> result == "0"
    else -> true
}

internal class GrowthActions(private val scope: CoroutineScope, private val reload: () -> Unit) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var completed by mutableStateOf(false)
        private set

    var actualSetting by mutableStateOf<String?>(null)
        private set
    var craftResult by mutableStateOf<String?>(null)
        private set

    fun clear() {
        actualSetting = null
        craftResult = null
        completed = false
        error = null
    }

    fun send(api: String, params: List<Pair<String, String>>, done: () -> Unit = {}) {
        if (busy) return
        clear()
        busy = true
        scope.launch {
            try {
                request { ApiServiceImpl.callApiWithResult(api, params).rawData }
                    .onSuccess { data ->
                        val result = (data["result"] as? JsonPrimitive)?.contentOrNull
                        if (actionSucceeded(api, result)) {
                            if (api == "synthesize") craftResult = (data["synthesisResults"] as? JsonPrimitive)?.contentOrNull
                            if (api == "shop_settings") {
                                val key = params.first { it.first == "key" }.second
                                actualSetting = request {
                                    val response = ApiServiceImpl.callApiWithResult(api, listOf("query" to "true"))
                                    (response.rawData[key] as? JsonPrimitive)?.contentOrNull
                                }.getOrNull().orEmpty()
                            }
                            done()
                            completed = true
                            reload()
                        } else {
                            error = (data["desc"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                        }
                    }
                    .onFailure { error = it.message.orEmpty() }
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun Feedback(actions: GrowthActions) {
    if (actions.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    actions.error?.let {
        Text(stringResource(Res.string.growthx_failed) + " " + it, color = MaterialTheme.colors.error)
    }
    if (actions.completed) {
        val actual = actions.actualSetting
        Text(when (actual) {
            null -> stringResource(Res.string.growthx_done)
            "" -> stringResource(Res.string.desk_uncertain)
            else -> stringResource(Res.string.desk_actual, actual)
        }, color = LocalAppPalette.current.accentInk)
    }
}

@Composable
internal fun GrowthForm(title: String, actions: GrowthActions, close: () -> Unit, body: @Composable () -> Unit) {
    Dialog(title, onCloseRequest = { if (!actions.busy) { actions.clear(); close() } }) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            body()
            Feedback(actions)
        }
    }
}

@Composable
internal fun FormActions(content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Divider(color = LocalAppPalette.current.border)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
internal fun FormLabel(label: StringResource) {
    Text(stringResource(label), style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
}

@Composable
internal fun Field(
    value: String,
    label: StringResource,
    modifier: Modifier = Modifier,
    valid: Boolean = true,
    multiline: Boolean = false,
    change: (String) -> Unit,
) {
    DeskField(value, change, modifier.fillMaxWidth(), singleLine = !multiline,
        minLines = if (multiline) 3 else 1, isError = !valid, label = { Text(stringResource(label)) })
}

internal data class ItemLine(val id: Long? = null, val count: String = "1")

internal fun List<ItemLine>.validLines(): Boolean = all {
    (it.id ?: 0) > 0 && (it.count.toIntOrNull() ?: 0) > 0
} && distinctBy { it.id }.size == size

internal fun List<ItemLine>.toItemJson(): String {
    require(validLines())
    return buildJsonArray {
        for (row in this@toItemJson) addJsonObject {
            put("item_id", requireNotNull(row.id))
            put("amount", row.count.toInt())
        }
    }.toString()
}

@Composable
internal fun ItemLines(
    label: StringResource,
    rows: List<ItemLine>,
    options: List<PickerOption>,
    showDivider: Boolean = true,
    change: (List<ItemLine>) -> Unit,
) {
    if (showDivider) Divider(color = LocalAppPalette.current.border)
    Text(stringResource(label), style = MaterialTheme.typography.subtitle1)
    if (options.isEmpty()) Text(stringResource(Res.string.growthx_none))
    rows.forEachIndexed { i, row ->
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FormLabel(Res.string.growthx_item)
                val others = rows.mapNotNull { it.id }.toSet() - row.id
                NamePicker(options.filter { it.id !in others }, row.id, { id ->
                    change(rows.toMutableList().apply { set(i, row.copy(id = id)) })
                }, allowClear = false)
                if (row.id != null && options.isNotEmpty() && options.none { it.id == row.id }) Text(stringResource(Res.string.growthx_missing))
            }
            Field(row.count, Res.string.formula_amount, Modifier.weight(0.45f), (row.count.toIntOrNull() ?: 0) > 0) {
                change(rows.toMutableList().apply { set(i, row.copy(count = it)) })
            }
            DeskIconButton({ change(rows.toMutableList().apply { removeAt(i) }) }) {
                Icon(Icons.Default.Close, stringResource(Res.string.growthx_remove))
            }
        }
    }
    DeskOutline({ change(rows + ItemLine()) }, enabled = options.isNotEmpty() && rows.validLines() && rows.size < options.size) {
        Icon(Icons.Default.Add, null, Modifier.size(16.dp))
        Text(stringResource(Res.string.growthx_add_item))
    }
}

internal suspend fun shopOptions() = ApiServiceImpl.getAllItems().mapNotNull { item ->
    item.id?.let { PickerOption(it, item.name) }
}.distinctBy { it.id }

@Composable
internal fun LoadMessage(loading: Boolean, error: String?, retry: () -> Unit) {
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (error != null) {
        Text(stringResource(Res.string.growthx_load) + " " + error, color = MaterialTheme.colors.error)
        DeskOutline(retry) { Text(stringResource(Res.string.growthx_refresh)) }
    }
}

internal abstract class GrowthStore<T>(
    private val scope: CoroutineScope,
    protected val global: AppStoreImpl,
    private val reloadsWallet: Boolean = false
) {
    var state by mutableStateOf<PageState>(PageState.Loading)
        private set
    var data by mutableStateOf<T?>(null)
        private set
    private var refresh: Job? = null
    val actions = GrowthActions(scope) {
        if (reloadsWallet) reloadAfterChange() else {
            global.refreshRewards()
            reload()
        }
    }
    abstract suspend fun load(): T

    fun reloadAfterChange() {
        global.skillDirectory.invalidate()
        reload()
    }

    fun reload() {
        refresh?.cancel()
        state = PageState.Loading
        refresh = scope.launch {
            while (!global.isReadyToCall) delay(500)
            request { load() }.onSuccess {
                data = it
                state = PageState.Content
            }.onFailure {
                state = PageState.Error(it.message ?: it.javaClass.simpleName)
            }
        }
    }
}

@Composable
internal fun rememberOptions(key: Any?, loader: suspend () -> List<PickerOption>): List<PickerOption> {
    var attempt by remember(key) { mutableStateOf(0) }
    var result by remember(key) { mutableStateOf<Result<List<PickerOption>>?>(null) }
    LaunchedEffect(key, attempt) { result = request { loader() } }
    LoadMessage(result == null, result?.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }) { result = null; attempt++ }
    return result?.getOrNull().orEmpty()
}
