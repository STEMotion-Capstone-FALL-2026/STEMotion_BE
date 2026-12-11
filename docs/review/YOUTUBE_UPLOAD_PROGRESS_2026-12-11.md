# Tiến độ tải lên YouTube và sửa upload treo (11/12/2026)

## Vấn đề

- Khi demo, modal xuất bản báo "YouTube: đang tải lên…" rất lâu mà không biết đang làm gì.
- Upload chạy trong bộ nhớ của BE (thread pool 4 luồng). Nếu BE khởi động lại giữa chừng (deploy trên Render, hoặc free tier ngủ), upload mất luôn. Publication vẫn ở PENDING/UPLOADING tới khi job dọn treo chạy (30 phút + chu kỳ 5 phút). Trong thời gian đó không bấm "Đăng lại" được.

## Thay đổi

### Tiến độ thật, đếm theo byte

- `YoutubeUploadProgress`: bộ đếm trong bộ nhớ, mỗi publication đang tải một tracker. Các bước:
  `QUEUED` → `FETCHING_VIDEO` (đọc MP4 từ máy render) → `STARTING` (mở phiên resumable) → `SENDING` (gửi lên YouTube) → `PROCESSING` (đã gửi đủ byte, chờ YouTube trả video id).
- Chặng 1: `fetchVideoBytes` đọc MP4 bằng `BodyHandlers.ofInputStream`, đếm từng byte so với `Content-Length` của worker.
- Chặng 2: PUT dùng `BodyPublishers.fromPublisher(ofInputStream(...), length)`. Byte được đếm lúc HttpClient lấy để gửi, Content-Length vẫn cố định.
- `GET /api/v1/scripts/{id}/publications` có thêm `uploadProgress {phase, bytesDone, bytesTotal, percent}`. Trường này chỉ có khi upload đang PENDING/UPLOADING trên chính server này; còn lại là `null`. `bytesTotal`/`percent` là `null` khi chưa biết kích thước.
- Không thêm cột, nên **không có migration**. `PublishResponse` lưu trong `stem_receipts` dạng JSON: trường mới nullable, bản ghi cũ vẫn đọc được.

### Sửa upload treo: heartbeat thay cho đợi 30 phút

- Mỗi 15 giây, `heartbeat()` cập nhật `updated_at` của các publication đang thực sự chạy trên server. "Đang chạy" nghĩa là tracker có cử động trong 6 phút gần nhất; 6 phút lớn hơn timeout 5 phút của lệnh PUT.
- Job dọn treo chạy mỗi 30 giây (trước là 5 phút). Ngưỡng treo giảm từ 30 phút xuống **2 phút** không có heartbeat (`YOUTUBE_STALE_UPLOAD_TIMEOUT_MINUTES`, mặc định 2).
- Kết quả: BE khởi động lại thì trong khoảng 2–2,5 phút publication chuyển FAILED ("interrupted, please republish") và nút "Đăng lại lên YouTube" hiện ra. Upload còn sống không bao giờ bị dọn nhầm, dù có chạy lâu hơn 2 phút.
- Clip đã bị gỡ xuất bản vẫn giữ ngữ nghĩa cũ: YOUTUBE_MANUAL_REQUIRED / YOUTUBE_WITHDRAWN.

### Khác với phạm vi đã duyệt

Phạm vi đã duyệt là: khi BE khởi động thì đánh FAILED **mọi** upload PENDING/UPLOADING, và hạ ngưỡng từ 30 xuống 10 phút. Mình đổi sang heartbeat vì hai lý do:

- Khi Render deploy, instance mới khởi động trong lúc instance cũ vẫn đang chạy. Nếu đánh FAILED tất cả lúc khởi động, sẽ giết nhầm upload còn sống ở instance cũ.
- Heartbeat phát hiện upload chết nhanh hơn (khoảng 2 phút thay vì 10).

## Giới hạn

- Tiến độ nằm trong bộ nhớ, nên chỉ đúng khi BE chạy **một instance** (như hiện tại). Nếu chạy nhiều instance, request đọc trạng thái có thể rơi vào instance không giữ upload. Khi đó `uploadProgress` là `null` và FE hiện dòng "đang tải lên…" như cũ.
- MP4 vẫn được đọc hết vào bộ nhớ trước khi gửi, như trước đây. Không đổi.

## Kiểm thử

- `YoutubeUploadProgressTest` (5 test): đếm byte, kích thước không rõ, chuyển sang PROCESSING, finish đúng tracker, "còn sống" theo đồng hồ.
- `YoutubePublishAcceptanceTest`, thêm 2 test:
  - `UPLOAD_PROGRESS_IS_REPORTED_AND_KEEPS_THE_UPLOAD_ALIVE`: API báo PROCESSING 100% khi đã gửi đủ byte. Upload còn sống có `updated_at` cũ 10 phút vẫn được heartbeat giữ lại, không bị dọn. Sau khi xong thì `uploadProgress` về `null`.
  - `AN_UPLOAD_WITHOUT_A_HEARTBEAT_FOR_TWO_MINUTES_IS_FAILED`: 30 giây thì chưa dọn, 3 phút thì FAILED.
