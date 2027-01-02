package net.lifeupapp.app.ui.component

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.theme.*
import org.jetbrains.compose.resources.stringResource
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

@Composable
internal fun CoverMenu() {
    var open by remember { mutableStateOf(false) }
    Box {
        DeskIconButton({ open = true }) { Glyph(Mark.Picture, stringResource(Res.string.desk_cover_label)) }
        DropdownMenu(open, { open = false }) {
            Column(Modifier.width(408.dp).padding(16.dp)) {
                CoverPicker(columns = 2) { open = false }
            }
        }
    }
}

@Composable
internal fun CoverPicker(columns: Int = 4, onChange: () -> Unit = {}) {
    val store = AppStore.current
    val palette = LocalAppPalette.current
    LaunchedEffect(store) { store.loadCover() }
    fun choose() {
        val chooser = JFileChooser().apply {
            fileFilter = FileNameExtensionFilter("PNG, JPEG", "jpg", "jpeg", "png")
            fileSelectionMode = JFileChooser.FILES_ONLY
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) store.importCover(chooser.selectedFile)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(Res.string.desk_cover_title), style = MaterialTheme.typography.subtitle1)
        Box(Modifier.fillMaxWidth().selectableGroup()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (row in CoverStyle.entries.chunked(columns)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (style in row) {
                            val photo = style == CoverStyle.IMAGE
                            val selected = style == store.coverStyle
                            val shape = MaterialTheme.shapes.small
                            Column(Modifier.weight(1f).clip(shape).background(palette.page)
                                .border(if (selected) 2.dp else 1.dp, if (selected) palette.accentInk else palette.secondaryLine, shape)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .selectable(selected, enabled = !store.savingCover, role = Role.RadioButton) {
                                    if (photo && store.coverImage == null) choose()
                                    else {
                                        store.updateCover(style)
                                        onChange()
                                    }
                                }.padding(6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Box(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(5.dp)).background(palette.field),
                                    contentAlignment = Alignment.Center) {
                                    if (style == CoverStyle.MINIMAL) {
                                        Column(Modifier.fillMaxWidth(.78f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Box(Modifier.fillMaxWidth(.38f).height(7.dp).background(palette.ink, shape))
                                            Box(Modifier.fillMaxWidth(.75f).height(5.dp).background(palette.secondaryLine, shape))
                                        }
                                    } else if (photo && store.coverImage == null) {
                                        Glyph(Mark.Picture, modifier = Modifier.size(24.dp), tint = palette.muted)
                                    } else {
                                        QuestLandscape(style, store.coverImage, Modifier.matchParentSize(), scrim = false)
                                    }
                                }
                                Row(Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    val accent = if (contrast(palette.accent, Color.White) >= 3f) palette.accent
                                        else AppPalette.resolve(store.themeStyle, false).accent
                                    val logo = remember(style, accent) { desktopIcon(style, accent.toArgb(), 64).toComposeImageBitmap() }
                                    Image(logo, null, Modifier.size(18.dp))
                                    val label = when (style) {
                                        CoverStyle.MINIMAL -> Res.string.desk_cover_clean
                                        CoverStyle.ALPINE -> Res.string.desk_cover_hills
                                        CoverStyle.CITY -> Res.string.desk_cover_city
                                        CoverStyle.IMAGE -> Res.string.desk_cover_custom
                                    }
                                    Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.body2)
                                    if (selected) Glyph(Mark.Check, tint = palette.accentInk, weight = 2.5f)
                                }
                            }
                        }
                    }
                }
            }
        }
        Text(stringResource(Res.string.desk_cover_copy), color = palette.muted, style = MaterialTheme.typography.caption)
        DeskOutline({ choose() }, enabled = !store.savingCover) {
            Glyph(Mark.Picture)
            Text(stringResource(when {
                store.savingCover -> Res.string.desk_cover_loading
                store.coverImage != null -> Res.string.desk_cover_replace
                else -> Res.string.desk_cover_import
            }))
        }
        store.coverIssue?.let { Text(stringResource(it), color = palette.error, style = MaterialTheme.typography.body2) }
    }
}
