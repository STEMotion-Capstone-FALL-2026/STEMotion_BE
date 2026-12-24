# Đối chiếu sơ đồ, use case và quy tắc nghiệp vụ với code

Ngày 24/12/2026, theo code của nhánh `feat/defense-round-2-leader` (gói 1 đến 6 của kế hoạch bảo vệ lần 2).
Mỗi sơ đồ có một nguồn duy nhất trong `docs/report-sources/`. Muốn sửa sơ đồ thì sửa nguồn rồi tạo lại, không sửa ảnh.

## 1. Cách tự kiểm tra

Chạy trong `docs/report-sources/`:

| Lệnh | Kiểm tra điều gì |
|---|---|
| `python -X utf8 tools/check_diagrams.py ../../src/main/java diagrams` | Mọi tên lớp, hàm, thuộc tính, trạng thái, endpoint, mã lỗi ghi trong sơ đồ đều có trong code. Thiếu một tên là báo lỗi |
| `python -X utf8 tools/use_cases.py ../../src/main/java ../../../STEMotion_FE diagrams` | Mỗi use case trỏ tới hàm controller hoặc tệp giao diện có thật. Thiếu là dừng |
| `python -X utf8 tools/conceptual_erd.py schema/schema.json "diagrams/drawio/08 Conceptual ERD.drawio"` | Mỗi thực thể trỏ tới một bảng có thật. Thiếu là dừng |

Các lệnh này kiểm tra **tên**. Thứ tự bước và điều kiện rẽ nhánh thì người đọc phải so với hàm ở bảng dưới.

## 2. Từng sơ đồ và chỗ trong code

| Sơ đồ | Nguồn trong `diagrams/` | Bản draw.io | Chỗ trong code để so |
|---|---|---|---|
| Ngữ cảnh | `context_svg.py` | 01 | `integration/client/`, `domain/notification/ConfiguredNotificationSender` |
| Use case (77) | `use-cases.md`, tạo từ `tools/use_cases.py` | 02 | Cột "Code" của từng use case trong `use-cases.md` |
| Hoạt động tổng quát | `r3-act-overall.mmd` | 03, trang 1 | Các dòng WF-01 đến WF-04 bên dưới |
| WF-01 Lập tổ | `r3-act-wf01.mmd` | 03, trang 2 | `WorkspaceApplicationService.approve`, `WorkspaceMembershipService.place` và `seatOnSignIn` |
| WF-02 Viết và duyệt kịch bản | `r3-act-wf02.mmd` | 03, trang 3 | `ScriptService.submitForReview`, `approve`, `requestChanges` |
| WF-03 Sản xuất và kết xuất | `r3-act-wf03.mmd` | 03, trang 4 | `NarrationToolsService.syncDurations`, `RenderService.start` và `applyCallback`, `FeedbackService.submitForVideoReview` |
| WF-04 Duyệt video và xuất bản | `r3-act-wf04.mmd` | 03, trang 5 | `FeedbackService.approveVideo` và `sendBackToProduction`, `PublishService.publish`, `PublicationWithdrawalService.withdraw` |
| Trạng thái kịch bản, video, tổ | `r3-sm-*.mmd` | 04 | Các enum trong `core/enums/StemEnums.java` |
| Luồng màn hình | `r3-screenflow.mmd` | 05 | `STEMotion_FE/src/App.tsx`, `STEMotion_FE/src/components/` |
| Thành phần | `r4-component.mmd` | 06 | `RenderServiceClient`, `AiGateway`, `CommentAttachments` |
| Triển khai | `r4-deployment.mmd` | 07 | `docker-compose.home.yml`, `STEMotion_RENDER/scripts/start-home-worker.bat` |
| ERD khái niệm | `tools/conceptual_erd.py` | 08 | `schema/schema.md` |
| ERD logic, 7 nhóm, đủ 43 bảng | `schema/schema.json` | 09, trang 1 đến 7 | `src/main/resources/db/migration`, V1 đến V39 |
| Lớp: thực thể; dịch vụ và quy tắc | `r4-class-core.mmd` | 10, trang 1 và 2 | Các lớp cùng tên |
| Tuần tự (11) | `r4-seq-*.mmd` | 11, trang 1 đến 11 | Tên hàm ghi trên từng mũi tên |
| Thuật toán khớp thời lượng | `r4-algo-sync.mmd` | 12 | `NarrationToolsService.syncDurations` và `/sync-durations` của RENDER |

Số liệu tạo từ code, không gõ tay: 43 bảng (`schema/schema.md`), 138 endpoint kèm quyền (`schema/api_endpoints.md`, khớp với `docs/api/openapi.json` xuất từ API đang chạy), 77 use case (`diagrams/use-cases.md`).

## 3. Use case đăng nhập đã tách

