package com.example.coloros17ime.core.ai

import java.util.Locale

/**
 * Short replies written on the phone. It looks for what the message really asks (a choice, a time,
 * a place, a favour, bad news ...) and mirrors how the sender addresses the reader
 * ("anh về sớm được không" is answered with "anh", "mẹ mất rồi con ơi" with "con").
 * When nothing is recognised it returns nothing instead of guessing.
 */
object ReplyComposer {

    data class Replies(val options: List<String>, val note: String? = null)

    /** How the reader is called (self in the reply) and how the sender is called back. */
    internal data class Voice(val self: String, val other: String, val junior: Boolean) {
        val t get() = self
        val up get() = self.replaceFirstChar { it.uppercase() }
        val other1 get() = if (other.isEmpty()) "" else " $other"
        val a get() = if (junior) " ạ" else ""
        val nhe get() = if (junior) " ạ" else " nhé"
    }

    private val vi = Locale.forLanguageTag("vi-VN")
    private fun w(alternatives: String) = Regex("(?<!\\p{L})(?:$alternatives)(?!\\p{L})", RegexOption.IGNORE_CASE)

    private const val PEOPLE = "ông|bà|bố|ba|cha|mẹ|má|anh|chị|em|cô|chú|bác|dì|cậu|mợ|thím|dượng|vợ|chồng|con|cháu|nội|ngoại"
    private val death = w("(?:$PEOPLE|bạn)(?: [\\p{L}]+){0,3}? (?:vừa |mới |đã )?(?:mất|qua đời|từ trần|đi xa) ?(?:rồi|hôm|sáng|đêm|lúc|tối|chiều)?|qua đời|từ trần|đám tang|tang lễ|lễ viếng|lễ tang")
    private val notDeath = w("mất (?:tiền|điện|nước|mạng|sóng|đồ|xe|ví|điện thoại|chìa|thời gian|công|ngủ|việc|hết|bao|mấy|khoảng)")
    /** "điện thoại anh mất rồi" is about a phone, not a person. */
    private val lostThing = w("(?:điện thoại|ví|xe|chìa khóa|chìa khoá|túi|balo|máy|tiền|mạng|điện|nước|sóng|đồ|thẻ|giấy tờ|tài khoản|file|dữ liệu|hàng|nhẫn|tai nghe)(?: \\p{L}+){0,4}? mất|(?:bị|làm|đánh) mất|mất (?:tích|dấu|liên lạc)")
    private val sick = w("ốm|sốt|bệnh viện|nhập viện|cấp cứu|tai nạn|bị ngã|đau bụng|đau đầu|đau răng|ngộ độc|nôn|tiêu chảy|bị bệnh|gãy")
    private val choice = Regex("(?<!\\p{L})(?:hay là|hay|hoặc)(?!\\p{L})", RegexOption.IGNORE_CASE)
    private val whenQ = w("mấy giờ|khi nào|bao giờ|lúc nào|hôm nào|ngày nào|bao lâu")
    private val whereQ = w("ở đâu|đang đâu|chỗ nào|đến đâu|tới đâu")
    private val amountQ = w("bao nhiêu|mấy tiền|giá sao|giá thế nào")
    private val whoQ = w("với ai|ai vậy|những ai|là ai")
    private val whyQ = w("tại sao|vì sao|sao vậy|sao thế|sao lại|sao không")
    private val outing = w("ăn|nhậu|lẩu|cà phê|trà sữa|xem phim|đi chơi|cắm trại|du lịch|đá bóng|cầu lông|karaoke|sinh nhật|đám cưới|party|đi dạo|bơi|câu cá")
    private val later = w("tối|chiều|sáng|trưa|tối nay|chiều nay|trưa nay|sáng mai|trưa mai|chiều mai|tối mai|ngày mai|mai|cuối tuần|chủ nhật|thứ bảy|thứ hai|thứ ba|thứ tư|thứ năm|thứ sáu|tuần sau|tháng sau|hôm nay|lát nữa|tí nữa|\\d{1,2} ?(?:h|giờ)\\d{0,2}")
    private val clock = Regex("(?<![\\p{L}\\d])(\\d{1,2}) ?(?:h|giờ) ?(\\d{1,2})?(?!\\d)", RegexOption.IGNORE_CASE)
    private val favour = w("giúp|nhờ|hộ|giùm|phiền|làm ơn|vui lòng|nhớ|gửi|mua|lấy|đón|chở|đặt|in|kiểm tra|xem lại|duyệt|ký|sửa|gọi lại|chuyển khoản")
    private val thanks = w("cảm ơn|cám ơn|biết ơn")
    private val sorry = w("xin lỗi|sorry|thông cảm")
    private val lateNews = w("kẹt xe|tắc đường|đến muộn|tới muộn|về muộn|trễ|đợi chút|chờ chút|đợi (?:mình|em|anh|chị)|chờ (?:mình|em|anh|chị)")
    private val arrived = w("đến nơi rồi|tới nơi rồi|đến cổng|tới cổng|đến rồi|tới rồi|ra lấy hàng|giao hàng")
    private val newYear = w("chúc mừng năm mới|năm mới")
    private val birthday = w("chúc mừng sinh nhật|sinh nhật vui vẻ")
    private val wish = w("chúc mừng|chúc")
    private val night = w("ngủ ngon|đi ngủ")
    private val love = w("nhớ (?:anh|em|con|mẹ|bố|bạn) (?:quá|lắm|nhiều)|yêu (?:anh|em|con|mẹ)|thương (?:anh|em|con)")
    private val hello = w("chào|hello|hi|alo")
    private val done = w("xong rồi|đã xong|gửi rồi|đã gửi|chuyển khoản rồi|đã chuyển|nhận được rồi|làm rồi|đặt rồi")
    private val goodNews = w("đậu rồi|đỗ rồi|trúng tuyển|được điểm|thắng rồi|lên chức|tăng lương|có bầu|sinh rồi|cưới")
    private val sad = w("buồn|chán|mệt quá|stress|áp lực|khóc|chia tay|thất bại|trượt|rớt")

