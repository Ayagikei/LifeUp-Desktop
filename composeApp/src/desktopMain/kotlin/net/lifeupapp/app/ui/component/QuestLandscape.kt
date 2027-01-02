package net.lifeupapp.app.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import net.lifeupapp.app.ui.theme.*
import java.awt.image.BufferedImage
import kotlin.random.Random

// Designed at native pixel resolution so pixel edges remain crisp at high density.
internal fun pixelScene(night: Boolean): BufferedImage {
    val w = 312
    val h = 54
    val image = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    val random = Random(109)
    fun rect(x: Int, y: Int, width: Int, height: Int, rgb: Int) {
        g.color = java.awt.Color(rgb)
        g.fillRect(x, y, width, height)
    }
    fun sky(vararg bands: Pair<Int, Int>) = bands.forEach { (y, color) -> rect(0, y, w, h-y, color) }
    fun shape(rgb: Int, vararg coords: Int) {
        g.color = java.awt.Color(rgb)
        g.fillPolygon(IntArray(coords.size/2) { coords[it*2] }, IntArray(coords.size/2) { coords[it*2+1] }, coords.size/2)
    }
    fun sun(x: Int, y: Int, radius: Int, rgb: Int) {
        g.color = java.awt.Color(rgb)
        g.fillOval(x-radius, y-radius, radius*2, radius*2)
    }
    if (night) {
        sky(0 to 0x302E72, 6 to 0x484594, 12 to 0x6554AF, 18 to 0x9261C0, 23 to 0xC379BE,
            28 to 0xF09AA9, 31 to 0xFFB891, 35 to 0x635CAE, 42 to 0x434593, 49 to 0x282E6B)
        repeat(70) {
            val x = random.nextInt(w)
            val y = random.nextInt(19)
            rect(x, y, 1, 1, 0xFFF4DD)
            if (it % 11 == 0) {
                rect(x-1, y, 3, 1, 0xFFE4AD)
                rect(x, y-1, 1, 3, 0xFFE4AD)
            }
        }
        sun(232, 13, 8, 0xFFEFCA)
        sun(235, 11, 7, 0x6554AF)
        for (layer in 0..1) {
            var x = 0
            while (x < w) {
                val width = random.nextInt(4, 12)
                val top = 34 - random.nextInt(3, if (x in 215..246) 9 else 21) + 5 * layer
                val wall = if (layer == 0) 0x674E99 else 0x2F326E
                rect(x, top, width, 37-top, wall)
                rect(x+1, top-2, width/2, 2, wall)
                if (x % 4 == 0) rect(x+2, top-6, 1, 6, wall)
                for (i in x+1 until x+width step 2) for (y in top+2..34 step 3) {
                    if (random.nextInt(4) == 0) rect(i, y, 1, 1, if (layer == 1) 0xFFC68A else 0xE3A1D3)
                }
                x += width + 1
            }
        }
        repeat(75) {
            rect(random.nextInt(w), random.nextInt(38,h), random.nextInt(1,10), 1, 0x846DC4)
        }
        for (i in 0..6) rect(225 + random.nextInt(6), 38+i*2, random.nextInt(2,14), 1, 0xF3AFB9)
        rect(257, 44, 58, 2, 0x191F4B)
        for (x in 259..312 step 11) rect(x, 45, 2, 10, 0x191F4B)
        for (x in listOf(266, 288, 310)) {
            rect(x, 31, 1, 13, 0x191F4B)
            rect(x-2, 30, 5, 2, 0x191F4B)
            rect(x-1, 32, 3, 2, 0xFFD398)
        }
    } else {
        sky(0 to 0x81BBF4, 8 to 0x98CAFD, 16 to 0xB7DDFF, 22 to 0xDBEBFF,
            28 to 0xFFE5BE, 36 to 0x7EB3F3, 41 to 0x5998DC, 48 to 0x457DC2)
        sun(238, 19, 11, 0xFFE5B3)
        sun(238, 19, 9, 0xFFBB63)
        for ((x,y) in listOf(133 to 16, 210 to 9, 247 to 15, 291 to 7)) {
            rect(x, y, 22, 2, 0xF8FDFF)
            rect(x+5, y-2, 11, 2, 0xF8FDFF)
            rect(x+8, y-3, 5, 1, 0xF8FDFF)
        }
        shape(0x94ABDE, 0,36, 0,24, 165,18, 197,29, 215,16, 237,33, 261,13, 290,28, 312,16, 312,36)
        shape(0x5B89CF, 106,36, 159,23, 172,26, 195,9, 206,20, 212,20, 239,36)
        shape(0xE7F1FF, 173,26, 195,9, 206,20, 197,16, 198,19, 191,15, 187,21, 186,19)
        shape(0x4975BA, 237,36, 262,20, 271,20, 282,9, 312,24, 312,36)
        shape(0xE7F1FF, 270,21, 282,9, 302,19, 286,15, 287,18, 281,15, 277,20, 277,17)
        repeat(68) { rect(random.nextInt(w), random.nextInt(36,54), random.nextInt(1,12), 1, 0x99C8F2) }
        for (i in 0..7) rect(231 + random.nextInt(5), 37+i*2, random.nextInt(2,14), 1, 0xFFE6BC)
        shape(0x2E5699, 0,54, 0,29, 172,27, 193,34, 203,34, 213,39, 181,42, 196,54)
        shape(0x253F79, 254,54, 264,48, 280,46, 295,38, 312,37, 312,54)
        for (x in (145..193 step 4)+(277..313 step 4)) {
            val y = if (x > 270) 46-(x-277)/5 else 30+(x-145)/6
            val height = random.nextInt(5, 16)
            for (i in 0..height) {
                val dx = (i+1)/4
                rect(x-dx, y-height+i, dx*2+1, 1, if (x > 270) 0x253F79 else 0x2E5699)
            }
        }
        shape(0xFFFFFF, 251,43, 257,36, 257,43)
        rect(250,44,10,1,0x304F8B)
        rect(252,45,6,1,0x304F8B)
    }
    g.dispose()
    return image
}

@Composable
internal fun QuestLandscape(style: CoverStyle, image: ImageBitmap?, modifier: Modifier, scrim: Boolean = true) {
    val palette = LocalAppPalette.current
    val bitmap = if (style.pixel) remember(style) { pixelScene(style == CoverStyle.CITY).toComposeImageBitmap() } else image
    Box(modifier.background(palette.accentSoft)) {
        if (bitmap != null && style != CoverStyle.MINIMAL) {
            Image(bitmap, null, Modifier.matchParentSize(), alignment = androidx.compose.ui.Alignment.CenterEnd,
                contentScale = if (style.pixel) ContentScale.FillBounds else ContentScale.Crop,
                filterQuality = if (style.pixel) FilterQuality.None else FilterQuality.Medium)
            if (scrim) Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to palette.page, .26f to palette.page.copy(.99f), .49f to palette.page.copy(.74f),
                .68f to palette.page.copy(0f)
            )))
        }
    }
}
