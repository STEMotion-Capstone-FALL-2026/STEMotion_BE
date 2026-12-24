# Vá lỗ hổng nghiệp vụ, 03/12/2026 (FA26SE054)

> Đã đổi ngày 23/12/2026: BR-02 không còn là quyền của Admin. Leader thêm, tạm ngưng, gỡ thành viên và chuyển quyền Leader;
> Admin chỉ chỉ định Leader khi tổ không còn Leader làm việc được. Các quy tắc còn lại trong tài liệu này vẫn đúng. Xem `DOI_CHIEU_SO_DO_2026-12-24.md`.

Báo cáo tổng kết của đợt vá theo bàn giao `HANDOFF_BUSINESS_HARDENING_2026-12-03.md`.

| Mục | Trạng thái |
|---|---|
| Nhánh | `fix/business-hardening-20261203` ở cả `STEMotion_BE` và `STEMotion_FE`; đã gộp `origin/main` vào trước khi mở PR |
| Commit, push, merge | BE: commit `7fab42a`, merge `main` ở `9b3983e`, sửa test `474b407`; đã merge vào `main` (PR #17). FE: commit `ad9fede`, merge `main` ở `438545e`; PR #13 |
| Migration production | `V30`, `V31` **đã áp** tay lên Supabase (03/12/2026) và đã kiểm (mục 7). Script nằm ở `docs/business-hardening/` |
| Deploy | BE đã deploy lên Render; readiness `UP`. FE deploy qua Vercel khi PR #13 merge |
| Đợt tiếp theo | Nhánh `fix/hardening-followup-20261203`: Phase A (R1 + R5, mục 11), Phase B (R3, mục 12), Phase C (R4, mục 13). Đã merge vào `main` của cả ba repo (BE PR #19, FE PR #15, RENDER PR #5) và đã deploy |
| Đồng bộ Report/slide | `docs/REPORT_SYNC_2026-12-04.md`: bản tổng hợp sau Phase C, thay cho mục 9 ở những chỗ khác nhau |
| Tài liệu Report/slide trong `FA26SE054_Final_by_report_*` | Không sửa. Câu chữ đề xuất ở mục 9 |

Các phase P1, P2, P3 đã được duyệt. P4 gồm chạy kiểm thử cuối, smoke WF-01 → WF-04 và viết tài liệu này.

## 1. Nhãn tạm

Theo bàn giao, đợt này không tự cấp mã BR/FR/UC/TC mới. Code, test và tài liệu dùng các nhãn tạm dưới đây; nhóm sẽ đánh số chính thức khi cập nhật Report.

| Nhãn | Nội dung | Gộp vào mã cũ (đề xuất) |
|---|---|---|
| `BR-NEW-A` | Vai trò cố định từ lúc vào workspace tới lúc rời. Vai trò ở project phải trùng vai trò ở workspace | BR-02, BR-04, BR-32 |
| `BR-NEW-B` | Người viết, nộp hoặc dựng nội dung không được quyết định trên nội dung đó, dù đang giữ vai trò gì, kể cả Admin | BR-30 |
| `BR-NEW-C` | Mỗi project chỉ nhận một quyết định tại một thời điểm. Hai quyết định đồng thời luôn cho đúng một kết quả | BR-30 (hoặc thành NFR) |
| `BR-NEW-D` | Workspace không bị xoá. Vòng đời `ACTIVE` / `INACTIVE` / `ARCHIVED`. Ngoài `ACTIVE` thì chỉ đọc | BR-16 (hoặc BR mới) |
| `BR-NEW-E` | Clip đã xuất bản gỡ được, bắt buộc có lý do. Đây là trạng thái cuối | BR-14 |
| `FR-NEW-A`, `UC-NEW-A` | Admin đổi trạng thái workspace | FR/UC mới |
| `FR-NEW-B`, `UC-NEW-B` | Gỡ xuất bản clip | FR/UC mới |
| `TR-NEW-1` … `TR-NEW-3` | Chuyển trạng thái mới của video (mục 9.3) | TR-19 … |
| `TC-NEW-01` … | Test case mới (mục 6.1) | TC-150 … |

## 2. Thay đổi và lý do

### 2.1 Lỗ hổng 1: đổi vai trò giữa chừng dẫn tới tự duyệt (P1)

**Lỗ hổng.** Leader được đổi vai trò thành viên. Một Writer có thể được đổi sang Reviewer rồi tự duyệt kịch bản mình viết. Admin cũng có thể vừa nộp vừa duyệt.

**Thay đổi.**

- **Vai trò cố định (`BR-NEW-A`).**
  - `PATCH /workspaces/{id}/members/{memberId}` không còn đổi được vai trò: gửi vai trò khác trả 409 `ROLE_LOCKED`, với mọi người kể cả Admin. Gửi lại đúng giá trị cũ không tính là thay đổi.
  - Trạng thái thành viên và cờ Leader vẫn chỉ Admin đổi được (giữ nguyên BR-02).
- **Thêm lại thành viên.** Người đã có hoạt động trong workspace chỉ được thêm lại với đúng vai trò đã dùng. Nếu không xác định được vai trò cũ thì cũng từ chối. Cả hai trường hợp trả 409 `ROLE_HISTORY_CONFLICT`.
- **Vai trò ở project.** Xin tham gia project với vai trò khác vai trò ở workspace trả 409 `ROLE_LOCKED`. Được phép bỏ trống vai trò; khi đó hệ thống lấy vai trò ở workspace.
- **Chặn tự duyệt (`BR-NEW-B`), lớp `ReviewIndependenceGuard`.**
  - Kiểm tra dựa trên việc ai thực sự đã làm gì, không dựa trên vai trò hiện tại.
  - Duyệt kịch bản: owner của project và mọi người đã nộp một phiên bản không được duyệt. Theo quyết định (c), không dùng `createdBy` của phiên bản: khi trả về, phiên bản kế tiếp được tạo dưới tên Reviewer, nên nếu dựa vào `createdBy` thì Reviewer sẽ tự chặn mình.
  - Duyệt video: người đã gửi clip đi duyệt không được duyệt hay trả về clip đó.
  - Admin không được miễn. Vi phạm trả 403 `SELF_REVIEW_FORBIDDEN`.
  - Giữ D08 (quyết định f): Leader kiêm Writer vẫn tự duyệt được **đề xuất** project của mình.
- **FE.**
  - `ManageMembersModal` hiện vai trò dạng nhãn kèm chú thích "Vai trò cố định từ lúc vào workspace". Không còn ô chọn vai trò.
  - Khi Admin thêm thành viên, ô vai trò ghi chú "Không đổi được sau khi thêm".
  - `ProjectTeamModal`, `LeaderDashboardModal`: theo luật vai trò ở project trùng vai trò ở workspace.

**Lý do.** Một khi vai trò không đổi được và bước kiểm dựa trên lịch sử thực, không còn đường nào để một người duyệt nội dung của chính mình, kể cả khi vai trò bị sửa thẳng trong DB.

### 2.2 Lỗ hổng 3: race khi ra quyết định duyệt (P1)

**Lỗ hổng.** Hai quyết định gửi cùng lúc (duyệt và yêu cầu sửa, hoặc hai lần duyệt video) đều đọc trạng thái cũ. Kết quả là lịch sử có hai quyết định, hoặc render bị kích hoạt hai lần.

**Thay đổi (`BR-NEW-C`).**

- Mọi thao tác đổi `scriptStatus`, `videoStatus` hoặc `archived` gọi `ScriptService.lockOrThrow` đầu tiên (`SELECT … FOR UPDATE`), trước mọi bước kiểm trạng thái.
- Thứ tự khoá cố định theo quyết định (d): project → script_version → workspace → composition → render_job.
- Request đến sau phải chờ, rồi đọc trạng thái mà request trước để lại.
- Chờ quá `app.project-lock-timeout` (mặc định 5 giây), hoặc Postgres huỷ do deadlock (mã 55P03, 40P01), thì trả 409 `PROJECT_BUSY` và không thay đổi gì. Client chỉ cần thử lại.

**Lý do.** Khoá dòng project tuần tự hoá mọi quyết định trên cùng một project. Kết quả luôn chỉ có một, lịch sử sạch, và chỉ một lần render.

### 2.3 Lỗ hổng 2: xoá workspace là xoá cứng (P2)

**Lỗ hổng.** `DELETE /workspaces/{id}` xoá workspace, và FK `ON DELETE CASCADE` kéo theo mọi project, phiên bản, clip, publication và lịch sử.

**Thay đổi (`BR-NEW-D`).**

- **Xoá workspace.** `DELETE /workspaces/{id}` bị gỡ và giờ trả 405.
- **Migration `V30`:**
  - Thêm `workspaces.status` (CHECK `ACTIVE`/`INACTIVE`/`ARCHIVED`, mặc định `ACTIVE`), `status_reason`, `status_changed_by`, `status_changed_at`.
  - FK `clip_projects.workspace_id → workspaces` đổi sang `ON DELETE RESTRICT`.
- **Endpoint mới `PATCH /workspaces/{id}/status`** với body `{status, reason}`, chỉ Admin.
  - Chuyển hợp lệ: `ACTIVE ↔ INACTIVE`, `ACTIVE`/`INACTIVE → ARCHIVED`, `ARCHIVED → ACTIVE` (quyết định a).
  - Bắt buộc lý do, trừ chiều `INACTIVE → ACTIVE`.
  - Chuyển không hợp lệ trả 409 `WORKSPACE_TRANSITION_NOT_ALLOWED`. Thiếu lý do trả 400 `WORKSPACE_STATUS_REASON_REQUIRED`.
  - Đang có render chạy thì không tạm ngưng hay lưu trữ được: 409 `WORKSPACE_RENDER_RUNNING`.
  - Khi đổi trạng thái, mọi project của workspace bị khoá trước, nên không có thao tác ghi nào lọt vào giữa.
- **Workspace `INACTIVE` hoặc `ARCHIVED` là chỉ đọc.**
  - Mọi thao tác ghi trả 409 `WORKSPACE_READ_ONLY`: tạo project, lưu nháp, nộp, duyệt, render, xuất bản, ghi chú, đề xuất, xin tham gia, kênh YouTube, gọi AI có gắn project.
  - Đọc vẫn mở.
  - Ngoại lệ: callback render (không được mất kết quả), huỷ render, gỡ xuất bản (P3, vì chỉ làm giảm phạm vi phát hành), và chuẩn bị thành viên khi `INACTIVE`. Khi `ARCHIVED`, thành viên và tên workspace bị đóng băng.
- **FE.**
  - `AdminPortal` có các nút "Tạm ngưng", "Lưu trữ", "Kích hoạt lại" và ô "Lý do đổi trạng thái".
  - Danh sách workspace ẩn workspace đã lưu trữ; ô "Hiện tổ đã lưu trữ" để hiện lại.
  - Workspace chỉ đọc có banner "Chỉ xem: không tạo, sửa, duyệt, render hay xuất bản được trong nhóm này."

**Lý do.** Dữ liệu sản xuất và lịch sử duyệt là bằng chứng nghiệp vụ, nên không được mất vì một lệnh xoá. Ở tầng DB, `RESTRICT` là chốt chặn cuối.

### 2.4 Lỗ hổng 4: không gỡ xuất bản được (P3)

**Lỗ hổng.** Một clip đã xuất bản mà phát hiện sai sót thì không có cách nào rút khỏi thư viện.

**Thay đổi (`BR-NEW-E`).**

- **Migration `V31`:**
  - `video_status` thêm `WITHDRAWN`.
  - `status_histories.from_status`/`to_status` thêm `WITHDRAWN`.
  - `contribution_events.event_type` thêm `PUBLICATION_WITHDRAWN`.
  - `publications` thêm `withdrawn_at`, `withdrawn_by`, `withdraw_reason`.
- **Endpoint mới `POST /scripts/{projectId}/withdraw`** với body `{reason}`.
  - Người được gỡ (quyết định b): Reviewer của project, Leader của workspace, Admin. Người khác nhận 403.
  - Lý do rỗng hoặc dài quá 2000 ký tự: 400 `WITHDRAW_REASON_REQUIRED`.
  - Clip chưa ở `PUBLISHED`: 409 `PROJECT_NOT_PUBLISHED`. Clip đã gỡ: 409 `PROJECT_WITHDRAWN`.
- **Các việc làm trong một transaction**, dưới khoá project:
  - Project chuyển sang `WITHDRAWN`.
  - Mỗi dòng `publications` ghi người gỡ, thời điểm và lý do. Dòng được giữ lại.
  - Lịch sử có thêm `PIPELINE_TRANSITION PUBLISHED → WITHDRAWN`, lý do ở cột `reason` (quyết định e).
  - Ghi một contribution `PUBLICATION_WITHDRAWN` và log audit.
- **`WITHDRAWN` là trạng thái cuối.**
  - Chỉ còn được lưu trữ project.
  - Render, duyệt, xuất bản hay gỡ lại đều trả 409 `PROJECT_WITHDRAWN`.
  - Muốn sửa thì lưu trữ project này và tạo project mới.
- **Ảnh hưởng tới các kênh phát hành:**
  - **Thư viện nội bộ:** clip biến mất ngay khỏi mọi truy vấn thư viện.
  - **LMS:** API thôi trả mã nhúng LMS cho clip.
  - **YouTube:** scope đang dùng không có quyền xoá video. Publication `UPLOADED` chuyển sang `WITHDRAW_MANUAL_REQUIRED` kèm đường dẫn để gỡ tay. Lượt tải lên đang chạy dở được worker chốt cùng cách khi xong. Publication chưa có gì trên kênh chuyển sang `WITHDRAWN`.
- **FE.** Thanh `WithdrawPublicationBar` trong studio:
  - Nút "Gỡ xuất bản" mở hộp thoại có cảnh báo về YouTube và LMS và ô lý do bắt buộc.
  - Clip đã gỡ hiện "Đã gỡ xuất bản…", kèm link "Mở video trên YouTube" nếu còn phải gỡ tay.
  - Dashboard có thêm tab "Đã gỡ xuất bản".

**Lý do.** Cần một đường rút nội dung sai có kiểm soát: có lý do, có vết, không xoá dữ liệu. Phần ngoài tầm hệ thống (YouTube, mã nhúng đã dán) được nêu rõ cho người dùng.

### 2.5 Lỗi phát hiện ở P4 và đã sửa

Smoke WF-03 phát hiện "Khớp giọng đọc" (`POST …/sync-durations`) trả 500 `LazyInitializationException`. Lỗi do P2 gây ra.

- **Nguyên nhân.**
  - `NarrationToolsService.syncDurations` đọc project trong transaction riêng, rồi mới gọi `requireActive` ở ngoài transaction.
  - Bước kiểm workspace mà P2 thêm vào lại đọc proxy lazy của `Workspace`, mà lúc đó session đã đóng.
- **Cách sửa.**
  - `ScriptService.requireWritableWorkspace(ClipProject)`: nếu proxy chưa được nạp thì đọc trạng thái workspace bằng truy vấn `workspaceStatusOfProject`. Id của workspace lấy từ proxy, không cần nạp.
  - Test hồi quy: `WorkspaceLifecyclePostgresTest.theCheckWorksOnADetachedProject`.
- Sau khi sửa, DS-03a "changes the theme and syncs durations" qua.

## 3. API thay đổi

| Method | Path | Trước | Sau | Quyền |
|---|---|---|---|---|
| PATCH | `/api/v1/workspaces/{id}/members/{memberId}` | Đổi vai trò (Leader, Admin), trạng thái, cờ Leader (Admin) | Chỉ đổi trạng thái và cờ Leader. Gửi vai trò khác: 409 `ROLE_LOCKED` | Admin |
| POST | `/api/v1/workspaces/{id}/members` | Thêm thành viên | Như cũ, thêm kiểm `ROLE_HISTORY_CONFLICT` | Admin |
| DELETE | `/api/v1/workspaces/{id}` | Xoá cứng workspace | **Đã gỡ**, trả 405 | – |
| PATCH | `/api/v1/workspaces/{id}/status` | – | **Mới.** `{status, reason}` | Admin |
| POST | `/api/v1/scripts/{projectId}/withdraw` | – | **Mới.** `{reason}` | Reviewer của project, Leader, Admin |
| POST | `/api/v1/projects/{id}/join-requests` | Chọn vai trò tuỳ ý | Vai trò phải trùng vai trò ở workspace, có thể bỏ trống | Thành viên workspace |
| GET | `/api/v1/scripts/{projectId}/publications` | Trả mã nhúng LMS | Clip đã gỡ: không trả mã nhúng; thêm `withdrawnAt`, `withdrawnByName`, `withdrawReason` (Phase A) | Như cũ |
| Mọi endpoint ghi gắn project hoặc workspace | | | 409 `WORKSPACE_READ_ONLY` khi workspace không ở `ACTIVE` | Như cũ |

## 4. Mã lỗi mới

Mọi mã trả theo envelope `{success:false, error:{code, message, details}}`. FE dịch mã sang tiếng Việt trong `apiClient.BUSINESS_RULE_MESSAGES`.

| Mã | HTTP | Khi nào | Nhãn |
|---|---|---|---|
| `ROLE_LOCKED` | 409 | Gửi vai trò khác cho thành viên workspace, hoặc xin vào project với vai trò khác vai trò ở workspace | BR-NEW-A |
| `ROLE_HISTORY_CONFLICT` | 409 | Thêm lại người đã có hoạt động với vai trò khác, hoặc khi không xác định được vai trò cũ | BR-NEW-A |
| `SELF_REVIEW_FORBIDDEN` | 403 | Người đã viết, nộp hoặc dựng nội dung đưa ra quyết định trên nội dung đó (kể cả Admin) | BR-NEW-B |
| `PROJECT_BUSY` | 409 | Không lấy được khoá project trong thời gian chờ, hoặc bị huỷ do deadlock. Không có gì thay đổi | BR-NEW-C |
| `WORKSPACE_READ_ONLY` | 409 | Ghi vào workspace `INACTIVE` hoặc `ARCHIVED`. Từ Phase A: cả `stem/validate`, và gọi `/api/v1/ai/**` khi người dùng chỉ có vai trò Writer/Producer trong workspace chỉ đọc | BR-NEW-D |
| `WORKSPACE_TRANSITION_NOT_ALLOWED` | 409 | Chuyển trạng thái workspace không hợp lệ (ví dụ `ARCHIVED → INACTIVE`) | BR-NEW-D |
| `WORKSPACE_STATUS_REASON_REQUIRED` | 400 | Đổi trạng thái workspace mà thiếu lý do (trừ `INACTIVE → ACTIVE`) | BR-NEW-D |
| `WORKSPACE_RENDER_RUNNING` | 409 | Tạm ngưng hoặc lưu trữ workspace khi có render đang chạy | BR-NEW-D |
| `PROJECT_WITHDRAWN` | 409 | Render, duyệt, xuất bản hay gỡ lại một clip đã gỡ | BR-NEW-E |
| `PROJECT_NOT_PUBLISHED` | 409 | Gỡ một clip chưa ở `PUBLISHED` | BR-NEW-E |
| `WITHDRAW_REASON_REQUIRED` | 400 | Gỡ xuất bản mà lý do rỗng hoặc dài quá 2000 ký tự | BR-NEW-E |

Trạng thái mới của `publications.upload_status` (YouTube) là `WITHDRAW_MANUAL_REQUIRED` và `WITHDRAWN`.

## 5. Migration

| File | Nội dung | Chạy lại được không |
|---|---|---|
| `src/main/resources/db/migration/V30__workspace_lifecycle.sql` | Cột `status*` của `workspaces` và CHECK. FK `clip_projects → workspaces` chuyển sang `ON DELETE RESTRICT` (khối `DO` tìm FK theo bảng; không thấy FK thì dừng hẳn) | Có (`IF NOT EXISTS`, drop rồi tạo lại) |
| `src/main/resources/db/migration/V31__publication_withdrawal.sql` | Bỏ rồi tạo lại các CHECK một cột của `clip_projects.video_status`, `status_histories.from_status`/`to_status`, `contribution_events.event_type`, giữ tên cũ và thêm giá trị mới. Thêm 3 cột `withdrawn_*` của `publications` | Có |
| `docs/business-hardening/V30_apply_production.sql` | Cùng nội dung V30, bọc `BEGIN`/`COMMIT`, có truy vấn kiểm tra trước và sau, và rollback | Có. Test `theProductionScriptsAreSafeToRunAgain` chạy hai lần |
| `docs/business-hardening/V31_apply_production.sql` | Như trên cho V31 | Có |

- Không sửa migration nào đã áp.
- Khoảng trống V23–V26 có từ trước; không lấp.
- Hai script production ghi rõ "NOT APPLIED BY CLAUDE".

## 6. Test

### 6.1 Test mới

Các nhãn `TC-NEW-xx` dưới đây là đề xuất để đưa vào Report 5.

| Nhãn | Test tự động | Kiểm điều gì | Nhãn luật |
|---|---|---|---|
| TC-NEW-01 | `ReviewIntegrityPostgresTest.writerCannotReviewOwnScriptThroughAChangedRole` | Writer đã nộp không thể duyệt, kể cả khi vai trò bị sửa trong DB | BR-NEW-B |
| TC-NEW-02 | `ReviewIntegrityPostgresTest.reviewerWhoReturnedAScriptReviewsTheNextVersion` | Reviewer đã trả về vẫn duyệt được phiên bản kế tiếp | BR-NEW-B |
| TC-NEW-03 | `ReviewIntegrityPostgresTest.adminReviewerWhoSubmittedIsRefused` | Admin kiêm Reviewer đã nộp thì bị từ chối | BR-NEW-B |
| TC-NEW-04 | `ReviewIntegrityPostgresTest.addingBackAfterActivityKeepsTheRole` | Người đã có hoạt động chỉ được thêm lại với đúng vai trò | BR-NEW-A |
| TC-NEW-05 | `ReviewIntegrityPostgresTest.producerCannotReviewOwnClip` | Producer gửi clip không thể duyệt hay trả về clip đó | BR-NEW-B |
| TC-NEW-06 | `ReviewIntegrityPostgresTest.concurrentScriptDecisionsLeaveOneDecision` | Duyệt và yêu cầu sửa cùng lúc: một bên thắng, lịch sử có một quyết định | BR-NEW-C |
| TC-NEW-07 | `ReviewIntegrityPostgresTest.secondDecisionWaitsForTheLockAndSeesTheNewState` | Quyết định thứ hai chờ, rồi đọc trạng thái mới | BR-NEW-C |
| TC-NEW-08 | `ReviewIntegrityPostgresTest.concurrentVideoApprovalsRenderOnce` | Hai lần duyệt video cùng lúc chỉ cho một lần render | BR-NEW-C |
| TC-NEW-09 | `ReviewIntegrityPostgresTest.approveVideoAndSendBackAtOnce` | Duyệt và trả video cùng lúc: một bên thắng | BR-NEW-C |
| TC-NEW-10 | `ReviewIntegrityPostgresTest.lockTimeoutEndsTheWait` | Hết thời gian chờ khoá thì dừng, không treo | BR-NEW-C |
| TC-NEW-11 | `WorkspaceLifecyclePostgresTest.newWorkspacesStartActive` | Workspace mới ở `ACTIVE`; DB từ chối trạng thái lạ | BR-NEW-D |
| TC-NEW-12 | `WorkspaceLifecyclePostgresTest.transitionsAndReasons` | Chuyển hợp lệ, chuyển bị cấm, lý do, cột audit | BR-NEW-D |
| TC-NEW-13 | `WorkspaceLifecyclePostgresTest.aRunningRenderBlocksPauseAndArchive` | Có render đang chạy thì không tạm ngưng hay lưu trữ được | BR-NEW-D |
| TC-NEW-14 | `WorkspaceLifecyclePostgresTest.aReadOnlyWorkspaceRefusesWritesButKeepsReads` | Chỉ đọc chặn mọi thao tác ghi, đọc vẫn mở, callback vẫn qua | BR-NEW-D |
| TC-NEW-15 | `WorkspaceLifecyclePostgresTest.seatsAreFrozenOnlyWhenArchived` | Thành viên chỉ bị đóng băng khi `ARCHIVED` | BR-NEW-D |
| TC-NEW-16 | `WorkspaceLifecyclePostgresTest.theDatabaseRefusesToDeleteAWorkspaceWithProjects` | DB chặn xoá dây chuyền | BR-NEW-D |
| TC-NEW-17 | `WorkspaceLifecyclePostgresTest.aStatusChangeWaitsForAWriteInFlight` | Đổi trạng thái chờ thao tác ghi đang chạy | BR-NEW-D, BR-NEW-C |
| TC-NEW-18 | `WorkspaceLifecyclePostgresTest.theCheckWorksOnADetachedProject` | Bước kiểm vẫn chạy khi project được đọc ngoài transaction (hồi quy P4) | BR-NEW-D |
| TC-NEW-19 | `WorkspaceLifecycleAccessTest` (3 test) | `DELETE` trả 405; Leader đổi trạng thái nhận 403; Admin qua được; thiếu `status` trả 400 | BR-NEW-D |
| TC-NEW-20 | `PublicationWithdrawalPostgresTest.aPublishedClipIsWithdrawnWithItsReasonAndHistory` | Gỡ có lý do, có lịch sử, có contribution, rời thư viện | BR-NEW-E |
| TC-NEW-21 | `PublicationWithdrawalPostgresTest.aReasonIsRequired` | Bắt buộc lý do | BR-NEW-E |
| TC-NEW-22 | `PublicationWithdrawalPostgresTest.onlyAPublishedClipIsWithdrawnAndOnlyOnce` | Chỉ clip đã xuất bản mới gỡ được, và chỉ gỡ một lần | BR-NEW-E |
| TC-NEW-23 | `PublicationWithdrawalPostgresTest.whoMayWithdraw` và `PublicationWithdrawalAccessTest` (2 test) | Reviewer, Leader, Admin được gỡ; Writer, Producer nhận 403 | BR-NEW-E |
| TC-NEW-24 | `PublicationWithdrawalPostgresTest.anUploadInFlightIsSettledAsWithdrawn` | Lượt tải YouTube đang chạy dở được chốt đúng sau khi gỡ | BR-NEW-E |
| TC-NEW-25 | `RenderRetryTest.aWithdrawnClipIsNotRenderedAgain`, `PublishAvailabilityTest.aWithdrawnClipIsNotPublishedAgain` | Clip đã gỡ không render hay xuất bản lại được | BR-NEW-E |
| TC-NEW-26 | `PublicationWithdrawalPostgresTest.theDatabaseAcceptsTheNewValuesOnly`, `…theProductionScriptsAreSafeToRunAgain` | CHECK mới đúng; script production chạy lại an toàn | BR-NEW-E, BR-NEW-D |
| TC-NEW-27 | FE `WithdrawPublicationBar.test.tsx` (5 test) | Nút chỉ hiện khi được phép; lý do bắt buộc; trạng thái sau khi gỡ | BR-NEW-E |
| TC-NEW-28 | `StatusHistoryServiceTest` (thêm ca `PUBLISHED→WITHDRAWN`, `WITHDRAWN→ARCHIVED`, 10 chuyển bị cấm, `withdrawnIsFinal`), `ClipProjectPipelineStatusTest.withdrawn` | Máy trạng thái | BR-NEW-E |
| TC-NEW-29 | e2e `wf01-team-setup.spec.ts` DS-01b (viết lại) | Leader thấy vai trò cố định; không đổi được (409 `ROLE_LOCKED`), không xoá được thành viên (403) | BR-NEW-A |

### 6.2 Test cũ đã đổi kỳ vọng

**BE (25 file).**

- **Theo luật mới về vai trò, workspace chỉ đọc và `WITHDRAWN`:** `GlobalExceptionHandlerTest`, `VideoStoryboardServiceTest`, `CollabPostgresTest`, `CompositionServiceTest`, `FrozenCompositionRenderTest`, `PublicationFlowTest`, `PublishAvailabilityTest`, `RenderContractTest`, `RenderRetryTest`, `StemOverlayRenderTest`, `ClipProjectPipelineStatusTest`, `StatusHistoryServiceTest`, `WebFirstReviewTest`, `DraftRevisionTest`, `ProjectArchiveTest`, `SceneIdentityTest`, `WorkspaceMemberAccessTest`, `WorkspaceServiceTest`, `PostgresConcurrencyTest`.
- **Số migration kỳ vọng tăng thêm 2:** `StemPostgresTest`, `StemRf11AcceptanceTest`, `StemFullContextRegressionTest`, `StemArtifactP5Test`, `StemP6HttpTest`.
- **Áp thêm V30 và V31 cho schema RF08:** `YoutubePublishAcceptanceTest`.

**FE.** `ManageMembersModal.test.tsx`, `AdminPortal.test.tsx`, `collab.test.tsx`, `workspaceService.test.ts`, `pipeline.test.ts`, `apiClient.test.ts`, và e2e `wf01-team-setup.spec.ts`.

### 6.3 Kết quả chạy ở P4

| Hạng mục | Lệnh | Kết quả |
|---|---|---|
| BE | `mvn -o clean verify` | BUILD SUCCESS: 726 test, 0 fail, 0 error, 17 skip (bằng số skip ở P2, P3; trong đó có `StemP6HttpTest` vì máy thiếu virtualenv Python) |
| FE unit | `npx vitest run` | 57 file, 358 test, 0 fail |
| FE build | `npm run build` | Thành công (`tsc` + `vite build`) |
| Smoke WF-01 | Playwright, backend `E2eServer` trên Postgres nhúng | 4/4 qua (gồm DS-01b viết lại) |
| Smoke WF-02 | như trên | 5/5 qua |
| Smoke WF-03 | như trên | DS-03a "theme + sync" qua (sau khi sửa lỗi ở 2.5); DS-03b 2/2 qua; DS-03a "renders the MP4" **lỗi có sẵn**, xem dưới |
| Smoke WF-04 | như trên | DS-04a "pins two notes" **lỗi có sẵn**, xem dưới; 4 test sau không chạy do chế độ serial |
| Smoke tạm "duyệt → xuất bản → gỡ" | Spec tạm ngoài repo (scratchpad), cùng `E2eServer` | 3/3 qua |

Spec tạm "duyệt → xuất bản → gỡ" thay cho phần đuôi WF-04. Nó kiểm:

- Producer không duyệt được clip mình dựng.
- Reviewer duyệt, Producer xuất bản.
- Producer gỡ nhận 403; thiếu lý do nhận 400 `WITHDRAW_REASON_REQUIRED`.
- Reviewer gỡ qua UI: nút "Gỡ xuất bản" → hộp thoại → nút xác nhận bị khoá khi chưa có lý do → "Đã gỡ xuất bản".
- Sau khi gỡ: clip không còn trong thư viện; gỡ lại nhận 409 `PROJECT_WITHDRAWN`; xuất bản và render nhận 409; publications không còn mã nhúng.
- Leader (Writer trong fixture) gỡ được, đúng quyết định (b).

**Hai lỗi e2e có sẵn, không do đợt này gây ra:**

1. **WF-03 DS-03a "renders the MP4".** Spec chờ chữ "Đang Chờ Reviewer Duyệt Clip", nhưng chữ này đã bị bỏ khỏi `src` ở commit `463c949` (29/11/2026). Màn hình hiện "Đang chờ duyệt" và "Chỉ đọc: Clip đang chờ thẩm định.". Trạng thái API đúng là `IN_QA`.
2. **WF-04 DS-04a "pins two notes".** Từ commit `2d272093` (30/11/2026), nút "Ghim Vào Clip" chỉ bật khi `<video>` đọc được metadata của MP4. `E2eServer` trả URL `https://e2e.example.org/…`, và khi bật YouTube giả thì trả chuỗi byte giả, không phải MP4 thật. Vì vậy nút luôn bị khoá trong môi trường e2e.

Hai spec này cần nhóm cập nhật riêng: sửa chữ chờ ở WF-03, và cho e2e một MP4 thật nhỏ hoặc một cách bật ghim. Đợt này không sửa vì ngoài phạm vi.

**Điều kiện chạy.** Trình duyệt Playwright chưa được cài, nên dùng Edge của máy qua biến `E2E_CHROMIUM_EXECUTABLE`. Tắt quay video và trace vì thiếu ffmpeg của Playwright. Không tải thêm gói nào.

## 7. Thứ tự deploy

Production chạy `ddl-auto: validate` và tắt Flyway. Backend mới map các cột của V30 và V31, nên **phải áp migration trước**, nếu không ứng dụng không khởi động.

1. **Sao lưu.** Tạo snapshot hoặc backup Supabase.
2. **Áp V30.** Chạy `docs/business-hardening/V30_apply_production.sql` trong Supabase SQL editor (hoặc psql) bằng tài khoản chủ schema. Đọc kết quả của phần kiểm tra trước và sau:
   - mọi workspace đều ở `ACTIVE`;
   - FK `clip_projects → workspaces` là `RESTRICT`.
3. **Áp V31.** Chạy `docs/business-hardening/V31_apply_production.sql`. Kiểm:
   - 4 CHECK được tạo lại có giá trị mới;
   - `publications` có 3 cột `withdrawn_*`.
4. **Deploy BE.** Kiểm `/actuator/health/readiness`.
5. **Deploy FE (Vercel).**
6. **Kiểm sau deploy, trên một workspace thử:**
   - đổi vai trò thành viên nhận 409 `ROLE_LOCKED`;
   - tạm ngưng rồi kích hoạt lại workspace;
   - gỡ một clip thử.

**Rollback.**

- Rollback BE và FE về bản trước. Bản cũ vẫn chạy được trên schema mới, vì chỉ thêm cột hoặc thêm giá trị CHECK; riêng `DELETE /workspaces` cũ sẽ bị FK `RESTRICT` chặn khi workspace còn project.
- Rollback schema chỉ khi thật cần: dùng khối rollback trong hai script (V31 trước, rồi V30).
- Không rollback V31 nếu đã có dòng `WITHDRAWN`.

Cả hai script vẫn ghi "NOT APPLIED BY CLAUDE": người dùng tự đọc và tự chạy.

## 8. Rủi ro và hạn chế còn lại

**Gỡ xuất bản**

| # | Hạn chế | Ảnh hưởng | Hướng xử lý |
|---|---|---|---|
| 1 | ~~Mã nhúng LMS đã dán vẫn phát được~~ | – | **Đã xử lý ở Phase C (mục 13)**: worker render cách ly file khi gỡ. Còn lại: file trên MinIO (URL ký có hạn) không bị chặn, hết hạn theo URL |
| 2 | ~~YouTube phải gỡ tay~~ | – | **Đã xử lý ở Phase C (mục 13)**: tự chuyển video sang riêng tư. Kênh kết nối trước Phase C phải kết nối lại một lần; tới lúc đó vẫn gỡ tay |
| 3 | Gỡ xuất bản vẫn được phép khi workspace chỉ đọc | Chủ ý: chỉ làm giảm phạm vi phát hành | – |
| 4 | ~~Project đã lưu trữ thì không gỡ được~~ | – | **Đã xử lý ở Phase A (mục 11)**: gỡ được, project vẫn ở trạng thái lưu trữ |
| 5 | ~~Màn hình clip đã gỡ chưa hiện lý do gỡ~~ | – | **Đã xử lý ở Phase A (mục 11)** |

**Workspace và vai trò**

| # | Hạn chế | Ảnh hưởng | Hướng xử lý |
|---|---|---|---|
| 6 | ~~`validate` STEM vẫn mở trong workspace chỉ đọc~~ | – | **Đã xử lý ở Phase A (mục 11)**: 409 `WORKSPACE_READ_ONLY` |
| 7 | ~~Các endpoint AI không gắn project chưa có bước chặn workspace chỉ đọc~~ | – | **Đã xử lý ở Phase A (mục 11)**: vai trò chỉ tính ở workspace `ACTIVE` |
| 8 | Lịch sử trạng thái workspace chỉ giữ lần đổi cuối (cộng log audit) | Truy vết kém hơn | Thêm bảng lịch sử |
| 9 | `workspace_members` vẫn `ON DELETE CASCADE` | Không còn API xoá workspace nên ít rủi ro | Đổi sang `RESTRICT` ở đợt sau |
| 10 | ~~Đổi trạng thái workspace khoá mọi project của workspace~~ | – | **Đã xử lý ở Phase B (mục 12)**: chỉ khoá dòng workspace |
| 11 | ~~Dữ liệu cũ có thể còn `project_members` lệch vai trò với workspace~~ | – | **Đã kiểm** trên Supabase trước khi deploy: 0 dòng |
| 12 | ~~Cờ `APP_STEM_ENABLED` trên production chưa rõ~~ | – | **Đã xác nhận** (03/12/2026): production đặt `APP_STEM_ENABLED=true` |

**Kiểm thử**

| # | Hạn chế | Ảnh hưởng | Hướng xử lý |
|---|---|---|---|
| 13 | ~~`YoutubePublishAcceptanceTest` chập chờn~~ | – | **Đã xử lý ở Phase A (mục 11)** |
| 14 | ~~Hai spec e2e lỗi có sẵn (mục 6.3)~~ | – | **Đã xử lý trên `main`** (commit `8ef4bb1`); E2E WF-03, WF-04 xanh trên CI |

## 9. Danh sách thay đổi tài liệu (đề xuất)

> **Lưu ý (04/12/2026):** mục này viết trước Phase A, B, C. Các câu về YouTube gỡ tay, mã nhúng LMS vẫn phát và slide 24 đã lỗi thời. Dùng `docs/REPORT_SYNC_2026-12-04.md` làm bản chính.

**Chưa sửa file nào trong `FA26SE054_Final_by_report_20261130`.**

- Câu chữ đề xuất viết bằng tiếng Anh theo giọng của Report.
- "Hiện tại" là câu đang có trong bản 30/11/2026, trích từ text của file .docx. Hãy tìm theo câu, không theo số trang.
- Các nhãn `*-NEW-*` cần được nhóm thay bằng mã chính thức.

### 9.1 Report 3 (SRS): luật nghiệp vụ

| Mã | Hiện tại | Đề xuất |
|---|---|---|
| BR-02 | Only an Admin adds or removes workspace members, changes a member status or appoints a leader; a Leader only assigns roles in their own workspace. | Only an Admin adds or removes workspace members, changes a member status or appoints a leader; nobody changes a member's role (BR-04). |
| BR-04 (Fact → Constraint) | A user belongs to a workspace at most once. | A user belongs to a workspace at most once, with one role that is fixed from joining to leaving; a user who has acted in the workspace is added back only with that role. *Source:* Team decision 03/12/2026. |
| BR-14 | Each publish target is used once per project; YouTube needs a connected workspace channel. | Each publish target is used once per project; YouTube needs a connected workspace channel. A Reviewer of the project, a Leader or an Admin may withdraw a published clip with a reason: it leaves the library at once and is never rendered, approved or published again; a YouTube video is removed by hand and an LMS embed code already pasted elsewhere keeps playing. *Exception (thêm):* a withdrawn clip is published again only as a new project. |
| BR-16 | Archiving keeps clips and publications; an archived project is read-only and hidden from lists. | Archiving keeps clips and publications; an archived project is read-only and hidden from lists. A workspace is never deleted: an Admin moves it between ACTIVE, INACTIVE and ARCHIVED with a reason (none is needed from INACTIVE back to ACTIVE); an INACTIVE or ARCHIVED workspace is read-only, and the database refuses to delete a workspace that has projects. |
| BR-30 | A project starts from an approved proposal; nobody approves their own script or video. | A project starts from an approved proposal; nobody decides on a script or video they wrote, submitted or produced, whatever role they hold and an Admin included. Decisions on one project are taken one at a time: of two simultaneous decisions exactly one applies. *Exception giữ nguyên:* A Writer who is a Leader approves their own proposal. |
| BR-32 | A participant's project role is fixed when approved; revoked participants keep their history but cannot write. | A participant's project role is their workspace role and is fixed when approved; revoked participants keep their history but cannot write, and may request again only with the same role. |

Nếu nhóm muốn tách luật mới thay vì mở rộng BR-16, BR-30, thì dùng:

- `BR-NEW-C` (Constraint): "Decisions on one project are serialised; a decision that cannot start within 5 s is refused and changes nothing."
- `BR-NEW-D` (Constraint): phần về workspace ở dòng BR-16 phía trên.

### 9.2 Report 3: yêu cầu chức năng, use case, phân quyền

**Yêu cầu chức năng**

- **FR-07**
  - Hiện tại: "Only an Admin shall add or remove members, change a member's status or appoint/revoke a leader (BR-02)."
  - Đề xuất: "Only an Admin shall add or remove members, change a member's status or appoint/revoke a leader; nobody, an Admin included, shall change a member's role (BR-02, BR-04)."
  - Kiểm chứng thêm: "Given any user, when it sends a different role for a member, then 409 ROLE_LOCKED and nothing changes."
- **FR-08 (viết lại)**
  - Hiện tại: "A Leader shall change members' roles inside their own workspace."
  - Đề xuất:
    - Actor: System.
    - Text: "The system shall keep each member's role fixed from joining the workspace to leaving it; a member who has acted in the workspace shall be added back only with the same role, and a project role shall equal the workspace role (BR-04, BR-32)."
    - Kiểm chứng: "Given a member who submitted a script as WRITER, when an Admin removes them and adds them back as REVIEWER, then 409 ROLE_HISTORY_CONFLICT and nothing is written; given a member who asks to join a project with a role other than their workspace role, then 409 ROLE_LOCKED."
- **FR-16:** giữ câu. Thêm: "A workspace is not deleted; see FR-NEW-A."
- **FR-NEW-A (mới, Must)**
  - Actor: Admin.
  - Text: "An Admin shall change a workspace status between ACTIVE, INACTIVE and ARCHIVED with a reason (not needed from INACTIVE back to ACTIVE); in INACTIVE or ARCHIVED every write in the workspace shall be refused with 409 WORKSPACE_READ_ONLY while reading stays open; a workspace with a render running shall not be paused or archived (BR-16)."
  - Kiểm chứng: "Given an ACTIVE workspace, when an Admin archives it with a reason, then it is ARCHIVED, its projects stay readable and a script submit gives 409 WORKSPACE_READ_ONLY; ARCHIVED to INACTIVE gives 409 WORKSPACE_TRANSITION_NOT_ALLOWED; a Leader gets 403; DELETE /workspaces/{id} gives 405."
- **FR-NEW-B (mới, Must)**
  - Actor: Reviewer, Leader, Admin.
  - Text: "A Reviewer of the project, a Leader of its workspace or an Admin shall withdraw a published clip with a reason; the clip leaves the library, its LMS embed code is no longer returned, it cannot be rendered, approved or published again, and an uploaded YouTube video is flagged for removal by hand (BR-14)."
  - Kiểm chứng: "Given a PUBLISHED clip, when its Reviewer withdraws it with a reason, then the video is WITHDRAWN, the history records PUBLISHED → WITHDRAWN with the reason, and the clip is not in the library; without a reason 400 WITHDRAW_REASON_REQUIRED; a Producer or a Writer gets 403; a second withdrawal, a render or a publish gives 409 PROJECT_WITHDRAWN."
- **FR-39, FR-40:** thêm vào cuối kiểm chứng: "A withdrawn clip is refused (FR-NEW-B)."
- **FR-45, phần kiểm chứng**
  - Hiện tại: "… then the member holds that role in the project and keeps it when the workspace role changes; …"
  - Đề xuất: "… then the member holds their workspace role in the project; a request with another role gives 409 ROLE_LOCKED; …"
- **FR-24, FR-36 (kiểm chứng):** thêm "Given the person who submitted the script (or sent the clip for review), when they approve or return it under any role, an Admin included, then 403 SELF_REVIEW_FORBIDDEN; given two decisions at the same moment, then exactly one applies and the other is refused or sees the new state."

**Use case**

- **UC-25:** "Create a workspace with its team (extended by UC-61 and UC-62)" → "Create a workspace with its team (extended by UC-61, UC-62 and UC-NEW-A)".
- **UC-61**
  - Tên mới: "Manage workspace members".
  - Actor: Admin (Leader views).
  - Mô tả: "Add or remove members, change their status or leader designation; roles are fixed (extends UC-25)".
- **UC-NEW-A "Change workspace status"**
  - Actor: Admin. Trigger: the Admin opens the workspace list in the Admin portal.
  - Normal flow: "1. The Admin chooses Pause, Archive or Reactivate. 2. The Admin enters the reason. 3. The system checks the transition and that no render is running. 4. The system stores the status, the reason and the actor; the workspace becomes read-only unless it is ACTIVE."
  - Exceptions: "E1. No reason: 400. E2. ARCHIVED to INACTIVE: 409. E3. A render is running: 409."
  - Business rules: BR-16.
- **UC-NEW-B "Withdraw a publication"**
  - Actor: Reviewer, Leader, Admin. Trigger: the user opens a PUBLISHED clip and presses "Gỡ xuất bản".
  - Normal flow: "1. The system shows what the withdrawal reaches and what it does not (YouTube, LMS). 2. The user enters the reason and confirms. 3. The system locks the project, marks every publication withdrawn, sets WITHDRAWN and records the history. 4. The studio shows the clip as withdrawn, with the YouTube link to remove by hand if any."
  - Exceptions: "E1. No reason: 400. E2. The clip is not PUBLISHED: 409. E3. A Writer or Producer: 403."
  - Business rules: BR-14.

**Bảng phân quyền (Report 3, mục role matrix)**

- Dòng "Change a member's role in the workspace": đặt "–" cho mọi vai trò, hoặc xoá dòng và thêm chú thích "Roles are fixed (BR-04)".
- Dòng mới "Change a workspace status (pause, archive, reactivate)": chỉ Admin có Y.
- Dòng mới "Withdraw a published clip": Reviewer Y, Leader Y, Admin Y; Writer –, Producer –.

**Đoạn mô tả workflow WF-01 (mục 3):** cụm "a Leader … assigns roles" nếu có → "roles are fixed when members are added".

### 9.3 Report 3, mục 4.4: vòng đời thực thể

- **Figure 8 (Source: `1_SEP490/diagrams/r3-sm-video.mmd`).**
  - File nguồn này không nằm trong repo. Ảnh trong gói báo cáo đến từ `2_Diagrams/04 State machine diagram.drawio`.
  - Thêm trạng thái `WITHDRAWN`, mũi tên `PUBLISHED → WITHDRAWN` với nhãn "Reviewer, Leader or Admin withdraws with a reason (BR-14)", và `WITHDRAWN → [*]`.
  - Sơ đồ trong repo `STEMotion_BE/docs/diagrams/07-state-video.mmd` cần sửa tương tự (mục 9.9).
- **Table 13, thêm dòng (TR-NEW-1):**
  - From: "Video PUBLISHED".
  - Event: "Reviewer, Leader or Admin withdraws the clip with a reason".
  - Guard: "BR-14".
  - To: "Video WITHDRAWN".
  - Actor: "Reviewer, Leader, Admin".
- **Đoạn "Forbidden transitions":** thêm vào cuối câu liệt kê, trước "Each is refused and changes nothing":
  > "…; withdrawing a clip that is not PUBLISHED, or without a reason (BR-14); any change of a WITHDRAWN clip: render, review, publish or a second withdrawal (BR-14); deciding on content one wrote, submitted or produced, under any role (BR-30); any write in an INACTIVE or ARCHIVED workspace (BR-16)."
- **Câu mở đầu mục 4.4** "The clip project has two business lifecycles …": thêm
  > "A workspace has a third: ACTIVE, INACTIVE and ARCHIVED (Table 13b)."
- **Table 13b mới** (5 chuyển hợp lệ):
  - `ACTIVE → INACTIVE` (reason)
  - `INACTIVE → ACTIVE` (no reason)
  - `ACTIVE → ARCHIVED` (reason)
  - `INACTIVE → ARCHIVED` (reason)
  - `ARCHIVED → ACTIVE` (reason)
  - Actor: Admin. Guard: BR-16, no render running.
  - Bị cấm: `ARCHIVED → INACTIVE`; deleting a workspace.

### 9.4 Report 3, mục 9: Table 23 (truy vết BR ↔ UC ↔ FR ↔ UI)

| BR | UC | FR | UI |
|---|---|---|---|
| BR-02 | UC-61 | FR-07 *(bỏ FR-08)* | UI-15 |
| BR-04 | UC-25, UC-61, UC-30 | FR-06, FR-07, FR-08, FR-45 | UI-14, UI-15, UI-19 |
| BR-14 | UC-22, UC-NEW-B | FR-39, FR-40, FR-NEW-B | UI-11, UI-08, UI-10 |
| BR-16 | UC-28, UC-NEW-A | FR-16, FR-NEW-A | UI-04, UI-14 |
| BR-30 | UC-29, UC-52, UC-54, UC-55 *(giữ)* | FR-17, FR-24, FR-36, FR-68 | UI-08, UI-18, UI-20 |
| BR-32 | UC-30 | FR-08, FR-45 | UI-19 |

Ghi chú: UI-08 và UI-10 là nơi đặt thanh "Gỡ xuất bản" (studio của Reviewer và Producer). Nút đổi trạng thái workspace nằm ở Admin portal; nhóm chọn mã UI phù hợp nếu UI-14 chỉ là màn "Create Workspace".

### 9.5 Report 4 (SDD)

**Table 12, Main endpoints**

| Dòng | Đề xuất |
|---|---|
| `PATCH /api/v1/workspaces/{id}/members/{memberId}`, "Change a member role", FR-08, Leader, Admin | Purpose: "Change a member's status or leader designation; the role is fixed (409 ROLE_LOCKED)". FR: FR-07. Role: Admin |
| *(mới)* `PATCH /api/v1/workspaces/{id}/status` | "Pause, archive or reactivate a workspace with a reason". FR-NEW-A. Admin |
| *(mới)* `POST /api/v1/scripts/{projectId}/withdraw` | "Withdraw a published clip with a reason". FR-NEW-B. Reviewer, Leader, Admin |
| `DELETE /api/v1/workspaces/{id}` | Không có trong Table 12 của bản 30/11. Nếu phụ lục hoặc bản Swagger xuất kèm có dòng này thì xoá, kèm ghi chú "removed; 405" |

**Mục 2.2, Table 10 và đoạn mở đầu**

- Câu "replays the 30 migrations (V1 to V28 and the two auth scripts applied by hand)": cập nhật số lượng và dải, cộng thêm V30 và V31. Nhóm nên kiểm lại vì V29 (`more_visual_themes`) cũng chưa có trong câu hiện tại.
- Thêm vào câu liệt kê constraint "Business rules that the database can check are constraints: …":
  > "… a workspace with projects cannot be deleted (ON DELETE RESTRICT, BR-16); a video status outside the lifecycle, including WITHDRAWN, is refused (CHECK) …"
- Các dòng Table 10:
  - `workspaces`: "Subject teams with a lifecycle status (ACTIVE, INACTIVE, ARCHIVED), its reason, who changed it and when". Constraint: "1 CHECK".
  - `clip_projects`: cột FK ghi "workspace_id → workspaces (ON DELETE RESTRICT)"; CHECK `video_status` gồm `WITHDRAWN`.
  - `publications`: "Publication per target with upload status (BR-14) and its withdrawal: withdrawn_at, withdrawn_by, withdraw_reason".
  - `status_histories`, `contribution_events`: CHECK thêm `WITHDRAWN` / `PUBLICATION_WITHDRAWN`.
- Figure 4a, 4b: thêm các cột trên vào ERD logic, sinh lại từ migration.

**Sequence (Figure 6 "submit and review a script", Figure 8 "approve the video and publish it")**

Nguồn là `r4-seq-review.mmd` và `r4-seq-publish.mmd`; ảnh trong gói báo cáo đến từ `11 Sequence diagram.drawio`. Ngay sau khi controller gọi service, thêm hai bước:

1. `ScriptService->>DB: lockOrThrow(projectId): SELECT … FOR UPDATE (lock timeout 5 s → 409 PROJECT_BUSY)`
2. `ReviewIndependenceGuard: requireIndependent(project, actor) → 403 SELF_REVIEW_FORBIDDEN`

Sau đó mới tới bước kiểm trạng thái. Ghi chú trên sơ đồ: "Lock order: project, script version, workspace, composition, render job."

**Table 13, truy vết thiết kế FR → screen, class, entity**

| FR | Screen | Class / service | Entity |
|---|---|---|---|
| FR-07 | UI-15 | WorkspaceService, WorkspaceAccess | workspaces, workspace_members |
| FR-08 | UI-15, UI-19 | WorkspaceService, ProjectCollabService | workspace_members, project_members, contribution_events |
| FR-24, FR-36 | (giữ) | + ReviewIndependenceGuard | + contribution_events, status_histories |
| FR-NEW-A | UI-14 (Admin portal) | WorkspaceController, WorkspaceService, WorkspaceGuard | workspaces, clip_projects |
| FR-NEW-B | UI-08, UI-10 | PublishController, PublicationWithdrawalService, YoutubeUploadService | publications, clip_projects, status_histories, contribution_events |

**ADR (tuỳ chọn).** Nhóm có thể thêm ADR-06 "Pessimistic row lock for review decisions".

- Lý do: bảo đảm đúng một kết quả, và không cần cột version ở client.
- Hệ quả: request thứ hai chờ tối đa 5 giây.

### 9.6 Report 5 (Test)

- **TC-120**
  - Hiện tại: "Admin creates the team, a member changes the temporary password, the Leader assigns roles".
  - Đề xuất: "Admin creates the team, a member changes the temporary password, the Leader sees the fixed roles and cannot change them (409 ROLE_LOCKED) or remove a member (403)".
  - Cột test giữ `wf01-team-setup.spec.ts (4 steps in sequence)`.
- **TR-13**
  - Hiện tại: "Forbidden: an Admin without a Reviewer seat approves content".
  - Đề xuất: giữ dòng này, thêm TR riêng "Forbidden: decide on content one wrote, submitted or produced, under any role, an Admin included", test `ReviewIntegrityPostgresTest`.
- **Chuyển trạng thái mới** (phần vượt Review 2 Commitment):

| Nhãn | Loại | Nội dung | Test |
|---|---|---|---|
| TR-NEW-1 | Valid | PUBLISHED → WITHDRAWN: Reviewer, Leader or Admin withdraws with a reason | `PublicationWithdrawalPostgresTest.aPublishedClipIsWithdrawnWithItsReasonAndHistory`; `StatusHistoryServiceTest` |
| TR-NEW-2 | Forbidden | Withdraw a clip that is not PUBLISHED | `PublicationWithdrawalPostgresTest.onlyAPublishedClipIsWithdrawnAndOnlyOnce` |
| TR-NEW-3 | Forbidden | Any change of a WITHDRAWN clip: render, review, publish, withdraw again | `…onlyAPublishedClipIsWithdrawnAndOnlyOnce`, `RenderRetryTest.aWithdrawnClipIsNotRenderedAgain`, `PublishAvailabilityTest.aWithdrawnClipIsNotPublishedAgain`, `StatusHistoryServiceTest.withdrawnIsFinal` |
| TR-NEW-4 … 8 | Valid | 5 chuyển của workspace ở Table 13b | `WorkspaceLifecyclePostgresTest.transitionsAndReasons` |
| TR-NEW-9 | Forbidden | ARCHIVED → INACTIVE | `…transitionsAndReasons` |
| TR-NEW-10 | Forbidden | Delete a workspace (API 405; DB RESTRICT) | `WorkspaceLifecycleAccessTest`, `…theDatabaseRefusesToDeleteAWorkspaceWithProjects` |

- **Số chuyển trạng thái**
  - Câu "4 main workflows, 18 state transitions and 8 NFRs of the Review 2 Commitment" giữ nguyên, vì đó là cam kết. Thêm câu:
    > "Beyond the Commitment, the business hardening of 03/12/2026 adds 3 clip transitions (1 valid, 2 forbidden: 21 in total, 12 valid and 9 forbidden) and the workspace lifecycle (5 valid, 2 forbidden); they are tested but not counted against the Commitment."
  - Nếu nhóm chọn không đưa vòng đời workspace vào Report 5 thì bỏ vế sau.
- **Test case mới:** thêm các dòng TC-NEW-01 … TC-NEW-29 (mục 6.1) vào workbook `Report5_Test Cases.xlsx`, rồi cập nhật tổng "149 test cases".
- **Table 6 (coverage):** BR-02, BR-04, BR-14, BR-16, BR-30, BR-32 thêm các TC mới tương ứng.
- **Table 3 (kết quả theo mức):** cập nhật bằng lượt CI sau khi merge.

### 9.7 Report 6 (User Guide)

**Câu cần sửa**

- **Bảng tài khoản demo**
  - Hiện tại: "Leader of Team Demo: roles, proposals, join requests".
  - Đề xuất: "Leader of Team Demo: proposals, join requests".
- **Đoạn giới thiệu**
  - Hiện tại: "… the Admin creates accounts and workspaces, and a Leader inside the workspace manages roles."
  - Đề xuất: "… the Admin creates accounts and workspaces and gives each member a role that stays fixed, and a Leader inside the workspace approves proposals and join requests."
- **WF-01, bước 5**
  - Hiện tại: "The Leader opens "Thành viên" to change member roles; adding or removing members stays with the Admin."
  - Đề xuất: "5. Anyone in the team can open "Thành viên" to see each member's role. A role is fixed when the member is added and nobody can change it; adding or removing members, statuses and leaders stays with the Admin."

**Hướng dẫn mới cho Admin, "Pause, archive or reactivate a workspace"** (đặt sau WF-01 hoặc trong phần Administration):

> Who: the Admin. When: a team stops for a term or is closed.
>
> Steps:
> 1. Open the Admin portal and the workspace list.
> 2. Press "Tạm ngưng" (pause), "Lưu trữ" (archive) or "Kích hoạt lại" (reactivate).
> 3. Enter the reason in "Lý do đổi trạng thái" (required, except to reactivate a paused team) and confirm.
>
> Expected result: a paused or archived workspace shows "Chỉ xem: không tạo, sửa, duyệt, render hay xuất bản được trong nhóm này."; its projects stay readable. Archived teams are hidden from the list until "Hiện tổ đã lưu trữ" is ticked.
>
> Common errors: "a render is running": wait for it or cancel it first; an archived team can only be reactivated.

**Hướng dẫn mới trong WF-04, "Withdraw a published clip"**:

> Who: the Reviewer of the project, a Leader or the Admin. When: an error is found in a published clip.
>
> Steps:
> 1. Open the clip.
> 2. Press "Gỡ xuất bản" and read what it reaches.
> 3. Enter the reason in "Lý do gỡ xuất bản".
> 4. Press "Xác nhận gỡ xuất bản".
>
> Expected result: "Đã gỡ xuất bản": the clip leaves the library at once and cannot be rendered, reviewed or published again.
>
> Then:
> - If the clip was on YouTube, press "Mở video trên YouTube" and delete it on the channel.
> - Remove any LMS embed code already pasted.
> - To publish a corrected clip, archive this project and start a new one.

**Bảng xử lý sự cố, thêm dòng**

| Symptom | Cause | Resolution |
|---|---|---|
| 409 ROLE_LOCKED when saving a member or joining a project | Roles are fixed | Keep the role; to change who does a job, add another member |
| 409 ROLE_HISTORY_CONFLICT when adding a member | The person already acted in this team with another role | Add them back with that role |
| 403 SELF_REVIEW_FORBIDDEN when approving | You wrote, submitted or produced this content | Another Reviewer decides |
| 409 PROJECT_BUSY | Someone else is deciding on the same project | Reload and try again |
| 409 WORKSPACE_READ_ONLY | The team is paused or archived | Ask the Admin to reactivate it |
| 409 PROJECT_WITHDRAWN | The clip was withdrawn | Archive the project and start a new one |

**Ảnh màn hình:** chụp lại `ManageMembersModal` (vai trò dạng nhãn), Admin portal (nút trạng thái) và hộp thoại "Gỡ xuất bản".

### 9.8 Report 7 (Final) và slide

**Report 7** sao chép từ Report 3, 5 và 6. Áp lại đúng các đề xuất ở 9.1 – 9.7 tại những câu sau (tìm theo câu):

| Câu trong Report 7 | Áp theo |
|---|---|
| "a Leader only assigns roles in their own workspace" (BR-02) | 9.1 |
| "A user belongs to a workspace at most once." (BR-04) | 9.1 |
| "Each publish target is used once per project; …" (BR-14) | 9.1 |
| "Archiving keeps clips and publications; …" (BR-16) | 9.1 |
| "… nobody approves their own script or video." (BR-30) | 9.1 |
| "A participant's project role is fixed when approved; …" (BR-32) | 9.1 |
| "A Leader shall change members' roles inside their own workspace." (FR-08) | 9.2 |
| "… keeps it when the workspace role changes …" (FR-45) | 9.2 |
| "Change a member's role in the workspace" (bảng phân quyền) | 9.2 |
| "Table 13. Valid transitions" và đoạn "Forbidden transitions" | 9.3 |
| "… 4 main workflows, 18 state transitions and 8 NFRs …" | 9.6 |
| "all 18 transitions of Report 3 …" (phần coverage) | 9.6 |
| "the Leader assigns roles" (TC-120) | 9.6 |
| "Leader of Team Demo: roles, proposals, join requests" | 9.7 |
| "a Leader inside the workspace manages roles" | 9.7 |
| "The Leader opens "Thành viên" to change member roles; …" | 9.7 |

**Slide `Defense Slides_FA26SE054.pptx`**

| Slide | Hiện tại | Đề xuất |
|---|---|---|
| 7 Business Flow | "Result \| clip approved, then published after QA and the STEM check (BR-13, BR-ST14)" | "Result \| clip approved, then published after QA and the STEM check; withdrawn with a reason if an error is found (BR-13, BR-ST14, BR-14)". Dòng Exceptions thêm: "a decision by whoever made the content is refused (BR-30)." |
| 12 Sequence | 4 gạch đầu dòng | Thêm: "• The project row is locked first: two decisions at once give one result; the other waits or gets 409 PROJECT_BUSY" và "• Whoever submitted or produced the content cannot decide on it (403)". Trên sơ đồ thêm bước `lockOrThrow` |
| 15 Database | `video_status … CHECK IN (NOT_RENDERED, RENDERING, IN_QA, APPROVED, PUBLISHED)`; `workspace_id … FK → workspaces ON DELETE CASCADE`; "Flyway migrations V1 to V28" | `CHECK IN (…, PUBLISHED, WITHDRAWN)`; `FK → workspaces ON DELETE RESTRICT`; dải migration cập nhật tới V31. Có thể thêm chú thích: "A workspace is never deleted; it is ACTIVE, INACTIVE or ARCHIVED (BR-16)." |
| 16 Traceability | 4 dòng | Thêm: "FR-NEW-B Withdraw a published clip (BR-14) ; UI-08/UI-10 studio ; PublicationWithdrawalService ; publications ; TC-NEW-20 to 27" |
| 17 Demo Plan | "WF-01 \| Admin creates the team; Leader assigns roles \| workspace" | "WF-01 \| Admin creates the team; roles are fixed from joining \| workspace" |
| 18 Demo WF-01 | State: "User mustChangePassword true → false; member role changed by the Leader". "BR-02 only Admin changes members". Exception: "… The Leader removes a member: 403 (DS-01b)" | State: "User mustChangePassword true → false; member roles fixed". BR: "BR-02 only Admin changes members; BR-04 roles are fixed". Exception thêm: "Changing a role: 409 ROLE_LOCKED (DS-01b)" |
| 21 Demo WF-04 | State: "Video IN_QA → APPROVED → PUBLISHED" | "Video IN_QA → APPROVED → PUBLISHED (→ WITHDRAWN with a reason if an error is found)". Exception thêm: "The Producer approving their own clip: 403" |
| 24 Limitations | 3 dòng | Thêm: "Withdrawal does not reach YouTube or a pasted LMS embed ; The video stays on the channel until removed by hand; an embed already pasted keeps playing ; Request the youtube.force-ssl scope to delete automatically; serve videos through signed, expiring URLs" |

### 9.9 Tài liệu kỹ thuật trong repo (chưa sửa, đề xuất)

| File | Đề xuất |
|---|---|
| `docs/DESIGN_MEMBERSHIP_APPROVAL_2026-10-26.md` | Đánh dấu là đã bị thay thế bởi tài liệu này ở các mục: A2 (bảng quyền "Đổi `role` … Leader ✅"), D08 (vai trò ở workspace giờ cố định; vai trò ở project trùng vai trò ở workspace), D09 (không còn cho khác vai trò giữa các project), D11 (Leader không đổi vai trò), D12 (tự duyệt nội dung bị chặn theo người nộp, kể cả Admin; D08 về đề xuất giữ nguyên). **Lưu ý:** file này đang có thay đổi chưa commit không thuộc đợt này, nên không động vào trong đợt vá |
| `docs/diagrams/07-state-video.mmd` | Thêm `PUBLISHED --> WITHDRAWN : Reviewer, Leader or Admin withdraws with a reason (FR-NEW-B)` và `WITHDRAWN --> [*]` |
| `docs/diagrams/11-activity-wf01.mmd` | Bỏ nhánh Leader "Open Manage Members → Change a member's role → coverage"; thay bằng "Roles fixed when added" |
| `docs/diagrams/33-seq-member-role.mmd` | Viết lại: Admin `PATCH …/members/{memberId}` chỉ đổi status/leader; gửi role khác thì `409 ROLE_LOCKED` |
| `docs/diagrams/14-activity-wf04.mmd` | Sau `Video PUBLISHED` thêm nhánh "Error found → Withdraw with reason → WITHDRAWN, YouTube removed by hand" |
| `docs/diagrams/35-seq-review-script.mmd`, `39-seq-publish.mmd` | Thêm bước `lockOrThrow` và `ReviewIndependenceGuard` như 9.5 |
| `docs/diagrams/05-erd.mmd`, `21-cls-workspace.mmd`, `24-cls-production.mmd` | Cột `workspaces.status*`, `publications.withdrawn_*`; lớp `WorkspaceGuard`, `PublicationWithdrawalService`, `ReviewIndependenceGuard` |
| `docs/REQUIREMENTS.md` | Dòng chuỗi trạng thái "`Clip Review` ➔ `Published`": thêm "(➔ `Withdrawn`)" |
| `docs/diagrams/10-state-member.mmd` | Không cần đổi (không có chuyển vai trò) |

Bàn giao nhắc tới `r3-sm-script.mmd` và `r3-sm-video.mmd`, nhưng hai file này không có trong repo hay trong gói `FA26SE054_Final_by_report_20261130`. Theo chú thích Figure 7/8, chúng nằm ở `1_SEP490/diagrams/`. Nhóm cần sửa chúng ở đó.

## 10. File đã thay đổi

**BE, file mới:**

- `PublicationWithdrawalService`, `ReviewIndependenceGuard`, `WorkspaceGuard`
- `V30__workspace_lifecycle.sql`, `V31__publication_withdrawal.sql`
- `docs/business-hardening/V30_apply_production.sql`, `V31_apply_production.sql`
- Test: `PublicationWithdrawalPostgresTest`, `PublicationWithdrawalAccessTest`, `ReviewIntegrityPostgresTest`, `WorkspaceLifecyclePostgresTest`, `WorkspaceLifecycleAccessTest`
- Tài liệu này

**BE, file sửa:** khoảng 35 file `src/main` và 25 file test (`git status` trên nhánh).

**Không đụng** tới các thay đổi có sẵn không thuộc đợt này: `.gitignore`, `GEMINI.md`, `MERGE_NOTES.md`, `checklist.md`, `master_update_plan.md` bị xoá, `docs/archive/`, `docs/BE_COMPLETION_VIDEO_PLAN_2026-10-30.md`, `docs/DESIGN_MEMBERSHIP_APPROVAL_2026-10-26.md`, `docs/PHASE1_SCHEMA_2026-10-10.md`. Khi commit, chỉ stage đúng file của đợt này.

**FE, file mới:** `src/components/production/WithdrawPublicationBar.tsx` và test của nó.

**FE, file sửa (25):**

- `App.tsx`
- Thành phần collab, modal, studio: `LeaderDashboardModal`, `ProjectTeamModal`, `ManageMembersModal`, `WorkspacePickerModal`, `HeaderNav`, `AdminPortal`, `ProducerStudio`, `ReviewerStudio`, `WriterStudio`, `ProjectDashboardView`, `YouTubeUploadStatus`
- `lib/pipeline.ts`, `types/stem.ts`
- Các service `apiClient`, `collabService`, `publicationService`, `workspaceService`
- Test tương ứng và `e2e/wf01-team-setup.spec.ts`

## 11. Đợt tiếp theo, Phase A (R1 + R5)

Nhánh `fix/hardening-followup-20261203` ở cả BE (tách từ `main` sau PR #17) và FE (tách từ nhánh vá vì PR #13 chưa merge). Không có migration.

Quyết định của nhóm (03/12/2026): cho gỡ xuất bản cả khi project đã lưu trữ; YouTube tự chuyển video sang **private** khi gỡ; video lưu trên đĩa worker render và sẽ được cách ly khi gỡ; R2 (V32) để sau. YouTube và cách ly file làm ở Phase C, khoá nhẹ hơn (R3) ở Phase B.

### 11.1 Thay đổi

| Rủi ro | Thay đổi | Lý do |
|---|---|---|
| #4 | `PublicationWithdrawalService` bỏ chặn project đã lưu trữ. Project vẫn lưu trữ; lịch sử ghi `PUBLISHED → WITHDRAWN` kèm ghi chú "project archived" thay vì `ARCHIVED → ARCHIVED` | Gỡ chỉ thu hẹp phạm vi phát hành; không bắt ai mở lại project để gỡ clip |
| #5 | `GET /publications` trả thêm `withdrawnAt`, `withdrawnByName`, `withdrawReason` (lấy từ sự kiện gỡ trong `status_histories`). FE `WithdrawPublicationBar` hiện "Lý do gỡ: … (bởi …, lúc …)" | Người mở clip đã gỡ biết vì sao |
| #6 | `StemService.validate` gọi `writable(v)` | `validate` ghi `stem_validation_runs` và `stem_validation_limits`, tức là một thao tác ghi. FE chỉ gọi khi người dùng bấm nút nên không lộ lỗi khi chỉ xem |
| #7 | `Membership` mang thêm trạng thái workspace (lấy luôn trong câu truy vấn cũ). `WorkspaceAccess.hasWritableRoleAnywhere` chỉ tính chỗ ngồi ở workspace `ACTIVE`; `requireAiAccess` và `/ai/transcribe/align` dùng hàm này. Có vai trò nhưng chỉ ở workspace chỉ đọc: 409 `WORKSPACE_READ_ONLY`; không có vai trò: 403 như cũ | Chặn gọi AI tốn phí từ workspace đã tạm ngưng hoặc lưu trữ. `hasRoleAnywhere` giữ nguyên cho các thao tác đọc |
| #13 | Máy chủ Google giả chạy đa luồng; 7 vòng chờ 3–4 giây gộp thành `awaitUploadStatus` chờ tối đa 30 giây; cờ giả lập dùng chung đánh dấu `volatile` | Một request chậm không còn chặn các request sau; máy chậm không còn làm test đỏ |

### 11.2 Test mới

| Mã | Test | Kiểm điều gì | Nhãn |
|---|---|---|---|
| TC-NEW-30 | `PublicationWithdrawalPostgresTest.anArchivedProjectsClipIsWithdrawn` | Gỡ được clip của project đã lưu trữ; project vẫn lưu trữ; lịch sử `PUBLISHED → WITHDRAWN` có ghi chú; gỡ lần hai: 409 `PROJECT_WITHDRAWN` | BR-NEW-E |
| TC-NEW-31 | `PublicationWithdrawalPostgresTest.theHistoryOfAWithdrawnClipCarriesTheWithdrawal`; FE `WithdrawPublicationBar.test.tsx` (2 test mới) | API trả người gỡ, thời điểm, lý do và bỏ mã nhúng; FE hiện lý do, không hiện dòng rỗng với clip cũ | BR-NEW-E |
| TC-NEW-32 | `StemPostgresTest.validationIsRefusedInAReadOnlyWorkspace` | `validate` trong workspace `INACTIVE`: 409, không ghi lượt kiểm | BR-NEW-D |
| TC-NEW-33 | `WorkspaceAccessTest.aiNeedsTheRoleInAWorkspaceThatAcceptsWork` | Writer chỉ có workspace `INACTIVE`/`ARCHIVED`: đọc được, AI trả 409; một workspace `ACTIVE` là đủ | BR-NEW-D |

Test cũ đổi kỳ vọng: `PublicationWithdrawalPostgresTest.onlyAPublishedClipIsWithdrawnAndOnlyOnce` (gỡ lại clip đã gỡ của project đã lưu trữ: kiểm đúng mã `PROJECT_WITHDRAWN`); `YoutubePublishAcceptanceTest` (cách chờ, mục 11.1); `AiAlignmentAccessTest` (giả lập hàm kiểm quyền mới, thêm ca Producer chỉ có workspace chỉ đọc nhận 403).

### 11.3 Kết quả

| Phần | Kết quả |
|---|---|
| FE | `tsc` không lỗi; 68 file / 422 test qua; `npm run build` thành công |
| BE, các lớp liên quan | `PublicationWithdrawalPostgresTest` 9/9, `StemPostgresTest` 30/30, `WorkspaceAccessTest` 12/12, `WorkspaceLifecyclePostgresTest` 8/8, `ResourceAccessInterceptorTest` 11/11, `YoutubePublishAcceptanceTest` 15/15 hai lần liên tiếp |
| BE, toàn bộ | `mvn clean verify`: 733 test, 1 lỗi (`AiAlignmentAccessTest` còn giả lập hàm cũ), 17 skip. Sửa test rồi chạy lại `AiAlignmentAccessTest`, `WorkspaceAccessTest`, `ResourceAccessInterceptorTest`: qua hết |

### 11.4 Còn lại

- ~~Phase C (R4)~~: xong, xem mục 13.
- R2 (V32): FK tới `workspaces` sang `RESTRICT`, bảng lịch sử trạng thái workspace (rủi ro #8, #9). Để sau theo quyết định của nhóm.

## 12. Đợt tiếp theo, Phase B (R3): khoá nhẹ hơn khi đổi trạng thái workspace

Chỉ sửa BE, không migration, không đổi API.

### 12.1 Vấn đề

`changeStatus` khoá (`FOR UPDATE`) mọi project của workspace rồi mới khoá dòng workspace, chờ tối đa 5 giây. Chỉ một project đang bị giữ (một thao tác ghi, một callback render) là việc đổi trạng thái nhận 409 `PROJECT_BUSY`; workspace càng lớn càng dễ gặp.

### 12.2 Cách làm

| Phía | Trước | Sau |
|---|---|---|
| Thao tác ghi | Khoá dòng project, đọc trạng thái workspace không khoá (an toàn nhờ `changeStatus` khoá mọi project) | Khoá dòng project, rồi đọc trạng thái workspace với **`FOR SHARE`** trên dòng workspace, giữ tới khi commit |
| Đổi trạng thái | Khoá mọi project, rồi dòng workspace | Chỉ khoá dòng workspace (`FOR UPDATE`/`NO KEY UPDATE`), chờ tối đa 5 giây |
| Tạo project | Khoá dòng workspace `FOR UPDATE` | Đọc trạng thái với `FOR SHARE` |
| Kiểm trước trong transaction chỉ đọc (trước khi gọi AI) | Đọc không khoá | Như cũ: đọc không khoá; thao tác ghi sau đó kiểm lại |

Hệ quả:

- Các thao tác ghi không chặn nhau (`FOR SHARE` tương thích với `FOR SHARE`), và cũng không chặn việc chèn dòng có khoá ngoại tới `workspaces` (`FOR KEY SHARE`).
- Đổi trạng thái chỉ chờ các thao tác ghi **đã qua bước kiểm** của workspace đó; project bị giữ vì lý do khác (callback render, huỷ render) không còn chặn.
- Thao tác ghi đến khi đang đổi trạng thái thì chờ, rồi thấy trạng thái mới (409 `WORKSPACE_READ_ONLY` nếu đã chỉ đọc).
- Bắt đầu render khi đang đổi trạng thái: hoặc render xong trước và việc đổi trạng thái thấy `RENDERING` (409 `WORKSPACE_RENDER_RUNNING`), hoặc render thấy trạng thái mới. Không có trường hợp lọt giữa.
- Thứ tự khoá vẫn là project → workspace; không đường nào khoá workspace rồi mới khoá project, nên không sinh deadlock mới.

Chọn khoá hay không do `WorkspaceGuard.inWriteTransaction()`: chỉ khoá trong transaction đọc-ghi, vì PostgreSQL từ chối `SELECT … FOR SHARE` trong transaction chỉ đọc. Mọi bước kiểm đi qua `ClipProjectRepository.workspaceStatusForWrite` / `workspaceStatusOfProjectForWrite` (và `select … for share` trong `StemService`). `ScriptService.requireWritableWorkspace` luôn đọc trạng thái từ DB, không dùng entity `Workspace` đã nạp (có thể đã cũ).

File: `WorkspaceGuard`, `ClipProjectRepository` (bỏ `lockIdsOfWorkspace`), `WorkspaceAccess`, `ScriptService`, `StemService`, `WorkspaceService`.

### 12.3 Test

| Mã | Test | Kiểm điều gì | Nhãn |
|---|---|---|---|
| TC-NEW-34 | `WorkspaceLifecyclePostgresTest.aStatusChangeIsNotHeldUpByProjectsThatAreNotBeingWritten` | Project bị giữ bởi callback render không chặn đổi trạng thái (xong dưới 3 giây, trước đây chờ 5 giây rồi `PROJECT_BUSY`); hai thao tác ghi trên hai project không chờ nhau | BR-NEW-D |
| TC-NEW-35 | `WorkspaceLifecyclePostgresTest.aWriteDuringAStatusChangeSeesTheNewStatus` | Thao tác ghi đến giữa lúc đổi trạng thái thì chờ, rồi nhận 409 `WORKSPACE_READ_ONLY` | BR-NEW-D |
| TC-NEW-36 | `WorkspaceLifecyclePostgresTest.aPreCheckInAReadOnlyTransactionTakesNoLock` | Bước kiểm trong transaction chỉ đọc không gây lỗi `FOR SHARE`, vẫn chặn đúng | BR-NEW-D |

Test cũ giữ nguyên kỳ vọng: `aStatusChangeWaitsForAWriteInFlight` (đổi trạng thái vẫn chờ một lần bắt đầu render chưa commit, rồi trả `WORKSPACE_RENDER_RUNNING`), chỉ sửa câu mô tả.

### 12.4 Kết quả

| Phần | Kết quả |
|---|---|
| BE, các lớp liên quan | `WorkspaceLifecyclePostgresTest` 11/11, `ReviewIntegrityPostgresTest` 10/10, `PostgresConcurrencyTest` 8/8, `StemPostgresTest` 30/30, `PublicationWithdrawalPostgresTest` 9/9 |
| BE, toàn bộ | `mvn clean verify`: 736 test, 0 lỗi, 17 skip, BUILD SUCCESS |
| FE | Không đổi |

## 13. Đợt tiếp theo, Phase C (R4): YouTube chuyển riêng tư, worker chặn file video

Ba repo, cùng tên nhánh `fix/hardening-followup-20261203`. Không có migration: dùng lại hai trạng thái `WITHDRAW_MANUAL_REQUIRED`, `WITHDRAWN` của V31; kết quả chặn file không lưu vào DB.

### 13.1 Luồng gỡ mới

1. `POST /scripts/{id}/withdraw` ghi việc gỡ trong một transaction như trước (khoá project, ghi lý do, lịch sử). Video YouTube đã đăng chuyển sang `WITHDRAW_MANUAL_REQUIRED`.
2. Sau khi transaction commit, controller gọi `PublicationWithdrawalEffects.apply`. Các bước gọi ra ngoài không nằm trong transaction, nên worker hay YouTube chậm không giữ khoá project:
   - **File video**: gom mọi URL video của project (`clip_projects.video_url`, `render_jobs.video_url`, `clips.video_url`). URL dạng `…/videos/<tên>.mp4` là file của worker; BE gọi `POST /videos/<tên>/quarantine` (header `X-Api-Key`). File mà một project khác **chưa gỡ** cũng dùng thì giữ lại (`SHARED`). URL khác, ví dụ MinIO, ghi `EXTERNAL`.
   - **YouTube**: mỗi publication `WITHDRAW_MANUAL_REQUIRED` có mã video thì gọi `videos.list` (part=status), rồi `videos.update` (part=status) với `privacyStatus=private`. Các trường status khác giữ nguyên (`embeddable`, `license`, `publicStatsViewable`, `selfDeclaredMadeForKids`, `containsSyntheticMedia`), vì `videos.update` đặt lại trường nào không được gửi. `publishAt` cố ý bỏ, để video hẹn giờ không tự công khai sau này. Thành công, hoặc video không còn trên kênh: `WITHDRAWN`. Không thành công: giữ `WITHDRAW_MANUAL_REQUIRED`, lý do ghi vào `upload_error`.
3. Kết quả trả trong response (`videoFilesSettled`, `videoFiles`, `publications` sau khi áp). Nếu bước 2 lỗi bất ngờ, việc gỡ vẫn giữ nguyên, response không có phần hiệu ứng.
4. `POST /scripts/{id}/withdraw/effects` áp lại các hiệu ứng, an toàn khi gọi nhiều lần. Quyền giống gỡ xuất bản; dùng sau khi kết nối lại kênh hoặc khi worker từng lỗi. Clip chưa gỡ: 409 `PROJECT_NOT_WITHDRAWN`.
5. Upload đang chạy dở lúc gỡ: upload xong thì worker upload của BE tự chuyển video sang riêng tư ngay (nếu kênh có quyền).

### 13.2 Quyền YouTube

- Trang xin quyền thêm scope `https://www.googleapis.com/auth/youtube.force-ssl`; `youtube.upload` không đổi được chế độ hiển thị.
- Kết nối đã có từ trước vẫn chỉ có `youtube.upload youtube.readonly`. Khi gỡ, BE không gọi YouTube mà ghi `upload_error` bắt đầu bằng `RECONNECT_REQUIRED`. `GET /workspaces/{id}/youtube` trả thêm `canHideVideos`.
- Kết nối lại khi đang kết nối là hợp lệ: kết nối mới thu hồi kết nối cũ (đã có từ trước).
- Token bị thu hồi, hoặc YouTube trả 401/403 thiếu quyền: cũng ghi `RECONNECT_REQUIRED`. Lỗi khác (mạng, 5xx): ghi lý do, bấm "Thử lại".

### 13.3 Worker render (`STEMotion_RENDER`)

`POST /videos/:filename/quarantine` cần `X-Api-Key`.

- Tên file phải khớp `^[A-Za-z0-9_-][A-Za-z0-9._-]{0,199}\.mp4$` và không chứa đường dẫn; sai thì 400.
- Có file: chuyển vào `OUTPUT_DIR/quarantine/` (chuyển, không xoá) rồi trả 200 `QUARANTINED`.
- File đã cách ly từ trước: 200 `ALREADY_QUARANTINED`.
- Không có file: 404 JSON `Video not found`.
- Không route nào phục vụ thư mục `quarantine/`: `GET /videos/:filename` dùng `path.basename`, và `/videos/for-script` chỉ liệt kê file `.mp4` ở thư mục gốc.

Phía BE chỉ coi 404 là "không có file" khi body đúng là câu trả lời của route mới. Một worker cũ chưa có route cũng trả 404, nhưng file vẫn đang được phục vụ, nên BE coi là `FAILED`.

### 13.4 FE

- Hộp thoại gỡ ghi lại hai ý:
  - video YouTube sẽ được chuyển sang riêng tư, không xoá;
  - mã nhúng LMS đã dán sẽ ngừng phát.
- Thanh "Đã gỡ xuất bản" hiện:
  - trạng thái video YouTube, theo ba trường hợp: đang tải lên; vẫn công khai vì cần kết nối lại kênh; vẫn công khai vì lý do khác;
  - kết quả chặn file;
  - nút "Thử lại: ẩn video YouTube và chặn file video", chỉ cho người được gỡ, và chỉ khi còn việc chưa xong hoặc chưa rõ.
- Toast sau khi gỡ tóm tắt việc nào đã xong, việc nào còn lại.
- Panel kênh YouTube: nếu `canHideVideos === false` thì cảnh báo, kèm nút "Kết nối lại kênh" cho Producer hoặc Admin.
- `YouTubeUploadStatus` sửa câu chữ của hai trạng thái gỡ.

### 13.5 Test

| Mã | Test | Kiểm điều gì | Nhãn |
|---|---|---|---|
| TC-NEW-37 | `PublicationWithdrawalPostgresTest.theEffectsBlockTheClipsWorkerFiles` | Gom URL từ ba bảng, bỏ trùng; `BLOCKED`/`NOT_FOUND`/`SHARED`/`EXTERNAL`; không gọi worker cho file dùng chung; worker lỗi thì `videoFilesSettled=false`; khi project kia cũng gỡ thì file dùng chung được chặn; tách tên file an toàn | BR-NEW-E |
| TC-NEW-38 | `PublicationWithdrawalPostgresTest.theEffectsHideTheYoutubeVideo`, `effectsNeedAWithdrawnClip` | Video chờ gỡ được ẩn; thiếu quyền thì `reconnectRequired`; áp lại không gọi YouTube lần nữa; clip chưa gỡ 409, không có 404 | BR-NEW-E |
| TC-NEW-39 | `YoutubePublishAcceptanceTest.BR_NEW_E_UPLOAD_FINISHED_AFTER_WITHDRAWAL_IS_SET_PRIVATE` | Upload xong sau lúc gỡ: tự chuyển riêng tư; body gửi YouTube giữ các trường status, bỏ `publishAt` và trường chỉ đọc; lần hai không gọi lại | BR-NEW-E |
| TC-NEW-40 | `YoutubePublishAcceptanceTest.BR_NEW_E_WITHOUT_THE_HIDE_SCOPE_THE_VIDEO_WAITS_FOR_A_RECONNECT`, `BR_NEW_E_THE_CONSENT_ASKS_FOR_THE_HIDE_SCOPE` | Kênh thiếu scope: không gọi YouTube, `RECONNECT_REQUIRED`, `canHideVideos=false`; kết nối lại rồi thử lại thì ẩn được; trang xin quyền có `youtube.force-ssl` | BR-NEW-E |
| TC-NEW-41 | `PublicationWithdrawalAccessTest.effectsFollowTheWithdrawalUnderTheSameGuard`, `RenderServiceClientTest.quarantineTellsAMissingFileFromAWorkerWithoutTheRoute` | Response gỡ mang kết quả hiệu ứng; `/withdraw/effects` cùng quyền; hiệu ứng lỗi không làm hỏng việc gỡ; client phân biệt "không có file" với "worker cũ" | BR-NEW-E |
| TC-NEW-42 | RENDER `server.test.ts`: "a withdrawn clip is quarantined…" | Cần khoá; cách ly xong thì `GET` trả 404, file còn trong `quarantine/`; gọi lại trả `ALREADY_QUARANTINED`; không có file 404; tên chứa `../`, bắt đầu bằng `.` hay không phải `.mp4` thì 400 | BR-NEW-E |
| TC-NEW-43 | FE `WithdrawPublicationBar.test.tsx` (4 test mới), `YouTube.test.tsx` (2 test mới) | Gọi `/withdraw/effects`; nhắc kết nối lại; nút thử lại cập nhật YouTube và file; chỉ người được gỡ thấy nút; toast; panel kênh nhắc và cho kết nối lại | BR-NEW-E |

### 13.6 Kết quả

| Phần | Kết quả |
|---|---|
| RENDER | `tsc --noEmit` không lỗi; `npm test` 40/40 |
| FE | 68 file / 428 test qua; `npm run build` thành công |
| BE, các lớp liên quan | `PublicationWithdrawalPostgresTest` 12/12, `PublicationWithdrawalAccessTest` 3/3, `YoutubePublishAcceptanceTest` 18/18, `RenderServiceClientTest` 3/3, `WriteTransactionsTest` 1/1 |
| BE, toàn bộ | Lần đầu 743 test, 1 lỗi: `WriteTransactionsTest` đòi mọi hàm ghi có `@Transactional`. `PublicationWithdrawalEffects.apply` cố ý không chạy trong transaction, nên được đánh dấu `@Transactional(propagation = NOT_SUPPORTED)`; nếu được gọi từ trong một transaction thì transaction đó tạm dừng. Chạy lại `mvn clean verify`: 744 test, 0 lỗi, 17 skip, BUILD SUCCESS |

### 13.7 Deploy (cần nhóm đồng ý; chưa làm)

1. **Google Cloud**: thêm scope `youtube.force-ssl` vào màn hình xin quyền OAuth (Data access) của dự án. Nếu dự án đã qua kiểm định, đổi scope có thể phải kiểm định lại.
2. **Deploy `STEMotion_RENDER` trước BE.** Nếu BE lên trước, mỗi lần gỡ báo `FAILED` cho file video; không sai dữ liệu, deploy worker xong bấm "Thử lại" là được.
3. **Deploy BE**: không có migration. Rồi deploy FE.
4. **Kênh đã kết nối**: Producer hoặc Admin bấm "Kết nối lại kênh" trong cài đặt workspace. Với clip đã gỡ từ trước, bấm "Thử lại" trên thanh "Đã gỡ xuất bản" để ẩn video và chặn file.
5. **Worker có nhiều máy hoặc đĩa không bền** (ví dụ container khởi động lại thì mất `OUTPUT_DIR`): file đã mất thì cũng không còn được phục vụ. Nếu có nhiều worker sau cân bằng tải, mỗi lần gọi chỉ tới một máy; khi đó cần đĩa dùng chung.

### 13.8 Hạn chế còn lại và phát hiện thêm

- File trên MinIO (URL ký có hạn) không bị chặn; URL hết hạn theo `urlExpirySeconds`.
- Kết quả chặn file không được lưu. Mở lại trang thì FE không biết file đã bị chặn chưa, nên hiện nút "Thử lại" (gọi lại vô hại).
- **Lỗi có sẵn, chưa sửa:** `YoutubeUploadService.fetchVideoBytes` trả nội dung giả `fake-mp4-video-content-for-testing` khi không đọc được file video, và tải nội dung đó lên YouTube như video thật. Nên đổi thành lỗi `FAILED`. Đây là việc riêng, ngoài phạm vi R4.
