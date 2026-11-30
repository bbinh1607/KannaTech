# Kanna — Đợt UI luồng thói quen

Đã triển khai trên composeApp ở root, theo route Voyager hiện hữu.

## Thay đổi

- App.kt dùng AppTheme; theme sáng/tối và font Manrope hiện có được áp dụng.
  Màu nhấn/primaryContainer chuyển sang xanh ngọc với onPrimary tương phản.
- Trang chủ hiển thị ngày đang chọn, lịch, tổng hoàn thành theo ngày, loading,
  danh sách và nút Thêm thói quen. Bỏ thanh tìm kiếm/bộ lọc chưa nối state.
- HabitCard có thao tác cộng/trừ hoặc đánh dấu cho mục tiêu một lần;
  vùng mở chi tiết tách khỏi các nút tiến độ; hiển thị giá trị thực và trạng thái chữ.
- Form dùng chung thêm/sửa: tên -> loại -> mục tiêu/đơn vị -> lịch -> nhắc/khung giờ
  -> biểu tượng/màu. Các trường mục tiêu, loại và lịch nay có thể chỉnh khi sửa.
  Có lỗi tên/mục tiêu/lịch cụ thể, loading khi đọc, giữ form khi lưu lỗi,
  khóa lưu khi đang xử lý hoặc đọc dữ liệu thất bại, hỗ trợ imePadding/scroll.
- Giữ công tắc nhắc hiện có cho chế độ tạo; không mở chức năng tắt nhắc khi sửa
  do repository chưa hủy lịch cũ cho trường hợp đó. Giữ nguyên scheduler.
- Chi tiết nhận ngày từ trang chủ, hiển thị tiến độ ngày ấy, biểu đồ kết thúc
  tại ngày ấy, nhật ký và xác nhận xóa có tên. Nút chọn ngày ở thanh trên lọc nhật ký.
- Đưa 34 nhãn tĩnh vào common composeResources/values/habit_strings.xml;
  một số chuỗi động/nhãn có sẵn vẫn theo cơ chế Kotlin hiện hữu.
- Không thay đổi schema, xác thực, Gradle, scheduler hoặc route phân hệ thiết bị.

## Kiểm tra đã thực hiện

- .\gradlew.bat :androidApp:assembleDebug --console=plain: BUILD SUCCESSFUL.
- Kiểm tra XML và tham chiếu resources: 34/34 hợp lệ.
- git diff --check: không có lỗi.
- adb devices: không có thiết bị kết nối; chưa kiểm thử tương tác hoặc chụp màn hình.
- Repo chưa cấu hình detekt/ktlint; không thêm plugin lint trong đợt UI.
- Build vẫn có cảnh báo API deprecated và namespace trùng từ cấu hình/mã hiện có.

## Cần kiểm thử thủ công trên thiết bị/emulator

1. Đăng nhập theo luồng cũ, đổi ngày và kiểm tra tổng theo ngày, mở đúng chi tiết.
2. Cộng/trừ không mở chi tiết; mục tiêu một lần toggle; tiến độ vượt mục tiêu
   vẫn hiện số thực. QUIT giữ nguyên quy tắc tiến độ hiện tại.
3. Tạo form trống, mục tiêu 0/âm/chữ/quá lớn; lịch cụ thể chưa chọn ngày.
4. Tạo/sửa đủ icon, màu, loại, đơn vị, lịch và giờ; thoát vào lại để kiểm tra lưu.
5. Bấm Lưu liên tục; thử lỗi DB và kiểm tra form giữ nội dung, có thể thử lại.
6. Tên tiếng Việt dài, font scale lớn, 360dp, giao diện tối, bàn phím và xoay máy.
7. Xác nhận/hủy xóa; kiểm tra nhật ký và biểu đồ sau cập nhật.

## Giới hạn và đầu việc riêng

- Home state chỉ có danh sách theo ngày nên trạng thái rỗng dùng lời nhắc chung;
  chưa phân biệt chưa tạo habit với ngày không có lịch. Không có bộ lọc giả.
- Detail dùng nhãn “Chưa có bản ghi cho ngày này” khi history không chứa ngày;
  không tự coi đó là bỏ lỡ hoặc không có lịch. Biểu đồ chưa phân loại lịch sử
  theo lịch lặp tại thời điểm quá khứ.
- Form nằm trong ScreenModel và dialog dùng rememberSaveable; chưa bổ sung
  lưu nháp qua process death. Hành vi xoay máy cần xác minh với Voyager trên máy thật.
- UI xóa vẫn gọi thao tác hiện hữu rồi quay về; chưa bổ sung trạng thái/lỗi xóa.
- Transaction tiến độ/log, dọn completion khi xóa, repeat reminder, reboot,
  quyền Android và luồng tự mở màn hình khóa thuộc đợt nghiệp vụ tiếp theo.

Các nhóm tệp chính: App.kt, ui/theme/Theme.kt; habit/home + components;
habit/create Screen/State/ViewModel; habit/detail Screen + components;
composeResources/values/habit_strings.xml.
