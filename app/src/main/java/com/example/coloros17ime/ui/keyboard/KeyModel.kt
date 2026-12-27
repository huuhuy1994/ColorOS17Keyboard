package com.example.coloros17ime.ui.keyboard

import android.graphics.RectF

enum class KeyType { NORMAL, SPECIAL, SPACE, ENTER }
enum class KeyboardMode { QWERTY, SYMBOLS, SYMBOLS_EXTRA, NUMPAD, T9 }

/** What the focused field expects; decides the punctuation keys that are offered. */
enum class FieldKind { TEXT, EMAIL, URL, NUMBER, PHONE, DATE_TIME }

data class KeySpec(
    val code: String,
    val weight: Float = 1f,
    val type: KeyType = KeyType.NORMAL,
    val subHint: String? = null
)

data class DrawnKey(
    val spec: KeySpec,
    val bounds: RectF,
    val isNumberRow: Boolean
)

object KeyboardLayouts {
    val numberRow: List<KeySpec> = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        .map { KeySpec(it) }

    val qwertyRows: List<List<KeySpec>> = listOf(
        listOf(
            KeySpec("q", subHint = "@"),
            KeySpec("w", subHint = "#"),
            KeySpec("e", subHint = "ê"),
            KeySpec("r", subHint = "$"),
            KeySpec("t", subHint = "%"),
            KeySpec("y", subHint = "ý"),
            KeySpec("u", subHint = "ư"),
            KeySpec("i", subHint = "í"),
            KeySpec("o", subHint = "ô"),
            KeySpec("p", subHint = "/")
        ),
        listOf(
            KeySpec("a", subHint = "â"),
            KeySpec("s", subHint = "&"),
            KeySpec("d", subHint = "đ"),
            KeySpec("f", subHint = "-"),
            KeySpec("g", subHint = "+"),
            KeySpec("h", subHint = "("),
            KeySpec("j", subHint = ")"),
            KeySpec("k", subHint = ":"),
            KeySpec("l", subHint = ";")
        ),
        listOf(KeySpec("SHIFT", 1.48f, KeyType.SPECIAL)) +
            listOf(
                KeySpec("z", subHint = "*"),
                KeySpec("x", subHint = "\""),
                KeySpec("c", subHint = "'"),
                KeySpec("v", subHint = "_"),
                KeySpec("b", subHint = "="),
                KeySpec("n", subHint = "!"),
                KeySpec("m", subHint = "?")
            ) +
            listOf(KeySpec("DEL", 1.48f, KeyType.SPECIAL)),
        listOf(
            KeySpec("SYM", 1.45f, KeyType.SPECIAL),
            KeySpec(",", 1.0f, KeyType.NORMAL),
            KeySpec("SPACE", 4.5f, KeyType.SPACE),
            KeySpec(".", 1.0f, KeyType.NORMAL, subHint = "?"),
            KeySpec("ENTER", 1.6f, KeyType.ENTER)
        )
    )

    private val topRowDigits = mapOf(
        "q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5",
        "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0"
    )

    /**
     * Letter rows for the current field.
     * [digitsOnTopRow]: the number row is hidden, so the top letters carry 1..0 instead.
     */
    fun letterRows(digitsOnTopRow: Boolean, field: FieldKind): List<List<KeySpec>> {
        val top = if (digitsOnTopRow) qwertyRows[0].map { it.copy(subHint = topRowDigits[it.code]) } else qwertyRows[0]
        val left = when (field) {
            FieldKind.EMAIL -> "@"
            FieldKind.URL -> "/"
            else -> ","
        }
        val bottom = if (left == ",") qwertyRows[3] else qwertyRows[3].map { if (it.code == ",") it.copy(code = left) else it }
        return listOf(top, qwertyRows[1], qwertyRows[2], bottom)
    }

    fun padRows(field: FieldKind): List<List<KeySpec>> = when (field) {
        FieldKind.PHONE -> pad("+", "*", "#", ",")
        FieldKind.DATE_TIME -> pad("/", ":", "-", ".")
        else -> numpadRows
    }

    private fun pad(side1: String, side2: String, low1: String, low2: String): List<List<KeySpec>> = listOf(
        listOf(KeySpec("1", 1.2f), KeySpec("2", 1.2f), KeySpec("3", 1.2f), KeySpec(side1, 0.9f, KeyType.SPECIAL)),
        listOf(KeySpec("4", 1.2f), KeySpec("5", 1.2f), KeySpec("6", 1.2f), KeySpec(side2, 0.9f, KeyType.SPECIAL)),
        listOf(KeySpec("7", 1.2f), KeySpec("8", 1.2f), KeySpec("9", 1.2f), KeySpec("DEL", 0.9f, KeyType.SPECIAL)),
        listOf(
            KeySpec("ABC", 0.9f, KeyType.SPECIAL),
            KeySpec(low1, 0.8f, KeyType.SPECIAL),
            KeySpec("0", 1.2f),
            KeySpec(low2, 0.8f, KeyType.SPECIAL),
            KeySpec("ENTER", 0.9f, KeyType.ENTER)
        )
    )

    /** Long-press choices of a key, the digit first when the number row is hidden. */
    fun variantsFor(code: String, digitsOnTopRow: Boolean): List<String> {
        val own = longPressVariants[code.lowercase()].orEmpty()
        val digit = if (digitsOnTopRow) topRowDigits[code] else null
        return if (digit == null) own else listOf(digit) + own.filter { it != digit }
    }

