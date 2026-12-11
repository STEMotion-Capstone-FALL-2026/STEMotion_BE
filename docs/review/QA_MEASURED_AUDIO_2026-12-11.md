# QA dùng độ dài audio thật khi Whisper căn thất bại (11/12/2026)

Nhánh BE: `fix/qa-measured-audio-20261211`.

## Sự cố

Clip "Định luật Ôm & Mạch điện kín — KHTN Lớp 8" (project `493a0db2…`, trạng thái `APPROVED`) không xuất bản được.
Server báo "Kiểm tra tự động chưa đạt (1 lỗi)" với nội dung:

> Lời thoại phân cảnh "Thực nghiệm mối liên hệ U - I (R = 10 Ω)" cần ~17.7s nhưng chỉ có 15.0s.

Tra DB production ngày 11/12/2026 (chỉ đọc, transaction read-only, kết thúc bằng ROLLBACK):

| Thời điểm | Sự kiện |
|---|---|
| 02/12 12:39 | Kịch bản được duyệt |
| 02/12 17:28 | Render thành công (job `86a72df3…`, composition revision 37) |
| 03/12 03:11 | Clip được duyệt, **trước** khi có cổng QA lúc duyệt (04/12, xem `VIDEO_QA_GATE_2026-12-04.md`) |

`captionSync` của clip ghi cho cảnh 4: `status: FAILED` ("alignment 422: Invalid word timestamps"),
`audioSec: 12.48`, `sceneSec: 13.1`. Giọng đọc thật vừa trong cảnh, nên video không bị cắt chữ.
Composition không có `captionWords` ở cảnh nào: producer chưa chạy đồng bộ thời lượng theo giọng đọc.
Input của lần render khớp composition revision 37, nên dữ liệu lúc duyệt và lúc render không lệch nhau.

## Nguyên nhân

`ClipQaService.renderedSpeechEnd` chỉ nhận các cảnh có `status: ALIGNED`. Cảnh căn thất bại bị bỏ qua.
Vì composition cũng không có `captionWords`, `checkNarrationPacing` quay về ước lượng 2,2 từ/giây:
39 từ ÷ 2,2 = 17,7s, lớn hơn 15s (450 frame) nên báo FAIL. Trong khi đó số đo thật `audioSec` nằm ngay
trong cùng báo cáo thì không được dùng.

Hằng số 2,2 từ/giây chậm hơn giọng TTS thật nhiều. Đo trên chính clip này: cảnh 1 đọc khoảng 4,2 từ/giây,
cảnh 4 khoảng 3,1 từ/giây. Vì vậy mỗi khi không có số đo, ước lượng gần như luôn báo cảnh thiếu thời gian.

## Thay đổi

`ClipQaService`:

- `renderedSpeechEnd` đổi thành `renderedSpeech`, trả về `MeasuredSpeech(endSec, sceneSec, fromAudio)` cho mỗi cảnh:
  - Whisper căn được (`ALIGNED` và có `lastWordEnd`): giữ như cũ, CAPTION_SYNC báo nếu vượt cảnh.
  - Whisper căn thất bại hoặc bị bỏ qua, nhưng có `audioSec > 0` và `sceneSec`: dùng `audioSec` làm số đo.
  - Không có số đo nào: vẫn dùng ước lượng như cũ.
- `checkNarrationPacing`: cảnh đo bằng audio sẽ FAIL `NARRATION_PACING` nếu `audioSec > sceneSec + 0,05s`,
  với thông báo "Giọng đọc phân cảnh … dài Xs nhưng phân cảnh trong video chỉ có Ys.". Trước đây không có kiểm tra
  nào bắt được audio dài hơn cảnh khi Whisper căn thất bại.
- Cảnh căn thất bại vẫn bị cảnh báo `CAPTION_SYNC` WARN như cũ.
- QA lúc duyệt (`runOnComposition`) không đổi: nó không đọc gì từ bản render.

`audioSec` do worker ghi (`STEMotion_RENDER/src/captions.ts`): độ dài đoạn audio TTS của cảnh, có cả khi
căn phụ đề thất bại. `sceneSec` là độ dài cảnh trong MP4 (`durationInFrames / fps` của input render).
Không đổi API, không có migration, không đổi FE.

## Test

Thêm vào `ClipQaServiceTest`:

- `unalignedSceneUsesTheMeasuredAudio`: dựng lại đúng số liệu production (39 từ, cảnh 15s, audio 12,48s,
  cảnh trong MP4 13,1s, căn 422). Không có `NARRATION_PACING`, `failCount = 0`, vẫn có `CAPTION_SYNC` WARN.
- `unalignedAudioPastTheSceneFails`: audio 14,2s trong cảnh 13,1s thì FAIL, dù ước lượng 2,2 từ/giây cho qua.
- `unalignedSceneWithoutAudioKeepsTheEstimate`: không có `audioSec` thì vẫn dùng ước lượng.

## Sau khi deploy

Clip `493a0db2…` sẽ qua QA khi bấm xuất bản lại, không cần trả về sản xuất. QA chạy lại mỗi lần xuất bản
nên không cần sửa dữ liệu, và không được chạy SQL nào.

## Chưa làm

- Hằng số 2,2 từ/giây chưa được hiệu chỉnh theo giọng TTS thật. Có thể làm riêng nếu nhóm muốn.
- Lỗ hổng CAPTION_SYNC (chỉ đo được sau render, dung sai 0,05s) vẫn còn như đã nêu, chưa xử lý ở nhánh này.
