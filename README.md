# ColorOS 17 · Liquid Glass Keyboard v14.0 Complete (Android 17 / API 37)

Bản hoàn thiện toàn diện **v14.0** cho bàn phím **ColorOS 17 · Frosted Liquid Glass**, tích hợp trọn vẹn bộ tính năng AI tại chỗ, Dịch nhanh, T9, Thống kê gõ phím và **Cập nhật ứng dụng trực tiếp không cần gỡ bản cũ**.

## Điểm mới nổi bật trong v14.0
- **Cập nhật ứng dụng không cần gỡ bản cũ (`InAppUpdateManager` + Permanent Signing Keystore):**
  - Tích hợp khóa ký cố định `app/coloros17-signing.jks` (RSA-2048, hiệu lực 25 năm) ngay trong Gradle cho cả Debug & Release, kết hợp `versionCode` tự động tăng theo số build CI (`14000 + run_number`) và kho cấu hình cố định `coloros17_ime_prefs_stable` (tự động di chuyển dữ liệu từ bản cũ).
  - Hỗ trợ **cập nhật 1 chạm trực tiếp từ GitHub Releases** hoặc **chọn file `.apk` tải về để cài đè giữ nguyên 100% cài đặt, từ đã học, gõ tắt, mẫu câu và ảnh nền**.
- **Dịch nhanh trực tiếp trên thanh công cụ (`InlineTranslateEngine`):** Dịch tức thì `Việt ↔ Anh / Trung / Nhật / Hàn / Pháp` ngay trên khung bàn phím (có từ điển cụm từ ngoại tuyến dự phòng) và thay thế 1 chạm.
- **Trợ lý AI chỉnh văn phong & ngữ pháp tại chỗ (`SmartRewriteEngine`):** 4 phong cách (`Sửa lỗi`, `Lịch sự`, `Gọn gàng`, `Thân thiện`) chạy tức thì 100% ngoại tuyến + tùy chọn nhập Gemini API Key để nâng cấp lên AI đám mây.
- **Bố cục T9 Tiếng Việt gọn 1 tay (`T9InputEngine`) & 4 kiểu Font mặt phím:** Chuyển nhanh giữa Toàn màn hình / 1 tay / Tách đôi / Nổi / **T9 3×4 dự đoán tiếng Việt**; chọn 4 kiểu font chữ mặt phím (`ColorOS Sans`, `Mảnh mượt`, `Nét đậm`, `Monospace`).
- **Thống kê tốc độ gõ (`TypingStatsTracker`) & Cử chỉ vuốt lên gõ ký tự phụ:** Theo dõi WPM trung bình, WPM cao nhất, tổng từ & gõ lướt (tự tắt ở Ẩn danh); vuốt thẳng lên trên bất kỳ phím nào để gõ tức thì ký tự phụ (`q↑→@`, `d↑→đ`, `e↑→ê`, `f↑→-`...).
