# Kanna — Đợt 3: tính toàn vẹn dữ liệu, quyền và đóng gói Android

Ngày: 16/11/2026. Tiếp tục trực tiếp trên thay đổi đợt 1/2 trong working tree.
Không merge/commit hoặc phát hành lên dịch vụ bên ngoài.

## Đã sửa trong nghiệp vụ

- Thêm updateHabitProgress: đọc tiến độ hiện tại trong DB, tính delta và ghi
  completion + log trong cùng transaction trên IO. Bấm nhanh không tính dựa
  vào snapshot UI cũ. Có giới hạn dưới 0 và tránh tràn Int khi cộng delta.
- Absolute update (đường toggle cũ, gồm màn hình khóa legacy) cũng đi qua cùng
  transaction. Ghi log theo delta thực tế; thao tác không đổi giá trị không tạo log.
- Mục tiêu một lần được set 0/1 theo ý định đánh dấu; bấm lặp trước khi UI cập
  nhật không cộng thành 2. Mục tiêu nhiều đơn vị vẫn dùng delta đọc DB mới nhất.
- Trang chủ chụp lại ngày ngay lúc bấm; chuyển lịch khi thao tác đang xử lý không
  chuyển tiến độ sang ngày khác. Kết quả flow chỉ áp dụng khi khớp ngày đang xem.
- Xóa thói quen dọn cả completion và log trong transaction, rồi hủy nhắc.
- Chặn cập nhật tiến độ hoặc lưu form sửa đã cũ sau khi bản ghi bị xóa;
  không tạo completion mồ côi hoặc vô tình tạo lại habit bằng INSERT OR REPLACE.
- Sửa thói quen giữ createdAt ban đầu, không đẩy bản ghi lên đầu như vừa tạo mới.
- Màn hình chi tiết khóa nút xóa khi đang xử lý, chỉ quay lại sau thành công;
  nếu xóa lỗi, giữ hộp thoại và dữ liệu để thử lại. Lỗi ghi tiến độ có snackbar.

## Lịch và trạng thái giao diện

- Dùng chung Habit.isScheduledOn giữa lọc danh sách, tính lịch thứ và chi tiết.
  Lịch tùy chỉnh rỗng/sai không bị coi là hằng ngày. Có 5 unit test riêng.
- Trang chủ phân biệt chưa có thói quen với ngày đang xem không có lịch.
- Chi tiết phân biệt chưa ghi tiến độ và không có lịch theo cấu hình hiện tại.
  Đây là cấu hình hiện tại, không tự suy diễn lịch sử lịch lặp trước khi người dùng sửa.
- Nối mục Cài đặt trong drawer vào ReminderSettingsScreen thật: trạng thái
  thông báo, mở cài đặt thông báo, trạng thái exact alarm và nút mở quyền tùy chọn.
  Trạng thái cập nhật khi quay lại app. Không thêm gate chặn vào ứng dụng.
- Bổ sung nhãn accessibility rõ ràng cho công tắc Nhắc tôi ở Android/iOS.

## Cấu hình và tài nguyên

- Bỏ Ktor BODY logging và các println raw response/mapping exception có thể
  chứa dữ liệu tài khoản; không in token hoặc body API ra log.
- Android usesCleartextTraffic=false; base URL Android đang khai báo HTTPS.
  Không thay backend, endpoint, model xác thực hoặc lấy tài khoản thật để thử API.
- Khôi phục 20 PNG launcher icon 0 byte ở androidApp và composeApp từ các file
  icon hợp lệ sẵn trong scaffold kanna/composeApp. Không tạo logo mới hoặc thay
  thiết kế adaptive icon; sửa dữ liệu asset hỏng làm AAPT release thất bại.
- Sửa assertion packageName sai trong ExampleInstrumentedTest template.
- Viết lại README theo module root và lệnh build/test đang dùng thực tế.
- Schema ba bảng không thay đổi; chỉ thêm truy vấn DELETE completion theo habit.
  Trigger gây lỗi trong test chỉ dùng trên DB emulator và được drop trong finally.

## Kiểm thử thực tế

Môi trường: AVD Pixel_9a, Android API 37. Không phải máy vật lý.

| Ca | Kết quả |
|---|---|
| 19 unit test (13 lịch nhắc + 5 lịch theo ngày + 1 template) | ĐẠT, 0 lỗi |
| 100 lượt tăng đồng thời, progress=100 và đủ 100 log | ĐẠT trên SQLite Android |
| Cố tình làm ghi log lỗi, completion phải rollback | ĐẠT |
| Set tuyệt đối và delta dùng chung log; set lặp idempotent; giảm dừng ở 0 | ĐẠT |
| Tiến độ hai ngày độc lập | ĐẠT |
| Xóa dọn completion/log; cập nhật/sửa muộn bị từ chối | ĐẠT |
| Sửa giữ ngày tạo ban đầu | ĐẠT |
| Package name của app target | ĐẠT |
| Vào Cài đặt từ drawer, thấy trạng thái bị chặn rồi quay lại | ĐẠT qua UI |
| Bật Nhắc tôi và bấm Don't allow ngay trên permission dialog | ĐẠT qua UI, không mô phỏng deny bằng repository |
| Mở notification settings, quay lại vẫn giữ tên nhập và lưu khi quyền bị từ chối | ĐẠT qua UI |
| Cố tình làm xóa lỗi: vẫn ở dialog, dữ liệu còn; bỏ lỗi và thử lại mới quay về home | ĐẠT qua UI/DB |
| 360dp, font scale 1.5, chế độ tối: chọn ngày, cộng/trừ, chi tiết, sửa/tạo với bàn phím | ĐẠT smoke test, có screenshot |
| Build debug + test APK | ĐẠT |
| bundleRelease và lintVitalRelease | ĐẠT |
| AAB có chuỗi Compose .cvr và Manrope | ĐẠT, kiểm tra nội dung ZIP |
| AAB ký bằng khóa release thật | CHƯA CÓ KHÓA; AAB hiện không có signature entries |
| Thiết bị vật lý, nhiều OEM, Doze dài, kill đúng lúc notify | CHƯA CHẠY |
| Kênh notification bị tắt riêng (không phải quyền app) | CHƯA kiểm tra UI riêng |
| Backend đăng nhập/API qua mạng thật sau thay đổi logging/HTTPS | CHƯA chạy, không dùng tài khoản thật |
| iOS | CHƯA build/test trên macOS |

