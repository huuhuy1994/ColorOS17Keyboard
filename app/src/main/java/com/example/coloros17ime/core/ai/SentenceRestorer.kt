package com.example.coloros17ime.core.ai

import java.util.Locale

/**
 * Puts a whole sentence right at once: adds missing accents, expands chat shorthand and repairs
 * misplaced marks by choosing the reading that sounds most natural as a sentence
 * ("bn" is "bạn" in "bn rảnh ko" but "bao nhiêu" in "giá bn").
 */
class SentenceRestorer(private val lm: VietnameseLanguageModel) {

    data class Result(val text: String, val changedWords: Int, val totalWords: Int)

    private class Option(val ids: IntArray, val text: String?, val cost: Float)
    private class State(val u: Int, val v: Int, val score: Float, val back: State?, val token: Int, val option: Option?)

    private val vi = Locale.forLanguageTag("vi-VN")

    fun restore(input: String, isEnglishWord: (String) -> Boolean = { false }): Result {
        val text = VietnameseText.nfc(input)
        val parts = TOKEN.findAll(text).map { it.value }.toList()
        val wordTokens = parts.filter { it.first().isLetter() }
        if (wordTokens.isEmpty()) return Result(input, 0, 0)
        val accented = wordTokens.count { VietnameseText.hasAccent(it) }
        // How sure we are that plain letters mean "no accents typed" and not "this word has none"
        val plainShare = 1f - accented.toFloat() / wordTokens.size
        val keepPenaltyFree = accented > 0

        var beam = listOf(State(0, 1, 0f, null, -1, null))
        var previous = ""
        for ((index, token) in parts.withIndex()) {
            val c = token.first()
            if (c.isWhitespace()) continue
            val lower = token.lowercase(vi)
            // 1 kg, 5 km, 200k, size M, vitamin C stay as they are
            val isUnit = (previous.firstOrNull()?.isDigit() == true && lower in UNITS) ||
                (token.length == 1 && (c.isUpperCase() && index > 0 || previous in LETTER_AFTER))
            previous = lower
            val options: List<Option> = when {
                isUnit && c.isLetter() -> listOf(Option(intArrayOf(0), null, 0f))
                c.isLetter() -> lettersToOptions(token, plainShare, keepPenaltyFree, isEnglishWord)
                c.isDigit() -> listOf(Option(intArrayOf(2), null, 0f))
                c in ".!?;:\n…" -> listOf(Option(intArrayOf(1), null, 0f))
                else -> listOf(Option(intArrayOf(0), null, -VietnameseLanguageModel.UNKNOWN))
            }
            val next = HashMap<Int, State>()
            for (s in beam) for (o in options) {
                var u = s.u
                var v = s.v
                var p = s.score - o.cost
                for (id in o.ids) {
                    p += lm.score(u, v, id)
                    u = if (id == 1) 0 else v
                    v = id
                    if (id == 0) u = 0
                }
                val key = (u shl 14) or v
                val old = next[key]
                if (old == null || p > old.score) next[key] = State(u, v, p, s, index, o)
            }
            beam = if (next.size > BEAM) next.values.sortedByDescending { it.score }.take(BEAM) else next.values.toList()
        }
        var best: State? = beam.maxByOrNull { it.score + if (it.v == 1) 0f else lm.score(it.u, it.v, 1) }
        val chosen = arrayOfNulls<Option>(parts.size)
        while (best != null) {
            if (best.token >= 0) chosen[best.token] = best.option
            best = best.back
        }
        return assemble(parts, chosen, wordTokens.size)
    }

