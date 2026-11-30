# Backend Kanna — Python 3.11+, FastAPI + SQLite

Chỉ backend; không cần dịch vụ ngoài hoặc secret mẫu. Chạy từ thư mục gốc repo:

```powershell
python -m venv BE/.venv
BE/.venv/Scripts/python -m pip install -r BE/requirements-dev.txt
# Kích hoạt venv rồi chạy:
BE/.venv/Scripts/Activate.ps1
python -m uvicorn BE.app:app --host 0.0.0.0 --port 8000
python -m pytest BE -q -o cache_dir=BE/.pytest_cache
```

Production chỉ cần `BE/requirements.txt`. Phiên bản đã kiểm tra trực tiếp metadata chính thức `https://pypi.org/pypi/{package}/json`: fastapi 0.128.8, uvicorn 0.34.0, pydantic 2.12.5, pytest 8.4.2, httpx 0.28.1. OpenAPI tương tác ở `/docs`.

Biến môi trường (đặt trước khi chạy):

- `KANNA_DB_PATH`: đường dẫn SQLite; mặc định `BE/data/kanna.sqlite3` được gitignore. Thư mục tự tạo. Dùng file, không dùng `:memory:` vì mỗi transaction có connection riêng.
- `KANNA_CORS_ORIGINS`: danh sách origin cách nhau bằng dấu phẩy, ví dụ `http://localhost:8080,http://localhost:3000`; mặc định tắt CORS.
- `KANNA_TOKEN_TTL_SECONDS`: tuổi thọ token, mặc định 2592000 (30 ngày), số nguyên dương.
- `KANNA_AUTH_RATE_LIMIT`: số lần gọi register + login / IP / cửa sổ 60 giây, mặc định 20, số nguyên dương. Lưu SQLite nên dùng chung giữa các worker và tồn tại sau restart. Không tin X-Forwarded-For từ request; khi có reverse proxy chỉ cấu hình trusted proxy của Uvicorn cho proxy thực tế.

Triển khai Internet cần HTTPS tại reverse proxy. Không log bearer/password; giới hạn quyền đọc file DB và backup cả DB. Token ngẫu nhiên 256 bit, chỉ SHA-256 token lưu SQLite. Mật khẩu PBKDF2-HMAC-SHA256 600000 vòng, salt ngẫu nhiên riêng 16 byte, so sánh constant time. Token hết hạn bị từ chối; logout thu hồi token hiện tại.

## Contract chính xác

Mọi request/response JSON UTF-8. Trường không biết bị từ chối. Số nguyên strict, không nhận boolean/string thay số. UUID chuẩn 36 ký tự được chuẩn hóa chữ thường. `long` trong [0, 9223372036854775807].

- `GET /api/v1/health` → 200 `{"status":"ok"}` (kiểm tra DB).
- `POST /api/v1/auth/register` body `{"email":"you@example.com","password":"password-example","name":"Tên"}` → 200 `{"user":{"id":"UUID","email":"you@example.com","name":"Tên"},"accessToken":"opaque-token"}`.
- `POST /api/v1/auth/login` body `{"email":"you@example.com","password":"password-example"}` → cùng response register.
- Email trim + lowercase, 3–254 ký tự, kiểm tra cú pháp cơ bản; password 8–256 ký tự; name người dùng trim, 1–100 ký tự, không trắng.
- `POST /api/v1/auth/logout`, header `Authorization: Bearer <token>` → 204, không body.
- `POST /api/v1/sync`, cùng bearer header, body và response dưới đây.

```json
{
  "cursor": 0,
  "changes": [{
    "id": "47e9722a-870b-44d5-9f23-735dc8bd59d5",
    "baseVersion": 0,
    "mutationId": "c3c9b71a-aef7-42bb-a6ee-53515f92cab5",
    "deleted": false,
    "payload": {
      "name": "Đọc sách", "icon": "book", "color": 4281558681,
      "goalValue": 10, "goalUnit": "trang", "frequency": "Hàng ngày",
      "repeatDays": null, "reminderTime": "20:00", "startTime": null,
      "endTime": null, "habitType": "BUILD", "createdAt": 1700000000000,
      "completions": [{"date": "2026-11-16", "value": 10}],
      "logs": [{"id": "local-log-1", "actionTime": 1700000000000,
        "targetDate": "2026-11-16", "delta": 10, "newValue": 10}]
    }
  }]
}
```

```json
{
  "cursor": 1,
  "hasMore": false,
  "records": [{"id":"47e9722a-870b-44d5-9f23-735dc8bd59d5","version":1,"deleted":false,"payload":{}}],
  "accepted": [{"id":"47e9722a-870b-44d5-9f23-735dc8bd59d5","mutationId":"c3c9b71a-aef7-42bb-a6ee-53515f92cab5","version":1}],
  "conflicts": []
}
```

Trong ví dụ response, `{}` là viết tắt cho payload đầy đủ như request, với các trường optional mặc định được thêm vào; server không trả payload rỗng cho record sống. `records` và `conflicts` có cùng shape `{id,version,deleted,payload}`. `accepted` xác nhận mutation (có thể nằm ngoài trang records hiện tại).

Payload là toàn bộ snapshot của một habit, gồm completions/logs; không merge từng trường:

