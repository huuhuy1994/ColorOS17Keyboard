package com.example.coloros17ime

import android.content.Context

object VietnameseDictionary {
    private var loadedWords: List<String> = emptyList()
    private var initialized = false

    private val fallbackCorrections = mapOf(
        "khong" to "không", "duoc" to "được", "nguoi" to "người", "nhung" to "những",
        "nhieu" to "nhiều", "biet" to "biết", "viec" to "việc", "thoi" to "thời",
        "ngay" to "ngày", "minh" to "mình", "ban" to "bạn", "cam" to "cảm",
        "on" to "ơn", "xin" to "xin", "chao" to "chào", "dang" to "đang",
        "kiem" to "kiểm", "dangky" to "đăng ký", "gui" to "gửi", "hom" to "hôm",
        "tuan" to "tuần", "thang" to "tháng", "lam" to "làm", "giup" to "giúp",
        "nhe" to "nhé", "dien" to "điện", "thoai" to "thoại", "tinh" to "tính"
    )

    private val nextWordBigrams = mapOf(
        "cảm" to listOf("ơn", "giác", "thấy"),
        "xin" to listOf("chào", "lỗi", "phép"),
        "hôm" to listOf("nay", "qua", "kia"),
        "ngày" to listOf("mai", "hôm", "nghỉ"),
        "không" to listOf("có", "biết", "được"),
        "đang" to listOf("làm", "đi", "kiểm"),
        "kiểm" to listOf("tra", "định", "soát"),
        "đăng" to listOf("kiểm", "ký", "nhập"),
        "báo" to listOf("cáo", "giá", "tin"),
        "thời" to listOf("gian", "tiết", "điểm"),
        "công" to listOf("việc", "ty", "tác"),
        "vui" to listOf("lòng", "vẻ", "mừng"),
        "trân" to listOf("trọng", "quý", "tình"),
        "gửi" to listOf("anh", "chị", "em")
    )

    fun ensureLoaded(context: Context) {
        if (initialized) return
        initialized = true
        loadedWords = try {
            context.assets.open("vi_words.txt").bufferedReader().useLines { seq ->
                seq.map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun suggestForCurrent(composing: String, learnedWords: List<String> = emptyList()): String? {
        val lower = composing.lowercase()
        val corrected = fallbackCorrections[lower]
        if (corrected != null && corrected != lower) {
            return if (composing.firstOrNull()?.isUpperCase() == true) {
                corrected.replaceFirstChar { it.uppercase() }
            } else {
                corrected
            }
        }
        if (lower.length >= 2) {
            val learnedMatch = learnedWords.firstOrNull {
                it.lowercase().startsWith(lower) && it.lowercase() != lower
            }
            if (learnedMatch != null) return learnedMatch

            val assetMatch = loadedWords.firstOrNull { it.startsWith(lower) && it != lower }
            if (assetMatch != null) {
                return if (composing.firstOrNull()?.isUpperCase() == true) {
                    assetMatch.replaceFirstChar { it.uppercase() }
                } else {
                    assetMatch
                }
            }
        }
        return null
    }

    fun predictNextWords(lastCommittedWord: String): List<String> {
        val key = lastCommittedWord.trim().lowercase()
        return nextWordBigrams[key] ?: listOf("và", "là", "của")
    }
}