    private fun lettersToOptions(
        token: String, plainShare: Float, mixed: Boolean, isEnglishWord: (String) -> Boolean
    ): List<Option> {
        val lower = token.lowercase(vi)
        val out = ArrayList<Option>(8)
        val own = lm.id(lower)
        val accented = VietnameseText.hasAccent(lower)
        val acronym = token.length in 2..6 && token.all { it.isUpperCase() } && !SHORT.containsKey(lower)
        if (acronym && own == 0) return listOf(Option(intArrayOf(0), null, 0f))

        SHORT[lower]?.forEachIndexed { i, phrase ->
            val ids = phrase.split(' ').map { lm.id(it) }.toIntArray()
            if (ids.all { it > 2 }) out.add(Option(ids, phrase, 0.6f + 0.5f * i))
        }
        val shorthand = out.isNotEmpty()

        if (own > 2) {
            val cost = when {
                accented -> 0f
                shorthand && lower.length == 1 -> 3f
                // "ban" inside a well accented sentence was most likely meant as it is
                else -> 0f
            }
            out.add(Option(intArrayOf(own), null, cost))
        }
        if (!accented) {
            // In a sentence that already carries accents, adding new ones needs a good reason
            val cost = if (mixed) 2.2f * (1f - plainShare) + 0.4f else 0f
            for (id in lm.withPlain(lower)) if (id != own) out.add(Option(intArrayOf(id), lm.word(id), cost))
        } else if (own == 0) {
            // đuợc, nguời, hôi nhgĩ: marks on the wrong letter
            for (id in lm.withPlain(VietnameseText.plain(lower))) out.add(Option(intArrayOf(id), lm.word(id), 1.5f))
        }
        if (out.isEmpty()) return listOf(Option(intArrayOf(0), null, 0f))
        if (own <= 2) {
            // Leaving it alone must stay possible: names, brands, English
            val keep = if (isEnglishWord(lower) && lower.length >= 3 && !shorthand) 0.5f else if (shorthand) 5f else 3f
            out.add(Option(intArrayOf(0), null, keep))
        }
        return out
    }

    private fun assemble(parts: List<String>, chosen: Array<Option?>, total: Int): Result {
        class Word(var text: String, val id: Int)
        val words = ArrayList<Word?>()
        val pieces = ArrayList<Any>()
        var changed = 0
        for ((i, part) in parts.withIndex()) {
            if (!part.first().isLetter()) {
                pieces.add(part)
                if (!part.first().isWhitespace()) words.add(null)
                continue
            }
            val o = chosen[i]
            val replaced = o?.text
            if (replaced != null && replaced != part.lowercase(vi)) changed++
            val syllables = (replaced ?: part).split(' ')
            val allCaps = part.length > 1 && part.all { it.isUpperCase() }
            syllables.forEachIndexed { k, s ->
                val cased = when {
                    replaced == null -> s
                    allCaps -> s.uppercase(vi)
                    k == 0 && part.first().isUpperCase() -> s.replaceFirstChar { it.uppercase(vi) }
                    else -> s
                }
                val w = Word(cased, o?.ids?.getOrNull(k) ?: 0)
                if (k > 0) pieces.add(" ")
                pieces.add(w)
                words.add(w)
            }
        }
        for (k in 1 until words.size) {
            val a = words[k - 1] ?: continue
            val b = words[k] ?: continue
            if (lm.isNamePair(a.id, b.id)) {
                a.text = a.text.replaceFirstChar { it.uppercase(vi) }
                b.text = b.text.replaceFirstChar { it.uppercase(vi) }
            }
        }
        val sb = StringBuilder()
        pieces.forEach { sb.append(if (it is Word) it.text else it as String) }
        return Result(sb.toString(), changed, total)
    }