    private val tail = Regex("[\\s?.!,…]+$")
    private val closing = Regex("(?:\\s+(?:vậy|nhỉ|ạ|thế|hả|nhé|nha|đây|đấy|đó|ta|bạn|em|anh|chị|con|mẹ|bố|không|nào))+$", RegexOption.IGNORE_CASE)

    fun compose(message: String, round: Int = 0): Replies {
        val text = VietnameseText.nfc(message).trim()
        if (text.isEmpty()) return Replies(emptyList())
        if (SensitiveText.isOneTimeCode(text)) {
            return Replies(emptyList(), "Tin này chứa mã xác thực. Đừng gửi mã cho bất kỳ ai, kể cả người tự nhận là ngân hàng.")
        }
        val s = text.lowercase(vi)
        val v = voice(s)
        val q = s.trimEnd('?', '.', '!', ' ', '…')
        val clauses = s.split(Regex("[,.;!\\n]")).map { it.trim() }.filter { it.isNotEmpty() }
        val isQuestion = s.endsWith("?") || clauses.any { SentenceIntentAnalyzer.isVietnameseQuestion(it) }
        val day = Regex("(?<!\\p{L})(?:mai|ngày mai|sáng mai|trưa mai|chiều mai|tối mai|tối nay|chiều nay|trưa nay|cuối tuần|chủ nhật|thứ (?:hai|ba|tư|năm|sáu|bảy))(?!\\p{L})").findAll(s).maxByOrNull { it.value.length }?.value
        val hourText = clock.find(s)?.let { m -> m.groupValues[1] + " giờ" + (m.groupValues[2].takeIf { it.isNotEmpty() }?.let { " $it" } ?: "") }

        val at = hourText?.let { h -> if (day != null) "$day $h" else h }
        val verb = Regex("(?<!\\p{L})(ăn|uống|gửi|mua|đón|về|đến|ngủ|dậy|học|gọi|đặt|nhận|chuyển|nấu|tắm|xem|lấy|trả|in|ký|sửa|duyệt)(?!\\p{L})").find(s)?.value ?: "làm"

        val list: List<String>? = when {
            death.containsMatchIn(s) && !notDeath.containsMatchIn(s) && !lostThing.containsMatchIn(s) ->
                if (v.junior || v.self == "anh" || v.self == "chị") listOf(
                    "${v.up} về ngay đây${v.a}.",
                    "${v.up} rất buồn khi nghe tin này.${if (v.other.isEmpty()) "" else " ${v.other.replaceFirstChar { it.uppercase() }} cố giữ sức khỏe nhé${v.a}."}",
                    "Cần ${v.t} làm gì trước${v.a}?"
                ) else listOf(
                    "${v.up} rất tiếc khi nghe tin này. Xin chia buồn cùng gia đình.",
                    "Cố gắng giữ sức khỏe nhé. Cần gì cứ nói với ${v.t}.",
                    "Lễ viếng tổ chức khi nào và ở đâu vậy?"
                )

            sick.containsMatchIn(s) && (isQuestion || favour.containsMatchIn(s)) && w("về").containsMatchIn(s) -> listOf(
                "Được, ${v.t} về ngay${v.nhe}.",
                "${v.up} đang thu xếp về. Đã uống thuốc chưa${v.a}?",
                "${v.up} kẹt chút việc, xong là về liền${v.nhe}."
            )

            sick.containsMatchIn(s) && !isQuestion -> listOf(
                "Giờ đỡ hơn chưa${v.a}?",
                "Nghỉ ngơi đi nhé, cần gì cứ nhắn ${v.t}.",
                "Có cần ${v.t} qua không${v.a}?"
            )

            options(q) != null -> options(q)!!.let { (a, b) ->
                listOf("${cap(a)}${v.nhe}.", "${cap(b)}${v.nhe}.", "Cái nào cũng được${v.a}.")
            }

            whereQ.containsMatchIn(s) -> listOf(
                "${v.up} gửi định vị cho${v.other1}${v.nhe}.", "${v.up} đang trên đường${v.a}.", "${v.up} đang ở nhà${v.a}."
            )

            whenQ.containsMatchIn(s) && isQuestion -> if (w("về").containsMatchIn(s)) listOf(
                "Khoảng 30 phút nữa ${v.t} về${v.a}.", "${v.up} sắp về rồi${v.a}.", "Hôm nay ${v.t} về muộn, đừng đợi${v.nhe}."
            ) else listOf(
                "Khoảng 30 phút nữa${v.nhe}.", "Chưa chắc nữa, có gì ${v.t} báo lại${v.nhe}.", "Lúc nào thì tiện cho${v.other1.ifEmpty { " bạn" }}${v.a}?"
            )

            amountQ.containsMatchIn(s) -> listOf(
                "Để ${v.t} xem lại rồi báo${v.nhe}.", "${v.up} chưa rõ, để ${v.t} hỏi lại đã${v.a}.", "${v.up} nhắn lại ngay đây${v.a}."
            )

            outing.containsMatchIn(s) && later.containsMatchIn(s) && (isQuestion || w("nhé|nha|đi|rủ").containsMatchIn(s)) -> listOf(
                if (at != null) "Ok, $at gặp${v.nhe}!" else "Ok, ${v.t} đi${v.nhe}!",
                "${v.up} bận mất rồi, hẹn hôm khác${v.nhe}.",
                "Có những ai đi vậy${v.a}?"
            )

            whoQ.containsMatchIn(s) && isQuestion -> listOf("Để ${v.t} hỏi lại đã${v.nhe}.", "${v.up} cũng chưa rõ${v.a}.", "Có gì ${v.t} nhắn lại${v.nhe}.")
            whyQ.containsMatchIn(s) && isQuestion -> listOf("Để ${v.t} giải thích${v.nhe}.", "${v.up} cũng không rõ nữa${v.a}.", "Gọi ${v.t} nói cho tiện${v.nhe}.")

            isQuestion && q.endsWith("được không") -> listOf(
                if (at != null) "Được, $at${v.nhe}." else "Được${v.nhe}.",
                "Chưa được rồi, để lúc khác${v.nhe}.",
                "Để ${v.t} xem lại rồi báo${v.nhe}."
            )
            isQuestion && Regex("(?:chưa|chưa ạ|rồi à|rồi hả)$").containsMatchIn(q.replace(closing, "")) -> listOf(
                "${if (verb == "làm") "Rồi" else "${v.up} $verb rồi"}${v.nhe}.", "Chưa, lát ${v.t} $verb${v.nhe}.", if (verb == "làm") "Sắp xong rồi${v.a}." else "${v.up} sắp $verb rồi${v.a}."
            )
            isQuestion && w("rảnh|bận").containsMatchIn(s) -> listOf(
                "${v.up} rảnh${v.nhe}.", "${v.up} đang bận chút, lát ${v.t} nhắn lại${v.nhe}.", "Có việc gì vậy${v.a}?"
            )
            isQuestion && Regex("(?:không|ko|à|hả|chứ|phải không|đúng không)(?: ạ| vậy| bạn| em| anh| chị| con)?$").containsMatchIn(q) -> listOf(
                "Có${v.nhe}.", "Không${v.a}.", "Để ${v.t} xem lại đã${v.nhe}."
            )

            newYear.containsMatchIn(s) -> listOf(
                if (v.other.isEmpty()) "Chúc mừng năm mới! Chúc cả nhà nhiều sức khỏe, bình an." else "Chúc mừng năm mới! Chúc${v.other1} và gia đình nhiều sức khỏe, bình an.",
                "Cảm ơn${v.other1}! Năm mới vui vẻ${v.nhe}.",
                "Chúc cả nhà năm mới an khang thịnh vượng!"
            )
            birthday.containsMatchIn(s) -> listOf("Cảm ơn${v.other1} nhiều${v.nhe}! 🎂", "${v.up} cảm ơn${v.other1}${v.a}, hôm nào đi ăn${v.nhe}!", "Cảm ơn lời chúc của${v.other1.ifEmpty { " bạn" }}${v.nhe}!")
            thanks.containsMatchIn(s) -> listOf("Không có gì${v.nhe}!", "Có gì đâu${v.a}, cần gì cứ nhắn ${v.t}${v.nhe}.", "${v.up} vui vì giúp được${v.other1}${v.a}.")
            arrived.containsMatchIn(s) -> listOf("${v.up} ra ngay đây${v.a}.", "Đợi ${v.t} 5 phút${v.nhe}.", "Để ở bảo vệ giúp ${v.t}${v.nhe}.")
            lateNews.containsMatchIn(s) -> listOf("Không sao, đi cẩn thận${v.nhe}.", "Ok, ${v.t} đợi${v.nhe}.", "Khoảng bao lâu nữa tới${v.a}?")
            sorry.containsMatchIn(s) -> listOf("Không sao đâu${v.nhe}.", "Ổn mà, đừng lo${v.nhe}.", "Lần sau báo sớm cho ${v.t}${v.nhe}.")
            night.containsMatchIn(s) -> listOf("Ngủ ngon${v.nhe}!", "${v.up} cũng đi ngủ đây${v.a}.", "Mai nói chuyện tiếp${v.nhe}.")
            love.containsMatchIn(s) -> listOf("${v.up} cũng vậy${v.a} ❤️", "${v.up} cũng nhớ${v.other1} lắm.", "Cuối tuần gặp${v.nhe}.")
            goodNews.containsMatchIn(s) -> listOf("Chúc mừng${v.other1} nhé! 🎉", "Tuyệt quá, hôm nào ăn mừng${v.nhe}!", "Vui quá, kể ${v.t} nghe với${v.a}.")
            sad.containsMatchIn(s) -> listOf("Có chuyện gì vậy, kể ${v.t} nghe${v.nhe}.", "Cố lên${v.nhe}, ${v.t} luôn ở đây.", "Gọi cho ${v.t} nếu cần nói chuyện${v.nhe}.")
            done.containsMatchIn(s) -> listOf("Ok, ${v.t} nhận được rồi${v.nhe}.", "Cảm ơn${v.other1}${v.nhe}!", "Để ${v.t} kiểm tra rồi báo lại${v.nhe}.")
            favour.containsMatchIn(s) -> when {
                w("mua|lấy").containsMatchIn(s) -> listOf("Ok, ${v.t} mua${v.nhe}.".let { if (w("lấy").containsMatchIn(s)) "Ok, ${v.t} lấy${v.nhe}." else it }, "Cần thêm gì nữa không${v.a}?", "Giờ ${v.t} kẹt rồi, lát được không${v.a}?")
                w("gửi|chuyển khoản").containsMatchIn(s) -> listOf("Ok, ${v.t} gửi ngay${v.a}.", "Lát về ${v.t} gửi${v.nhe}.", "Gửi qua đây luôn hay qua email${v.a}?")
                w("gọi lại").containsMatchIn(s) -> listOf("Ok, ${v.t} gọi ngay${v.a}.", "Lát ${v.t} gọi${v.nhe}.", "${v.up} đang bận, nhắn tin trước được không${v.a}?")
                w("nhớ").containsMatchIn(s) -> listOf("Ok, ${v.t} nhớ rồi${v.a}.", "${v.up} làm rồi${v.nhe}.", "Cảm ơn${v.other1} đã nhắc${v.nhe}.")
                else -> listOf("Ok, để ${v.t} làm${v.nhe}.", "Khi nào cần vậy${v.a}?", "${v.up} đang bận chút, lát ${v.t} làm${v.nhe}.")
            }
            w("không sao|không có gì|ổn rồi|đồng ý|chốt|ok|oke|được rồi|vâng|đúng rồi").containsMatchIn(s) && s.split(Regex("\\s+")).size <= 8 -> listOf("Ok, cảm ơn${v.other1}${v.nhe}!", "Vậy thống nhất thế${v.nhe}.", "Có gì ${v.t} nhắn lại${v.nhe}.")
            hello.containsMatchIn(s) && s.split(Regex("\\s+")).size <= 6 -> listOf("${v.up} chào${v.other1}${v.a}!", "${v.up} nghe đây${v.a}.", "Có việc gì vậy${v.a}?")
            wish.containsMatchIn(s) -> listOf("Cảm ơn${v.other1} nhiều${v.nhe}!", "Cũng chúc${v.other1.ifEmpty { " bạn" }} như vậy${v.nhe}!", "${v.up} cảm ơn${v.a}!")
            at != null || w("họp|hẹn|lịch").containsMatchIn(s) -> listOf(
                if (at != null) "Ok, $at${v.nhe}." else "Ok, ${v.t} nhớ rồi${v.nhe}.",
                "Giờ đó ${v.t} kẹt rồi, dời lại được không${v.a}?",
                "Gặp ở đâu vậy${v.a}?"
            )
            else -> null
        }
        if (list == null) return Replies(emptyList(), "Chưa đủ chắc để gợi ý cho tin này.")
        val clean = list.map { tidy(it) }.distinct()
        val shift = if (clean.isEmpty()) 0 else (round % clean.size + clean.size) % clean.size
        return Replies(clean.drop(shift) + clean.take(shift))
    }

