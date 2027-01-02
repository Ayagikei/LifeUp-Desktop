package net.lifeupapp.app

import net.lifeupapp.app.ui.component.pairingQr

internal fun qrChecks() {
    val uri = "lifeupcloud://pair?v=1&ip=192.168.4.22&port=50000&nonce=0123456789abcdef0123456789abcdef"
    val matrix = pairingQr(uri)
    check(matrix.size == 37 && matrix.all { it.size == 37 })
    check(matrix.contentDeepEquals(pairingQr(uri)))
    val finder = listOf("1111111", "1000001", "1011101", "1011101", "1011101", "1000001", "1111111")
    val alignment = listOf("11111", "10001", "10101", "10001", "11111")
    fun expect(left: Int, top: Int, rows: List<String>) {
        for ((i, row) in rows.withIndex()) {
            val actual = matrix[top + i].slice(left until left + row.length).joinToString("") { if (it) "1" else "0" }
            check(row == actual)
        }
    }
    expect(0, 0, finder)
    expect(30, 0, finder)
    expect(0, 30, finder)
    expect(28, 28, alignment)
    expect(0, 8, listOf("111011111"))
    expect(29, 8, listOf("11000100"))
    for (i in 8..28) check(matrix[6][i] == (i % 2 == 0) && matrix[i][6] == (i % 2 == 0))
    check(matrix[29][8])
    for (text in listOf(uri, "x", "A".repeat(102))) {
        val symbol = pairingQr(text)
        val bits = mutableListOf<Boolean>()
        // Read the payload back, identifying the function regions by their bounding boxes.
        val columns = (36 downTo 0).filterNot { it == 6 }.chunked(2)
        columns.forEachIndexed { index, pair ->
            val rows = if (index % 2 == 0) 36 downTo 0 else 0..36
            for (y in rows) for (x in pair) {
                if (y == 6 || (x <= 8 && (y <= 8 || y >= 29)) || (x >= 29 && y <= 8)) continue
                if (x in 28..32 && y in 28..32) continue
                bits += symbol[y][x] xor (x % 2 == y % 2)
            }
        }
        check(bits.size == 1079 && bits.takeLast(7).none { it })
        fun number(start: Int, length: Int) = bits.subList(start, start + length)
            .fold(0) { value, bit -> value * 2 + if (bit) 1 else 0 }
        check(number(0, 4) == 4 && number(4, 8) == text.length)
        text.forEachIndexed { i, c -> check(number(12 + i * 8, 8) == c.code) }
        check(number(12 + text.length * 8, 4) == 0)
        check(number(16 + text.length * 8, 16) == 0xEC11)
        // The complete code polynomial must vanish at each of the 26 required roots.
        for (power in 0 until 26) {
            var value = 0
            for (i in 0 until 134) {
                repeat(power) {
                    value *= 2
                    if (value > 255) value = value xor 285
                }
                value = value xor number(i * 8, 8)
            }
            check(value == 0)
        }
    }
    check(runCatching { pairingQr("A".repeat(103)) }.exceptionOrNull() is IllegalArgumentException)
    check(runCatching { pairingQr("非 ASCII") }.exceptionOrNull() is IllegalArgumentException)
}
