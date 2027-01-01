package com.example.coloros17ime.core.ai

import java.util.Locale

/** Rewrites that stay on the phone. They only rearrange what the user wrote and never invent a reason or an apology. */
internal object OfflineStyles {
    private val vi = Locale.forLanguageTag("vi-VN")
    private fun w(alternatives: String) = Regex("(?<!\\p{L})(?:$alternatives)(?!\\p{L})", RegexOption.IGNORE_CASE)
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase(vi) }
    private fun low(s: String): String {
        val second = s.split(' ').getOrNull(1)
        // Keep "Hà Nội", lower "Mai em bận"
        return if (second?.firstOrNull()?.isUpperCase() == true) s else s.replaceFirstChar { it.lowercase(vi) }
    }
    private fun core(s: String) = s.trim().trimEnd('.', '!', '?', ' ')

    private val casualEnd = Regex("(?:\\s+(?:nhé|nha|nhá|hen|nghen|nè|đấy|đó|ạ|nhỉ|vậy))+$", RegexOption.IGNORE_CASE)
    private val serious = w("mất|qua đời|tang|ốm|sốt|bệnh|viện|tai nạn|cấp cứu|buồn|chia buồn|xin lỗi|tiếc|khóc|hỏng|lỗi|hủy|trễ|muộn|nợ|phạt|tệ|chán|mệt|đau")

    fun formal(cleaned: String, analysis: SentenceIntentAnalyzer.SentenceAnalysis): List<String> {
        val question = cleaned.endsWith("?")
        var s = core(cleaned)
        if (w("ok|oke|okie|okela").matches(s.replace(casualEnd, ""))) {
            return listOf("Vâng, đã rõ ạ. Xin cảm ơn!", "Dạ vâng ạ, em đã nắm thông tin.", "Dạ em đồng ý ạ.")
        }
        s = s.replace(w("^(?:alo|ê|này)[, ]*"), "").replace(w("ok|oke|okie|okela"), "vâng")
            .replace(w("tui|tao|tớ"), "tôi").replace(w("mày"), "anh/chị").replace(casualEnd, "").trim()
        // Speaking up: "mình" and "bạn" become "em" and "anh/chị" unless other words were chosen already
        val hasKin = w("anh|chị|em|con|cháu|cô|chú|bác|ông|bà|mẹ|bố|ba|má|thầy").containsMatchIn(s)
        if (!hasKin) s = s.replace(w("mình|tôi"), "em").replace(w("bạn"), "anh/chị")
        val other = Regex("(?<!\\p{L})(anh/chị|anh|chị|cô|chú|bác|thầy|mẹ|bố|ba|má|ông|bà)(?!\\p{L})").find(s.lowercase(vi))?.value ?: "anh/chị"
        val self = when {
            w("con").containsMatchIn(s) && other in setOf("mẹ", "bố", "ba", "má") -> "con"
            w("cháu").containsMatchIn(s) -> "cháu"
            else -> "em"
        }
        val body = low(s)
        val lower = s.lowercase(vi)
        val startsPolite = lower.startsWith("dạ") || lower.startsWith("thưa") || lower.startsWith("xin") || lower.startsWith("vâng")
        val already = lower.contains("cảm ơn") || lower.contains("trân trọng")
        val cannot = w("không (?:\\p{L}+ ){0,3}(?:được|kịp|tham gia|đến)|bận|xin nghỉ|xin phép|nghỉ").containsMatchIn(s)
        return when {
            question -> listOf(
                if (startsPolite) "${cap(s)} ạ?" else "Dạ, $body ạ?",
                "Dạ cho $self hỏi, $body ạ?",
                "${cap(other)} cho $self hỏi thêm: $body ạ?"
            )
            analysis.intent == SentenceIntentAnalyzer.Intent.REQUEST -> listOf(
                if (startsPolite) "${cap(s)} ạ. ${cap(self)} cảm ơn ạ!" else "Dạ, $body ạ. ${cap(self)} cảm ơn ạ!",
                (if (lower.startsWith("nhờ")) "Dạ, $self ${if (lower.startsWith("nhờ $other")) body else "$body"} ạ." else "Dạ, $self nhờ $other: $body ạ.") + " Xin cảm ơn $other!",
                "Kính nhờ $other hỗ trợ ${body.replace(Regex("^nhờ (?:$other|anh/chị|anh|chị)? ?"), "")}. Trân trọng cảm ơn!"
            )
            cannot -> listOf(
                "Dạ, $body ạ.",
                "Dạ, $body ạ. Mong $other thông cảm giúp $self.",
                "$self xin phép báo trước: $body. Rất mong $other thông cảm ạ.".let { cap(it) }
            )
            else -> listOf(
                if (startsPolite) "${cap(s)} ạ." else "Dạ, $body ạ.",
                "Dạ $self xin báo, $body ạ.",
                if (lower.startsWith("$self ") && !already) "$self xin thông tin đến $other: $body ạ.".let { cap(it) } else "${cap(s)} ạ."
            )
        }.map { it.replace(" ạ ạ", " ạ") }.distinct()
    }

    private val openers = listOf(
        w("thì là|ý là|kiểu như là|kiểu như|kiểu là|đại loại là|nói chung là|nói chung|cơ bản là|tính ra thì|thực ra thì|thật ra thì|thực ra là|thật ra là|thực ra|thật ra|nói thật là|nói thật|thực sự là|thật sự là|thực sự|thật sự"),
        w("(?:mình|tôi|em|anh|tớ)? ?(?:định|muốn|chỉ muốn)? ?(?:nói|bảo|báo|thông báo|nhắn) (?:là|rằng)"),
        w("thấy kiểu|ấy mà|cơ mà|kiểu vậy|các kiểu|này nọ|lắm lắm"),
        w("một cái là|cái là")
    )

    fun concise(cleaned: String): List<String> {
        val question = cleaned.endsWith("?")
        val end = if (question) "?" else "."
        var s = core(cleaned)
        for (o in openers) s = s.replace(o, " ")
        s = s.replace(w("(rất|quá|lắm) \\1"), "$1").replace(w("vào lúc"), "lúc").replace(w("ở tại"), "tại")
            .replace(w("bởi vì là|bởi vì|tại vì|do là"), "vì").replace(w("cho nên|thành ra|thế nên|vì vậy nên"), "nên")
            .replace(w("có thể là"), "có thể").replace(w("tiến hành|thực hiện việc"), "").replace(w("đang trong quá trình"), "đang")
        // "mình không đi được vì mình phải ở nhà": the second "mình" adds nothing
        for (who in listOf("mình", "tôi", "em", "anh", "chị", "tớ", "con")) {
            if (w(who).containsMatchIn(s.substringBefore(" vì ", ""))) s = s.replace(Regex(" vì $who (?=\\p{L})"), " vì ")
            if (w(who).containsMatchIn(s.substringBefore(" nên ", ""))) s = s.replace(Regex(" nên $who (?=\\p{L})"), " nên ")
        }
        s = s.replace(Regex("\\s{2,}"), " ").replace(Regex("\\s+([,.])"), "$1").trim(' ', ',')
        val first = cap(s) + end
        val shorter = s.replace(casualEnd, "").replace(w("^(?:dạ|vâng|à|ừ|ờ|thì|mà)[, ]+"), "")
            .replace(w("với mọi người|cùng mọi người|nữa|thôi|cũng"), " ").replace(Regex("\\s{2,}"), " ").trim(' ', ',')
        val second = cap(shorter) + end
        return listOf(first, second).filter { it.length > 2 }.distinct().ifEmpty { listOf(cleaned) }
    }

    fun friendly(cleaned: String, english: Boolean): List<String> {
        val question = cleaned.endsWith("?")
        val s = core(cleaned)
        if (english) return listOf("$s${if (question) "?" else ""} 😊", "$s${if (question) "?" else "!"} ✨", "Hey, ${s.replaceFirstChar { it.lowercase() }}${if (question) "?" else "!"}")
        val lower = s.lowercase(vi)
        if (serious.containsMatchIn(s)) {
            return listOf(s + if (question) "?" else ".", s.replace(casualEnd, "") + if (question) " vậy?" else " nhé.")
                .map { cap(it) }.distinct()
        }
        val plain = s.replace(casualEnd, "")
        return when {
            lower.contains("cảm ơn") -> listOf("$plain nhé! 🙏", "$plain nhiều nha! 🙏", "$plain nhiều lắm ❤️")
            lower.startsWith("chào") || lower.startsWith("xin chào") -> listOf("$plain nha! 👋", "$plain nhé, ngày mới vui vẻ ✨", "Hi, ${low(plain)} 😊")
            lower.contains("chúc") -> listOf("$plain nhé! ✨", "$plain nha 🎉", "$plain nhiều nhiều nha! 🥰")
            question -> listOf("$s? 😊", "$plain vậy ta?", "$plain nhỉ?")
            else -> listOf("$plain nhé! 😊", "$plain nha 😄", "$plain nè ✨")
        }.map { cap(it.replace("nhiều nhiều nha", "thật nhiều nha")) }.distinct()
    }

    private val hour = Regex("(?<![\\p{L}\\d])(\\d{1,2}) ?h ?(\\d{2})?(?![\\p{L}\\d])")

    fun expand(cleaned: String, analysis: SentenceIntentAnalyzer.SentenceAnalysis): List<String> {
        val question = cleaned.endsWith("?")
        var s = core(cleaned).replace(hour) { m ->
            val before = cleaned.substring(0, minOf(m.range.first, cleaned.length)).trimEnd()
            val at = if (before.endsWith("lúc") || before.endsWith("đến") || before.endsWith("từ") || before.isEmpty()) "" else "lúc "
            at + m.groupValues[1] + " giờ" + m.groupValues[2].takeIf { it.isNotEmpty() && it != "00" }?.let { " $it" }.orEmpty()
        }.replace(casualEnd, "")
        s = low(s)
        val lower = s.lowercase(vi)
        fun has(a: String) = w(a).containsMatchIn(lower)
        val hasSelf = has("mình|em|tôi|anh|chị|con|cháu")
        val time = Regex("^((?:sáng|trưa|chiều|tối)? ?(?:mai|nay|hôm nay|ngày mai|hôm qua)|cuối tuần(?: này)?|tuần sau|thứ (?:hai|ba|tư|năm|sáu|bảy)|chủ nhật) ").find(s)?.value.orEmpty()
        /** "mai xin nghỉ ốm" -> "mai em xin nghỉ ốm" */
        fun by(who: String) = if (hasSelf) s else time + "$who " + s.removePrefix(time)
        return when {
            has("nghỉ|ốm|bận|xin phép") && !question -> {
                val b = by("em")
                listOf(
                    "Chào anh/chị, ${b.replace(w("mình|tôi"), "em")} ạ. Việc gấp anh/chị cứ nhắn, em sẽ trả lời sớm nhất có thể.",
                    "Dạ em báo trước để anh/chị sắp xếp: ${b.replace(w("mình|tôi"), "em")}. Mong anh/chị thông cảm giúp em ạ.",
                    "Cả nhà ơi, ${by("mình")} nhé. Có gì gấp cứ nhắn mình."
                )
            }
            has("họp|hẹn|gặp|lịch") && !question -> listOf(
                "Chào mọi người, $s nhé. Ai bận thì báo lại sớm giúp mình.",
                "Dạ em xin nhắc lịch: $s ạ. Nếu cần đổi giờ, anh/chị báo em trước nhé.",
                "Nhắc nhẹ cả nhà: $s. Nhớ đúng giờ nha!"
            )
            has("gửi|báo giá|báo cáo|hợp đồng|hóa đơn|tài liệu|file") && !question -> listOf(
                "Chào anh/chị, ${by("em")} ạ. Anh/chị xem giúp em, cần chỉnh gì cứ nhắn em nhé.",
                "Dạ, ${by("em")} ạ. Anh/chị xác nhận giúp em khi nhận được nhé.",
                "Bạn ơi, ${by("mình")} nhé. Xem xong nhắn lại giúp mình."
            )
            has("chuyển khoản|thanh toán|tiền") && !question -> listOf(
                "Chào anh/chị, $s ạ. Anh/chị kiểm tra và xác nhận giúp em nhé.",
                "Bạn ơi, $s nhé. Kiểm tra giúp mình xem đúng chưa.",
                "Dạ em xin thông tin: $s ạ. Em cảm ơn anh/chị!"
            )
            question -> listOf(
                "Chào bạn, cho mình hỏi $s? Khi nào tiện bạn trả lời giúp mình nhé.",
                "Dạ cho em hỏi, $s ạ? Em cảm ơn ạ!",
                "Bạn ơi, $s vậy? Nhắn lại cho mình với nha."
            )
            else -> listOf(
                "Chào bạn, $s. Có gì bạn nhắn lại cho mình nhé.",
                "Dạ em xin báo: $s ạ. Cần thêm thông tin gì anh/chị cứ nhắn em.",
                "Bạn ơi, $s nha!"
            )
        }.map { cap(it) }
    }
}
