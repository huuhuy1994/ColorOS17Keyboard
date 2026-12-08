package com.example.coloros17ime

import android.content.Context
import java.text.Normalizer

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
        "nhe" to "nhé", "dien" to "điện", "thoai" to "thoại", "tinh" to "tính",
        "cung" to "cùng", "chan" to "chán", "tuyet" to "tuyết", "quyen" to "quyền",
        "chuyen" to "chuyện", "nhanh" to "nhanh", "cham" to "chậm", "dep" to "đẹp",
        "xau" to "xấu", "vui" to "vui", "buon" to "buồn", "kho" to "khó",
        "de" to "dễ", "dung" to "đúng", "sai" to "sai", "nho" to "nhớ",
        "quen" to "quên", "hieu" to "hiểu", "yeu" to "yêu", "thuong" to "thương"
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
        "gửi" to listOf("anh", "chị", "em"),
        "vô" to listOf("cùng", "tận", "đối"),
        "rất" to listOf("nhiều", "vui", "đẹp")
    )

    private fun stripAccents(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return normalized.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace('đ', 'd')
            .replace('Đ', 'D')
            .lowercase()
    }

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

    fun suggestCandidates(composing: String, learnedWords: List<String> = emptyList()): List<String> {
        val lower = composing.lowercase()
        val plain = stripAccents(composing)
        val results = linkedSetOf<String>()

        fallbackCorrections[lower]?.let { results.add(it) }
        fallbackCorrections[plain]?.let { results.add(it) }

        if (lower.length >= 2) {
            learnedWords
                .filter { it.lowercase().startsWith(lower) || stripAccents(it).startsWith(plain) }
                .take(2)
                .forEach { results.add(it) }

            loadedWords
                .filter { it.lowercase().startsWith(lower) || stripAccents(it).startsWith(plain) }
                .take(3)
                .forEach { results.add(it) }
        }

        if (composing.firstOrNull()?.isUpperCase() == true) {
            return results.map { item -> item.replaceFirstChar { it.uppercase() } }
        }
        return results.toList()
    }

    fun suggestForCurrent(composing: String, learnedWords: List<String> = emptyList()): String? {
        val candidates = suggestCandidates(composing, learnedWords)
        return candidates.firstOrNull { it.lowercase() != composing.lowercase() } ?: candidates.firstOrNull()
    }

    fun predictNextWords(lastCommittedWord: String): List<String> {
        val key = lastCommittedWord.trim().lowercase()
        return nextWordBigrams[key] ?: listOf("và", "là", "của")
    }
}
