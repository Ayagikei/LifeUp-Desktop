package net.lifeupapp.app.ui.page.item

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.Dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.view.AsyncImage
import net.lifeupapp.app.ui.view.loadImageBitmap
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun MerchandiseArt(name: String, icon: String, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.clip(MaterialTheme.shapes.small).background(LocalAppPalette.current.field),
        contentAlignment = Alignment.Center) {
        key(icon) {
            AsyncImage(
                condition = icon.isNotBlank(),
                load = { loadImageBitmap(icon) },
                painterFor = { remember(it) { BitmapPainter(it) } },
                contentDescription = name,
                modifier = Modifier.size(size),
                onError = {
                    Image(painterResource(Res.drawable.ic_default_shop_item), name, Modifier.size(size * .86f))
                }
            )
        }
    }
}