    companion object {
        private const val BEAM = 48
        private val UNITS = setOf("kg", "g", "m", "km", "cm", "mm", "l", "ml", "k", "tr", "h", "p", "s", "đ", "d", "gb", "mb")
        private val LETTER_AFTER = setOf("size", "cỡ", "loại", "vitamin", "khối", "lớp", "điểm")
        private val TOKEN = Regex(
            "https?://\\S+|[\\w.+-]+@[\\w-]+\\.[\\w.]+|[@#][\\p{L}\\d_]+" +
                "|\\d[\\d.,:/]*(?:[a-zA-Z%đ]+\\d*)?|\\p{L}[\\p{L}\\p{M}]*|\\s+|."
        )

        /** Chat shorthand with every common reading, the likeliest one first. */
        val SHORT: Map<String, List<String>> = mapOf(
            "ko" to listOf("không"), "k" to listOf("không"), "kh" to listOf("không"), "khg" to listOf("không"),
            "hok" to listOf("không"), "hong" to listOf("không"), "hông" to listOf("không"), "khum" to listOf("không"),
            "koq" to listOf("không"), "kg" to listOf("không"), "kp" to listOf("không phải"), "kbh" to listOf("không bao giờ"),
            "kbt" to listOf("không biết"), "kco" to listOf("không có"), "kcj" to listOf("không có gì"), "ksao" to listOf("không sao"),
            "dc" to listOf("được"), "đc" to listOf("được", "địa chỉ"), "đk" to listOf("được", "đăng ký"), "dk" to listOf("được"), "đx" to listOf("được"),
            "mn" to listOf("mọi người"), "mng" to listOf("mọi người"), "mik" to listOf("mình"), "mk" to listOf("mình", "mật khẩu"), "mih" to listOf("mình"),
            "m" to listOf("mày", "mình"), "t" to listOf("tao", "tôi", "tớ"), "a" to listOf("anh"), "e" to listOf("em"),
            "c" to listOf("chị", "cậu"), "b" to listOf("bạn"), "ng" to listOf("người"), "ngta" to listOf("người ta"), "ny" to listOf("người yêu"),
            "bn" to listOf("bạn", "bao nhiêu"), "bnh" to listOf("bao nhiêu"), "bnhiu" to listOf("bao nhiêu"), "bnhieu" to listOf("bao nhiêu"), "nhiu" to listOf("nhiêu", "nhiều"), "nhìu" to listOf("nhiều"),
            "bh" to listOf("bây giờ", "bao giờ"), "bjo" to listOf("bây giờ", "bao giờ"), "bgio" to listOf("bây giờ", "bao giờ"), "bjờ" to listOf("bây giờ"),
            "ntn" to listOf("như thế nào"), "nnao" to listOf("như nào"), "nt" to listOf("nhắn tin"), "nc" to listOf("nói chuyện", "nước"),
            "hnay" to listOf("hôm nay"), "hqua" to listOf("hôm qua"), "hnao" to listOf("hôm nào"), "hn" to listOf("hôm nay", "hà nội"), "tnay" to listOf("tối nay"), "snay" to listOf("sáng nay"), "cnay" to listOf("chiều nay"),
            "vs" to listOf("với"), "v" to listOf("vậy", "với"), "z" to listOf("vậy"), "zậy" to listOf("vậy"), "zay" to listOf("vậy"), "vậyy" to listOf("vậy"),
            "bt" to listOf("biết", "bình thường", "bài tập"), "bth" to listOf("bình thường"), "bthg" to listOf("bình thường"), "bik" to listOf("biết"), "bít" to listOf("biết"),
            "đt" to listOf("điện thoại"), "dt" to listOf("điện thoại"), "sdt" to listOf("số điện thoại"), "sđt" to listOf("số điện thoại"), "stk" to listOf("số tài khoản"),
            "ms" to listOf("mới"), "j" to listOf("gì"), "r" to listOf("rồi"), "rùi" to listOf("rồi"), "ròi" to listOf("rồi"), "gòi" to listOf("rồi"),
            "ck" to listOf("chuyển khoản", "chồng"), "vk" to listOf("vợ"), "cx" to listOf("cũng"), "cg" to listOf("cũng"), "lun" to listOf("luôn"), "lm" to listOf("làm"), "ns" to listOf("nói"), "nch" to listOf("nói chuyện"),
            "nma" to listOf("nhưng mà"), "nhma" to listOf("nhưng mà"), "nhg" to listOf("nhưng"), "nhưg" to listOf("nhưng"), "đg" to listOf("đang", "đường"), "dg" to listOf("đang"), "đag" to listOf("đang"),
            "trc" to listOf("trước"), "trog" to listOf("trong"), "trg" to listOf("trong"), "cty" to listOf("công ty"), "nv" to listOf("nhân viên"), "hs" to listOf("học sinh"), "gv" to listOf("giáo viên"), "sv" to listOf("sinh viên"),
            "sp" to listOf("sản phẩm"), "sl" to listOf("số lượng"), "kq" to listOf("kết quả"), "kt" to listOf("kiểm tra"), "tl" to listOf("trả lời"), "rep" to listOf("trả lời"), "qtr" to listOf("quan trọng"), "vde" to listOf("vấn đề"), "vđ" to listOf("vấn đề"), "ctr" to listOf("chương trình"),
            "cf" to listOf("cà phê"), "đh" to listOf("đồng hồ", "đại học"), "gd" to listOf("gia đình"), "gđ" to listOf("gia đình"), "hđ" to listOf("hợp đồng"), "tg" to listOf("thời gian"), "tgian" to listOf("thời gian"), "sn" to listOf("sinh nhật"), "cv" to listOf("công việc"),
            "cn" to listOf("chủ nhật", "còn"), "wa" to listOf("quá"), "qá" to listOf("quá"), "wá" to listOf("quá"), "iu" to listOf("yêu"), "hỉu" to listOf("hiểu"), "thui" to listOf("thôi"), "thoai" to listOf("thôi"), "đr" to listOf("đúng rồi"), "uh" to listOf("ừ"), "uk" to listOf("ừ"), "ừa" to listOf("ừ"), "ùi" to listOf("rồi"), "bùn" to listOf("buồn", "bùn"), "nek" to listOf("nè"), "nhoa" to listOf("nha")
        )
    }
}