Nhóm dữ liệu/package chạy OK (7 tests). Nhóm permission/settings/delete recovery
chạy OK (1 test). Nhóm dark/large/keyboard smoke chạy OK (1 test). Tổng 9 test
instrumentation ở đợt này đã thực thi, không tính skip là đạt.
Các lần thử ban đầu bị lỗi selector/scroll trong test harness đã được sửa và chạy lại.

## Lệnh và bằng chứng

Build:
.\gradlew.bat :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest :androidApp:testDebugUnitTest
.\gradlew.bat :androidApp:bundleRelease

Test thiết bị theo nhóm class:
- loli.kanna.HabitDataIntegrityTest,loli.kanna.ExampleInstrumentedTest
- loli.kanna.ReminderPermissionUiTest
- loli.kanna.HabitReminderInstrumentedTest#habitUiSmokeSelectDateProgressCreateEditDetail

Permission UI test cần revoke POST_NOTIFICATIONS và clear user-set/user-fixed
BÊN NGOÀI tiến trình instrumentation để permission dialog xuất hiện thật.
Fixture UI dùng token giả chỉ trong emulator, không sửa mã xác thực; token cũ
được trả lại trong finally. Dữ liệu test và trigger được cleanup.
Density, font scale, night mode và cấu hình bàn phím emulator đã được trả về giá trị ban đầu.

Bằng chứng cục bộ:
- androidApp/build/test-results/testDebugUnitTest/TEST-*.xml
- androidApp/build/reports/tests/testDebugUnitTest/index.html
- build/data-dot-3/logs/: log build, release và instrumentation.
- build/data-dot-3/ui-dark-large.png: ảnh smoke test ở 360dp/font 1.5/dark.
- build/data-dot-3/permission-ui-final.png: ảnh cuối ca quyền/cài đặt/xóa.
- build/data-dot-3/ui-environment.json: cấu hình emulator trước kiểm thử.

Artifact:
- APK: androidApp/build/outputs/apk/debug/androidApp-debug.apk
- AAB: androidApp/build/outputs/bundle/release/androidApp-release.aab
  Kích thước 17.702.161 byte (~17,7 MB). Chưa có chữ ký release, không phải
  bản đã xuất bản Google Play. Không tạo hoặc đưa keystore/mật khẩu vào repo.

## Tệp sửa/thêm trong đợt này

- shared/.../domain/repository/HabitRepository.kt
- shared/.../data/repository/HabitRepositoryImpl.kt
- shared/.../domain/model/HabitSchedule.kt (mới)
- shared/.../domain/reminder/NextHabitReminder.kt
- shared/src/commonMain/sqldelight/.../Habit.sq
- shared/.../data/dataSource/remote/KtorClient.kt
- shared/.../core/api/BaseRemoteDataSource.kt
- composeApp/.../habit/home/HabitHomeViewModel.kt, HabitHomeState.kt, HabitHomeScreen.kt
- composeApp/.../habit/detail/HabitDetailViewModel.kt, HabitDetailState.kt, HabitDetailScreen.kt
- composeApp/.../settings/ReminderSettingsScreen.kt (mới)
- composeApp/src/androidMain/.../ReminderSettingsContent.android.kt (mới)
- composeApp/src/iosMain/.../ReminderSettingsContent.ios.kt (mới)
- composeApp/.../ReminderPermissionControl.android.kt và .ios.kt
- composeApp/src/commonMain/composeResources/values/habit_strings.xml
- androidApp/src/main/AndroidManifest.xml
- androidApp/src/androidTest/.../HabitDataIntegrityTest.kt (mới)
- androidApp/src/androidTest/.../ReminderPermissionUiTest.kt (mới)
- androidApp/src/androidTest/.../HabitReminderInstrumentedTest.kt, ExampleInstrumentedTest.kt
- androidApp/src/test/.../HabitScheduleTest.kt (mới)
- androidApp/src/main/res/mipmap-*/ và composeApp/src/androidMain/res/mipmap-*/ (20 PNG)
- README.md, KANNA_TONG_QUAN_DU_AN.txt, báo cáo này.

## Phần còn cần trước khi phát hành

- Khóa ký release/upload và cấu hình ký do chủ dự án cung cấp; versionCode hiện vẫn 1.
- Kiểm thử máy vật lý/OEM và các tình huống nền dài ở bảng trên.
- Thông tin listing/icon thương hiệu/chính sách riêng tư và tài khoản Play Console.
- Chưa đổi quyết định sản phẩm: đăng nhập vẫn theo luồng cũ; habit không đồng bộ
  server và chưa chia DB theo user. Quy tắc QUIT vẫn dùng mục tiêu tiến độ hiện tại.
- Hồ sơ cá nhân/đổi mật khẩu, iOS và một số màn hình thiết bị còn phần stub như
  hồ sơ kỹ thuật trước; không tự bịa endpoint hoặc cam kết backend chưa có hợp đồng.
- Không tự purge dữ liệu mồ côi đã tồn tại từ bản cũ; thao tác xóa mới đã dọn đầy đủ.
