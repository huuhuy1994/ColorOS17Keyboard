package com.example.coloros17ime.core.emoji

import android.content.Context
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import com.example.coloros17ime.core.engine.DictionaryManager
import java.util.concurrent.Executors

/**
 * The full Unicode emoji set with Vietnamese and English keywords (assets/emoji.tsv, from emojibase / CLDR).
 * Loaded once, in the background, the first time the emoji panel opens.
 */
object EmojiRepository {

    class Entry(val emoji: String, val label: String, val keywords: String)

    /** Same order as the tabs: faces, people, animals, food, travel, activities, objects, symbols, flags. */
    private val groupIds = listOf(0, 1, 3, 4, 5, 6, 7, 8, 9)
    val groupCount: Int get() = groupIds.size

    @Volatile
    private var groups: List<List<Entry>> = emptyList()
    val isLoaded: Boolean get() = groups.isNotEmpty()

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

    fun ensureLoaded(context: Context, onReady: () -> Unit) {
        if (isLoaded) {
            onReady()
            return
        }
        val assets = context.assets
        executor.execute {
            if (!isLoaded) {
                try {
                    val paint = Paint()
                    val lines = assets.open("emoji.tsv").bufferedReader().use { it.readLines() }
                    // Emoji newer than the phone's font would show up as empty boxes
                    groups = parse(lines) { paint.hasGlyph(it) }
                } catch (_: Exception) {
                }
            }
            mainHandler.post(onReady)
        }
    }

    internal fun parse(lines: List<String>, canDraw: (String) -> Boolean): List<List<Entry>> {
        val byGroup = HashMap<Int, ArrayList<Entry>>()
        for (line in lines) {
            val p = line.split('\t')
            if (p.size < 4) continue
            val group = p[0].toIntOrNull() ?: continue
            if (!canDraw(p[1])) continue
            byGroup.getOrPut(group) { ArrayList(256) }.add(Entry(p[1], p[2], p[3]))
        }
        return groupIds.map { byGroup[it].orEmpty() }
    }

    fun group(index: Int): List<String> = groups.getOrNull(index)?.map { it.emoji }.orEmpty()

    /** Accents are optional: "cuoi", "cười" and "laugh" all find 😂. */
    fun search(query: String, limit: Int = 40): List<String> = searchIn(groups, query, limit)

    internal fun searchIn(source: List<List<Entry>>, query: String, limit: Int): List<String> {
        val tokens = DictionaryManager.stripAccents(query).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        val scored = ArrayList<Pair<String, Int>>()
        for (group in source) for (e in group) {
            var score = 0
            var all = true
            for (t in tokens) {
                val s = scoreToken(e, t)
                if (s == 0) {
                    all = false
                    break
                }
                score += s
            }
            if (all) scored.add(e.emoji to score - e.label.length / 12)
        }
        return scored.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    private fun scoreToken(e: Entry, token: String): Int = maxOf(
        wordScore(e.label, token, whole = 40, prefix = 18),
        wordScore(e.keywords, token, whole = 24, prefix = 9)
    )

    private fun wordScore(text: String, token: String, whole: Int, prefix: Int): Int {
        var from = 0
        var best = 0
        while (true) {
            val at = text.indexOf(token, from)
            if (at < 0) return best
            if (at == 0 || text[at - 1] == ' ') {
                val end = at + token.length
                if (end == text.length || text[end] == ' ') return whole
                best = prefix
            }
            from = at + 1
        }
    }
}
