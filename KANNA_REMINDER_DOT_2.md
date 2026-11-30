# Kanna — Lịch nhắc Android, đợt 2

Ngày thực hiện: 16/11/2026. Đối chiếu KANNA_UI_DOT_1.md và source ở root.
Các thay đổi UI đợt 1 vốn có trong working tree được giữ lại.

## 1. Luồng cũ đã rà

- CreateHabitScreen -> CreateHabitViewModel -> HabitRepositoryImpl.upsertHabit.
- frequency lưu chuỗi Hàng ngày / Tùy chỉnh / Ngày cụ thể; repeatDays là CSV
  thứ 1..7 (thứ Hai..Chủ nhật) hoặc ngày ISO yyyy-MM-dd.
- reminderTime nullable biểu thị bật/tắt; startTime/endTime là khung giờ thực hiện.
- AndroidReminderManager cũ ưu tiên startTime, chỉ đặt một alarm và bỏ qua lịch lặp.
- Tạo mới trước đây chọn bản ghi có createdAt lớn nhất để lấy ID, có thể nhầm.
- Receiver thực sự được scheduler và manifest sử dụng:
  com.example.shared.reminder.ReminderReceiver (trong shared/androidMain).
- androidApp còn một loli.kanna.reminder.ReminderReceiver khác, nhưng không nằm
  trên đường lập lịch này. Không thêm đường gửi thông báo thứ hai.
- Luồng riêng LockScreenService -> LockScreenReceiver -> LockScreenActivity
  mở Activity khi SCREEN_ON; MyAccessibilityService cũng có thể mở Activity.
- MainApplication và MainActivity từng khởi động foreground service; MainActivity
  chặn vào App nếu thiếu overlay/exact-alarm/notification và dựng lại UI ở onResume.

## 2. Hành vi mới

### Tính lần nhắc

nextHabitReminder là hàm thuần ở commonMain, nhận Habit, thời điểm hiện tại,
múi giờ và trả Instant kế tiếp, luôn lớn hơn thời điểm hiện tại.

- Chỉ dùng reminderTime; startTime không làm giờ nhắc, kể cả khi reminderTime null.
- Hàng ngày: hôm nay nếu chưa tới giờ, nếu không thì ngày mai.
- Tùy chỉnh: quét tối đa một tuần để chọn đúng thứ; rỗng hoặc sai thì không nhắc.
- Ngày cụ thể: parse/sắp xếp các ngày hợp lệ, bỏ ngày/giờ đã qua; hết thì dừng.
- Tính theo ngày lịch trong múi giờ hiện tại, không cộng cố định 24 giờ qua DST.
- Giờ sai định dạng hoặc frequency không hỗ trợ không tạo alarm.

### Lưu, thay và hủy

- Thêm query SELECT last_insert_rowid() vào Habit.sq. Đọc ID trong cùng transaction
  với INSERT; không dùng createdAt để đoán ID. Không đổi CREATE TABLE/schema.
- Sau lưu, đọc lại đúng bản ghi và luôn cập nhật scheduler, bao gồm khi tắt nhắc.
- Một PendingIntent broadcast cho mỗi habitId, trỏ duy nhất ReminderReceiver shared.
- Khi sửa giờ/lịch: hủy PendingIntent cũ, tạo generation mới, tính lần tiếp theo.
- Khi reminderTime null hoặc xóa: xóa generation, hủy PendingIntent và notification.
- Lưu/xóa DB và các thao tác scheduler được tuần tự hóa bằng cùng một khóa Android.
  Lưu/xóa DB của repository chạy trên Dispatchers.IO.

### Phát thông báo và chống trùng

- Generation và due timestamp được lưu trong SharedPreferences riêng
  habit_alarm_generations, không dùng storage token đăng nhập.
- Receiver dùng goAsync + coroutine IO, đọc lại DB, kiểm tra generation và thời điểm.
- Broadcast cũ, lặp lại hoặc không có generation bị bỏ qua. Generation được consume
  bền vững trước notify; các thao tác lưu/xóa/restore không chen giữa lúc delivery.
- Dùng NotificationManager, channel habit_reminder_channel, importance HIGH,
  notification ID theo habitId, bấm mở app; không full-screen intent hoặc mở khóa.
- Sau notify (hoặc khi thông báo bị chặn), đọc lại DB rồi tính/đặt lần tiếp theo.
- Nếu Android trì hoãn occurrence sang ngày khác, bỏ thông báo cũ và tính lần mới;
  không phát lời nhắc của hôm qua vào ngày không có lịch.
