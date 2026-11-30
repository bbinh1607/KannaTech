# Kanna

Ứng dụng theo dõi thói quen bằng Kotlin Multiplatform và Compose Multiplatform.
Android là nền tảng đang được hoàn thiện và kiểm thử. iOS có scaffold nhưng chưa
hoàn chỉnh HTTP engine, DI nhắc nhở hoặc được xác nhận build/chạy.

## Cấu trúc đang sử dụng

- `androidApp`: ứng dụng Android, quyền hệ thống và entry point.
- `composeApp`: UI dùng chung, Voyager, ScreenModel/StateFlow và theme Manrope.
- `shared`: nghiệp vụ, Ktor client, Koin, SQLDelight và lịch nhắc Android.
- `iosApp`: Xcode/SwiftUI entry point.

Gradle root chỉ include ba module Kotlin trên. Thư mục `kanna/` là scaffold cũ,
không phải module được settings root sử dụng.

## Công nghệ

Kotlin 2.3.20, Compose Multiplatform 1.10.3, AGP 9.0.1, Gradle 9.1.0,
Ktor 3.4.1, SQLDelight 2.3.2, Koin 4.2.0 và Voyager 1.1.0-beta03.
Phiên bản khai báo đầy đủ tại `gradle/libs.versions.toml`.

Android app: minSdk 30, compileSdk 36, targetSdk 35. Các library có minSdk 24;
điều đó không hạ minSdk thực tế của ứng dụng xuống 24.

## Build và kiểm thử Android

Từ thư mục gốc, với Android SDK và JDK tương thích đã cài:

```powershell
.\gradlew.bat :androidApp:assembleDebug
.\gradlew.bat :androidApp:testDebugUnitTest
.\gradlew.bat :androidApp:assembleDebugAndroidTest
```

APK debug: `androidApp/build/outputs/apk/debug/androidApp-debug.apk`.
macOS/Linux dùng `./gradlew` thay cho `.\gradlew.bat`.

Kiểm thử thiết bị dùng AndroidJUnitRunner. Các test nhắc nhở có tiền điều kiện
quyền thông báo/exact alarm và được chạy theo nhóm; xem báo cáo đợt 2/3 để thiết
lập đúng. Các ca thiếu tiền điều kiện có thể bị skip, không coi skip là đạt.

## Dữ liệu và nhắc nhở

- Thói quen, completion theo ngày và log lưu cục bộ trong SQLDelight `jobs.db`.
- Cập nhật tiến độ và nhật ký dùng một transaction; delta đọc từ giá trị mới nhất
  trong DB, không tính dựa vào snapshot UI có thể đã cũ.
- Notification Android lấy giờ từ `reminderTime`, theo lịch hằng ngày/thứ/ngày cụ thể.
  Không có quyền thông báo vẫn vào app, lưu thói quen và ghi tiến độ được.
- Không cần overlay, accessibility hoặc foreground service cho luồng nhắc hiện tại.
- Tài khoản/thiết bị dùng API Ktor; chưa có đồng bộ habit hoặc phân tách DB theo user.
  Entry point đăng nhập hiện vẫn theo token; chưa đổi mô hình xác thực.
- Không ghi raw response/token ra log. Android chặn kết nối cleartext; base URL
  Android hiện tại là HTTPS. Không đưa token, local.properties hoặc keystore vào repo.

## Hồ sơ phát triển

- [Tổng quan kỹ thuật](KANNA_TONG_QUAN_DU_AN.txt): snapshot trước các đợt cải tiến.
- [Đợt 1: giao diện](KANNA_UI_DOT_1.md).
- [Đợt 2: lịch nhắc](KANNA_REMINDER_DOT_2.md).
- [Đợt 3: dữ liệu, quyền và hồi quy](KANNA_DATA_DOT_3.md).

Các báo cáo ghi rõ ca thực sự đã chạy và ca chưa kiểm tra. Build thành công
không đồng nghĩa đã sẵn sàng phát hành Google Play; signing release, thông tin
listing/chính sách riêng tư và kiểm thử máy vật lý còn cần hoàn thiện.

Đã tạo AAB cục bộ tại androidApp/build/outputs/bundle/release/androidApp-release.aab.
Artifact hiện chưa có chữ ký release; xem KANNA_DATA_DOT_3.md để biết kết quả kiểm thử.