- `name` 1–200, `icon` 1–100 ký tự, không toàn khoảng trắng; `goalUnit` 0–100 ký tự, cho phép chuỗi rỗng. Đơn vị do người dùng nhập được giữ nguyên, không trim hoặc dịch. `color` số nguyên signed 64 bit.
- `goalValue` số nguyên 1..2147483647 cho `BUILD`, 0..2147483647 cho giới hạn `QUIT`; `habitType` bắt buộc `BUILD` hoặc `QUIT`; `createdAt` millis không âm (long).
- `frequency` đúng một trong `Hàng ngày`, `Tùy chỉnh`, `Ngày cụ thể`. `repeatDays` optional/null/chuỗi rỗng, tối đa 4096 ký tự. Khi có giá trị: custom là chuỗi ngày trong tuần `1,3,7` (thứ Hai = 1), specific là `2026-11-16,2026-11-17`. Không trùng hoặc chứa khoảng trắng. Daily phải bỏ/null/rỗng.
- `reminderTime`, `startTime`, `endTime` optional/null, khi có phải đúng `HH:mm`, 00:00–23:59. Không bắt thứ tự start/end để hỗ trợ lịch qua nửa đêm.
- `pauseFrom` và `pauseUntil` là cặp ngày ISO tùy chọn, tính cả ngày đầu và cuối. `archivedFrom` là ngày ISO tùy chọn, tính từ ngày lưu trữ.
- `completions`, `logs` optional, mặc định `[]`, mỗi mảng tối đa 4000 phần tử. Completion date đúng ngày lịch `YYYY-MM-DD`, duy nhất mỗi habit, value 0..2147483647. Log id chuỗi 1–128 duy nhất mỗi habit, actionTime millis long, targetDate ngày ISO, delta signed 32 bit, newValue 0..2147483647.
- Payload đã chuẩn hóa tối đa 512 KiB UTF-8; request tối đa 2 MiB kể cả transfer chunked; tối đa 200 changes. Response records tối đa 20 (tối đa 10 MiB payload cộng overhead). Toàn bộ conflicts vẫn được trả, tối đa 200, nên tổng response có thể lớn hơn 10 MiB.

## Quy tắc sync và phân trang

Mỗi user có sequence riêng tăng đúng 1 cho mỗi mutation được chấp nhận mới; version record bằng sequence khi ghi. Dữ liệu và mutation phân vùng bằng owner từ token; không nhận owner từ client. Record mới cần baseVersion=0. Update/delete/khôi phục cần đúng version hiện tại, kể cả tombstone. Delete gửi `deleted:true,payload:null`; record sống gửi `deleted:false,payload:<đầy đủ>`. Tombstone giữ vô thời hạn để thiết bị offline không hồi sinh dữ liệu cũ.

Sai baseVersion trả HTTP 200, thêm bản server vào conflicts, không overwrite hoặc tăng sequence. Record chưa tồn tại nhưng baseVersion khác 0 trả conflict `{id,version:0,deleted:true,payload:null}` (sentinel; chưa tạo tombstone).

Mutation ID duy nhất trong phạm vi user. Gửi lại cùng ID và cùng change đã chuẩn hóa trả lại accepted/conflict gốc, kể cả restart hoặc record đã thay đổi tiếp. Conflict replay có thể cũ: records là nguồn snapshot mới để reconcile. Muốn sửa conflict phải tải/merge thủ công rồi tạo mutationId mới và baseVersion mới. Tái sử dụng mutationId cho nội dung khác → 409 và rollback toàn bộ batch. Thứ tự changes trong batch có ý nghĩa. Receipt idempotency và record commit cùng transaction; receipt/tombstone không tự xóa.

Cursor là mốc tải xuống, độc lập accepted. Server xử lý changes rồi lấy snapshot SQLite của các record hiện tại có version > cursor, sắp tăng version, tối đa 20. Nếu còn trang sau, cursor = version cuối trang; nếu hết, cursor = sequence snapshot. Vì chỉ cần trạng thái mới nhất, nhiều update của cùng habit được gộp thành record mới nhất, không phải event history. Concurrent write chỉ xuất hiện ở lần gọi sau, không bị nhảy qua cursor. Toàn bộ CAS, receipts, snapshot và cursor trong cùng `BEGIN IMMEDIATE` transaction.

Client áp dụng records theo version tăng, không thay local version mới bằng version thấp hơn. Lưu cursor sau khi áp dụng bền vững cả trang. Xóa pending mutation dựa trên accepted (không dựa vào cursor). Sau mỗi upload, tải thêm bằng `{cursor:<cursor trả về>,changes:[]}` đến khi `hasMore:false`. Không tự nhảy cursor đến version trong accepted vì sẽ bỏ qua record khác. Cursor lớn hơn sequence → 409; phục hồi bằng tải từ 0 và reconcile pending changes.

Response bổ sung `hasMore:boolean`: true khi còn record sau trang, false khi hết. Server luôn trả trường này; client có thể mặc định false nếu làm việc với server cũ không trả trường. Không có tham số pageSize; giới hạn trang cố định 20. Client giới hạn upload 50 changes và khoảng 512 KiB serialized (cho phép một record lớn hơn); server nhận tối đa 200 changes trong request 2 MiB. `accepted` và toàn bộ `conflicts` của batch luôn được trả, không bị cắt theo trang records.

Lỗi: 401 thiếu/sai/hết hạn token hoặc login sai; 409 email trùng/cursor vượt sequence/mutationId đổi nội dung; 413 request lớn; 422 validation; 429 auth rate limit (`Retry-After:60`). Lỗi 4xx không áp dụng một phần changes. SQLite serialize write để CAS chắc chắn giữa nhiều worker; backend phù hợp tải nhỏ/vừa, file DB trên local disk.
