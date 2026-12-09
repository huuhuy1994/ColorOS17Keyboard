package com.example.coloros17ime.ui.keyboard

import android.graphics.RectF

enum class KeyType { NORMAL, SPECIAL, SPACE, ENTER }
enum class KeyboardMode { QWERTY, SYMBOLS, NUMPAD }

data class KeySpec(
    val code: String,
    val weight: Float = 1f,
    val type: KeyType = KeyType.NORMAL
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
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p").map { KeySpec(it) },
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l").map { KeySpec(it) },
        listOf(KeySpec("SHIFT", 1.48f, KeyType.SPECIAL)) +
            listOf("z", "x", "c", "v", "b", "n", "m").map { KeySpec(it) } +
            listOf(KeySpec("DEL", 1.48f, KeyType.SPECIAL)),
        listOf(
            KeySpec("SYM", 1.45f, KeyType.SPECIAL),
            KeySpec(",", 1.0f, KeyType.NORMAL),
            KeySpec("SPACE", 4.5f, KeyType.SPACE),
            KeySpec(".", 1.0f, KeyType.NORMAL),
            KeySpec("ENTER", 1.6f, KeyType.ENTER)
        )
    )

    val symbolRows: List<List<KeySpec>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map { KeySpec(it) },
        listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/").map { KeySpec(it) },
        listOf(KeySpec("ABC", 1.48f, KeyType.SPECIAL)) +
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

    val numpadRows: List<List<KeySpec>> = listOf(
        listOf(KeySpec("1", 1.2f), KeySpec("2", 1.2f), KeySpec("3", 1.2f), KeySpec("-", 0.9f, KeyType.SPECIAL)),
        listOf(KeySpec("4", 1.2f), KeySpec("5", 1.2f), KeySpec("6", 1.2f), KeySpec("+", 0.9f, KeyType.SPECIAL)),
        listOf(KeySpec("7", 1.2f), KeySpec("8", 1.2f), KeySpec("9", 1.2f), KeySpec("DEL", 0.9f, KeyType.SPECIAL)),
        listOf(
            KeySpec("ABC", 1.0f, KeyType.SPECIAL),
            KeySpec("0", 1.4f),
            KeySpec(".", 1.0f, KeyType.SPECIAL),
            KeySpec("ENTER", 1.1f, KeyType.ENTER)
        )
    )

    val longPressVariants: Map<String, List<String>> = mapOf(
        "a" to listOf("à", "á", "ả", "ã", "ạ", "ă", "â"),
        "e" to listOf("è", "é", "ẻ", "ẽ", "ẹ", "ê"),
        "i" to listOf("ì", "í", "ỉ", "ĩ", "ị"),
        "o" to listOf("ò", "ó", "ỏ", "õ", "ọ", "ô", "ơ"),
        "u" to listOf("ù", "ú", "ủ", "ũ", "ụ", "ư"),
        "y" to listOf("ỳ", "ý", "ỷ", "ỹ", "ỵ"),
        "d" to listOf("đ"),
        "s" to listOf("ß", "$"),
        "0" to listOf("+", "°", "*"),
        "." to listOf(",", "?", "!", "…", "@", ".vn", ".com")
    )
}