- Đây là cơ chế chống phát lại/at-most-once; không hứa exactly-once khi tiến trình
  bị chết giữa consume generation và notify. Không bù các lần đã bỏ lỡ.

### Reboot và giờ hệ thống

- ReminderRestoreReceiver xử lý BOOT_COMPLETED, TIME_SET, TIMEZONE_CHANGED,
  MY_PACKAGE_REPLACED và SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.
- Restore đọc toàn bộ DB và thay alarm theo lịch/múi giờ hiện tại.
- MainActivity.onResume cũng restore trên IO để sửa lịch khi app trở lại foreground.
- Không restore ở Application.onCreate: tránh thay generation trước khi alarm
  receiver nhận broadcast trong một tiến trình mới.
- Exact-alarm access là tùy chọn. Có quyền thì setExactAndAllowWhileIdle;
  không có hoặc quyền bị thu hồi trong lúc đặt thì fallback setAndAllowWhileIdle.
  Android có thể trì hoãn nhắc khi thiếu quyền exact hoặc ở chế độ tiết kiệm pin.

## 3. UI và quyền

- Công tắc Nhắc tôi có ở cả tạo và sửa. Habit mới mặc định tắt nhắc (opt-in).
  Bật chọn giờ được; tắt lưu reminderTime=null. Bật lại giữ giờ gần nhất trong form.
- Android 13+ xin POST_NOTIFICATIONS ngay khi người dùng bật nhắc.
- Từ chối vẫn giữ lựa chọn, cho lưu, ghi tiến độ và mở app. UI hiển thị trạng thái
  thông báo bị chặn, có nút mở cài đặt thông báo; trạng thái cập nhật khi quay lại.
- Kiểm tra cả quyền ứng dụng và channel đã bị tắt. Nếu không có exact access,
  form giải thích khả năng gửi muộn, không chặn người dùng.
- MainActivity chỉ dựng App một lần; không còn permission gate hoặc tự xin quyền
  khi khởi động. Đăng nhập/xác thực vẫn theo luồng cũ.
- Ngừng khởi động và bỏ đăng ký LockScreenService, LockScreenReceiver,
  MyAccessibilityService khỏi manifest bản Android này. Giữ source legacy để
  tham khảo; LockScreenActivity không còn exported và không được luồng nhắc mở.
- Bỏ các quyền overlay, full-screen intent, foreground service và USE_EXACT_ALARM
  không còn dùng. Giữ INTERNET, POST_NOTIFICATIONS, SCHEDULE_EXACT_ALARM,
  RECEIVE_BOOT_COMPLETED.
- iOS có actual UI để commonMain biên dịch, ghi rõ chưa hỗ trợ nhắc iOS.
  Không triển khai scheduler hoặc sửa DI iOS trong đợt Android này.

## 4. Sửa nhỏ phát hiện khi chạy UI thật

APK đợt 1 thiếu assets Compose dù build được: trang thói quen crash với
MissingResourceException cho habit_strings.commonMain.cvr. Đã bật
androidResources { enable = true } trong composeApp/androidLibrary (AGP 9).
Đã kiểm tra APK chứa cả file chuỗi .cvr và font Manrope.

Dải lịch bổ sung contentDescription theo ngày ISO và selected semantics để thao
  tác truy cập rõ ngày, tránh nhầm các ngày có cùng số ở tháng khác.
Không đổi schema bảng, backend, xác thực hoặc phân hệ thiết bị.

## 5. Kiểm thử đã chạy

### Build và unit tests — ĐẠT

Lệnh:
.\gradlew.bat :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest :androidApp:testDebugUnitTest --console=plain

- Build debug và test APK thành công.
- 13 test mới NextHabitReminderTest đạt, cộng 1 unit test cũ: tổng 14 test.
- Ca mới: trước giờ; hằng ngày quá giờ; đúng giờ phải lấy lần sau; Hai/Tư/Sáu;
  cùng thứ trước giờ; qua cuối tuần; qua trọn tuần; ngày cụ thể hết hạn;
  sắp xếp ngày cụ thể/bỏ ngày quá giờ; tắt không fallback startTime;
  dữ liệu sai/rỗng; đổi timezone; ngày lịch qua DST.
- git diff --check: đạt sau chỉnh sửa.

### Emulator

Pixel_9a, Android API 37 (Android 17), không phải thiết bị vật lý.
Chỉ ghi đạt với ca có output/assertion hoặc bằng chứng thực tế bên dưới.