    val symbolRows: List<List<KeySpec>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map { KeySpec(it) },
        listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/").map { KeySpec(it) },
        listOf(KeySpec("SYM2", 1.48f, KeyType.SPECIAL)) +
            listOf("*", "\"", "'", ":", ";", "!", "?").map { KeySpec(it) } +
            listOf(KeySpec("DEL", 1.48f, KeyType.SPECIAL)),
        listOf(
            KeySpec("ABC", 1.45f, KeyType.SPECIAL),
            KeySpec(",", 1.0f, KeyType.NORMAL),
            KeySpec("SPACE", 4.5f, KeyType.SPACE),
            KeySpec(".", 1.0f, KeyType.NORMAL),
            KeySpec("ENTER", 1.6f, KeyType.ENTER)
        )
    )

    val symbolExtraRows: List<List<KeySpec>> = listOf(
        listOf("~", "`", "|", "•", "√", "π", "÷", "×", "₫", "€").map { KeySpec(it) },
        listOf("£", "¥", "^", "°", "=", "{", "}", "\\", "[", "]").map { KeySpec(it) },
        listOf(KeySpec("SYM", 1.48f, KeyType.SPECIAL)) +
            listOf("_", "<", ">", "«", "»", "…", "©").map { KeySpec(it) } +
            listOf(KeySpec("DEL", 1.48f, KeyType.SPECIAL)),
        listOf(
            KeySpec("ABC", 1.45f, KeyType.SPECIAL),
            KeySpec(",", 1.0f, KeyType.NORMAL),
            KeySpec("SPACE", 4.5f, KeyType.SPACE),
            KeySpec(".", 1.0f, KeyType.NORMAL),
            KeySpec("ENTER", 1.6f, KeyType.ENTER)
        )
    )

    val t9Rows: List<List<KeySpec>> = listOf(
        listOf(
            KeySpec("T9_1", 1.25f, KeyType.NORMAL, subHint = ".,?!"),
            KeySpec("T9_2", 1.25f, KeyType.NORMAL, subHint = "ABC"),
            KeySpec("T9_3", 1.25f, KeyType.NORMAL, subHint = "DEF"),
            KeySpec("DEL", 0.95f, KeyType.SPECIAL)
        ),
        listOf(
            KeySpec("T9_4", 1.25f, KeyType.NORMAL, subHint = "GHI"),
            KeySpec("T9_5", 1.25f, KeyType.NORMAL, subHint = "JKL"),
            KeySpec("T9_6", 1.25f, KeyType.NORMAL, subHint = "MNO"),
            KeySpec("SHIFT", 0.95f, KeyType.SPECIAL)
        ),
        listOf(
            KeySpec("T9_7", 1.25f, KeyType.NORMAL, subHint = "PQRS"),
            KeySpec("T9_8", 1.25f, KeyType.NORMAL, subHint = "TUV"),
            KeySpec("T9_9", 1.25f, KeyType.NORMAL, subHint = "WXYZ"),
            KeySpec("ABC", 0.95f, KeyType.SPECIAL)
        ),
        listOf(
            KeySpec("SYM", 1.0f, KeyType.SPECIAL),
            KeySpec("SPACE", 2.0f, KeyType.SPACE),
            KeySpec(".", 0.8f, KeyType.NORMAL),
            KeySpec("ENTER", 1.1f, KeyType.ENTER)
        )
    )

    val numpadRows: List<List<KeySpec>> = pad("-", "+", ",", ".")

    val longPressVariants: Map<String, List<String>> = mapOf(
        "q" to listOf("@", "1"),
        "w" to listOf("#", "2"),
        "e" to listOf("ê", "è", "é", "ẻ", "ẽ", "ẹ"),
        "r" to listOf("$", "₫", "€"),
        "t" to listOf("%", "~"),
        "y" to listOf("ý", "ỳ", "ỷ", "ỹ", "ỵ"),
        "u" to listOf("ư", "ù", "ú", "ủ", "ũ", "ụ"),
        "i" to listOf("í", "ì", "ỉ", "ĩ", "ị"),
        "o" to listOf("ô", "ơ", "ò", "ó", "ỏ", "õ", "ọ"),
        "p" to listOf("/", "\\"),
        "a" to listOf("â", "ă", "à", "á", "ả", "ã", "ạ"),
        "s" to listOf("&", "ß"),
        "d" to listOf("đ"),
        "f" to listOf("-", "–", "—"),
        "g" to listOf("+", "±"),
        "h" to listOf("(", "["),
        "j" to listOf(")", "]"),
        "k" to listOf(":", "°"),
        "l" to listOf(";", "|"),
        "z" to listOf("*", "×"),
        "x" to listOf("\"", "“", "”"),
        "c" to listOf("'", "`"),
        "v" to listOf("_", "^"),
        "b" to listOf("=", "≈", "≠"),
        "n" to listOf("!", "¡"),
        "m" to listOf("?", "¿"),
        "0" to listOf("+", "°", "*"),
        "," to listOf(";", ":", "'", "\""),
        "/" to listOf("-", "_", "?", "=", "&"),
        "@" to listOf("_", "-", "+"),
        "." to listOf("?", "!", ",", "…", "@", ".vn", ".com")
    )
}
