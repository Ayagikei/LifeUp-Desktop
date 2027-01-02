package net.lifeupapp.app.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

// Desktop line art shares a 24-unit grid, round joins and the same visual weight.
enum class Mark(val data: String) {
    Desktop("M4 4H20Q22 4 22 6V15Q22 17 20 17H4Q2 17 2 15V6Q2 4 4 4Z M12 17V21 M8 21H16"),
    Website("M12 2A10 10 0 1 0 12 22A10 10 0 1 0 12 2 M2 12H22 M12 2C6 7 6 17 12 22C18 17 18 7 12 2"),
    Folder("M3 6Q3 4 5 4H10L13 7H19Q21 7 21 9V18Q21 20 19 20H5Q3 20 3 18Z M3 10H21"),
    Link("M9 15L15 9 M10 7L13 4A5 5 0 0 1 20 11L17 14 M7 10L4 13A5 5 0 0 0 11 20L14 17"),
    Tasks("M20 11V18Q20 21 17 21H6Q3 21 3 18V6Q3 3 6 3H15 M8 11L12 15L21 5"),
    History("M3 10C4 3 13 0 18 5C24 10 21 20 13 21C9 21 6 20 4 17 M2 5L3 10L8 9 M12 7V12L15.5 14"),
    Stats("M4 19L6 12L4 7L10 6L12 2L16 7L21 8L19 14L18 19L12 22Z M4 7L12 12L21 8 M12 12V22"),
    Backpack("M9 5V4Q9 2 11 2H13Q15 2 15 4V5 M4 19V12Q4 5 12 5Q20 5 20 12V19Q20 22 17 22H7Q4 22 4 19Z M7.5 21V16Q7.5 14 9.5 14H14.5Q16.5 14 16.5 16V21 M9.5 10H14.5 M13 14V16"),
    Store("M4 10V19Q4 21 6 21H18Q20 21 20 19V10 M2 9L5 3H19L22 9Q22 12 19 12Q16 12 15.5 9Q15 12 12 12Q9 12 8.5 9Q8 12 5 12Q2 12 2 9Z M10 21V16H14V21"),
    Trophy("M6 3H18V8C18 18 6 18 6 8Z M6 5H2Q2 12 7 12 M18 5H22Q22 12 17 12 M12 15V19 M8 21H16"),
    Craft("M9 3H15 M10 3V9L4 18Q2 21 6 21H18Q22 21 20 18L14 9V3 M7 14Q10 12 12 14Q14 16 17 14"),
    Journal("M12 6Q7 3 2 5V19Q7 17 12 20Q17 17 22 19V5Q17 3 12 6V20 M6 9L8 9.4 M6 13L8 13.4"),
    Tomato("M12 7C5 3 1 10 3 16C5 22 11 21 12 20.5C16 22 21 19 21.5 14C22 8 17 4 12 7Z M12 7Q11 4 13 2 M12 7Q9 3 6 4 M12 7Q16 3 18 4 M9 10L12 7L15 10 M6.5 13Q6.2 15 8 16"),
    Focus("M9 2H15 M12 2V5 M18 7L20 5 M12 9V13L15 14 M20 13A8 8 0 1 1 4 13A8 8 0 1 1 20 13"),
    Templates("M8 3H18Q21 3 21 6V16 M5 7H13Q16 7 16 10V18Q16 21 13 21H6Q3 21 3 18V10Q3 7 5 7Z M7 12H12 M7 16H10"),
    Reports("M3 4V19Q3 21 5 21H21 M8 16V11 M13 16V5 M18 16V8"),
    Settings("M9 5L10 2H14L15 5L17 6L20 5L22 9L20 11V13L22 15L20 19L17 18L15 19L14 22H10L9 19L7 18L4 19L2 15L4 13V11L2 9L4 5L7 6Z M15.4 12A3.4 3.4 0 1 1 8.6 12A3.4 3.4 0 1 1 15.4 12"),
    Sidebar("M5 4H19Q22 4 22 7V17Q22 20 19 20H5Q2 20 2 17V7Q2 4 5 4Z M9 4V20"),
    Phone("M8 2H16Q19 2 19 5V19Q19 22 16 22H8Q5 22 5 19V5Q5 2 8 2Z M10 18H14"),
    Plus("M5 12H19 M12 5V19"),
    Minus("M5 12H19"),
    Check("M4 12L9 17L20 6"),
    Undo("M9 4L3 10L9 16 M3 10H14Q21 10 21 17V20"),
    Next("M9 6L15 12L9 18"),
    Down("M6 9L12 15L18 9"),
    Up("M6 15L12 9L18 15"),
    Close("M6 6L18 18 M18 6L6 18"),
    More("M4 12H4.1 M12 12H12.1 M20 12H20.1"),
    Info("M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12 M12 11V16 M12 7.5V7.7"),
    Search("M17 10A7 7 0 1 1 3 10A7 7 0 1 1 17 10 M15 15L21 21"),
    Refresh("M20 10C19 3 10 1 5 6L3 9 M3 4V9H8 M4 14C5 21 14 23 19 18L21 15 M21 20V15H16"),
    Calendar("M6 5H18Q21 5 21 8V18Q21 21 18 21H6Q3 21 3 18V8Q3 5 6 5Z M7 3V7 M17 3V7 M3 10H21 M8 15H9 M14 15H15"),
    Repeat("M4 10V8Q4 6 7 6H19L16 3 M19 6L16 9 M20 14V16Q20 18 17 18H5L8 21 M5 18L8 15"),
    Sliders("M3 7H7 M12 7H21 M3 17H13 M18 17H21 M12 7A2.5 2.5 0 1 1 7 7A2.5 2.5 0 1 1 12 7 M18 17A2.5 2.5 0 1 1 13 17A2.5 2.5 0 1 1 18 17"),
    List("M4 6H5 M9 6H20 M4 12H5 M9 12H20 M4 18H5 M9 18H20"),
    Tag("M3 4H12L21 13L13 21L3 11Z M8 8H8.3"),
    Picture("M5 4H19Q22 4 22 7V17Q22 20 19 20H5Q2 20 2 17V7Q2 4 5 4Z M3 17L10 10L15 15L18 12L22 16 M16 8H16.2"),
    Gift("M3 8H21V12H3Z M5 12V21H19V12 M12 8V21 M12 8C2 8 5 -3 12 8C19 -3 22 8 12 8Z"),
    Snow("M12 2V22 M3.3 7L20.7 17 M20.7 7L3.3 17 M9 4L12 7L15 4 M9 20L12 17L15 20"),
    Wallet("M20 10V8Q20 6 18 6H5Q2 6 2 9V18Q2 21 5 21H18Q20 21 20 18V16 M5 6L17 2V6 M22 11H16Q13 11 13 13.5Q13 16 16 16H22Z")
}

@Composable
fun Glyph(
    mark: Mark, description: String? = null, modifier: Modifier = Modifier.size(18.dp),
    tint: Color = LocalContentColor.current, weight: Float = 1.8f, pixel: Boolean = false
) {
    val path = remember(mark) { PathParser().parsePathString(mark.data).toPath() }
    val sprite = if (pixel) remember(mark, tint, weight) {
        val bitmap = ImageBitmap(24, 24)
        Canvas(bitmap).drawPath(path, Paint().apply {
            color = tint
            style = PaintingStyle.Stroke
            strokeWidth = weight
            strokeCap = StrokeCap.Square
            strokeJoin = StrokeJoin.Miter
            isAntiAlias = false
        })
        bitmap
    } else null
    Canvas(modifier.then(if (description == null) Modifier else Modifier.semantics {
        contentDescription = description
    })) {
        if (sprite != null) drawImage(sprite, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.None)
        else scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(path, tint, style = Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
