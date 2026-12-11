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

## Trả góp

- Mở một khoản chi → "Chuyển trả góp": số kỳ, cách thu phí (thu một lần ở kỳ đầu, kiểu Techcombank: %/tháng × số kỳ × số tiền; hoặc chia đều mỗi kỳ), phí (nhập tiền hoặc %/tháng), sao kê có kỳ góp đầu. Kế hoạch lưu dạng JSON ở cột `installment` của giao dịch (database v12).
- Dư nợ: gốc chưa đến kỳ vẫn chiếm hạn mức; phí cộng vào dư nợ khi lên sao kê. Số phải trả mỗi kỳ chỉ gồm phần góp đã lên sao kê. Kỳ cuối gánh phần lẻ.
- Tất toán trước hạn: gốc còn lại dồn vào sao kê kế tiếp kèm phí tất toán, phí các kỳ sau không thu.
- Ưu đãi: mặc định giao dịch trả góp không được hoàn nhưng vẫn tính vào chi tiêu miễn phí thường niên; đổi trong phần sửa ưu đãi của thẻ.

## Sao lưu tự động, nhập sao kê và hoá đơn

- Sao lưu tự động (Cài đặt → Sao lưu dữ liệu): chọn một file trên Google Drive qua trình chọn file của Android (không cần đăng nhập Google trong app), chọn tần suất Ngày / Tuần / Tháng. WorkManager ghi đè file đó; mật khẩu được mã hoá bằng khoá Android Keystore. Lỗi thì báo bằng thông báo, lỗi tạm thử lại tối đa 3 lần.
- Nhập sao kê / hoá đơn (Giao dịch → Nhập sao kê / hoá đơn): đọc chữ trên máy bằng ML Kit (không gửi dữ liệu đi). PDF render từng trang (Android 15+ mở được PDF có mật khẩu); các mảnh chữ cùng hàng được ghép lại vì ML Kit đọc bảng theo cột. Dòng có ngày ở đầu và số tiền là một giao dịch; dòng tổng / số dư bị bỏ. Dòng khớp giao dịch đã có (cùng thẻ, cùng số tiền, lệch ≤ 3 ngày) được đánh dấu "Đã có" và không chọn sẵn.
- Hoá đơn: đọc tổng tiền (dòng "Tổng cộng / Thanh toán…"), ngày, nơi bán. Nếu khớp giao dịch đã ghi từ thông báo thì gắn hoá đơn vào đó (ghi chú "Hoá đơn: …"), không thì thêm giao dịch mới.

## Kế hoạch tháng và nhắc sau khi quẹt

- Nhắc sau khi quẹt: thông báo giao dịch ghi thêm "Lần sau quẹt thẻ X được thêm ≈ Y" khi thẻ khác lợi hơn ít nhất 2.000₫ và 0,3% số tiền. Không nhắc khi thẻ vừa quẹt đang gom chi tiêu để miễn phí thường niên. Tắt trong Cài đặt.
- Kế hoạch tháng (Tổng quan → Kế hoạch tháng): lấy chi tiêu trung bình 30 ngày theo danh mục (tối đa 90 ngày gần nhất), chia mỗi danh mục thành 4 phần và giao lần lượt cho thẻ lợi nhất lúc đó (có tính trần, mốc, miễn phí thường niên), nên khi thẻ đầu chạm trần phần còn lại chuyển sang thẻ kế tiếp. Kèm mục tiêu từng thẻ: chi tối thiểu, mốc thưởng, phần còn tới trần, miễn phí thường niên (cần bao nhiêu mỗi tháng).

## Sổ nợ (người dùng chung thẻ)

- Ghi nợ một khoản chi: nút "Ghi nợ Vợ" trên thông báo giao dịch, công tắc trong màn sửa giao dịch (sửa được số tiền nếu chỉ chịu một phần), hoặc nhấn giữ trong tab Giao dịch để chọn nhiều khoản cũ. Khoản từ trước khi dùng app: Sổ nợ → "Thêm nợ cũ".
- Trả nợ: khi có tiền vào thẻ, app hỏi trong thông báo. Khớp đúng số tiền một khoản nợ thì có nút "Vợ trả khoản này". Thanh toán thẻ khác số tiền trong lúc còn nợ (trong 14 ngày) thì bấm để tự chọn các khoản cấn trừ; chọn theo thứ tự, khoản cuối có thể trừ một phần, phần dư ghi là trả trước. Trả bằng tiền mặt: Sổ nợ → "Ghi nhận Vợ trả".
- Trả nợ tách hẳn khỏi hoàn hàng: hoàn hàng làm giảm đơn gốc (và khoản nợ của đơn đó tự giảm theo), trả nợ chỉ cấn trong sổ nợ. Sổ nợ không ảnh hưởng dư nợ thẻ, chi tiêu hay tiền hoàn.
- Bảng kê: nút chép trên màn Sổ nợ để dán vào Zalo. Tên người và việc hỏi ghi nợ chỉnh trong Cài đặt → Sổ nợ.
- Dữ liệu: bảng debt_entries (CHARGE / PAYMENT, gắn txId nếu có) và debt_allocations (lần trả nào cấn bao nhiêu vào khoản nào), database v10, có trong file sao lưu.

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