| Mã | Use case | Khác nhau ở đâu |
|---|---|---|
| UC-01 | Đăng nhập bằng tài khoản | Admin cấp tên đăng nhập và mật khẩu tạm; lần đầu phải đổi mật khẩu |
| UC-75 | Đăng nhập bằng Google | Gmail phải nằm trong danh sách cho phép; lần đầu thì tạo tài khoản và nhận chỗ đang giữ trong tổ |

UC-74 đã gộp vào UC-73 và số này không dùng lại. Use case mới: UC-76 nhập kịch bản từ Excel, UC-77 đính kèm tệp vào góp ý, UC-78 kết nối kênh YouTube.

## 4. Quy tắc nghiệp vụ mới hoặc đã đổi

| Mã | Nội dung | Nơi thực thi | Test |
|---|---|---|---|
| BR-02 (đổi) | Leader tự thêm, tạm ngưng, gỡ thành viên và chuyển quyền. Admin chỉ chỉ định Leader khi tổ không còn Leader làm việc được | `WorkspaceService` (403 `LEADER_MANAGES_MEMBERS`) | `WorkspaceMemberAccessTest`, `WorkspaceServiceTest` |
| BR-30 (đổi) | Leader vào dự án của tổ mình không phải chờ duyệt. Không ai được duyệt nội dung mình đã viết hoặc sản xuất, kể cả Admin | `ProjectCollabService`, `ReviewIndependenceGuard` (403 `SELF_REVIEW_FORBIDDEN`) | `CollabPostgresTest`, `ReviewIntegrityPostgresTest` |
| BR-37 (đổi) | Duyệt đơn là mở tổ ngay trong một giao dịch; vướng một người thì không mở gì cả (409) | `WorkspaceApplicationService.approve` | `WorkspaceApplicationPostgresTest` |
| BR-39 (mới) | Mỗi dự án dạy đúng một yêu cầu cần đạt của CTGDPT 2018; môn và lớp đi theo và bị khóa | `CurriculumCatalog`, `ScriptService` (400 `CURRICULUM_LOCKED`) | `CurriculumCatalogTest`, `DraftRevisionTest` |
| BR-40 (mới) | Gmail chưa có tài khoản được giữ chỗ, tối đa 15 chỗ một tổ; nhận chỗ ở lần đăng nhập Google đầu tiên | `WorkspaceMembershipService` | `WorkspaceMembershipPostgresTest` |
| BR-41 (mới) | Excel nhập tất cả hoặc không nhập gì; xem trước rồi mới áp dụng; .xlsx tối đa 2 MB | `ScriptWorkbookService` | `WorkbookSheetsTest`, E2E `wf12-files` |
| BR-42 (mới) | Góp ý đính kèm được .docx, .pdf, .png, .jpg tối đa 10 MB; chỉ người trong dự án tải được | `CommentAttachments` | `CommentAttachmentsTest`, E2E `wf12-files` |

## 5. Chỗ báo cáo nộp ngày 08/12 ghi khác code

Đã sửa trong bộ sơ đồ này và phải sửa trong Report 3, 4, 6, 7:

1. Producer gửi duyệt được khi chưa có MP4, miễn là giọng đọc đã khớp (BR-38). Reviewer duyệt thì hệ thống mới kết xuất.
2. Kết xuất xong, video tự chuyển sang `IN_QA`; không có bước gửi duyệt riêng.
3. Video đã duyệt mà kết xuất hỏng thì vẫn giữ `APPROVED`; kết xuất lại được, không phải duyệt lại.
4. Thu hồi video sẽ đặt video YouTube về riêng tư và chặn tệp trên máy kết xuất.
5. MP4 và tệp đính kèm nằm trong MinIO.
6. Kết xuất luôn là 1080p, 30 khung hình mỗi giây; không có lựa chọn 720p hay 1440p.
7. Nhật ký AI chỉ có `SUCCEEDED` và `FAILED`; không có `REFUSED`.
8. Gửi kịch bản không đạt kiểm tra STEM trả mã `STEM_VALIDATION_FAILED`.
9. Tiến trình bài học STEM dẫn sai mục của hai công văn. Đúng là Công văn 3089/BGDĐT-GDTrH mục III.1.b (8 bước trong 5 hoạt động) và Công văn 909/BGDĐT-GDTH mục II.2.a.
10. Khớp thời lượng theo giọng đọc: số khung hình làm tròn lên. `/sync-durations` đặt cảnh đúng bằng độ dài cần có; lúc kết xuất thì giữ độ dài Producer đã đặt và chỉ kéo dài cảnh nào giọng đọc không vừa (`narrationFrames`, `fitSceneToNarration`).

## 6. Bộ sơ đồ cũ

`docs/diagrams/` là bộ vẽ trước tháng 12, chỉ giữ để tra lịch sử. Không dùng để trả lời hội đồng.
