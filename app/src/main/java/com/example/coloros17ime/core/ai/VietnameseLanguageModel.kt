package com.example.coloros17ime.core.ai

import java.io.DataInputStream
import java.io.InputStream

/**
 * Small Vietnamese trigram model that lives entirely on the phone (assets/vi_lm.bin, ~5 MB).
 * It knows 7,700 syllables, 450,000 pairs and 800,000 triples and answers two questions in well
 * under a millisecond: "how natural is this word here?" and "which words usually come next?".
 *
 * Ids: 0 = unknown / comma, 1 = sentence edge, 2 = number, 3.. = syllables (old-style tones: hòa, khỏe).
 */
class VietnameseLanguageModel private constructor(
    private val words: Array<String>,
    private val uniP: ByteArray,
    private val uniB: ByteArray,
    private val biStart: IntArray,
    private val biId: ShortArray,
    private val biP: ByteArray,
    private val biB: ByteArray,
    private val triStart: IntArray,
    private val triId: ShortArray,
    private val triP: ByteArray
) {
    data class Next(val word: String, val score: Float, val properName: Boolean)

    private val ids = HashMap<String, Int>(words.size * 2).apply {
        for (i in 3 until words.size) put(words[i], i)
    }

    /** ban -> bạn, bàn, bán, ban ... */
    private val byPlain = HashMap<String, IntArray>().also { map ->
        val lists = HashMap<String, ArrayList<Int>>()
        for (i in 3 until words.size) lists.getOrPut(VietnameseText.plain(words[i])) { ArrayList(4) }.add(i)
        lists.forEach { (k, v) -> map[k] = v.toIntArray() }
    }

    fun id(word: String): Int = ids[VietnameseText.oldTone(word.lowercase())] ?: 0
    fun word(id: Int): String = words[id]
    fun withPlain(plain: String): IntArray = byPlain[plain] ?: EMPTY
    fun isSyllable(word: String): Boolean = id(word) > 2

    private fun findBigram(v: Int, w: Int): Int = search(biId, biStart[v], biStart[v + 1], w)

    private fun search(a: ShortArray, from: Int, to: Int, key: Int): Int {
        var lo = from
        var hi = to - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val x = a[mid].toInt() and 0xFFFF
            if (x < key) lo = mid + 1 else if (x > key) hi = mid - 1 else return mid
        }
        return -1
    }

    private fun bigramScore(v: Int, w: Int): Float {
        if (v == 0) return -(uniP[w].toInt() and 0xFF) / 12f
        val i = findBigram(v, w)
        return if (i >= 0) -(biP[i].toInt() and 0x7F) / 8f
        else -(uniB[v].toInt() and 0xFF) / 16f - (uniP[w].toInt() and 0xFF) / 12f
    }

    /** Natural log of P(w | u v), smoothed. */
    fun score(u: Int, v: Int, w: Int): Float {
        if (w == 0) return UNKNOWN
        if (u != 0 && v != 0) {
            val c = findBigram(u, v)
            if (c >= 0 && triStart[c + 1] > triStart[c]) {
                val i = search(triId, triStart[c], triStart[c + 1], w)
                if (i >= 0) return -(triP[i].toInt() and 0xFF) / 12f
                return -(biB[c].toInt() and 0xFF) / 16f + bigramScore(v, w)
            }
        }
        return bigramScore(v, w)
    }

    /** True when the pair is nearly always written with capitals: hà nội, nguyễn trãi, đà lạt. */
    fun isNamePair(v: Int, w: Int): Boolean {
        if (v < 3 || w < 3) return false
        val i = findBigram(v, w)
        return i >= 0 && biP[i] < 0
    }

    /** Most likely continuations of "u v", best first. */
    fun next(u: Int, v: Int, limit: Int, accept: (String) -> Boolean = { true }): List<Next> {
        if (v == 0) return emptyList()
        val best = HashMap<Int, Float>()
        var backoff = 0f
        if (u != 0) {
            val c = findBigram(u, v)
            if (c >= 0 && triStart[c + 1] > triStart[c]) {
                backoff = -(biB[c].toInt() and 0xFF) / 16f
                for (i in triStart[c] until triStart[c + 1]) {
                    val w = triId[i].toInt() and 0xFFFF
                    if (w > 2) best[w] = -(triP[i].toInt() and 0xFF) / 12f
                }
            }
        }
        for (i in biStart[v] until biStart[v + 1]) {
            val w = biId[i].toInt() and 0xFFFF
            if (w > 2 && w !in best) best[w] = backoff - (biP[i].toInt() and 0x7F) / 8f
        }
        val out = ArrayList<Next>(limit)
        for ((w, s) in best.entries.sortedByDescending { it.value }) {
            if (!accept(words[w])) continue
            out.add(Next(words[w], s, isNamePair(v, w)))
            if (out.size >= limit) break
        }
        return out
    }

    companion object {
        const val UNKNOWN = -11f
        private val EMPTY = IntArray(0)

        @Volatile
        var shared: VietnameseLanguageModel? = null
            internal set

        /** Reads the packed model once; later calls are free. Call from a worker thread. */
        fun load(open: () -> InputStream): VietnameseLanguageModel? {
            shared?.let { return it }
            synchronized(this) {
                shared?.let { return it }
                return try {
                    open().use { read(it) }.also { shared = it }
                } catch (_: Exception) {
                    null
                }
            }
        }

        internal fun read(input: InputStream): VietnameseLanguageModel {
            val d = DataInputStream(input.buffered(1 shl 16))
            val magic = ByteArray(4).also { d.readFully(it) }
            require(String(magic, Charsets.US_ASCII) == "VLM1")
            fun int(): Int = Integer.reverseBytes(d.readInt())
            val n = int()
            val nb = int()
            val nt = int()
            val textLen = int()
            fun bytes(k: Int) = ByteArray(k).also { d.readFully(it) }
            fun shorts(k: Int): ShortArray {
                val raw = bytes(k * 2)
                return ShortArray(k) { i -> ((raw[2 * i].toInt() and 0xFF) or (raw[2 * i + 1].toInt() shl 8)).toShort() }
            }
            val words = String(bytes(textLen), Charsets.UTF_8).split('\n').toTypedArray()
            require(words.size == n)
            val uniP = bytes(n)
            val uniB = bytes(n)
            fun starts(counts: ShortArray): IntArray {
                val s = IntArray(counts.size + 1)
                for (i in counts.indices) s[i + 1] = s[i] + (counts[i].toInt() and 0xFFFF)
                return s
            }
            val biStart = starts(shorts(n))
            val biId = shorts(nb)
            val biP = bytes(nb)
            val biB = bytes(nb)
            val triStart = starts(shorts(nb))
            val triId = shorts(nt)
            val triP = bytes(nt)
            return VietnameseLanguageModel(words, uniP, uniB, biStart, biId, biP, biB, triStart, triId, triP)
        }
    }
}