Trạng thái hiện tại (29/10/2026): đã có `gradlew`, `assembleDebug` build thành công
(`app/build/outputs/apk/debug/app-debug.apk`), `testDebugUnitTest` qua 7/7 bài.
Trên MacBook đã cài: JDK 17 (`brew openjdk@17`), Android SDK tại `/opt/homebrew/share/android-commandlinetools`
(ghi trong `local.properties`). Build từ terminal:

```
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
./gradlew assembleDebug testDebugUnitTest
```

Bộ đọc đã theo mẫu thật (30/10/2026, ảnh trong thư mục `Transaction`), kiểm tra ở `RealBankSamplesTest.kt`:
MB (JCB, Visa), Techcombank, HSBC qua thông báo app; UOB qua thông báo email (Outlook, Gmail, Samsung Email)
từ `unialerts@uobgroup.com`. Email "bill payment" của UOB bị bỏ qua vì trùng với "Payment Received Alert".

Giao diện 4 tab (30/10/2026): Tổng quan (dashboard), Thẻ, Giao dịch (lọc + tìm), Cài đặt.
Database lên phiên bản 2 (`MIGRATION_1_2` trong `AppDatabase.kt`): thêm tổ chức thẻ, kiểu / ảnh thẻ,
ngày hết hạn, phí thường niên. Logic dashboard và bộ lọc ở `domain/Insights.kt`, `domain/TxFilter.kt`.

Mẫu thông báo tự tạo (30/10/2026): Cài đặt › Nâng cao › Mẫu thông báo tự tạo. Người dùng dán một thông báo /
email thật, đánh dấu số tiền, 4 số cuối, nơi giao dịch; `parser/CustomRules.kt` dựng khuôn so khớp từ mẫu và được thử
trước bộ đọc có sẵn. Database phiên bản 3 (bảng `custom_rules`, `MIGRATION_2_3`). Kiểm tra ở `CustomRulesTest.kt`.

Sao lưu và khoá app (30/10/2026), trong tab Cài đặt:
- Sao lưu ra file `.vithe` (thẻ, ảnh thẻ, giao dịch, mẫu tự tạo, tuỳ chọn), mã hoá AES-256-GCM bằng mật khẩu
  (`backup/BackupCodec.kt`, kiểm tra ở `BackupCodecTest.kt`). Khôi phục thay toàn bộ dữ liệu. Tổng quan nhắc khi
  chưa sao lưu hoặc quá 30 ngày.
- Khoá app bằng vân tay / khuôn mặt / mã khoá màn hình (`ui/AppLock.kt`), khoá lại ngay / sau 1 / 5 phút.

Danh mục chi tiêu và ưu đãi thẻ (30/10/2026), database phiên bản 4:
- 13 danh mục, tự gán theo nơi giao dịch (`domain/Category.kt`), người dùng sửa thì app nhớ theo nơi giao dịch
  (bảng `merchant_categories`). Lọc theo danh mục, khối "Chi tiêu theo danh mục" ở Tổng quan.
- Chính sách ưu đãi của từng thẻ (JSON trong cột `cards.rewardPolicy`, `domain/Rewards.kt`): hoàn tiền hoặc dặm,
  tỷ lệ theo danh mục, bậc theo tổng chi, trần, chi tối thiểu, loại trừ, kỳ tính, điều kiện miễn phí thường niên.
- Trang chi tiết thẻ hiện ưu đãi dự kiến; Tổng quan có "Nên quẹt thẻ nào" theo ưu đãi nhận thêm + ô hỏi nhanh
  ("2tr ăn uống"). Kiểm tra ở `CategoryTest.kt`, `RewardsTest.kt`.

Quyền lợi thẻ mở rộng (31/10/2026), database phiên bản 5:
- Thưởng tiền cố định theo khoảng chi tiêu (`SpendMilestone` trong `domain/Rewards.kt`), có kỳ tính và ngày chiến dịch.
- Phòng chờ sân bay (`domain/Lounge.kt`, bảng `lounge_visits`): lượt có sẵn quốc nội / quốc tế / dùng chung,
  giới hạn quý, quy đổi nội sang quốc tế, thêm lượt theo chi tiêu, hạn lượt thưởng. Người dùng tự ghi lượt đã dùng.
- Kỳ tính theo quý, ghi chú quyền lợi khác. Kiểm tra ở `LoungeAndMilestoneTest.kt`.

Trần theo năm, đối tác, nước ngoài (31/10/2026), database phiên bản 6: `yearCap`, `PartnerReward` (nhận theo từ khoá nơi
giao dịch), `overseasRate` / phí đổi tiền. Giao dịch nước ngoài do người dùng tự đánh dấu (`transactions.overseas`).

