# Ví Thẻ: quản lý thẻ tín dụng cá nhân (Android)

App chạy hoàn toàn trên điện thoại, không gửi dữ liệu đi đâu.

## Tính năng (phiên bản 0.1)

- **Tổng quan**: tổng dư nợ, % hạn mức đã dùng, danh sách thẻ, thẻ sắp đến hạn hiện lên đầu
- **Chi tiết thẻ**: số tiền sao kê cần trả, hạn thanh toán, chi tiêu kỳ hiện tại, hạn mức còn lại
- **Giao dịch**: thêm, sửa, xoá chi tiêu / hoàn tiền / thanh toán thẻ
- **Tự đọc thông báo** từ app MB Bank, Techcombank, UOB, VPBank, HSBC
- **Nhắc thanh toán** mỗi sáng: còn 7, 3, 1 ngày, đúng hạn và khi quá hạn
- **Nhật ký thông báo** và ô **thử bộ đọc** trong tab Cài đặt

## Cách tính kỳ sao kê

- Giao dịch đến hết **ngày sao kê** thuộc kỳ đó, từ ngày hôm sau thuộc kỳ mới.
- **Hạn thanh toán** = ngày sao kê + số ngày đến hạn (khai báo khi thêm thẻ).
- **Cần trả** = dư nợ hiện tại trừ chi tiêu của kỳ đang chạy.
- Khi thêm thẻ lần đầu, nhập số tiền sao kê gần nhất còn phải trả vào ô "Sao kê gần nhất còn phải trả".

## Cài lên điện thoại (lần đầu)

1. Cài **Android Studio** từ https://developer.android.com/studio (cứ bấm Next ở các bước).
2. Mở Android Studio, chọn **Open** rồi chọn thư mục `ViThe`. Đợi thanh tiến trình ở dưới chạy xong (lần đầu khoảng 5–15 phút).
3. Trên điện thoại: vào **Cài đặt > Giới thiệu điện thoại**, bấm 7 lần vào **Số hiệu bản tạo (Build number)** để mở *Tuỳ chọn nhà phát triển*. Sau đó bật **Gỡ lỗi USB (USB debugging)**.
4. Cắm cáp vào máy tính, đồng ý "Cho phép gỡ lỗi USB" trên điện thoại.
5. Trong Android Studio, chọn tên điện thoại ở thanh trên cùng rồi bấm nút ▶ **Run**.

## Bật đọc thông báo ngân hàng

1. Mở app, vào tab **Cài đặt** và bấm **Bật quyền đọc thông báo**, bật cho "Ví Thẻ".
2. Nếu Android báo **Restricted setting**: quay lại app, bấm **Mở thông tin ứng dụng**, bấm menu ⋮ và chọn **Allow restricted settings**, rồi làm lại bước 1.
3. Trong app ngân hàng, bật thông báo biến động số dư / giao dịch thẻ.

## Khi bộ đọc đọc sai

Vào **Cài đặt > Nhật ký thông báo**, nhấn giữ để sao chép nội dung thông báo bị đọc sai và gửi lại để cập nhật bộ đọc.
Bạn có thể dán nội dung vào ô **Thử bộ đọc** để xem ngay app hiểu thông báo thế nào.

## Cấu trúc code

```
app/src/main/java/vn/vithe/
├── data/        Database: thẻ, giao dịch, nhật ký thông báo, ngân hàng
├── domain/      Billing.kt: tính kỳ sao kê, hạn thanh toán
├── parser/      NotificationParser.kt: đọc số tiền / 4 số cuối / nơi giao dịch
├── notify/      BankNotificationListener.kt: nhận thông báo từ app ngân hàng
├── reminder/    Reminders.kt: nhắc thanh toán hằng ngày
└── ui/          Các màn hình
```

## Tiếp tục với Claude trên máy khác

Trạng thái hiện tại (28/10/2026): code v0.1 đã viết xong nhưng **chưa build lần nào**.
Khi mở lại, hãy bảo Claude:

1. Cài JDK 17 + Android SDK (hoặc Android Studio), chạy `gradle wrapper` để tạo `gradlew`
   (project chưa có file `gradlew` / `gradle-wrapper.jar`), rồi build `assembleDebug` và sửa lỗi nếu có.
2. Chạy `testDebugUnitTest` (bài kiểm tra bộ đọc và tính kỳ sao kê).
3. Cập nhật `NotificationParser.kt` và bài kiểm tra theo mẫu thông báo thật của
   MB Bank, Techcombank, UOB, VPBank, HSBC (lấy từ tab Cài đặt > Nhật ký thông báo).
4. Sửa tên gói app ngân hàng trong `data/Bank.kt` theo tên gói thật hiện trong nhật ký.

## Kế hoạch tiếp theo

- Mẫu thông báo thật của 5 ngân hàng để bộ đọc chính xác hơn
- Khoá app bằng vân tay / khuôn mặt, mã hoá database
- Danh mục chi tiêu và biểu đồ
- Theo dõi trả góp 0%, điều kiện miễn phí thường niên
- Đọc SMS, nhập sao kê PDF từ email
- Sao lưu / khôi phục dữ liệu
