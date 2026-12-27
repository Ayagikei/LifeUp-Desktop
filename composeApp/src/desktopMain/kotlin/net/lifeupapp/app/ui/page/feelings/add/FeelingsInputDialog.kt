package net.lifeupapp.app.ui.page.feelings.add

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.rememberDialogState
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.page.list.rememberScrollbarAdapter
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.lifeupapp.app.ui.view.AsyncImage
import net.lifeupapp.app.ui.view.loadImageBitmap
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.*
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FeelingsInputDialog(
    onCloseRequest: () -> Unit,
    onSubmit: (String, Long, List<String>, List<File>, Int?, Long?) -> Unit,
    initialContent: String = "",
    initialTimeMillis: Long? = null,
    initialAttachments: List<String> = emptyList(),
    saving: Boolean,
    failed: Boolean
) {
    val dialogState = rememberDialogState(width = 680.dp, height = 720.dp)
    var link by remember { mutableStateOf<Int?>(if (initialTimeMillis == null) 2 else null) }
    var target by remember { mutableStateOf<Long?>(null) }
    var existing by remember { mutableStateOf(initialAttachments) }
    var content by remember { mutableStateOf(initialContent) }
    var selectedImagePaths by remember { mutableStateOf(listOf<String>()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    val imageChooserTitle = stringResource(Res.string.feelings_input_select_images)
    val scrollState = rememberScrollState()
    val title = stringResource(if (initialTimeMillis == null) Res.string.feelings_input_dialog_title else Res.string.desk_editing)

    val currentDate = remember {
        Calendar.getInstance().apply { initialTimeMillis?.let { timeInMillis = it } }
    }
    val datePickerState =
        rememberDatePickerState(initialSelectedDateMillis = currentDate.toInstant().atZone(ZoneId.systemDefault())
            .toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    val timePickerState = rememberTimePickerState(
        initialHour = currentDate.get(Calendar.HOUR_OF_DAY),
        initialMinute = currentDate.get(Calendar.MINUTE),
        is24Hour = true
    )

    DialogWindow(
        onCloseRequest = onCloseRequest,
        enabled = !saving,
        onPreviewKeyEvent = { saving },
        state = dialogState,
        title = title,
        resizable = true
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
            ) {
                // Title bar with submit button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, style = MaterialTheme.typography.h6)
                    DeskButton(
                        enabled = !saving && (content.isNotBlank() || existing.isNotEmpty() || selectedImagePaths.isNotEmpty()) &&
                            (link == null || link == 2 || target != null),
                        onClick = {
                            val time = combineDateTime(datePickerState, timePickerState)
                            val timestamp = initialTimeMillis?.takeIf { it / 60000 == time / 60000 } ?: time
                            onSubmit(content, timestamp, existing, selectedImagePaths.map(::File), link, target)
                        }
                    ) {
                        Text(stringResource(if (saving) Res.string.desk_writing else Res.string.desk_apply))
                    }
                }
                if (failed) Text(stringResource(Res.string.desk_error), color = MaterialTheme.colors.error)
                Spacer(Modifier.height(12.dp))
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState)) {
                    // Content input
                    DeskField(
                        value = content,
                        enabled = !saving,
                        onValueChange = { content = it },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.body1,
                        minLines = 6, maxLines = 12,
                        label = { Text(stringResource(Res.string.feelings_input_content_label)) },
                        placeholder = { Text(stringResource(Res.string.feelings_input_content_placeholder)) }
                    )
                    Spacer(Modifier.height(12.dp))
                    TagEditor(content, { content = it })
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(Res.string.utilityui_related), style = MaterialTheme.typography.subtitle2)
                    Spacer(Modifier.height(6.dp))
                    FeelingLink(initialTimeMillis != null, link, target, { link = it; target = null }, { target = it })
                    Spacer(Modifier.height(12.dp))
                    // Date and Time selection
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DeskOutline(enabled = !saving, onClick = { showDatePicker = true }) {
                            Icon(
                                Icons.Default.DateRange,
                                contentDescription = stringResource(Res.string.feelings_input_select_date)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                stringResource(
                                    Res.string.feelings_input_date_format,
                                    getSelectedDateString(datePickerState)
                                )
                            )
                        }
                        DeskOutline(enabled = !saving, onClick = { showTimePicker = true }) {
                            Text(
                                stringResource(
                                    Res.string.feelings_input_time_format,
                                    getSelectedTimeString(timePickerState)
                                )
                            )
                        }
                    }

                    if (showDatePicker) {
                        DatePickerDialog(
                            onDismissRequest = { showDatePicker = false },
                            confirmButton = {
                                DeskTextButton(onClick = { showDatePicker = false }) {
                                    Text(stringResource(Res.string.feelings_input_ok))
                                }
                            }
                        ) {
                            DatePicker(state = datePickerState)
                        }
                    }

                    if (showTimePicker) {
                        TimePickerDialog(
                            onDismiss = { showTimePicker = false },
                            onConfirm = { showTimePicker = false }
                        ) {
                            TimePicker(state = timePickerState)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    DeskOutline(enabled = !saving, onClick = {
                        val paths = showImageFileChooser(imageChooserTitle)
                        selectedImagePaths = (selectedImagePaths + paths).distinct()
                    }) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                        Text(stringResource(Res.string.desk_photos))
                    }
                    if (existing.isNotEmpty()) {
                        LazyRow {
                            itemsIndexed(existing) { index, uri ->
                                key(uri) {
                                    Box(Modifier.padding(4.dp)) {
                                        AsyncImage(true, { loadImageBitmap(ApiServiceImpl.getIconUrl(uri)) },
                                            { BitmapPainter(it) }, stringResource(Res.string.feelings_input_attachment_desc, index + 1),
                                            Modifier.size(108.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop,
                                            onError = { Spacer(Modifier.size(108.dp)) })
                                        DeskIconButton(enabled = !saving, onClick = { existing = existing.filterIndexed { i, _ -> i != index } },
                                            modifier = Modifier.align(Alignment.TopEnd).background(MaterialTheme.colors.surface, CircleShape)) {
                                            Icon(Icons.Default.Delete, stringResource(Res.string.feelings_input_delete_image))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Image preview
                    if (selectedImagePaths.isNotEmpty()) {
                        Text(
                            stringResource(Res.string.feelings_input_selected_images),
                            style = MaterialTheme.typography.subtitle1
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val listState = rememberLazyListState()
                        LazyRow(state = listState) {
                            itemsIndexed(selectedImagePaths, key = { index, path ->
                                path
                            }) { index, path ->
                                Box(modifier = Modifier.padding(end = 8.dp)) {
                                    AsyncImage(
                                        condition = true,
                                        load = { loadImageBitmap(File(path)) },
                                        painterFor = {
                                            remember(path) { BitmapPainter(it) }
                                        },
                                        contentDescription = stringResource(
                                            Res.string.feelings_input_attachment_desc,
                                            index + 1
                                        ),
                                        modifier = Modifier.size(156.dp).clip(MaterialTheme.shapes.small),
                                        contentScale = ContentScale.Crop,
                                        onError = {
                                            Image(
                                                painter = painterResource(
                                                    Res.drawable.ic_pic_loading_cir
                                                ),
                                                contentDescription = stringResource(Res.string.feelings_input_attachment_desc, index + 1),
                                                modifier = Modifier.size(40.dp)
                                            )
                                        }
                                    )
                                    DeskIconButton(
                                        enabled = !saving,
                                        onClick = {
                                            selectedImagePaths = selectedImagePaths - path
                                        },
                                        modifier = Modifier.align(Alignment.TopEnd).background(MaterialTheme.colors.surface, CircleShape)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = stringResource(Res.string.feelings_input_delete_image),
                                            tint = MaterialTheme.colors.error
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalScrollbar(
                            modifier = Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(),
                            adapter = rememberScrollbarAdapter(scrollState = listState)
                        )
                    }
                }
            }
        }
    }
}

fun showImageFileChooser(title: String): List<String> {
    val fileChooser = JFileChooser().apply {
        fileSelectionMode = JFileChooser.FILES_ONLY
        isMultiSelectionEnabled = true
        dialogTitle = title
        fileFilter = FileNameExtensionFilter("Image files", "jpg", "jpeg", "png", "gif", "webp")
    }

    val result = fileChooser.showOpenDialog(null)
    return if (result == JFileChooser.APPROVE_OPTION) {
        fileChooser.selectedFiles.map { it.absolutePath }
    } else {
        emptyList()
    }
}

@Composable
fun TimePickerDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.feelings_input_select_time)) },
        text = { content() },
        confirmButton = {
            DeskTextButton(onClick = onConfirm) {
                Text(stringResource(Res.string.feelings_input_ok))
            }
        },
        dismissButton = {
            DeskTextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.feelings_input_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
fun getSelectedDateString(state: DatePickerState): String {
    return state.selectedDateMillis?.let { millis ->
        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    } ?: "Not set"
}

@OptIn(ExperimentalMaterial3Api::class)
fun getSelectedTimeString(state: TimePickerState): String {
    return String.format("%02d:%02d", state.hour, state.minute)
}

@OptIn(ExperimentalMaterial3Api::class)
fun combineDateTime(dateState: DatePickerState, timeState: TimePickerState): Long {
    val date = dateState.selectedDateMillis?.let {
        Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
    } ?: LocalDate.now()
    val time = LocalTime.of(timeState.hour, timeState.minute)
    return date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeelingLink(
    editing: Boolean, link: Int?, target: Long?, changeLink: (Int?) -> Unit, select: (Long?) -> Unit
) {
    val choices = buildList {
        if (editing) add(null to Res.string.desk_keep)
        add(2 to Res.string.feelings_relate_none)
        add(0 to Res.string.feelings_relate_task)
        add(1 to Res.string.feelings_relate_achievement)
        add(3 to Res.string.feelings_relate_item)
    }
    SegmentedChoice(choices.map { stringResource(it.second) }, choices.indexOfFirst { it.first == link }, { index ->
        val next = choices[index].first
        if (next != link) changeLink(next)
    })
    if (link == null || link == 2) return
    Spacer(Modifier.height(8.dp))
    var options by remember(link) { mutableStateOf<List<PickerOption>?>(null) }
    var error by remember(link) { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(link, attempt) {
        error = false
        try {
            options = when (link) {
                0 -> ApiServiceImpl.getAllTasks().mapNotNull { t -> t.id?.let { PickerOption(it, t.name) } }
                1 -> ApiServiceImpl.getAllAchievements().filter { it.isNormalAchievement() }
                    .mapNotNull { a -> a.id?.let { PickerOption(it, a.name) } }
                else -> ApiServiceImpl.getAllItems().mapNotNull { i -> i.id?.let { PickerOption(it, i.name) } }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        }
    }
    when {
        error -> DeskTextButton(onClick = { attempt++ }) { Text(stringResource(Res.string.desk_retry)) }
        options == null -> LinearProgressIndicator()
        else -> NamePicker(options.orEmpty(), target, select)
    }
}
