package net.lifeupapp.app.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import lifeupdesktop.composeapp.generated.resources.Res
import lifeupdesktop.composeapp.generated.resources.cancel
import lifeupdesktop.composeapp.generated.resources.confirm
import androidx.compose.material.AlertDialog
import net.lifeupapp.app.ui.theme.AppDimens
import org.jetbrains.compose.resources.stringResource

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        dismissButton = { DeskOutline(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        confirmButton = { DeskButton(onClick = onConfirm) { Text(stringResource(Res.string.confirm)) } }
    )
}