    /** "bạn thích cà phê đá hay trà đào" -> (cà phê đá, trà đào). */
    internal fun options(question: String): Pair<String, String>? {
        val m = choice.findAll(question).lastOrNull() ?: return null
        val left = question.substring(0, m.range.first).trim().split(Regex("[,.;:]")).last().trim()
        var right = question.substring(m.range.last + 1).replace(tail, "").replace(closing, "").trim()
        if (right.isEmpty() || Regex("^(?:không|chưa|quá|lắm|ghê|nhỉ|thật|vậy|đấy|đó|ho|mà)(?!\\p{L})").containsMatchIn(right)) return null
        if (left.isEmpty() || left.endsWith(" rất") || left.endsWith(" phim")) return null
        val verbs = Regex("(?<!\\p{L})(?:thích|uống|ăn|chọn|lấy|đi bằng|đi|mua|muốn|xem|dùng|ở|mặc|làm|gặp|là|nên|gửi|trả)(?!\\p{L})\\s*")
        val cut = verbs.findAll(left).lastOrNull() ?: return null
        val a = left.substring(cut.range.last + 1).trim().ifEmpty { return null }
        verbs.find(right)?.let { if (it.range.first == 0) right = right.substring(it.range.last + 1).trim() }
        right = right.split(Regex("[,.;:]")).first().trim()
        if (right.isEmpty() || a.split(' ').size > 5 || right.split(' ').size > 5) return null
        return a to right
    }

