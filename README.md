# ColorOS 17 · Liquid Glass Keyboard v18.0

Bàn phím Android gõ tiếng Việt (Telex, VNI, T9), chạy ngoại tuyến, giao diện kính mờ. Android 8 trở lên, biên dịch cho Android 17 (API 37).

## Có gì mới trong v18.0

### Bàn phím kính và AI theo ngữ cảnh
- Bàn phím là hai khối kính bẻ cong nền; chọn Liền khối, Phím rời hoặc Viền mảnh.
- Gõ không dấu cả câu, chạm gợi ý ✦ để thêm dấu theo ngữ cảnh ngay trong máy, không cần mạng.
- AI viết lại câu đưa ra 3 phương án. Có khóa Gemini riêng thì dùng thêm Gemini; nội dung vừa chép chỉ gửi đi khi bạn cho phép.

### Sửa lỗi khi xoay ngang màn hình
- Bàn phím không còn che hết ô nhập: tối đa 55% chiều cao màn hình (trước đây khoảng 85%). Chỉnh được từ 40% đến 65%.
- Chữ của ứng dụng phía sau không còn lẫn vào phím. Khi máy không làm mờ được nền, nền bàn phím tự chuyển sang đặc.
- Hàng số được ẩn khi xoay ngang, giữ phím Q đến P để ra 1 đến 0. Kiểu VNI luôn có hàng số.
- Có thể tách đôi bàn phím khi xoay ngang.

### Sửa lỗi gõ
- `chuaw`, `nuawx`, `muaw`, `luuw` ra đúng `chưa`, `nữa`, `mưa`, `lưu`. `dduwocj` ra `được`.
- Chạm mép phím cách khi đang gõ không còn ra dấu phẩy hoặc dấu chấm.
- Gõ nhanh chồng ngón không còn đảo chữ và dấu cách.
- Phím không còn bị kẹt ở trạng thái co nhỏ.
- Enter xuống dòng đúng trong ô nhiều dòng, không tự gửi tin.
- Từ tiếng Anh gõ trong chế độ Telex được giữ nguyên nhiều hơn (`area`, `room`, `test`, `using`).

### Tính năng mới
- Từ điển có tần suất: 7.700 âm tiết Việt, 12.500 từ Anh. Gợi ý, gõ lướt và sửa lỗi ưu tiên từ hay dùng.
- Gõ lướt nhận dạng theo hình đường vuốt.
- Hơn 1.900 emoji, tìm bằng tiếng Việt có dấu hoặc không dấu.
- Thanh công cụ và thanh gợi ý chung một hàng, chiều cao cố định, nội dung phía trên không bị nhảy.
- Chạm nút ngôn ngữ để đổi Việt/Anh, giữ để đổi Telex/VNI. Giữ phím cách để chọn bàn phím khác.
- Vuốt trái phím xoá để xoá từng từ, bấm một lần để lấy lại tất cả. Có Hoàn tác và Làm lại trong bảng điều hướng.
- Phím riêng cho ô email, địa chỉ web, số điện thoại, ngày giờ.

## Build, phát hành và tự cập nhật

Ứng dụng tự cập nhật, không cần tải và cài lại:

1. Mỗi thay đổi mã trên `main` được GitHub Actions kiểm thử, ký và đăng thành một bản phát hành mới, kèm `update.json` (mã phiên bản, dung lượng, SHA-256). Chỉ sửa tệp `.md` thì không phát hành.
2. Ứng dụng đọc `update.json` khoảng 6 giờ một lần, tự tải bản mới, đối chiếu SHA-256 và chữ ký rồi cài khi bạn không dùng tới. Dữ liệu giữ nguyên.
3. Điều kiện: đã bật “Cho phép cài ứng dụng từ nguồn này” cho ứng dụng (hỏi một lần khi mở), và mọi bản đều ký cùng một khóa.

Muốn tắt hoặc cập nhật ngay: ô “Tự cập nhật” trong phần cài đặt của ứng dụng. Mã nằm ở `AutoUpdate.java`, kịch bản phát hành ở `tools/phat-hanh.sh`.

## Kiểm thử
`./gradlew testDebugUnitTest`

## Nguồn dữ liệu
Xem `app/src/main/assets/NOTICE.txt`.
