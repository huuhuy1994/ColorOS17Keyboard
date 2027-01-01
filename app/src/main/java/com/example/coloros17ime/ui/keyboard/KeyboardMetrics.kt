package com.example.coloros17ime.ui.keyboard

/**
 * All vertical sizes of the keyboard, in dp, for one window size.
 *
 * The keyboard used to keep its portrait size after rotation: 922 of 1080 px on a phone, which hid the
 * text field completely. Sizes are now derived from the window height, and the total never exceeds a
 * fixed share of it.
 */
data class KeyboardMetrics(
    /** Phone held sideways: one shared strip, tighter gaps, numbers on long press. */
    val compact: Boolean,
    val keyHeightDp: Float,
    /** 0 when the number row is hidden. */
    val numberRowHeightDp: Float,
    val rowGapDp: Float,
    val columnGapDp: Float,
    val homeRowInsetDp: Float,
    val stripHeightDp: Float,
    val showQuickRow: Boolean,
    val topPaddingDp: Float,
    val bottomPaddingDp: Float,
    val bottomSpacerDp: Float,
    /** Khoảng hở giữa tấm phím và thanh dưới cùng, khi các phím dính thành một tấm kính. */
    val barGapDp: Float = 0f,
    /** Hàng gợi ý riêng dưới thanh công cụ; 0 khi hai thứ dùng chung một hàng. */
    val suggestionRowDp: Float = 0f
) {
    val showNumberRow: Boolean get() = numberRowHeightDp > 0f

    /** Height of the key area. The same for letters, symbols and number pads, so nothing jumps. */
    val stageHeightDp: Float
        get() = LETTER_ROWS * (keyHeightDp + rowGapDp) + STAGE_TAIL_DP + barGapDp +
            if (showNumberRow) numberRowHeightDp + rowGapDp else 0f

    /** Row height when the whole stage is shared by [rows] equal rows. */
    fun evenRowHeightDp(rows: Int): Float = (stageHeightDp - STAGE_TAIL_DP - barGapDp) / rows - rowGapDp

    val quickRowHeightDp: Float get() = if (showQuickRow) QUICK_ROW_DP else 0f

    val totalHeightDp: Float
        get() = topPaddingDp + stripHeightDp + suggestionRowDp + quickRowHeightDp + stageHeightDp + bottomPaddingDp + bottomSpacerDp

    companion object {
        const val LETTER_ROWS = 4
        const val STAGE_TAIL_DP = 2f
        const val QUICK_ROW_DP = 34f
        const val MIN_KEY_DP = 28f
        const val PORTRAIT_MAX_SHARE = 0.62f

        fun compute(
            windowHeightDp: Float,
            isLandscape: Boolean,
            preferredKeyHeightDp: Int,
            preferredBottomSpacerDp: Int,
            wantNumberRow: Boolean,
            wantNumberRowLandscape: Boolean,
            wantQuickRow: Boolean,
            landscapeSharePct: Int,
            navigationBarDp: Float = 0f,
            oneSlab: Boolean = false,
            twoRows: Boolean = false
        ): KeyboardMetrics {
            val height = windowHeightDp.coerceAtLeast(200f)
            val compact = isLandscape && height < 560f
            val share = if (isLandscape) landscapeSharePct.coerceIn(40, 65) / 100f else PORTRAIT_MAX_SHARE

            val base = if (compact) {
                KeyboardMetrics(
                    compact = true,
                    keyHeightDp = preferredKeyHeightDp.toFloat(),
                    numberRowHeightDp = 0f,
                    rowGapDp = 4f,
                    columnGapDp = 5f,
                    homeRowInsetDp = 18f,
                    stripHeightDp = 36f,
                    showQuickRow = false,
                    topPaddingDp = 3f,
                    bottomPaddingDp = 2f,
                    // Gesture bar only needs a sliver; a real button bar needs its full height.
                    bottomSpacerDp = (navigationBarDp + 4f).coerceIn(6f, 52f),
                    barGapDp = if (oneSlab) 5f else 0f
                )
            } else {
                KeyboardMetrics(
                    compact = false,
                    keyHeightDp = preferredKeyHeightDp.toFloat(),
                    numberRowHeightDp = 0f,
                    rowGapDp = 6f,
                    columnGapDp = 5f,
                    homeRowInsetDp = 14f,
                    stripHeightDp = if (twoRows) 46f else 40f,
                    showQuickRow = wantQuickRow,
                    topPaddingDp = if (twoRows) 7f else 5f,
                    bottomPaddingDp = 4f,
                    bottomSpacerDp = preferredBottomSpacerDp.toFloat(),
                    barGapDp = if (oneSlab) 8f else 0f,
                    suggestionRowDp = if (twoRows) 42f else 0f
                )
            }

            val numberRow = if (isLandscape) wantNumberRowLandscape else wantNumberRow
            // Number row : letter row, 36 : 46 at the default size
            val ratio = if (numberRow) 0.78f else 0f
            val fixed = base.topPaddingDp + base.stripHeightDp + base.suggestionRowDp + base.quickRowHeightDp + STAGE_TAIL_DP + base.barGapDp +
                base.bottomPaddingDp + base.bottomSpacerDp
            val gaps = base.rowGapDp * (LETTER_ROWS + if (numberRow) 1 else 0)
            val roomForKeys = height * share - fixed - gaps
            val largestKey = roomForKeys / (LETTER_ROWS + ratio)
            val key = minOf(preferredKeyHeightDp.toFloat(), largestKey).coerceAtLeast(MIN_KEY_DP)
            return base.copy(
                keyHeightDp = key,
                numberRowHeightDp = if (numberRow) minOf(key * ratio, 40f) else 0f
            )
        }
    }
}
