package net.lifeupapp.app.ui.page.item

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.view.AsyncImage
import net.lifeupapp.app.ui.view.loadImageBitmap

private enum class ProductIcon(val silhouette: String, val detail: String) {
    MUG(
        "M7 18H34V28Q34 39 23 39H18Q7 39 7 28Z",
        "M34 20H38C46 20 44 32 34 32 M6 42H36 M16 13C19 9 13 9 16 5 M24 13C27 9 21 9 24 5"
    ),
    TICKET(
        "M4 11H44V19C37 19 37 29 44 29V37H4V29C11 29 11 19 4 19Z",
        "M32 12V17M32 22V26M32 31V36 M17 19L25 24L17 29Z"
    ),
    BOOK(
        "M9 11Q9 6 14 6H38V34H14Q9 34 9 39Z",
        "M9 39Q9 42 14 42H38 M35 34V41 M17 15H30 M17 21H25"
    ),
    BOX(
        "M5 15L24 6L43 15V33L24 42L5 33Z",
        "M5 15L24 24L43 15 M24 24V42 M15 11L34 20V27"
    ),
    GIFT(
        "M5 17H43V25H5Z M8 25H40V41H8Z",
        "M24 17V41 M24 17C3 17 14 -6 24 17C34 -6 45 17 24 17"
    );

    companion object {
        fun forName(name: String): ProductIcon {
            val title = name.lowercase()
            fun matches(vararg words: String) = words.any { title.contains(it) }
            return when {
                matches("咖啡", "coffee", "latte", "espresso", "茶", "tea ", "拿铁", "拿鐵") -> MUG
                matches("票", "电影", "電影", "movie", "ticket", "券") -> TICKET
                matches("阅读", "閱讀", "书", "書", "read", "book") -> BOOK
                matches("礼物", "禮物", "gift", "礼盒", "禮盒") -> GIFT
                else -> BOX
            }
        }
    }
}

@Composable
internal fun MerchandiseArt(name: String, icon: String, size: Dp, modifier: Modifier = Modifier) {
    val palette = LocalAppPalette.current
    val kind = remember(name) { ProductIcon.forName(name) }
    val tone = when (kind) {
        ProductIcon.MUG -> palette.coin
        ProductIcon.TICKET -> palette.reward
        ProductIcon.BOOK -> palette.success
        ProductIcon.GIFT, ProductIcon.BOX -> palette.accentInk
    }
    val supplied = icon.isNotBlank() && !icon.endsWith("/")
    val tint = if (supplied) palette.field else lerp(palette.page, tone, if (palette.isLight) .075f else .13f)
    Box(modifier.clip(MaterialTheme.shapes.small).background(tint), contentAlignment = Alignment.Center) {
        key(icon) {
            AsyncImage(
                condition = supplied,
                load = { loadImageBitmap(icon) },
                painterFor = { remember(it) { BitmapPainter(it) } },
                contentDescription = name,
                modifier = Modifier.size(size),
                onError = {
                    val body = remember(kind) { PathParser().parsePathString(kind.silhouette).toPath() }
                    val lines = remember(kind) { PathParser().parsePathString(kind.detail).toPath() }
                    Canvas(Modifier.size(size * .72f)) {
                        val stroke = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        scale(this.size.minDimension / 48f, pivot = Offset.Zero) {
                            drawPath(body, tone.copy(alpha = .12f))
                            drawPath(body, tone, style = stroke)
                            drawPath(lines, tone, style = stroke)
                        }
                    }
                }
            )
        }
    }
}
