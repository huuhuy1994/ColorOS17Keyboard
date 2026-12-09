# ColorOS 17 · Liquid Glass Keyboard v11.0 (Android 17 / API 37)

Bản nâng cấp kiến trúc toàn diện v11.0 cho bàn phím **ColorOS 17 · Liquid Glass**, tối ưu hóa cho **Android 17 (API 37)** với giao diện kính lỏng 120Hz, bộ gõ tiếng Việt thông minh và đầy đủ tiện ích soạn thảo chuyên nghiệp.

## Điểm nâng cấp chính v11.0
- **Giao diện Liquid Glass 120Hz (`LiquidGlassKeyboardView`)**: Vẽ trực tiếp trên Canvas tăng tốc phần cứng, có quầng phản quang theo điểm chạm (Specular Press Glow), hiệu ứng nảy lò xo 75ms, đồng bộ màu hình nền **Dynamic Color (Monet)**, làm mờ cửa sổ thật (`setBackgroundBlurRadius`) và sửa triệt để lỗi phím trắng ở Dark Glass.
- **Bộ gõ Tiếng Việt nâng cao (`VietnameseInputEngine`)**: Telex / Telex mở rộng / VNI, bỏ dấu tự do cuối từ, xử lý chuẩn `gi-`/`qu-`/`uơ→ươ`, tùy chọn bỏ dấu mới/cũ, hoàn tác dấu gõ đúp, **Tự nhả từ Tiếng Anh khi gõ Telex (Auto-Restore English)** và **Dynamic Hitbox** chống gõ trượt.
- **Từ điển 6.500+ âm tiết & Học từ không giật (`DictionaryManager`)**: Cấu trúc Trie + gõ tắt không dấu (`ko`, `dc`, `mn`, `hnay`), gom lô ghi từ đã học trong RAM để triệt tiêu độ trễ I/O.
- **Tiện ích thực chiến**:
  - **Bàn phím số 3×4 (Numpad)** tự động bật cho ô nhập số/SĐT/PIN.
  - **Panel Emoji & Kaomoji dạng lưới** 6 tab đè tại chỗ không giật chiều cao ứng dụng.
  - **Bảng điều hướng chỉnh sửa văn bản** (mũi tên 4 chiều, chế độ Chọn, Đầu/Cuối dòng, Cắt/Chép/Dán/Xóa từ).
  - **Bộ nhớ tạm (Clipboard)** hỗ trợ ghim, nhận diện & dán 1 chạm **mã OTP**.
  - **Đa chế độ bố cục**: Toàn màn hình, 1 tay trái/phải, **Tách đôi (Split)** và **Bàn phím nổi (Floating)** kéo thả tự do.
  - **Chế độ Ẩn danh (Incognito)** tự động theo trình duyệt & bật nhanh trên thanh công cụ.
  - **Âm thanh kính chạm (Soft Glass Sound)** tổng hợp PCM độ trễ thấp + Haptics phân tầng.
  - **Nhập giọng nói (Voice IME)** & **Sao lưu / Khôi phục cấu hình JSON**.

## Build APK
Dự án sử dụng **AGP 9.1.1**, **Gradle 9.3.1**, **JDK 21**, **compileSdk / targetSdk = 37 (Android 17)** và đi kèm workflow GitHub Actions tại `.github/workflows/build-apk.yml`.
