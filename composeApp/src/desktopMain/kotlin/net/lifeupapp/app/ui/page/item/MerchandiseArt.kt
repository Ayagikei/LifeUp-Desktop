package net.lifeupapp.app.ui.page.item

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.view.rememberLoadedImage
import net.lifeupapp.app.ui.view.loadImageBitmap
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun MerchandiseArt(
    name: String, icon: String, size: Dp, modifier: Modifier = Modifier, normalize: Boolean = false,
) {
    Box(modifier.clip(MaterialTheme.shapes.small).background(LocalAppPalette.current.field),
        contentAlignment = Alignment.Center) {
        key(icon, normalize) {
            val art = if (icon.isBlank()) null else rememberLoadedImage {
                val bitmap = loadImageBitmap(icon)
                bitmap to if (normalize) artworkScale(bitmap) else 1f
            }
            if (art == null) {
                Image(painterResource(Res.drawable.ic_default_shop_item), name, Modifier.size(size * .86f))
            } else {
                val (bitmap, scale) = art
                FittedArtwork(name, bitmap, size * scale)
            }
        }
    }
}

// Clip the fitted image itself, not the square around a wide or tall image.
@Composable
internal fun FittedArtwork(name: String, bitmap: ImageBitmap, limit: Dp) {
    Image(bitmap, name, Modifier.sizeIn(maxWidth = limit, maxHeight = limit)
        .aspectRatio(bitmap.width.toFloat() / bitmap.height)
        .clip(MaterialTheme.shapes.small))
}

// App icons include different amounts of transparent padding. Measure a small alpha mask off
// the UI thread and reserve a little breathing room for edge-to-edge art. Never crop or enlarge.
internal fun artworkScale(bitmap: ImageBitmap): Float {
    val side = 32
    val mask = ImageBitmap(side, side)
    Canvas(mask).drawImageRect(bitmap, dstSize = IntSize(side, side), paint = Paint())
    val pixels = IntArray(side * side)
    mask.readPixels(pixels)
    var left = side
    var right = -1
    var top = side
    var bottom = -1
    for (i in pixels.indices) {
        if ((pixels[i] ushr 24) < 64) continue
        left = minOf(left, i % side)
        right = maxOf(right, i % side)
        top = minOf(top, i / side)
        bottom = maxOf(bottom, i / side)
    }
    val extent = maxOf(right - left, bottom - top) + 1
    val target = side - 4
    return if (extent > target) target.toFloat() / extent else 1f
}