Giao diện Z Fold (31/10/2026), `ui/Adaptive.kt`: từ 700dp dùng thanh điều hướng dọc, tab Thẻ và Giao dịch 2 khung,
Tổng quan 2 cột (từ 1000dp 3 cột), form thẻ có hình cố định bên trái. Dưới 700dp giữ bố cục điện thoại.

Tổng quan thiết kế lại (31/10/2026): khối chính kiểu ví điện tử (số dư nợ, dải thẻ) cạnh "Nên quẹt thẻ nào", phía dưới
là nhóm "Sắp tới" và "Tháng này". Màn hình rộng xếp theo hàng các khối cao bằng nhau (`EvenRow`), không dùng lưới so le.
Không đặt `BoxWithConstraints` / `LazyRow` trong `EvenRow`: hai thứ này không hỗ trợ đo intrinsic và sẽ crash.

Báo cáo giai đoạn 1 (31/10/2026): Tổng quan có 4 mục Hôm nay, Chi tiêu, Thẻ, Hiệu quả .
Logic ở `domain/Reports.kt`, biểu đồ ở `ui/Charts.kt`, màn hình ở `ui/ReportScreens.kt`. Báo cáo theo lịch dương; kỳ đang
chạy chỉ so với cùng số ngày của kỳ trước. 

Mục Hiệu quả (31/10/2026), `domain/Efficiency.kt`: tiền bỏ lỡ (mô phỏng từng giao dịch theo thời gian, tính trần dần), giá trị
ròng và tỷ lệ hoàn thực tế từng thẻ, tiến độ quyền lợi, kỷ luật thanh toán. Tổng quan vuốt ngang giữa các mục (`HorizontalPager`).

Khoản định kỳ, dự báo, gợi ý (31/10/2026), `domain/Advisor.kt`: tự nhận khoản lặp hằng tháng / hằng năm, dự báo cuối kỳ theo tốc độ
chi thường ngày, khối "Gợi ý cho bạn" ở mục Hôm nay. Nhập sao kê PDF chưa làm, cần mẫu thật của từng ngân hàng.

Chuông thông báo và bảng thẻ theo danh mục (02/11/2026), database phiên bản 7: bảng `app_notifications` lưu 90 ngày, chia Nhắc lịch /
Biến động (`ui/NotificationScreens.kt`), không đưa vào file sao lưu. "Nên quẹt thẻ nào" khi ô trống hiện `Rewards.bestByCategory`.

Danh mục Dịch vụ số (04/11/2026): gói đăng ký và dịch vụ trả online (Netflix, Spotify, Google, Apple/iCloud, ChatGPT, Microsoft...)
tách khỏi Giải trí (`Category.DIGITAL`). Nhóm ưu đãi đã chọn đủ mọi danh mục cũ tự gồm Dịch vụ số khi đọc chính sách
(`RewardPolicy.decode`). Thêm danh mục mới sau này cũng cần làm như vậy.

Hoàn hàng và kỳ tính ưu đãi (05/11/2026), database phiên bản 8 (`MIGRATION_7_8`): khoản cộng có loại (`CreditKind`: hoàn hàng /
cashback ngân hàng / khoản khác) và đơn gốc (`transactions.refundOf`). `domain/Refunds.kt`: `netted()` trừ hoàn hàng vào đơn gốc,
bỏ cashback và khoản khác khỏi chi tiêu, được gọi ở mọi chỗ tính chi tiêu / ưu đãi (dư nợ vẫn dùng số gốc). Khoản cộng tự ghi bằng đúng
số tiền một đơn trong 90 ngày thì có thông báo hỏi, nút trả lời ở `reminder/CreditActionReceiver.kt`. Chưa phân loại = cách tính cũ.
Form ưu đãi: "Ngân hàng tính ưu đãi theo" kỳ sao kê / tháng / quý ở đầu form.

Báo cáo theo tuần (08/11/2026): `ReportUnit.WEEK` (thứ Hai đến Chủ nhật, so cùng kỳ năm trước = 52 tuần trước).
Box "So sánh danh mục" có hoàn theo danh mục (`Efficiency.rewardsByCategory`, cộng "hoàn ≈" từng giao dịch, không gồm thưởng mốc).

Việc còn lại:

1. Kiểm tra trên máy thật: với UOB, phần xem trước email trong thông báo Outlook có đủ dòng chứa số tiền không
   (xem Cài đặt > Nhật ký thông báo).
2. VPBank: đã có mẫu thông báo thẻ trong app (30/10/2026), cần kiểm tra thêm mẫu tiền vào thật.

## Kế hoạch tiếp theo


- Mẫu đọc sao kê riêng cho từng ngân hàng (cần sao kê thật để tinh chỉnh)
- Mã hoá database (để sau)
- Tự nhận giao dịch nước ngoài từ thông báo (cần mẫu thật)
- Chat AI hỏi về thẻ (tuỳ chọn, cần internet)
- Đọc SMS, nhập sao kê PDF từ email
- Tự động sao lưu định kỳ