    private val pairs = mapOf(
        "anh" to "em", "chị" to "em", "em" to "", "con" to "", "cháu" to "", "mẹ" to "con", "má" to "con", "bố" to "con", "ba" to "con",
        "ông" to "cháu", "bà" to "cháu", "cô" to "em", "chú" to "cháu", "bác" to "cháu", "dì" to "cháu", "mày" to "mày", "cậu" to "cậu", "bạn" to "bạn"
    )
    private const val CALLS = "anh|chị|em|con|cháu|mẹ|má|bố|ba|ông|bà|cô|chú|bác|dì|mày|cậu|bạn"
    private val vocative = Regex("(?<!\\p{L})($CALLS)(?: [\\p{L}]+)? (?:ơi|à)(?!\\p{L})")
    private val endVocative = Regex("(?:nhé|nha|không|chưa|đi|rồi|ơi|vậy|thế|ạ|lắm|quá|nhiều) ($CALLS)(?: ơi| ạ| nhé| nha)?$")
    private val subject = Regex("(?<!\\p{L})($CALLS) (?:có|đang|đi|về|ăn|uống|làm|gửi|giúp|ra|đến|tới|qua|nhớ|mua|lấy|xem|rảnh|bận|thích|muốn|ở|thấy|nghĩ|biết|ngủ|dậy|đón|chờ|đợi|gọi|nghe|nhắn|cho|còn|sắp|sẽ|đã|định|cần|nên|phải|khỏe|kiểm tra|duyệt|ký)(?!\\p{L})")
    private val greeting = Regex("(?<!\\p{L})chào ($CALLS)(?!\\p{L})")