| Ca | Kết quả thực tế |
|---|---|
| Hai bản ghi cùng createdAt dùng đúng ID để đặt alarm | ĐẠT — assertion trên DB/SharedPreferences/PendingIntent Android |
| Sửa giờ/lịch thay generation, restore thay alarm | ĐẠT — instrumentation |
| Tắt nhắc dù startTime còn giá trị; xóa habit hủy PendingIntent | ĐẠT — instrumentation |
| Receiver phát một lần, broadcast cũ không đổi postTime/không phát lại | ĐẠT — broadcast được mô phỏng là đã tới hạn, kiểm tra NotificationManager thật |
| AlarmManager tới phút đã hẹn, notification xuất hiện, lịch kế tiếp được đặt | ĐẠT — alarm thật trên emulator, không mô phỏng thời điểm ở ca này |
| Từ chối POST_NOTIFICATIONS vẫn lưu, đặt lần sau, mở app | ĐẠT — revoke ngoài tiến trình test, chạy riêng ca từ chối: OK (1 test) |
| Chọn ngày, cộng/trừ, mở chi tiết, sửa tên, tạo mới qua UI | ĐẠT — smoke test cuối, kiểm tra DB và ảnh UI; ngày chọn 17/11/2026 được quan sát trên ảnh |
| Đổi timezone Bangkok -> UTC | ĐẠT — broadcast hệ thống thật; due lệch đúng 25.200.000 ms (7 giờ), đã trả về timezone ban đầu |
| Đổi giờ hệ thống +2 phút | ĐẠT — generation thay qua TIME_SET thật; đã phục hồi clock và auto_time |
| Reboot, chưa mở UI, alarm được phục hồi | ĐẠT — generation thay và dumpsys alarm thấy PendingIntent sau BOOT_COMPLETED; boot delivery thực tế trễ hơn sys.boot_completed |
| Bấm từ chối ngay trên permission dialog của công tắc | CHƯA CHẠY — ca từ chối trên đã revoke bằng adb, không phải bấm dialog |
| Channel bị chặn riêng, mở cài đặt từ form | CHƯA CHẠY trên UI |
| Máy vật lý, Doze dài, nhiều OEM, kill đúng lúc notify | CHƯA CHẠY |
| UI cỡ chữ lớn, màn hình hẹp, bàn phím, chế độ tối đợt này | CHƯA CHẠY |

Lần instrumentation nhóm được phép cuối: OK (5 tests); ca từ chối trong nhóm
này được Assume bỏ qua vì đã cấp quyền, không tính skip là đạt. Chạy riêng
ca từ chối sau revoke: OK (1 test). Tổng 5 kịch bản thiết bị riêng biệt đã thực
thi thành công, cùng 3 kiểm tra system-event bên ngoài instrumentation.
Fixture reboot đã được cleanup thành công: OK (1 test). Những lần chạy đầu
phát hiện thiếu Compose resources và lỗi đồng bộ/selector trong test harness;
đã sửa rồi chạy lại, bảng trên chỉ dựa vào kết quả cuối. Không đánh dấu thành công
cho lần adb bị ngắt kết nối hoặc lần bootstrap reboot chờ chưa đủ lâu.

### Bằng chứng

- androidApp/build/test-results/testDebugUnitTest/TEST-loli.kanna.NextHabitReminderTest.xml
- androidApp/build/reports/tests/testDebugUnitTest/index.html
- build/reminder-dot-2/: log build/instrumentation, kết quả system-events.json,
  ảnh chụp UI khi xác minh chọn ngày và các log hỗ trợ.
- Báo cáo connected test ban đầu có lỗi cũ; kết quả cuối dùng các lần am instrument
  ghi trong build/reminder-dot-2, không lấy báo cáo thất bại cũ làm kết quả cuối.

## 6. Cách chạy lại kiểm thử thiết bị

Thiết lập androidTest runner AndroidJUnitRunner và dependency runner theo version
catalog hiện có; không nâng cấp phiên bản thư viện hoặc plugin.

1. Build/install app và test APK bằng adb install -r.
2. Nhóm được phép: pm grant loli.kanna android.permission.POST_NOTIFICATIONS;
   appops set loli.kanna SCHEDULE_EXACT_ALARM allow; chạy:
   adb shell am instrument -w -e class loli.kanna.HabitReminderInstrumentedTest loli.kanna.test/androidx.test.runner.AndroidJUnitRunner
