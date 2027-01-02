package net.lifeupapp.app.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// QR Model 2, version 5-L. One block, no interleaving. The pairing URI is ASCII.
private const val SIDE = 37
private const val MARGIN = 4
private const val DATA = 108
private const val PARITY = 26
private const val FORMAT_L_MASK_0 = 0x77C4

private fun multiply(left: Int, right: Int): Int {
    var factor = left
    var product = 0
    for (bit in 0..7) {
        if (right and (1 shl bit) != 0) product = product xor factor
        factor = factor shl 1
        if (factor >= 256) factor = factor xor 0x11D
    }
    return product
}

// Coefficients in descending degree, including the leading 1.
private val generator = IntArray(PARITY + 1).apply {
    this[0] = 1
    var root = 1
    for (degree in 1..PARITY) {
        for (i in degree downTo 1) this[i] = this[i] xor multiply(this[i - 1], root)
        root = multiply(root, 2)
    }
}

private fun codewords(text: String): IntArray {
    require(text.length <= 102 && text.all { it.code < 128 }) { "Expected an ASCII pairing URI of at most 102 bytes" }
    val words = IntArray(DATA + PARITY)
    // Four mode bits, eight length bits and four zero terminator bits surround the payload.
    words[0] = 0x40 or (text.length ushr 4)
    words[1] = (text.length and 15) shl 4
    text.forEachIndexed { i, c ->
        words[i + 1] = words[i + 1] or (c.code ushr 4)
        words[i + 2] = (c.code and 15) shl 4
    }
    for (i in text.length + 2 until DATA) words[i] = if ((i - text.length) % 2 == 0) 0xEC else 0x11
    val remainder = words.copyOf()
    for (i in 0 until DATA) {
        val lead = remainder[i]
        for (j in 1..PARITY) remainder[i + j] = remainder[i + j] xor multiply(lead, generator[j])
    }
    remainder.copyInto(words, DATA, DATA)
    return words
}

internal fun pairingQr(payload: String): Array<BooleanArray> {
    val words = codewords(payload)
    val matrix = Array(SIDE) { BooleanArray(SIDE) }
    val reserved = Array(SIDE) { BooleanArray(SIDE) }
    fun fixed(x: Int, y: Int, dark: Boolean) {
        matrix[y][x] = dark
        reserved[y][x] = true
    }
    fun finder(cx: Int, cy: Int) {
        for (y in maxOf(0, cy - 4)..minOf(SIDE - 1, cy + 4)) {
            for (x in maxOf(0, cx - 4)..minOf(SIDE - 1, cx + 4)) {
                val radius = maxOf(abs(x - cx), abs(y - cy))
                fixed(x, y, radius == 3 || radius <= 1)
            }
        }
    }
    finder(3, 3)
    finder(33, 3)
    finder(3, 33)
    for (i in 8..28) {
        fixed(i, 6, i % 2 == 0)
        fixed(6, i, i % 2 == 0)
    }
    for (dy in -2..2) for (dx in -2..2) {
        fixed(30 + dx, 30 + dy, maxOf(abs(dx), abs(dy)) != 1)
    }
    for (i in 0..14) {
        val dark = FORMAT_L_MASK_0 and (1 shl i) != 0
        when (i) {
            in 0..5 -> fixed(8, i, dark)
            6, 7 -> fixed(8, i + 1, dark)
            8 -> fixed(7, 8, dark)
            else -> fixed(14 - i, 8, dark)
        }
        if (i < 8) fixed(36 - i, 8, dark) else fixed(8, i + 22, dark)
    }
    fixed(8, 29, true)

    var bit = 0
    var right = SIDE - 1
    var ascending = true
    while (right > 0) {
        if (right == 6) right--
        for (row in 0 until SIDE) {
            val y = if (ascending) SIDE - 1 - row else row
            for (x in right downTo right - 1) {
                if (reserved[y][x]) continue
                val black = bit < words.size * 8 && words[bit / 8] and (128 ushr (bit % 8)) != 0
                matrix[y][x] = black xor ((x + y) % 2 == 0)
                bit++
            }
        }
        right -= 2
        ascending = !ascending
    }
    check(bit == words.size * 8 + 7)
    return matrix
}

@Composable
internal fun PairingQr(payload: String, description: String, modifier: Modifier) {
    val matrix = remember(payload) { pairingQr(payload) }
    val modules = SIDE + 2 * MARGIN
    Canvas(modifier.sizeIn(minWidth = modules.dp, minHeight = modules.dp).semantics {
        contentDescription = description
    }) {
        // Scanner contrast and the four-module quiet zone are independent of the app theme.
        drawRect(Color.White)
        val unit = size.minDimension.toInt() / modules
        if (unit == 0) return@Canvas
        val left = (size.width.toInt() - SIDE * unit) / 2
        val top = (size.height.toInt() - SIDE * unit) / 2
        val square = Size(unit.toFloat(), unit.toFloat())
        matrix.forEachIndexed { y, row ->
            row.forEachIndexed { x, black ->
                if (black) drawRect(Color.Black, Offset((left + x * unit).toFloat(), (top + y * unit).toFloat()), square)
            }
        }
    }
}
