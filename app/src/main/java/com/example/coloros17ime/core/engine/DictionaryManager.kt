package com.example.coloros17ime.core.engine

import android.content.Context
import com.example.coloros17ime.core.ai.SmartRewriteEngine
import com.example.coloros17ime.core.ai.VietnameseLanguageModel
import com.example.coloros17ime.KeyboardPrefs
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Smart Vietnamese Prediction & Correction Engine v18.0:
 * - Real corpus frequencies for every Vietnamese syllable and English word (assets: "word<TAB>frequency"),
 *   so prefix completion, glide typing and typo fixes offer the common word first
 * - 140+ curated Vietnamese conversational & workplace bigrams
 * - Personal Bigram Learning (learns your own 2-word habits in RAM, debounced flush)
 * - Fast QWERTY-neighbor fuzzy typo correction (khonh -> không, dupc -> được, ngupi -> người)
 * - Smart contextual emoji suggestions on expressive words
 */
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

    // word (lowercase) -> log10 occurrences per billion words
    private val viFrequencyMap = HashMap<String, Float>(8192)
    private val enFrequencyMap = HashMap<String, Float>(8192)

    // Words sorted by accent-free spelling, so a prefix is one contiguous slice
    private class PrefixIndex(val plains: Array<String>, val words: Array<String>, val freqs: FloatArray)
    @Volatile
    private var viPrefixIndex: PrefixIndex? = null
    @Volatile
    private var enPrefixIndex: PrefixIndex? = null
    private val englishTrieRoot = TrieNode()
    private val englishWordSet = LinkedHashSet<String>(1200)
    private val glideCandidateIndex = HashMap<String, MutableList<String>>(4096)
    private val glideViOnlyIndex = HashMap<String, MutableList<String>>(4096)
    @Volatile
    private var glideSnapshotAll: Map<String, List<String>> = emptyMap()
    @Volatile
    private var glideSnapshotVi: Map<String, List<String>> = emptyMap()
    private val combiningMarksRegex = Regex("\\p{InCombiningDiacriticalMarks}+")

    private val pendingLearnedDelta = ConcurrentHashMap<String, Int>()
    private val pendingBigramDelta = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()
    private val pendingCommitCount = AtomicInteger(0)

    // Curated frequency-ordered variants for high-frequency Vietnamese syllables & shorthands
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
        "bt" to listOf("bình thường", "biết"),
        "đt" to listOf("điện thoại"),
        "dt" to listOf("điện thoại"),
        "cung" to listOf("cùng", "cũng", "cung", "cứng"),
        "tuyet" to listOf("tuyết", "tuyệt"),
        "nguoi" to listOf("người", "nguôi", "nguội"),
        "khong" to listOf("không", "khống", "khổng"),
        "duoc" to listOf("được", "dược"),
        "duc" to listOf("đức", "đục", "dục"),
        "duch" to listOf("đục", "đức"),
        "nhung" to listOf("những", "nhưng", "nhung"),
        "nhieu" to listOf("nhiều", "nhiễu"),
        "biet" to listOf("biết", "biệt"),
        "viec" to listOf("việc"),
        "thoi" to listOf("thời", "thôi", "thói"),
        "ngay" to listOf("ngày", "ngay", "ngáy"),
        "thang" to listOf("tháng", "thắng", "thẳng"),
        "nam" to listOf("năm", "nam", "nằm"),
        "minh" to listOf("mình", "minh"),
        "toi" to listOf("tôi", "tới", "tối", "tội"),
        "ban" to listOf("bạn", "bàn", "bản", "bán"),
        "anh" to listOf("anh", "ảnh", "ánh"),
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
        "truong" to listOf("trường", "trưởng", "trương"),
        "nha" to listOf("nhà", "nha", "nhá"),
        "lam" to listOf("làm", "lắm", "lâm"),
        "noi" to listOf("nói", "nơi", "nội", "nối"),
        "di" to listOf("đi", "dì", "di"),
        "ve" to listOf("về", "vẻ", "vẽ"),
        "an" to listOf("ăn", "an", "án", "ấn"),
        "uong" to listOf("uống", "uổng"),
        "ngu" to listOf("ngủ", "ngũ", "ngu"),
        "cho" to listOf("cho", "chờ", "chó", "chỗ"),
        "co" to listOf("có", "cô", "cơ", "cỡ"),
        "la" to listOf("là", "lạ", "lá", "lã"),
        "va" to listOf("và", "vả", "vá"),
        "cua" to listOf("của", "cửa", "cua"),
        "nay" to listOf("này", "nay", "nãy"),
        "do" to listOf("đó", "do", "đỏ", "độ"),
        "day" to listOf("đây", "đầy", "dạy", "dây"),
        "roi" to listOf("rồi", "rơi", "rời"),
        "chua" to listOf("chưa", "chùa", "chua", "chứa"),
        "van" to listOf("vẫn", "vấn", "văn", "vận"),
        "se" to listOf("sẽ", "sẻ", "sê"),
        "da" to listOf("đã", "đá", "da", "đà"),
        "phai" to listOf("phải", "phai", "phái"),
        "can" to listOf("cần", "căn", "cẩn", "cân"),
        "muon" to listOf("muốn", "muộn", "muôn"),
        "thich" to listOf("thích", "thịch"),
        "yeu" to listOf("yêu", "yếu"),
        "dep" to listOf("đẹp", "dẹp"),
        "tot" to listOf("tốt", "tột"),
        "nhanh" to listOf("nhanh", "nhánh"),
        "cham" to listOf("chậm", "chăm", "chấm", "chạm"),
        "dung" to listOf("đúng", "dùng", "dừng", "đứng"),
        "gui" to listOf("gửi", "gùi"),
        "nhan" to listOf("nhắn", "nhận", "nhân", "nhanh"),
        "goi" to listOf("gọi", "gói", "gửi"),
        "moi" to listOf("mới", "mọi", "mời", "mỗi"),
        "gi" to listOf("gì", "gí", "gi"),
        "sao" to listOf("sao", "sáo", "xào"),
        "dau" to listOf("đâu", "đầu", "đau", "dấu"),
        "nao" to listOf("nào", "não", "náo"),
        "khi" to listOf("khi", "khí", "khỉ"),
        "neu" to listOf("nếu", "nêu"),
        "thi" to listOf("thì", "thị", "thi", "thí"),
        "vay" to listOf("vậy", "váy", "vẫy"),
        "nen" to listOf("nên", "nền", "nến"),
        "hoac" to listOf("hoặc"),
        "vi" to listOf("vì", "vị", "ví", "vi"),
        "den" to listOf("đến", "đèn", "đen", "đền"),
        "tu" to listOf("từ", "tự", "tư", "tủ"),
        "voi" to listOf("với", "vội", "vòi", "vời"),
        "nhu" to listOf("như", "nhu", "nhủ"),
        "nhieu" to listOf("nhiều", "nhiễu"),
        "rat" to listOf("rất", "rát"),
        "qua" to listOf("quá", "qua", "quà", "quả"),
        "that" to listOf("thật", "thắt", "thất"),
        "su" to listOf("sự", "sư", "sử", "sứ"),
        "chao" to listOf("chào", "cháo", "chảo"),
        "xin" to listOf("xin", "xịn"),
        "loi" to listOf("lỗi", "lời", "lợi", "lối"),
        "phim" to listOf("phím", "phim"),
        "man" to listOf("màn", "mặn", "mận", "mạn"),
        "hinh" to listOf("hình", "hỉnh"),
        "ung" to listOf("ứng", "ủng"),
        "cai" to listOf("cài", "cái", "cải", "cãi"),
        "dat" to listOf("đặt", "đất", "đạt", "đắt"),
        "chinh" to listOf("chỉnh", "chính", "chinh"),
        "sua" to listOf("sửa", "sữa", "sủa"),
        "xoa" to listOf("xóa", "xoa", "xõa"),
        "luu" to listOf("lưu", "lựu"),
        "tai" to listOf("tải", "tài", "tai", "tại"),
        "kinh" to listOf("kính", "kinh", "kỉnh"),
        "mo" to listOf("mờ", "mở", "mơ", "mô"),
        "trong" to listOf("trong", "trọng", "trống", "trồng"),
        "sang" to listOf("sáng", "sang", "sàng"),
        "toi" to listOf("tối", "tôi", "tới", "tội"),
        "tieng" to listOf("tiếng", "tiêng"),
        "chuc" to listOf("chúc", "chức", "chục"),
        "mung" to listOf("mừng", "mùng"),
        "hanh" to listOf("hạnh", "hành", "hanh"),
        "phuc" to listOf("phúc", "phục", "phức"),
        "khoe" to listOf("khoẻ", "khỏe", "khoe")
    )

    // 140+ rich everyday Vietnamese conversational, work & tech bigrams
    private val bigrams = mapOf(
        "tôi" to listOf("đang", "muốn", "không"),
        "mình" to listOf("đang", "cũng", "muốn"),
        "bạn" to listOf("ơi", "có", "đang"),
        "anh" to listOf("ơi", "đang", "có"),
        "chị" to listOf("ơi", "đang", "có"),
        "em" to listOf("ơi", "đang", "cảm"),
        "mọi" to listOf("người", "thứ", "chuyện"),
        "cảm" to listOf("ơn", "thấy", "giác"),
        "xin" to listOf("chào", "lỗi", "phép"),
        "chào" to listOf("bạn", "anh", "em"),
        "hôm" to listOf("nay", "qua", "kia"),
        "ngày" to listOf("mai", "hôm", "nay"),
        "tuần" to listOf("này", "sau", "trước"),
        "tháng" to listOf("này", "sau", "trước"),
        "bây" to listOf("giờ", "chừ", "nhiêu"),
        "không" to listOf("có", "được", "biết"),
        "chưa" to listOf("có", "biết", "xong"),
        "được" to listOf("không", "rồi", "chưa"),
        "có" to listOf("thể", "không", "gì"),
        "đang" to listOf("làm", "đi", "ở"),
        "đã" to listOf("xong", "nhận", "gửi"),
        "sẽ" to listOf("gửi", "làm", "cố"),
        "vẫn" to listOf("còn", "đang", "chưa"),
        "cần" to listOf("làm", "gì", "có"),
        "phải" to listOf("không", "làm", "có"),
        "muốn" to listOf("hỏi", "đi", "làm"),
        "thích" to listOf("nhất", "quá", "lắm"),
        "biết" to listOf("rồi", "không", "chưa"),
        "hiểu" to listOf("rồi", "không", "chưa"),
        "thấy" to listOf("sao", "đẹp", "rất"),
        "nghe" to listOf("nói", "nhạc", "máy"),
        "nói" to listOf("chuyện", "gì", "thật"),
        "xem" to listOf("lại", "thử", "xét"),
        "đi" to listOf("làm", "chơi", "ngủ"),
        "về" to listOf("nhà", "sau", "việc"),
        "ăn" to listOf("cơm", "sáng", "trưa"),
        "uống" to listOf("nước", "cà", "trà"),
        "ngủ" to listOf("ngon", "sớm", "chưa"),
        "làm" to listOf("việc", "gì", "xong"),
        "công" to listOf("việc", "ty", "nghệ"),
        "thời" to listOf("gian", "tiết", "điểm"),
        "điện" to listOf("thoại", "tử", "lực"),
        "bàn" to listOf("phím", "giao", "bạc"),
        "màn" to listOf("hình", "cửa", "đêm"),
        "ứng" to listOf("dụng", "viên", "xử"),
        "cài" to listOf("đặt", "lại", "mới"),
        "cập" to listOf("nhật", "bến", "tốc"),
        "phiên" to listOf("bản", "dịch", "họp"),
        "kết" to listOf("nối", "quả", "thúc"),
        "kiểm" to listOf("tra", "định", "soát"),
        "đăng" to listOf("ký", "nhập", "tải"),
        "báo" to listOf("cáo", "giá", "tin"),
        "tài" to listOf("khoản", "liệu", "chính"),
        "mật" to listOf("khẩu", "mã", "thiết"),
        "thông" to listOf("báo", "tin", "minh"),
        "xác" to listOf("nhận", "thực", "minh"),
        "hoàn" to listOf("thành", "hảo", "toàn"),
        "tuyệt" to listOf("vời", "đối", "đẹp"),
        "rất" to listOf("nhiều", "tốt", "đẹp"),
        "vô" to listOf("cùng", "tận", "đối"),
        "vui" to listOf("lòng", "vẻ", "quá"),
        "trân" to listOf("trọng", "quý", "thành"),
        "gửi" to listOf("anh", "chị", "bạn"),
        "nhắn" to listOf("tin", "lại", "cho"),
        "gọi" to listOf("điện", "lại", "cho"),
        "chụp" to listOf("ảnh", "màn", "lại"),
        "mua" to listOf("hàng", "sắm", "đồ"),
        "giá" to listOf("cả", "trị", "bán"),
        "địa" to listOf("chỉ", "điểm", "phương"),
        "số" to listOf("điện", "tài", "lượng"),
        "tiếng" to listOf("Việt", "Anh", "nói"),
        "hệ" to listOf("thống", "điều", "quả"),
        "chúc" to listOf("mừng", "bạn", "ngủ"),
        "hẹn" to listOf("gặp", "lại", "nhau"),
        "gặp" to listOf("lại", "nhau", "mặt"),
        "như" to listOf("thế", "vậy", "nào"),
        "thế" to listOf("nào", "này", "giới"),
        "bao" to listOf("nhiêu", "giờ", "lâu"),
        "ở" to listOf("đâu", "nhà", "đây"),
        "rồi" to listOf("nhé", "nha", "ạ"),
        "nhé" to listOf("bạn", "anh", "em"),
        "quá" to listOf("đẹp", "tuyệt", "ngon"),
        "kính" to listOf("mờ", "trong", "lỏng"),
        "giao" to listOf("diện", "hàng", "tiếp"),
        "gợi" to listOf("ý", "nhớ", "mở"),
        "tự" to listOf("động", "nhiên", "tin"),
        "chế" to listOf("độ", "tạo", "biến"),
        "sao" to listOf("lưu", "chép", "vậy"),
        "khôi" to listOf("phục", "nguyên"),
        "bình" to listOf("thường", "an", "luận"),
        "hạnh" to listOf("phúc", "kiểm"),
        "may" to listOf("mắn", "quá", "mặc"),
        "cố" to listOf("gắng", "định", "tình"),
        "thành" to listOf("công", "phố", "viên"),
        "quan" to listOf("trọng", "tâm", "sát"),
        "chính" to listOf("xác", "sách", "thức"),
        "nhanh" to listOf("chóng", "lên", "nhất"),
        "đơn" to listOf("giản", "hàng", "vị"),
        "hướng" to listOf("dẫn", "về", "đi"),
        "giúp" to listOf("mình", "tôi", "đỡ"),
        "mở" to listOf("khóa", "lại", "ra"),
        "chỉnh" to listOf("sửa", "lại", "màu"),
        "tìm" to listOf("kiếm", "hiểu", "thấy"),
        "phát" to listOf("triển", "hiện", "sinh"),
        "sử" to listOf("dụng", "lý", "sách"),
        "trải" to listOf("nghiệm", "qua", "rộng"),
        "tối" to listOf("ưu", "nay", "qua"),
        "sáng" to listOf("nay", "mai", "tạo"),
        "chiều" to listOf("nay", "mai", "qua"),
        "trưa" to listOf("nay", "mai", "nắng"),
        "chúng" to listOf("ta", "tôi", "mình"),
        "người" to listOf("ta", "dùng", "yêu"),
        "nhiều" to listOf("lắm", "người", "thứ"),
        "một" to listOf("chút", "lát", "cách"),
        "hai" to listOf("bên", "người", "ngày"),
        "tất" to listOf("cả", "nhiên", "yếu"),
        "nhất" to listOf("định", "trí", "là"),
        "luôn" to listOf("nhé", "luôn", "được"),
        "cũng" to listOf("được", "có", "rất"),
        "nhưng" to listOf("mà", "không", "vẫn"),
        "nếu" to listOf("như", "có", "bạn"),
        "vì" to listOf("vậy", "thế", "sao"),
        "khi" to listOf("nào", "đó", "mà"),
        "sau" to listOf("khi", "này", "đó"),
        "trước" to listOf("khi", "tiên", "đó"),
        "giữa" to listOf("chừng", "tuần", "trưa"),
        "ngoài" to listOf("ra", "trời", "đường"),
        "trong" to listOf("ngày", "tuần", "lúc"),
        "dưới" to listOf("đây", "nhà", "đất"),
        "trên" to listOf("mạng", "đường", "đây"),
        "bên" to listOf("mình", "em", "anh"),
        "cho" to listOf("mình", "em", "anh"),
        "với" to listOf("nhau", "mình", "bạn"),
        "của" to listOf("bạn", "mình", "anh"),
        "nào" to listOf("cũng", "vậy", "nhỉ"),
        "lúc" to listOf("nào", "này", "đó"),
        "vừa" to listOf("mới", "xong", "rồi"),
        "sắp" to listOf("xong", "tới", "đến"),
        "chỉ" to listOf("cần", "có", "là"),
        "đều" to listOf("được", "rất", "có"),
        "lại" to listOf("nhé", "cho", "giúp"),
        "xong" to listOf("rồi", "chưa", "việc"),
        "hết" to listOf("rồi", "chưa", "sức"),
        "mới" to listOf("nhất", "làm", "về"),
        "nhờ" to listOf("bạn", "anh", "chị"),
        "phiền" to listOf("anh", "chị", "bạn"),
        "nhận" to listOf("được", "hàng", "tin"),
        "đặt" to listOf("hàng", "lịch", "chỗ"),
        "hủy" to listOf("đơn", "lịch", "bỏ"),
        "thanh" to listOf("toán", "công", "niên"),
        "chuyển" to listOf("khoản", "tiền", "sang"),
        "hóa" to listOf("đơn", "chất", "ra"),
        "hợp" to listOf("đồng", "lý", "tác"),
        "khách" to listOf("hàng", "sạn", "mời"),
        "đối" to listOf("tác", "tượng", "diện"),
        "nhân" to listOf("viên", "sự", "dịp"),
        "sản" to listOf("phẩm", "xuất", "lượng"),
        "dịch" to listOf("vụ", "thuật", "chuyển"),
        "chất" to listOf("lượng", "liệu", "chơi"),
        "hiệu" to listOf("quả", "năng", "ứng"),
        "tính" to listOf("năng", "toán", "cách"),
        "tiến" to listOf("độ", "hành", "triển"),
        "kế" to listOf("hoạch", "toán", "tiếp"),
        "mục" to listOf("tiêu", "đích", "lục"),
        "nội" to listOf("dung", "bộ", "thất"),
        "vấn" to listOf("đề", "đáp"),
        "giải" to listOf("quyết", "pháp", "thích"),
        "phương" to listOf("án", "pháp", "tiện"),
        "ý" to listOf("kiến", "tưởng", "nghĩa"),
        "phản" to listOf("hồi", "ánh", "ứng"),
        "trao" to listOf("đổi", "tặng", "quyền"),
        "thống" to listOf("nhất", "kê", "trị"),
        "đồng" to listOf("ý", "nghiệp", "hồ"),
        "liên" to listOf("hệ", "lạc", "quan"),
        "hỗ" to listOf("trợ"),
        "yêu" to listOf("cầu", "thương", "thích"),
        "đề" to listOf("xuất", "nghị", "bài"),
        "tham" to listOf("gia", "khảo", "dự"),
        "chuẩn" to listOf("bị", "xác", "mực"),
        "sẵn" to listOf("sàng", "có", "lòng"),
        "thoải" to listOf("mái"),
        "tiện" to listOf("ích", "lợi", "thể"),
        "thú" to listOf("vị"),
        "đặc" to listOf("biệt", "sản", "trưng"),
        "chủ" to listOf("động", "nhật", "đề"),
        "nghỉ" to listOf("ngơi", "phép", "ốm"),
        "cuối" to listOf("tuần", "cùng", "ngày"),
        "đầu" to listOf("tuần", "tiên", "giờ"),
        "sinh" to listOf("nhật", "viên", "hoạt"),
        "gia" to listOf("đình", "hạn", "nhập"),
        "sức" to listOf("khỏe", "mạnh", "lực"),
        "bệnh" to listOf("viện", "nhân"),
        "bác" to listOf("sĩ"),
        "trường" to listOf("học", "hợp"),
        "văn" to listOf("phòng", "bản", "phong"),
        "cà" to listOf("phê"),
        "trà" to listOf("sữa", "đá", "chanh"),
        "nước" to listOf("uống", "lọc", "hoa"),
        "bữa" to listOf("trưa", "tối", "sáng"),
        "phòng" to listOf("họp", "ngủ", "trọ"),
        "nhà" to listOf("hàng", "cửa", "mình"),
        "xe" to listOf("máy", "hơi", "buýt"),
        "đường" to listOf("đi", "link", "phố"),
        "ảnh" to listOf("hưởng", "đẹp", "nền"),
        "tin" to listOf("nhắn", "tức", "tưởng"),
        "cuộc" to listOf("họp", "gọi", "sống"),
        "dạ" to listOf("vâng", "được", "em"),
        "vâng" to listOf("ạ", "anh", "chị"),
        "chắc" to listOf("chắn", "là", "không"),
        "hình" to listOf("như", "ảnh", "nền"),
        "còn" to listOf("lại", "không", "nhiều"),
        "thêm" to listOf("nữa", "vào", "chút"),
        "quên" to listOf("mất", "rồi", "không"),
        "nhớ" to listOf("nhé", "lại", "không"),
        "đợi" to listOf("chút", "mình", "em"),
        "chờ" to listOf("chút", "em", "mình"),
        "hello" to listOf("everyone", "there", "friend"),
        "thank" to listOf("you", "god"),
        "good" to listOf("morning", "night", "luck"),
        "see" to listOf("you", "soon"),
        "let" to listOf("me", "us"),
        "please" to listOf("check", "send", "help"),
        "how" to listOf("are", "much", "about"),
        "what" to listOf("time", "about", "is")
    )

    private val trigrams = mapOf(
        "cảm ơn" to listOf("bạn", "anh", "chị"),
        "xin lỗi" to listOf("bạn", "anh", "vì"),
        "chào buổi" to listOf("sáng", "chiều", "tối"),
        "chúc ngủ" to listOf("ngon", "sớm"),
        "chúc mừng" to listOf("sinh", "năm", "bạn"),
        "hẹn gặp" to listOf("lại", "bạn", "anh"),
        "không có" to listOf("gì", "chi", "vấn"),
        "không sao" to listOf("đâu", "nhé", "ạ"),
        "có thể" to listOf("giúp", "gửi", "làm"),
        "như thế" to listOf("nào", "này"),
        "bao nhiêu" to listOf("tiền", "lâu", "người"),
        "số điện" to listOf("thoại"),
        "số tài" to listOf("khoản"),
        "điện thoại" to listOf("của", "mới", "này"),
        "màn hình" to listOf("chính", "khóa", "mới"),
        "bàn phím" to listOf("này", "mới", "rất"),
        "kính mờ" to listOf("rất", "đẹp", "mượt"),
        "hôm nay" to listOf("bạn", "mình", "trời"),
        "ngày mai" to listOf("mình", "bạn", "họp"),
        "tối nay" to listOf("bạn", "mình", "đi"),
        "cuối tuần" to listOf("này", "vui", "đi"),
        "bây giờ" to listOf("mình", "bạn", "là"),
        "ăn cơm" to listOf("chưa", "rồi", "với"),
        "đi làm" to listOf("về", "chưa", "rồi"),
        "ngủ ngon" to listOf("nhé", "nha", "ạ"),
        "cảm thấy" to listOf("rất", "vui", "hơi"),
        "rất nhiều" to listOf("ạ", "nhé", "người"),
        "làm việc" to listOf("với", "tại", "rất"),
        "báo giá" to listOf("cho", "sản", "mới"),
        "kiểm tra" to listOf("lại", "giúp", "xem"),
        "xác nhận" to listOf("lại", "giúp", "đơn"),
        "thời gian" to listOf("này", "tới", "rảnh"),
        "chuyển khoản" to listOf("cho", "rồi", "xong"),
        "gửi lại" to listOf("cho", "giúp", "anh"),
        "nhắn tin" to listOf("cho", "lại", "nhé"),
        "gọi điện" to listOf("cho", "lại", "nhé"),
        "mọi người" to listOf("ơi", "nhé", "đều"),
        "xin phép" to listOf("nghỉ", "hỏi", "gửi"),
        "dạ vâng" to listOf("ạ", "em", "anh"),
        "vui lòng" to listOf("kiểm", "xác", "gửi"),
        "trân trọng" to listOf("cảm", "kính", "gửi"),
        "thank you" to listOf("very", "so", "much"),
        "see you" to listOf("soon", "later", "tomorrow"),
        "let me" to listOf("know", "check", "see"),
        "how are" to listOf("you", "things")
    )

    private val contextualEmojis = mapOf(
        "ơn" to "🙏",
        "cảm" to "🙏",
        "yêu" to "❤️",
        "thương" to "❤️",
        "vui" to "😄",
        "hihi" to "😄",
        "haha" to "😂",
        "cười" to "😂",
        "buồn" to "😢",
        "khóc" to "😭",
        "mừng" to "🎉",
        "chúc" to "🎉",
        "ngon" to "😋",
        "tuyệt" to "🔥",
        "đỉnh" to "🔥",
        "cháy" to "🔥",
        "ok" to "👍",
        "được" to "👍",
        "ngủ" to "😴",
        "tiền" to "💸",
        "mưa" to "🌧️",
        "nắng" to "☀️",
        "chào" to "👋",
        "lỗi" to "😅",
        "đẹp" to "✨"
    )

    private val qwertyNeighbors = mapOf(
        'q' to "wa", 'w' to "qeas", 'e' to "wrds", 'r' to "etfd", 't' to "rygf",
        'y' to "tuhg", 'u' to "yijh", 'i' to "uokj", 'o' to "iplk", 'p' to "ol",
        'a' to "qwsz", 's' to "awedxz", 'd' to "serfcx", 'f' to "drtgvc", 'g' to "ftyhbv",
        'h' to "gyujnb", 'j' to "huikmn", 'k' to "jiolm", 'l' to "kop",
        'z' to "asx", 'x' to "zsdc", 'c' to "xdfv", 'v' to "cfgb", 'b' to "vghn",
        'n' to "bhjm", 'm' to "njk"
    )

    fun ensureLoadedAsync(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        loaderExecutor.execute {
            if (initialized) return@execute
            try {
                appContext.assets.open("vi_words.txt").bufferedReader().useLines { lines ->
                    loadWords(lines.filter { it.isNotBlank() }.toList(), rebuildIndex = false)
                }
            } catch (_: Exception) {
                loadWords(priorityCorrections.values.flatten())
            }
            try {
                appContext.assets.open("en_words.txt").bufferedReader().useLines { lines ->
                    loadEnglishWords(lines.filter { it.isNotBlank() }.toList())
                }
            } catch (_: Exception) {
                synchronized(this) { rebuildGlideIndex() }
            }
            initialized = true
            SmartRewriteEngine.isEnglishWord = { isKnownEnglishWord(it) }
            VietnameseLanguageModel.load { appContext.assets.open("vi_lm.bin") }
        }
    }

    /** Accepts plain words or "word<TAB>frequency" lines. */
    internal fun loadWords(words: Collection<String>, rebuildIndex: Boolean = true) {
        synchronized(this) {
            for (line in words) {
                val tab = line.indexOf('\t')
                val word = (if (tab > 0) line.substring(0, tab) else line).trim()
                val freq = if (tab > 0) line.substring(tab + 1).trim().toFloatOrNull() ?: DEFAULT_FREQUENCY else DEFAULT_FREQUENCY
                val plain = stripAccents(word)
                if (plain.isEmpty()) continue
                val lower = word.lowercase()
                viFrequencyMap[lower] = maxOf(viFrequencyMap[lower] ?: 0f, freq)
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
            exactPlainMap.values.forEach { list ->
                if (list.size > 1) list.sortByDescending { viFrequencyMap[it.lowercase()] ?: 0f }
            }
            viPrefixIndex = buildPrefixIndex(viFrequencyMap)
            if (rebuildIndex) rebuildGlideIndex()
        }
    }

    internal fun loadEnglishWords(words: Collection<String>) {
        synchronized(this) {
            for (line in words) {
                val tab = line.indexOf('\t')
                val w = (if (tab > 0) line.substring(0, tab) else line).trim().lowercase()
                if (w.length < 2) continue
                val freq = if (tab > 0) line.substring(tab + 1).trim().toFloatOrNull() ?: DEFAULT_FREQUENCY else DEFAULT_FREQUENCY
                englishWordSet.add(w)
                enFrequencyMap[w] = maxOf(enFrequencyMap[w] ?: 0f, freq)
                var node = englishTrieRoot
                for (ch in w) {
                    node = node.children.getOrPut(ch) { TrieNode() }
                }
            }
            enPrefixIndex = buildPrefixIndex(enFrequencyMap)
            rebuildGlideIndex()
        }
    }

    private const val DEFAULT_FREQUENCY = 2f

    private fun buildPrefixIndex(source: Map<String, Float>): PrefixIndex {
        val entries = source.entries.map { Triple(stripAccents(it.key), it.key, it.value) }.sortedBy { it.first }
        return PrefixIndex(
            plains = Array(entries.size) { entries[it].first },
            words = Array(entries.size) { entries[it].second },
            freqs = FloatArray(entries.size) { entries[it].third }
        )
    }

    /** Accent-free spelling -> at most 4 display words, most likely first. */
    private fun rebuildGlideIndex() {
        glideCandidateIndex.clear()
        glideViOnlyIndex.clear()
        for ((plain, variants) in exactPlainMap) {
            if (plain.length !in 2..8) continue
            glideViOnlyIndex[plain] = mergeVariants(priorityCorrections[plain].orEmpty(), variants)
        }
        for ((plain, variants) in priorityCorrections) {
            if (plain.length >= 2 && plain !in glideViOnlyIndex) glideViOnlyIndex[plain] = variants.take(4).toMutableList()
        }
        glideCandidateIndex.putAll(glideViOnlyIndex)
        for (w in englishWordSet) {
            val existing = glideCandidateIndex[w]
            if (existing == null) {
                glideCandidateIndex[w] = mutableListOf(w)
            } else if (w !in existing) {
                glideCandidateIndex[w] = (existing + w).toMutableList()
            }
        }
        glideSnapshotAll = HashMap(glideCandidateIndex)
        glideSnapshotVi = HashMap(glideViOnlyIndex)
    }

    private fun mergeVariants(curated: List<String>, all: List<String>): MutableList<String> {
        val out = LinkedHashSet<String>(6)
        curated.forEach { if (stripAccents(it) == stripAccents(all.first())) out.add(it) }
        all.forEach { out.add(it) }
        return out.sortedByDescending { viFrequencyMap[it.lowercase()] ?: 0f }.take(4).toMutableList()
    }

    /** 0 when the syllable is unknown. Both tone styles (hòa / hoà) give the same answer. */
    fun vietnameseFrequency(word: String): Float {
        val lower = word.trim().lowercase()
        synchronized(this) {
            return viFrequencyMap[lower]
                ?: viFrequencyMap[VietnameseInputEngine.applyToneStyle(lower, newStyleTone = false)]
                ?: 0f
        }
    }

    fun englishFrequency(word: String): Float {
        synchronized(this) { return enFrequencyMap[word.trim().lowercase()] ?: 0f }
    }

    /** Most frequent words whose accent-free spelling starts with [prefix]. */
    private fun topByPrefix(
        index: PrefixIndex?,
        prefix: String,
        limit: Int,
        accept: (String) -> Boolean = { true }
    ): List<String> {
        if (index == null || prefix.isEmpty() || limit <= 0) return emptyList()
        var lo = 0
        var hi = index.plains.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (index.plains[mid] < prefix) lo = mid + 1 else hi = mid
        }
        val best = ArrayList<Pair<String, Float>>(limit + 1)
        var i = lo
        while (i < index.plains.size && index.plains[i].startsWith(prefix)) {
            // Shorter completions win when the frequencies are close
            val score = index.freqs[i] - (index.plains[i].length - prefix.length) * 0.22f
            if ((best.size < limit || score > best.last().second) && accept(index.words[i])) {
                var at = best.size
                while (at > 0 && best[at - 1].second < score) at--
                best.add(at, index.words[i] to score)
                if (best.size > limit) best.removeAt(best.lastIndex)
            }
            i++
        }
        return best.map { it.first }
    }

    fun isKnownEnglishWord(word: String): Boolean {
        val w = word.trim().lowercase()
        if (w.isEmpty()) return false
        synchronized(this) { return w in englishWordSet }
    }

    fun isKnownVietnameseSyllable(word: String): Boolean {
        val lower = word.trim().lowercase()
        if (lower.isEmpty()) return false
        val plain = stripAccents(lower)
        synchronized(this) {
            if (exactPlainMap[plain]?.any { it.equals(lower, ignoreCase = true) } == true) return true
            return viFrequencyMap.containsKey(VietnameseInputEngine.applyToneStyle(lower, newStyleTone = false))
        }
    }

    fun getValidNextLetters(prefix: String, isVietnamese: Boolean): Set<String> {
        val plain = stripAccents(prefix)
        if (plain.isEmpty()) return emptySet()
        val out = HashSet<String>(12)
        synchronized(this) {
            val root = if (isVietnamese) plainTrieRoot else englishTrieRoot
            var node = root
            for (ch in plain) {
                node = node.children[ch] ?: return out
            }
            for (nextCh in node.children.keys) {
                if (nextCh in 'a'..'z') out.add(nextCh.toString())
            }
        }
        return out
    }

    fun findAutoCorrectCandidate(
        composed: String,
        raw: String,
        previousWord: String = "",
        storedLearnedWeights: Map<String, Int> = emptyMap(),
        dualLanguage: Boolean = true,
        englishOnly: Boolean = false
    ): String? {
        if (composed.length !in 3..9) return null
        if (!composed.all { it.isLetter() }) return null
        val lower = composed.lowercase()
        val plain = stripAccents(lower)

        if (isKnownVietnameseSyllable(lower) || isKnownEnglishWord(lower)) return null
        if (storedLearnedWeights.keys.any { it.equals(lower, ignoreCase = true) }) return null
        if (lower == plain && synchronized(this) { plain in exactPlainMap }) return null

        val fuzzy = LinkedHashSet<String>()
        findFuzzyCorrections(
            plain, fuzzy, limit = 4,
            includeEnglish = dualLanguage || englishOnly,
            includeVietnamese = !englishOnly
        )
        if (fuzzy.isEmpty()) return null

        val prevLower = previousWord.trim().lowercase()
        val contextPool = if (prevLower.isNotEmpty()) bigrams[prevLower].orEmpty().toSet() else emptySet()
        val lm = VietnameseLanguageModel.shared
        val prevId = if (prevLower.isNotEmpty()) lm?.id(prevLower.substringAfterLast(' ')) ?: 0 else 0
        val best = if (lm != null && prevId > 2) {
            // Among the possible repairs take the one that fits the previous word
            fuzzy.maxByOrNull { w -> lm.id(w).let { id -> if (id > 2) lm.score(0, prevId, id) else -14f } } ?: fuzzy.first()
        } else fuzzy.firstOrNull { it.lowercase() in contextPool } ?: fuzzy.first()

        return if (composed.first().isUpperCase()) best.replaceFirstChar { it.uppercase() } else best
    }

    /** Immutable snapshot built once per dictionary load (previously copied on every T9 key press). */
    fun getGlideCandidateSnapshot(includeEnglish: Boolean): Map<String, List<String>> =
        if (includeEnglish) glideSnapshotAll else glideSnapshotVi

    /** Words that often follow [previousWord], used to break ties in glide typing. */
    fun contextWordsAfter(previousWord: String, storedBigrams: Map<String, Map<String, Int>> = emptyMap()): Set<String> {
        val key = previousWord.trim().lowercase()
        if (key.isEmpty()) return emptySet()
        val out = HashSet<String>()
        bigrams[key]?.forEach { out.add(it.lowercase()) }
        storedBigrams[key]?.keys?.forEach { out.add(it.lowercase()) }
        return out
    }

    /** Frequency of a display word in whichever language knows it best. */
    fun wordFrequency(word: String): Float = maxOf(vietnameseFrequency(word), englishFrequency(word) - 1.2f)

    fun smartDateTimeSuggestions(composing: String): List<String> {
        val plain = stripAccents(composing)
        val now = Date()
        return when (plain) {
            "homnay", "hnay", "date" -> listOf(
                SimpleDateFormat("dd/MM/yyyy", Locale.US).format(now),
                SimpleDateFormat("dd/MM", Locale.US).format(now)
            )
            "baygio", "time" -> listOf(
                SimpleDateFormat("HH:mm", Locale.US).format(now)
            )
            "ngaygio", "now" -> listOf(
                SimpleDateFormat("HH:mm dd/MM/yyyy", Locale.US).format(now)
            )
            else -> emptyList()
        }
    }

    /**
     * Filters out accidental key-mash gibberish (e.g., "djdjd", "fjfjdjd", "skxxj")
     * so personal learning only keeps real Vietnamese syllables, English words, or plausible names.
     */
    fun isLearnableWord(word: String): Boolean {
        val cleaned = word.trim()
        if (cleaned.length < 2 || cleaned.length > 18) return false
        if (!cleaned.all { it.isLetter() }) return false
        val lower = cleaned.lowercase()
        val plain = stripAccents(lower)
        if (VietnameseInputEngine.isValidVietnameseSyllable(lower)) return true
        synchronized(this) {
            if (plain in englishWordSet) return true
        }
        // Require at least 1 vowel and reject >=4 consecutive consonants (blocks "djdjd", "fjfjdjd", "skxxj")
        var vowelCount = 0
        var consecutiveConsonants = 0
        for (ch in plain) {
            if (ch in "aeiouy") {
                vowelCount++
                consecutiveConsonants = 0
            } else {
                consecutiveConsonants++
                if (consecutiveConsonants >= 4) return false
            }
        }
        if (vowelCount == 0) return false
        // Reject very long non-dictionary tokens with too few vowels
        if (plain.length >= 6 && vowelCount * 4 < plain.length) return false
        return true
    }

    fun recordLearnedWordDebounced(
        word: String,
        previousWord: String,
        prefs: KeyboardPrefs,
        isIncognitoOrPassword: Boolean
    ) {
        if (isIncognitoOrPassword) return
        val cleaned = word.trim()
        if (!isLearnableWord(cleaned)) return

        pendingLearnedDelta.merge(cleaned, 1) { a, b -> a + b }

        val prevClean = previousWord.trim().lowercase()
        if (prevClean.length in 1..20 && !prevClean.equals(cleaned, true)) {
            val map = pendingBigramDelta.computeIfAbsent(prevClean) { ConcurrentHashMap() }
            map.merge(cleaned, 1) { a, b -> a + b }
        }

        if (pendingCommitCount.incrementAndGet() >= 18) {
            flushLearnedWords(prefs)
        }
    }

    fun flushLearnedWords(prefs: KeyboardPrefs) {
        if (pendingLearnedDelta.isEmpty() && pendingBigramDelta.isEmpty()) return
        val wordSnap = HashMap<String, Int>(pendingLearnedDelta)
        val bigramSnap = HashMap<String, Map<String, Int>>()
        pendingBigramDelta.forEach { (k, v) -> bigramSnap[k] = HashMap(v) }
        pendingLearnedDelta.clear()
        pendingBigramDelta.clear()
        pendingCommitCount.set(0)

        loaderExecutor.execute {
            if (wordSnap.isNotEmpty()) {
                val merged = prefs.getLearnedWordWeights().toMutableMap()
                wordSnap.forEach { (w, delta) -> merged[w] = (merged[w] ?: 0) + delta }
                prefs.saveLearnedWordWeights(merged)
            }
            if (bigramSnap.isNotEmpty()) {
                val mergedBigrams = prefs.getLearnedBigrams().mapValues { it.value.toMutableMap() }.toMutableMap()
                bigramSnap.forEach { (prev, nexts) ->
                    val dest = mergedBigrams.getOrPut(prev) { LinkedHashMap() }
                    nexts.forEach { (n, d) -> dest[n] = (dest[n] ?: 0) + d }
                }
                prefs.saveLearnedBigrams(mergedBigrams)
            }
        }
    }

    fun stripAccents(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return normalized.replace(combiningMarksRegex, "")
            .replace('đ', 'd')
            .replace('Đ', 'D')
            .lowercase()
    }

    /** Removes only Vietnamese tone marks (sắc/huyền/hỏi/ngã/nặng) while preserving â, ă, ê, ô, ơ, ư, đ. */
    fun stripToneKeepVowelShape(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input.lowercase()) {
            val base = VietnameseInputEngine.getBaseVowel(ch)
            sb.append(base ?: ch)
        }
        return sb.toString()
    }

    private class LearnedEntry(val word: String, val lower: String, val plain: String, val count: Int)

    // Accent stripping 500 learned words on every key press was the slowest part of typing; do it once per change.
    @Volatile
    private var learnedCacheKey: Map<String, Int>? = null
    @Volatile
    private var learnedCache: List<LearnedEntry> = emptyList()

    private fun learnedEntries(stored: Map<String, Int>): List<LearnedEntry> {
        if (learnedCacheKey === stored) return learnedCache
        val built = stored.entries
            .filter { isLearnableWord(it.key) }
            .map { LearnedEntry(it.key, it.key.lowercase(), stripAccents(it.key), it.value) }
        learnedCache = built
        learnedCacheKey = stored
        return built
    }

    fun suggestCandidates(
        composing: String,
        storedLearnedWeights: Map<String, Int> = emptyMap(),
        limit: Int = 5,
        dualLanguage: Boolean = true,
        englishOnly: Boolean = false,
        previousWord: String = "",
        twoWordsAgo: String = "",
        storedBigrams: Map<String, Map<String, Int>> = emptyMap(),
        newStyleTone: Boolean = true
    ): List<String> {
        if (composing.isEmpty()) return emptyList()
        val lower = composing.lowercase()
        val plain = stripAccents(composing)
        if (plain.isEmpty()) return emptyList()
        val hasExplicitDiacritic = lower != plain
        val basePrefix = if (hasExplicitDiacritic) stripToneKeepVowelShape(lower) else plain
        val ranked = LinkedHashSet<String>()

        // Same accents typed so far -> must be respected; nothing typed -> any accents may complete the word.
        fun matchesTyped(candLower: String, candPlain: String): Boolean =
            if (hasExplicitDiacritic) {
                candLower.startsWith(lower) || stripToneKeepVowelShape(candLower).startsWith(basePrefix)
            } else {
                candPlain.startsWith(plain)
            }

        // 1. Words that usually follow the previous one
        val prevLower = previousWord.trim().lowercase()
        if (prevLower.isNotEmpty()) {
            val contextCandidates = LinkedHashSet<String>()
            val twoLower = twoWordsAgo.trim().lowercase()
            if (twoLower.isNotEmpty()) {
                trigrams["$twoLower $prevLower"]?.forEach { contextCandidates.add(it) }
            }
            storedBigrams[prevLower]?.entries
                ?.sortedByDescending { it.value }
                ?.take(4)
                ?.forEach { contextCandidates.add(it.key) }
            // The language model knows which word fits here: "các ban" -> bạn, "đặt ban" -> bàn
            modelNext(prevLower, twoLower, 3) { w ->
                matchesTyped(w, stripAccents(w)) && (plain.length > 1 || w.length <= 5)
            }.forEach { contextCandidates.add(it) }
            bigrams[prevLower]?.forEach { contextCandidates.add(it) }
            for (ctxWord in contextCandidates) {
                if (matchesTyped(ctxWord.lowercase(), stripAccents(ctxWord))) {
                    ranked.add(ctxWord)
                    if (ranked.size >= 2) break
                }
            }
        }

        // 2. The user's own words, weighted by how often they were typed
        val personal = ArrayList<Pair<String, Float>>()
        fun considerLearned(word: String, wordLower: String, wordPlain: String, count: Int) {
            if (!matchesTyped(wordLower, wordPlain)) return
            val known = wordFrequency(word)
            // One accidental use of a rare spelling must not outrank everyday words
            if (count < 2 && known in 0.01f..3.5f) return
            val score = kotlin.math.ln(count.toFloat() + 1f) + known * 0.5f + if (wordPlain == plain) 3f else 0f
            personal.add(word to score)
        }
        learnedEntries(storedLearnedWeights).forEach {
            considerLearned(it.word, it.lower, it.plain, it.count + (pendingLearnedDelta[it.word] ?: 0))
        }
        pendingLearnedDelta.forEach { (w, c) ->
            if (!storedLearnedWeights.containsKey(w) && isLearnableWord(w)) {
                considerLearned(w, w.lowercase(), stripAccents(w), c)
            }
        }
        val userTypedUpper = composing.first().isUpperCase()
        personal.sortByDescending { it.second }
        personal.take(2).forEach { (word, _) ->
            // "Người" was learned at a sentence start: offer it in lower case unless it is a real name
            val sentenceCase = word.first().isUpperCase() && word.drop(1).all { it.isLowerCase() }
            ranked.add(if (!userTypedUpper && sentenceCase && wordFrequency(word) > 0f) word.lowercase() else word)
        }

        // 3. Live date / time triggers (homnay -> 28/12/2026, baygio -> 22:06)
        smartDateTimeSuggestions(composing).forEach { ranked.add(it) }

        if (!englishOnly) {
            // 4. Curated shorthands (ko -> không, dc -> được)
            priorityCorrections[lower]?.forEach { ranked.add(it) }
            synchronized(this) {
                if (hasExplicitDiacritic) {
                    // 5a. Accents already typed: complete them, most frequent word first
                    topByPrefix(viPrefixIndex, plain, limit) { matchesTyped(it, plain) }.forEach { ranked.add(it) }
                } else {
                    // 5b. No accents yet: the likeliest accents for exactly these letters, then longer words
                    exactPlainMap[plain]?.take(3)?.forEach { ranked.add(it) }
                    topByPrefix(viPrefixIndex, plain, limit).forEach { ranked.add(it) }
                }
            }
        }

        // 6. English alongside Vietnamese
        if ((dualLanguage || englishOnly) && plain.length >= 2 && !hasExplicitDiacritic) {
            synchronized(this) {
                if (plain in englishWordSet) ranked.add(plain)
                if (ranked.size < limit) {
                    topByPrefix(enPrefixIndex, plain, limit).forEach { ranked.add(it) }
                }
            }
        }

        // 7. Typo repair when nothing convincing was found (khonh -> không)
        if (ranked.size < 2 && plain.length in 3..12) {
            findFuzzyCorrections(plain, ranked, limit, includeEnglish = dualLanguage || englishOnly, includeVietnamese = !englishOnly)
        }

        val allCaps = composing.length > 1 && composing.all { !it.isLetter() || it.isUpperCase() }
        val out = LinkedHashSet<String>()
        for (word in ranked) {
            val styled = VietnameseInputEngine.applyToneStyle(word, newStyleTone)
            out.add(
                when {
                    allCaps -> styled.uppercase()
                    userTypedUpper -> styled.replaceFirstChar { it.uppercase() }
                    else -> styled
                }
            )
            if (out.size >= limit) break
        }
        return out.toList()
    }

    private fun modelNext(
        previous: String, beforeThat: String, limit: Int, accept: (String) -> Boolean = { true }
    ): List<String> {
        val lm = VietnameseLanguageModel.shared ?: return emptyList()
        // "chúc ngủ ngon" can be committed as one phrase: the model wants single syllables
        val words = (beforeThat.trim().split(' ') + previous.trim().split(' ')).filter { it.isNotEmpty() }
        val v = lm.id(words.lastOrNull() ?: return emptyList())
        if (v == 0) return emptyList()
        val u = if (words.size > 1) lm.id(words[words.size - 2]) else 1
        return lm.next(u, v, limit, accept).map { if (it.properName) it.word.replaceFirstChar { c -> c.uppercase() } else it.word }
    }

    /** One wrong, swapped, extra or missing letter. Results are added most frequent first. */
    private fun findFuzzyCorrections(
        plain: String,
        out: MutableSet<String>,
        limit: Int,
        includeEnglish: Boolean = true,
        includeVietnamese: Boolean = true
    ) {
        val scored = HashMap<String, Float>()
        fun offer(key: String, penalty: Float) {
            if (includeVietnamese) {
                val vi = priorityCorrections[key]?.firstOrNull() ?: exactPlainMap[key]?.firstOrNull()
                if (vi != null) {
                    val sc = (viFrequencyMap[vi.lowercase()] ?: DEFAULT_FREQUENCY) - penalty
                    if (sc > (scored[vi] ?: -99f)) scored[vi] = sc
                }
            }
            if (includeEnglish && key in englishWordSet) {
                val sc = (enFrequencyMap[key] ?: DEFAULT_FREQUENCY) - penalty - if (includeVietnamese) 1.5f else 0f
                if (sc > (scored[key] ?: -99f)) scored[key] = sc
            }
        }
        synchronized(this) {
            val chars = plain.toCharArray()
            for (i in chars.indices) {
                val orig = chars[i]
                for (nb in qwertyNeighbors[orig] ?: continue) {
                    chars[i] = nb
                    offer(String(chars), if (i == 0) 0.6f else 0f)
                }
                chars[i] = orig
            }
            for (i in 0 until chars.size - 1) {
                if (chars[i] == chars[i + 1]) continue
                val swapped = plain.toCharArray()
                swapped[i] = plain[i + 1]
                swapped[i + 1] = plain[i]
                offer(String(swapped), 0.2f)
            }
            if (plain.length >= 4) {
                for (i in plain.indices) offer(plain.removeRange(i, i + 1), 0.4f)
            }
            for (i in 1..plain.length) {
                for (c in 'a'..'z') offer(plain.substring(0, i) + c + plain.substring(i), 1f)
            }
        }
        scored.entries.sortedByDescending { it.value }.forEach {
            if (out.size >= limit) return
            out.add(it.key)
        }
    }

    fun predictNextWords(
        lastCommittedWord: String,
        storedBigrams: Map<String, Map<String, Int>> = emptyMap(),
        secondLastWord: String = ""
    ): List<String> {
        val key = lastCommittedWord.trim().lowercase()
        if (key.isEmpty()) return VietnameseLanguageModel.shared?.next(0, 1, 4)?.map { it.word } ?: listOf("và", "là", "của")

        val results = LinkedHashSet<String>()

        val prev2 = secondLastWord.trim().lowercase()
        if (prev2.isNotEmpty()) {
            trigrams["$prev2 $key"]?.forEach { results.add(it) }
        }

        // 1. User's personal learned bigrams (RAM + stored)
        val mergedPersonal = LinkedHashMap<String, Int>()
        storedBigrams[key]?.forEach { (w, c) -> mergedPersonal[w] = c }
        pendingBigramDelta[key]?.forEach { (w, c) -> mergedPersonal[w] = (mergedPersonal[w] ?: 0) + c }
        mergedPersonal.entries
            .sortedByDescending { it.value }
            .take(2)
            .forEach { results.add(it.key) }

        // 2. What usually follows these two words in Vietnamese, then the curated pairs
        modelNext(key, prev2, 4).forEach { results.add(it) }
        bigrams[key]?.forEach { results.add(it) }

        // 3. Contextual emoji in 3rd slot if expressive word
        val emoji = contextualEmojis[key]
        if (emoji != null && results.size >= 2) {
            val list = results.take(2).toMutableList()
            list.add(emoji)
            return list
        }

        // 4. Fallback high-frequency connectors
        for (fb in listOf("và", "là", "của", "không", "nhé")) {
            if (results.size >= 3) break
            if (!fb.equals(key, true)) results.add(fb)
        }
        return results.take(3)
    }
}
