package net.lifeupapp.app.ui.page.save

import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskCheckbox
import net.lifeupapp.app.ui.component.DeskOutline
import androidx.compose.desktop.ui.tooling.preview.Preview
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import net.lifeupapp.app.ui.theme.unimportantText
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.datasource.BackupSelection
import net.lifeupapp.app.datasource.backupExtensions
import net.lifeupapp.app.ui.component.rememberApiCapabilities
import net.lifeupapp.app.ui.component.AppList
import net.lifeupapp.app.ui.component.ConfirmDialog
import net.lifeupapp.app.ui.page.save.records.RecordsPanel
import net.lifeupapp.app.ui.component.PageScaffold
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.cardBorder
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.awt.EventQueue
import java.awt.datatransfer.DataFlavor
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalComposeUiApi::class
)
@Composable
fun SaveScreen(modifier: Modifier = Modifier) {
    val coroutineScope = rememberCoroutineScope()
    val saveStore = remember { SaveStore(coroutineScope) }
    var pending by remember { mutableStateOf<File?>(null) }
    val busy = saveStore.status == SaveStore.Status.Busy
    pending?.let { file ->
        ConfirmDialog(stringResource(Res.string.save_import), stringResource(Res.string.desk_restore, file.name),
            onDismiss = { pending = null },
            onConfirm = { pending = null; saveStore.onImportBackup(file) })
    }
    val capabilities = rememberApiCapabilities()
    val options = "backup.options" in capabilities
    val extensions = backupExtensions(capabilities)
    val formats = extensions.joinToString(", ") { ".$it" }
    var includeMedia by remember { mutableStateOf(true) }
    var includeAccount by remember(options) { mutableStateOf(false) }
    var includeEmoji by remember(options) { mutableStateOf(false) }

    val backups = remember { BringIntoViewRequester() }
    PageScaffold(
        modifier = modifier,
        title = { Text(stringResource(Res.string.desk_data)) },
        actions = {
            DeskOutline(onClick = { coroutineScope.launch { backups.bringIntoView() } }) {
                Text(stringResource(Res.string.utilityui_backup))
                Icon(Icons.Default.KeyboardArrowDown, null)
            }
        }
    ) {
        AppList {
            item {
                RecordsPanel()
                Column(Modifier.fillMaxWidth().bringIntoViewRequester(backups)) {
                    Text(stringResource(Res.string.utilityui_backup),
                        Modifier.padding(top = 24.dp),
                        style = MaterialTheme.typography.h6)
                    when (val status = saveStore.status) {
                        SaveStore.Status.Idle -> Unit
                        SaveStore.Status.Busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        SaveStore.Status.Sent -> Text(stringResource(Res.string.desk_imported))
                        SaveStore.Status.CannotOpen -> Text(stringResource(Res.string.desk_cannot_open_backup),
                            color = MaterialTheme.colors.error)
                        SaveStore.Status.Failed -> Text(stringResource(Res.string.desk_backup_failed), color = MaterialTheme.colors.error)
                        is SaveStore.Status.Saved -> Text(stringResource(Res.string.desk_saved, status.file.absolutePath))
                    }
                    Spacer(Modifier.height(16.dp))
                    AppCard {
                        Text(stringResource(Res.string.save_export), style = MaterialTheme.typography.subtitle1)
                        Spacer(Modifier.height(6.dp))
                        Text(stringResource(Res.string.desk_backup_help), color = MaterialTheme.colors.unimportantText)
                        DeskCheckbox(stringResource(Res.string.save_include_media_files), includeMedia, enabled = !busy) {
                            includeMedia = it
                        }
                        if (options) {
                            if (includeMedia) DeskCheckbox(stringResource(Res.string.desk_emoji_backup), includeEmoji,
                                enabled = !busy) { includeEmoji = it }
                            DeskCheckbox(stringResource(Res.string.desk_account_backup), includeAccount,
                                enabled = !busy) { includeAccount = it }
                        }
                        if (!options || includeAccount) {
                            Text(stringResource(if (options) Res.string.desk_private_backup else Res.string.desk_legacy_backup),
                                style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
                            Spacer(Modifier.height(12.dp))
                        }
                        DeskButton(
                            enabled = !busy,
                            onClick = {
                                coroutineScope.launch {
                                    val selectedDir = showDirectoryChooser(
                                        getString(Res.string.save_select_export_directory),
                                        getString(Res.string.save_export_button),
                                        getString(Res.string.save_choose_directory_for_backup)
                                    )
                                    selectedDir?.let { dir ->
                                        val selection = if (options) BackupSelection(includeMedia, includeAccount, includeEmoji)
                                            else BackupSelection(includeMedia)
                                        saveStore.onExportToDir(dir, selection)
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.save_choose_export_directory))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    AppCard {
                        Text(stringResource(Res.string.save_import), style = MaterialTheme.typography.subtitle1)
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 108.dp)
                                .background(MaterialTheme.colors.background, RoundedCornerShape(AppDimens.radiusCard))
                                .border(1.dp, MaterialTheme.colors.cardBorder, RoundedCornerShape(AppDimens.radiusCard))
                                .padding(AppDimens.space16)
                                .dragAndDropTarget(
                                    shouldStartDragAndDrop = { !busy && it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
                                    target = object : DragAndDropTarget {
                                        override fun onDrop(event: DragAndDropEvent): Boolean {
                                            val files = event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>
                                            val file = files?.singleOrNull() as? File ?: return false
                                            if (busy || file.extension.lowercase() !in extensions) return false
                                            pending = file
                                            return true
                                        }
                                    }
                                )
                        ) {
                            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(stringResource(Res.string.desk_drop), textAlign = TextAlign.Center)
                                Spacer(Modifier.height(6.dp))
                                Text(formats, style = MaterialTheme.typography.caption,
                                    color = MaterialTheme.colors.unimportantText)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        DeskOutline(
                            enabled = !busy,
                            onClick = {
                                coroutineScope.launch {
                                    val files = showBackupFileChooser(
                                        getString(Res.string.save_select_backup_file), extensions
                                    )
                                    if (files.isNotEmpty()) {
                                        pending = File(files.first())
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.save_choose_backup_file))
                        }
                    }
                }
            }
        }
    }
}

suspend fun showDirectoryChooser(
    dialogTitle: String,
    approveButtonText: String,
    approveButtonToolTip: String
): File? = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
        EventQueue.invokeLater {
            try {
                val fileChooser = JFileChooser().apply {
                    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    this.dialogTitle = dialogTitle
                    this.approveButtonText = approveButtonText
                    approveButtonToolTipText = approveButtonToolTip
                }
                val result = fileChooser.showDialog(null, approveButtonText)
                val file = if (result == JFileChooser.APPROVE_OPTION) fileChooser.selectedFile else null
                continuation.resume(file)
            } catch (e: Exception) {
                continuation.resumeWithException(e)
            }
        }
    }
}

suspend fun showBackupFileChooser(
    dialogTitle: String,
    extensions: List<String> = listOf("lfbak"),
): List<String> = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
        EventQueue.invokeLater {
            try {
                val fileChooser = JFileChooser().apply {
                    fileSelectionMode = JFileChooser.FILES_ONLY
                    isMultiSelectionEnabled = false
                    this.dialogTitle = dialogTitle
                    isAcceptAllFileFilterUsed = false
                    fileFilter = FileNameExtensionFilter(extensions.joinToString(", ") { "*.$it" }, *extensions.toTypedArray())
                }

                val result = fileChooser.showOpenDialog(null)
                val files = if (result == JFileChooser.APPROVE_OPTION &&
                    fileChooser.selectedFile.extension.lowercase() in extensions) {
                    listOf(fileChooser.selectedFile.absolutePath)
                } else {
                    emptyList()
                }
                continuation.resume(files)
            } catch (e: Exception) {
                continuation.resumeWithException(e)
            }
        }
    }
}

@Preview
@Composable
fun SaveScreenPreview() {
    MaterialTheme {
        SaveScreen()
    }
}