3. Nhóm từ chối: revoke POST_NOTIFICATIONS BÊN NGOÀI tiến trình instrumentation,
   sau đó chạy riêng Class#deniedNotificationsStillSaveRescheduleAndOpenApp.
   Thu hồi quyền trong khi test đang chạy có thể làm Android kill tiến trình.
4. Các test phụ thuộc quyền dùng Assume để skip khi thiếu tiền điều kiện;
   skip không được tính là đạt. Save/edit/cancel không yêu cầu quyền thông báo.
5. Reboot fixture: chạy ReminderRebootFixtureTest#prepare, đổi timezone/giờ hoặc
   reboot bằng adb thật, kiểm tra generation đổi và pending alarm trước khi mở app,
   rồi chạy #cleanup. BOOT_COMPLETED có thể phát trễ sau sys.boot_completed=1.
6. Smoke UI dùng token giả trong storage của emulator để vào luồng local, không
   gọi API hoặc sửa mã xác thực; khôi phục token trước đó trong finally.

## 7. Các tệp sửa/thêm trong đợt này

androidApp:
- build.gradle.kts: runner và dependency kiểm thử thiết bị.
- src/main/AndroidManifest.xml: quyền, receiver khôi phục, vô hiệu luồng legacy.
- src/main/java/loli/kanna/MainActivity.kt: bỏ gate, restore khi resume.
- src/main/java/loli/kanna/MainApplication.kt: Koin, bỏ khởi động service.
- src/test/java/loli/kanna/NextHabitReminderTest.kt: 13 unit test.
- src/androidTest/java/loli/kanna/HabitReminderInstrumentedTest.kt: test DB,
  alarm thật, replay, permission và smoke UI.
- src/androidTest/java/loli/kanna/ReminderRebootFixtureTest.kt: fixture system events.

shared:
- commonMain/.../domain/reminder/NextHabitReminder.kt: bộ tính lịch.
- commonMain/.../domain/reminder/ReminderManager.kt: khóa phối hợp nền tảng.
- commonMain/.../data/repository/HabitRepositoryImpl.kt: ID chính xác, thay/hủy lịch.
- commonMain/sqldelight/.../Habit.sq: thêm truy vấn ID, không đổi bảng.
- androidMain/.../di/PlatformModule.android.kt: truyền AppDatabase vào manager.
- androidMain/.../reminder/AndroidReminderManager.kt: schedule/cancel/restore/deliver.
- androidMain/.../reminder/ReminderReceiver.kt: một đường notification.
- androidMain/.../reminder/ReminderRestoreReceiver.kt: system broadcasts.

composeApp:
- build.gradle.kts: bật đóng gói resources để UI chạy được trên Android.
- commonMain/.../habit/create/CreateHabitState.kt: opt-in reminder.
- commonMain/.../habit/create/CreateHabitViewModel.kt: toggle giữ giờ.
- commonMain/.../habit/create/CreateHabitScreen.kt: công tắc tạo/sửa, trạng thái quyền.
- commonMain/.../habit/create/ReminderPermissionControl.kt: expect UI nền tảng.
- androidMain/.../ReminderPermissionControl.android.kt: quyền/trạng thái/settings.
- iosMain/.../ReminderPermissionControl.ios.kt: actual tương thích commonMain.
- commonMain/.../habit/home/components/HabitCalendarStrip.kt: semantics ngày.
- commonMain/composeResources/values/habit_strings.xml: nhãn trạng thái quyền.

## 8. Giới hạn cần kiểm tra thêm

- Máy vật lý và các bản Android/OEM khác; Doze dài, pin hạn chế, force-stop.
- Thu hồi exact-alarm access có thể khiến Android kill process/hủy alarm; fallback
  được sửa lại lúc app resume hoặc broadcast thích hợp. Không hứa khôi phục tức thì
  khi ứng dụng bị force-stop; Android chặn receiver cho đến khi mở app lại.
- Permission dialog từ công tắc, channel bị tắt riêng, thao tác mở Settings và
  UI cỡ chữ lớn/màn hình hẹp/chế độ tối cần kiểm tra bổ sung theo bảng kết quả.
- Chưa kiểm thử process chết đúng giữa commit generation và notify; không đảm bảo
  notification đã hiển thị nếu hệ điều hành kill tiến trình ở khoảng này.
- iOS chưa được build/test ở đây. Không triển khai sync/auth hoặc sửa các vấn đề
  log/completion ngoài phạm vi lịch nhắc.
