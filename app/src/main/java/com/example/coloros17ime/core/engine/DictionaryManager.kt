package com.example.coloros17ime.core.engine

import android.content.Context
import com.example.coloros17ime.KeyboardPrefs
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

object DictionaryManager {
    private class TrieNode {
        val children = HashMap<Char, TrieNode>(4)
        val words = ArrayList<String>(2)
    }

    @Volatile
    private var initialized = false
    private val loaderExecutor = Executors.newSingleThreadExecutor()
    private val plainTrieRoot = TrieNode()
    private val exactPlainMap = HashMap<String, MutableList<String>>(8192)
    private val combiningMarksRegex = Regex("\\p{InCombiningDiacriticalMarks}+")

    // RAM-cached learned words for debounced disk persistence
    private val pendingLearnedDelta = ConcurrentHashMap<String, Int>()
    private val pendingCommitCount = AtomicInteger(0)

    private val priorityCorrections = mapOf(
        "ko" to listOf("không", "ko"),
        "k" to listOf("không", "k"),
        "dc" to listOf("được", "đc"),
        "đc" to listOf("được", "đc"),
        "ntn" to listOf("như thế nào"),
        "mn" to listOf("mọi người"),
        "vs" to listOf("với"),
        "hnay" to listOf("hôm nay"),
        "hqua" to listOf("hôm qua"),
        "tks" to listOf("cảm ơn"),
        "cung" to listOf("cùng", "cung", "cũng", "cứng"),
        "tuyet" to listOf("tuyết", "tuyệt"),
        "nguoi" to listOf("người", "nguôi", "nguội"),
        "khong" to listOf("không", "khống", "khổng"),
        "duoc" to listOf("được", "dược"),
        "nhung" to listOf("những", "nhưng", "nhung"),
        "nhieu" to listOf("nhiều", "nhiễu"),
        "biet" to listOf("biết", "biệt"),
        "viec" to listOf("việc"),
        "thoi" to listOf("thời", "thôi", "thói"),
        "ngay" to listOf("ngày", "ngay", "ngáy"),
        "minh" to listOf("mình", "minh"),
        "ban" to listOf("bạn", "bàn", "bản", "bán"),
        "cam" to listOf("cảm", "cầm", "cấm", "cam"),
        "dang" to listOf("đang", "đăng", "đáng", "dạng"),
        "viet" to listOf("viết", "Việt", "việt"),
        "chuyen" to listOf("chuyện", "chuyển", "chuyến", "chuyên"),
        "quyen" to listOf("quyền", "quyển", "quyên"),
        "dien" to listOf("điện", "diễn", "diện"),
        "thoai" to listOf("thoại", "thoải"),
        "tinh" to listOf("tính", "tình", "tỉnh", "tin"),
        "luon" to listOf("luôn", "lượn", "luồn"),
        "duong" to listOf("đường", "dương", "dưỡng"),
        "thuong" to listOf("thương", "thường", "thưởng"),
        "truong" to listOf("trường", "trưởng", "trương")
    )

    private val bigrams = mapOf(
        "cảm" to listOf("ơn", "giác", "thấy"),
        "xin" to listOf("chào", "lỗi", "phép"),
        "hôm" to listOf("nay", "qua", "kia"),
        "ngày" to listOf("mai", "hôm", "nghỉ"),
        "không" to listOf("có", "biết", "được"),
        "đang" to listOf("làm", "đi", "ở"),
        "kiểm" to listOf("tra", "định", "soát"),
        "đăng" to listOf("ký", "nhập", "tải"),
        "báo" to listOf("cáo", "giá", "tin"),
        "thời" to listOf("gian", "tiết", "điểm"),
        "công" to listOf("việc", "ty", "tác"),
        "điện" to listOf("thoại", "tử", "lực"),
        "vui" to listOf("lòng", "vẻ", "mừng"),
        "trân" to listOf("trọng", "quý", "tình"),
        "gửi" to listOf("anh", "chị", "em"),
        "vô" to listOf("cùng", "tận", "đối"),
        "rất" to listOf("nhiều", "vui", "tốt"),
        "tuyệt" to listOf("vời", "đối", "đẹp"),
        "hoàn" to listOf("thành", "toàn", "hảo"),
        "xác" to listOf("nhận", "thực", "minh"),
        "thông" to listOf("báo", "tin", "minh"),
        "tài" to listOf("khoản", "liệu", "chính"),
        "mật" to listOf("khẩu", "mã", "thiết"),
        "bàn" to listOf("phím", "bạc", "giao"),
        "tiếng" to listOf("Việt", "Anh", "nói"),
        "hệ" to listOf("thống", "điều", "quả"),
        "chúc" to listOf("mừng", "bạn", "ngủ"),
        "hẹn" to listOf("gặp", "lại", "nhau")
    )

