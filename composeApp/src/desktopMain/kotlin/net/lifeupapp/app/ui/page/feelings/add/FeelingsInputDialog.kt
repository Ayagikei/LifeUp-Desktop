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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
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
import net.lifeupapp.app.ui.page.achievement.AchievementIcon
import net.lifeupapp.app.ui.page.achievement.forDisplay
import net.lifeupapp.app.ui.page.item.MerchandiseArt
import net.lifeupapp.app.datasource.data.Achievement
import net.lifeupapp.app.datasource.data.ShopItem
import net.lifeupapp.app.datasource.data.Feelings
import androidx.compose.ui.semantics.clearAndSetSemantics
import net.lifeupapp.app.datasource.ApiServiceImpl
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.lifeupapp.app.ui.view.AsyncImage
import net.lifeupapp.app.ui.view.loadImageBitmap
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FeelingsInputDialog(
    onCloseRequest: () -> Unit,
    onSubmit: (String, Long, List<String>, List<File>, Int?, Long?, Int?) -> Unit,
    original: Feelings?,
    editFields: Boolean,
    imagePatch: Boolean,
    conflict: Boolean,
    initialContent: String = "",
    initialLinkTitle: String = "",
    initialTimeMillis: Long? = null,
    initialAttachments: List<String> = emptyList(),
    saving: Boolean,
    failed: Boolean
) {
    val dialogState = rememberDialogState(width = 680.dp, height = 720.dp)
    var link by remember { mutableStateOf<Int?>(if (initialTimeMillis == null) 2 else null) }
    var target by remember { mutableStateOf<Long?>(null) }
    val editingUsage = editFields && (link ?: original?.type) == 3
    val originalItem = original?.takeIf { it.type == 3 && (link == null || target == it.relateId) }
    val initialCount = originalItem?.usageCount
    var countText by remember(originalItem, target) { mutableStateOf((initialCount ?: 1).toString()) }
    val count = countText.toIntOrNull()?.takeIf { it > 0 }
    val countChanged = editingUsage && (originalItem == null || countText != (initialCount ?: 1).toString())
    var existing by remember { mutableStateOf(initialAttachments) }
    var content by remember { mutableStateOf(initialContent) }
    var selectedImagePaths by remember { mutableStateOf(listOf<String>()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    val imageChooserTitle = stringResource(Res.string.feelings_input_select_images)
    val scrollState = rememberScrollState()
    val title = stringResource(if (initialTimeMillis == null) Res.string.feelings_input_dialog_title else Res.string.desk_editing)

    val initial = remember { (initialTimeMillis?.let(Instant::ofEpochMilli) ?: Instant.now()).atZone(ZoneId.systemDefault()) }
    var date by remember { mutableStateOf(initial.toLocalDate()) }
    var time by remember { mutableStateOf(LocalTime.of(initial.hour, initial.minute)) }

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
                    Text(title, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.h6)
                    DeskButton(
                        enabled = !saving && (content.isNotBlank() || existing.isNotEmpty() || selectedImagePaths.isNotEmpty()) &&
                            (link == null || link == 2 || target != null) && (!countChanged || count != null),
                        onClick = {
                            val timestamp = if (date == initial.toLocalDate() &&
                                time.hour == initial.hour && time.minute == initial.minute && initialTimeMillis != null
                            ) initialTimeMillis else date.atTime(time).atZone(initial.zone).toInstant().toEpochMilli()
                            onSubmit(content, timestamp, existing, selectedImagePaths.map(::File), link, target,
                                count.takeIf { countChanged })
                        }
                    ) {
                        Text(stringResource(if (saving) Res.string.desk_writing else Res.string.desk_apply))
                    }
                }
                if (failed) Text(stringResource(if (conflict) Res.string.journal_edit_conflict else Res.string.desk_error),
                    color = MaterialTheme.colors.error)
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
                    FeelingLink(initialTimeMillis != null, link, target, { next ->
                        link = next
                        target = original?.takeIf { editFields && it.type == next }?.relateId
                    }, { target = it })
                    val originalId = original?.relateId?.takeIf { editFields }
                    if (link == null && (initialLinkTitle.isNotBlank() || originalId != null)) {
                        val label = if (originalId == null) initialLinkTitle else "$initialLinkTitle (#$originalId)"
                        Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.body2)
                    }
                    if (editingUsage) {
                        DeskField(
                            value = countText,
                            onValueChange = { countText = it },
                            enabled = !saving,
                            singleLine = true,
                            label = { Text(stringResource(Res.string.journal_usage_count)) }
                        )
                        if (countChanged && count == null) {
                            Text(stringResource(Res.string.journal_usage_invalid), color = MaterialTheme.colors.error)
                        }
                    }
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
                                    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                                )
                            )
                        }
                        DeskOutline(enabled = !saving, onClick = { showTimePicker = true }) {
                            Text(
                                stringResource(
                                    Res.string.feelings_input_time_format,
                                    time.toString()
                                )
                            )
                        }
                    }

                    if (showDatePicker) CalendarDayDialog(date, { showDatePicker = false }) { date = it }

                    if (showTimePicker) {
                        val draftTime = rememberTimePickerState(initialHour = time.hour,
                            initialMinute = time.minute, is24Hour = true)
                        TimePickerDialog(
                            onDismiss = { showTimePicker = false },
                            onConfirm = {
                                time = LocalTime.of(draftTime.hour, draftTime.minute)
                                showTimePicker = false
                            }
                        ) {
                            TimePicker(state = draftTime)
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
                    if (!imagePatch && existing != initialAttachments) {
                        Text(stringResource(Res.string.journal_legacy_images), style = MaterialTheme.typography.body2)
                    }
                    if (existing.isNotEmpty()) {
                        val attachmentsState = rememberLazyListState()
                        LazyRow(state = attachmentsState) {
                            itemsIndexed(existing) { index, uri ->
                                key(uri) {
                                    Box(Modifier.padding(4.dp)) {
                                        AsyncImage(true, { loadImageBitmap(ApiServiceImpl.getIconUrl(uri)) },
                                            { BitmapPainter(it) }, stringResource(Res.string.feelings_input_attachment_desc, index + 1),
                                            Modifier.size(108.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop,
                                            onError = {
                                                Image(painterResource(Res.drawable.ic_pic_loading_cir),
                                                    stringResource(Res.string.feelings_input_attachment_desc, index + 1),
                                                    Modifier.size(108.dp))
                                            })
                                        DeskIconButton(enabled = !saving, onClick = { existing = existing.filterIndexed { i, _ -> i != index } },
                                            modifier = Modifier.align(Alignment.TopEnd).background(MaterialTheme.colors.surface, CircleShape)) {
                                            Icon(Icons.Default.Delete, stringResource(Res.string.feelings_input_delete_image),
                                                tint = MaterialTheme.colors.error)
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalScrollbar(rememberScrollbarAdapter(attachmentsState), Modifier.fillMaxWidth())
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

internal fun Achievement.canLinkFeeling() = isNormalAchievement() && forDisplay().secretMasked != true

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
    var achievements by remember(link) { mutableStateOf<Map<Long?, Achievement>>(emptyMap()) }
    var items by remember(link) { mutableStateOf<Map<Long?, ShopItem>>(emptyMap()) }
    var error by remember(link) { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(link, attempt) {
        error = false
        try {
            val available = when (link) {
                0 -> ApiServiceImpl.getAllTasks().mapNotNull { t -> t.id?.let { PickerOption(it, t.name) } }
                1 -> {
                    achievements = ApiServiceImpl.getAllAchievements().filter { it.canLinkFeeling() }.associateBy { it.id }
                    achievements.values.mapNotNull { a -> a.id?.let { PickerOption(it, a.name) } }
                }
                else -> {
                    items = ApiServiceImpl.getAllItems().associateBy { it.id }
                    items.values.mapNotNull { i -> i.id?.let { PickerOption(it, i.name) } }
                }
            }
            val names = available.groupingBy { it.name }.eachCount()
            options = available.map { option ->
                if (names[option.name] == 1) option else option.copy(name = "${option.name} (#${option.id})")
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
        else -> NamePicker(options.orEmpty(), target, select, leading = { id ->
            val icon = Modifier.size(24.dp).clearAndSetSemantics {}
            when (link) {
                0 -> Glyph(Mark.Tasks, modifier = icon)
                1 -> achievements[id]?.let { achievement ->
                    val resolved = remember(achievement) { achievement.copy(iconUri = ApiServiceImpl.getIconUrl(achievement.iconUri)) }
                    AchievementIcon(resolved, icon)
                }
                else -> items[id]?.let { item ->
                    MerchandiseArt(item.name, remember(item.icon) { ApiServiceImpl.getIconUrl(item.icon) }, 24.dp, icon)
                }
            }
        })
    }
}