    private val target = Regex("(?<!\\p{L})(?:xin lỗi|cảm ơn|cám ơn|chúc|nhờ|yêu|thương|nhớ|kính gửi) ($CALLS)(?!\\p{L})")
    private val helpParent = Regex("(?<!\\p{L})(?:giúp|hộ|giùm|cho|đón|chở|gọi) (mẹ|má|bố|ba|ông|bà)(?!\\p{L})")
    private val helpElder = Regex("(?<!\\p{L})(?:giúp|hộ|giùm) (anh|chị)(?!\\p{L})")
    private val senderIsEm = Regex("(?<!\\p{L})em (?:\\p{L}+ ){0,8}?(?:rồi|đây|xong)? ?ạ$|(?<!\\p{L})giúp em(?!\\p{L})")

    internal fun voice(s: String): Voice {
        val q = s.trimEnd('?', '.', '!', ' ', '…')
        if (vocative.find(q) == null && greeting.find(q) == null) {
            target.find(q)?.groupValues?.get(1)?.let { who ->
                if (who !in setOf("em", "con", "cháu", "bạn")) return Voice(who, pairs[who].orEmpty(), false)
            }
            helpParent.find(q)?.groupValues?.get(1)?.let { who -> return Voice(if (who == "ông" || who == "bà") "cháu" else "con", who, true) }
            helpElder.find(q)?.groupValues?.get(1)?.let { who -> return Voice("em", who, true) }
            if (senderIsEm.containsMatchIn(q) && !w("anh|chị").containsMatchIn(q)) return Voice("mình", "em", false)
        }
        val called = vocative.find(q)?.groupValues?.get(1)
            ?: greeting.find(q)?.groupValues?.get(1)
            ?: endVocative.find(q)?.groupValues?.get(1)
            ?: subject.findAll(q).lastOrNull { m ->
                // "con bị sốt ... anh về" talks about the child but to "anh"
                val who = m.groupValues[1]
                !(who == "con" && w("anh|em|vợ|chồng").containsMatchIn(q)) && !(who == "em" && w("anh|chị").containsMatchIn(q) && !q.contains("em ơi"))
            }?.groupValues?.get(1)
        return when (called) {
            null -> Voice("mình", "", false)
            "bạn", "cậu" -> Voice(if (called == "cậu") "tớ" else "mình", called, false)
            "mày" -> Voice("tao", "mày", false)
            "em", "con", "cháu" -> Voice(called, caller(q, called), true)
            else -> Voice(called, pairs[called].orEmpty().let { o -> if (o.isNotEmpty()) o else "" }, false)
        }
    }

    /** Who is writing to "con"/"em": only when the message says so itself. */
    private fun caller(q: String, called: String): String {
        val options = if (called == "em") "anh|chị|cô|thầy" else "mẹ|má|bố|ba|ông|bà|cô|chú|bác|dì"
        return Regex("(?<!\\p{L})($options) (?:về|đang|đi|đón|gửi|mua|nấu|bận|nhớ|dặn|bảo|sẽ|đã|vừa|mới|chờ|đợi|cần|có|ở|ra|qua|thương|yêu)(?!\\p{L})")
            .find(q)?.groupValues?.get(1).orEmpty()
    }

    private fun cap(s: String) = s.replaceFirstChar { it.uppercase(vi) }
    private fun tidy(s: String) = cap(
        s.replace(Regex("\\s{2,}"), " ").replace(" ạ ạ", " ạ").replace("nhé ạ", "nhé ạ").replace(" ,", ",").replace(" .", ".").trim()
    )
}