    fun ensureLoadedAsync(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        loaderExecutor.execute {
            if (initialized) return@execute
            try {
                appContext.assets.open("vi_words.txt").bufferedReader().useLines { lines ->
                    loadWords(lines.map { it.trim() }.filter { it.isNotEmpty() }.toList())
                }
            } catch (_: Exception) {
                loadWords(priorityCorrections.values.flatten())
            }
            initialized = true
        }
    }

    internal fun loadWords(words: Collection<String>) {
        synchronized(this) {
            for (word in words) {
                val plain = stripAccents(word)
                if (plain.isEmpty()) continue
                exactPlainMap.getOrPut(plain) { ArrayList(3) }.let { list ->
                    if (word !in list) list.add(word)
                }
                var node = plainTrieRoot
                for (ch in plain) {
                    node = node.children.getOrPut(ch) { TrieNode() }
                }
                if (word !in node.words && node.words.size < 6) {
                    node.words.add(word)
                }
            }
        }
    }

    fun recordLearnedWordDebounced(word: String, prefs: KeyboardPrefs, isIncognitoOrPassword: Boolean) {
        if (isIncognitoOrPassword) return
        val cleaned = word.trim()
        if (cleaned.length < 2 || cleaned.length > 24) return
        if (cleaned.all { it.isDigit() || !it.isLetterOrDigit() }) return

        pendingLearnedDelta.merge(cleaned, 1) { a, b -> a + b }
        if (pendingCommitCount.incrementAndGet() >= 20) {
            flushLearnedWords(prefs)
        }
    }

    fun flushLearnedWords(prefs: KeyboardPrefs) {
        if (pendingLearnedDelta.isEmpty()) return
        val snapshot = HashMap<String, Int>(pendingLearnedDelta)
        pendingLearnedDelta.clear()
        pendingCommitCount.set(0)

        loaderExecutor.execute {
            val merged = prefs.getLearnedWordWeights().toMutableMap()
            snapshot.forEach { (w, delta) ->
                merged[w] = (merged[w] ?: 0) + delta
            }
            prefs.saveLearnedWordWeights(merged)
        }
    }

    fun stripAccents(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return normalized.replace(combiningMarksRegex, "")
            .replace('đ', 'd')
            .replace('Đ', 'D')
            .lowercase()
    }

    fun suggestCandidates(
        composing: String,
        storedLearnedWeights: Map<String, Int> = emptyMap(),
        limit: Int = 5
    ): List<String> {
        if (composing.isEmpty()) return emptyList()
        val lower = composing.lowercase()
        val plain = stripAccents(composing)
        val ranked = LinkedHashSet<String>()

        val combinedLearned = if (pendingLearnedDelta.isEmpty()) {
            storedLearnedWeights
        } else {
            HashMap(storedLearnedWeights).apply {
                pendingLearnedDelta.forEach { (k, v) -> this[k] = (this[k] ?: 0) + v }
            }
        }

        combinedLearned.entries
            .asSequence()
            .filter {
                val wLower = it.key.lowercase()
                wLower.startsWith(lower) || stripAccents(it.key).startsWith(plain)
            }
            .sortedByDescending { it.value }
            .take(2)
            .forEach { ranked.add(it.key) }

        priorityCorrections[lower]?.forEach { ranked.add(it) }
        priorityCorrections[plain]?.forEach { ranked.add(it) }

        synchronized(this) {
            exactPlainMap[plain]?.forEach { ranked.add(it) }
            if (ranked.size < limit && plain.length >= 2) {
                collectPrefixMatches(plain, ranked, limit)
            }
        }

        val capitalize = composing.firstOrNull()?.isUpperCase() == true
        return ranked.take(limit).map { word ->
            if (capitalize) word.replaceFirstChar { it.uppercase() } else word
        }
    }

    private fun collectPrefixMatches(prefix: String, out: MutableSet<String>, limit: Int) {
        var node: TrieNode = plainTrieRoot
        for (ch in prefix) {
            node = node.children[ch] ?: return
        }
        val queue = ArrayDeque<TrieNode>()
        queue.add(node)
        while (queue.isNotEmpty() && out.size < limit) {
            val current = queue.removeFirst()
            for (w in current.words) {
                out.add(w)
                if (out.size >= limit) return
            }
            for (child in current.children.values) {
                queue.add(child)
            }
        }
    }

    fun predictNextWords(lastCommittedWord: String): List<String> {
        val key = lastCommittedWord.trim().lowercase()
        return bigrams[key] ?: listOf("và", "là", "của")
    }
}
