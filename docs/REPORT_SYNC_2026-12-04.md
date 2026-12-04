# Đồng bộ Report và slide với code sau đợt vá nghiệp vụ, 04/12/2026 (FA26SE054)

Tài liệu bàn giao cho Nemo (và Claude của Nemo) để sửa tổng thể Report 3 → 7, slide bảo vệ và file "Câu hỏi phản biện".

- Phạm vi: bốn lỗ hổng nghiệp vụ vá ngày 03/12, ba đợt tiếp theo (Phase A, B, C), và 14 rủi ro còn lại.
- Chi tiết kỹ thuật (API, test, migration, lý do): `docs/BUSINESS_HARDENING_2026-12-03.md`. Tài liệu này không lặp lại chi tiết đó, chỉ nói **Report/slide phải đổi câu nào, thành câu gì**.
- PR #18 của Nemo (cổng QA khi duyệt video, trả về clip đã duyệt) có danh sách tài liệu riêng ở `docs/review/VIDEO_QA_GATE_2026-12-04.md`, mục "Documentation to update". Hai thay đổi cùng đụng máy trạng thái video, nên sửa Figure 8 và Table 13 một lần cho cả hai (mục 5.1.6).

## 0. Cách dùng tài liệu này

**Bản Report đã đối chiếu.** Mình đọc bản trên Drive (thư mục `FA26SE054_STEMotion_Documents`), **trước** bản Nemo sửa sáng 04/12:

| File trên Drive | Sửa lần cuối |
|---|---|
| Report3_Software Requirement Specification.docx | 28/11/2026 |
| Report4_Software Design Document.docx | 30/11/2026 |
| Report5_Test Documentation.docx | 30/11/2026 |
| Report6_Software User Guides.docx | 28/11/2026 (Record of Changes ghi 29/11) |
| Report7_Final Project Report.docx | 30/11/2026 |
| Defense Slides_FA26SE054.pptx | 03/12/2026 02:37 |
| Câu hỏi phản biện STEMotion (Google Docs) | 03/12/2026 |

Cột "Hiện tại" ở mục 5 trích nguyên câu của các bản này. Tìm theo câu, không theo số trang.

**Nemo đã sửa Report một lần sáng 04/12.** Lần đó theo mục 9 của `BUSINESS_HARDENING_2026-12-03.md`, tức sau bốn lỗ hổng nhưng **trước Phase A, B, C**. Vì vậy:

- Câu đã sửa theo mục 9 cũ: so với cột "Đề xuất" ở đây. Phần lớn giống nhau. Khác biệt nằm ở các dòng gắn **[Δ ABC]**.
- Mục 9 cũ có 5 ý **đã sai** sau Phase C. Nếu bản sáng nay có các ý này thì phải sửa lại:
  1. "a YouTube video is removed by hand". Nay hệ thống tự chuyển video sang **riêng tư (private)**.
  2. "an LMS embed code already pasted elsewhere keeps playing". Nay file video trên worker bị chặn, nên mã nhúng đã dán **ngừng phát**.
  3. Hướng dẫn Report 6: "press 'Mở video trên YouTube' and delete it on the channel". Nay chỉ cần làm việc này khi kênh chưa có quyền mới.
  4. Slide 24, dòng "Withdrawal does not reach YouTube or a pasted LMS embed". Dòng này không còn đúng; thay bằng giới hạn mới ở mục 5.6.
  5. Câu 26 của file "Câu hỏi phản biện": "YouTube gỡ tay; LMS còn link". Cũng đã sai.
- Phase A thêm 3 ý mà mục 9 cũ chưa có:
  - gỡ được clip của project đã lưu trữ;
  - màn hình clip đã gỡ hiện lý do, người gỡ, thời điểm;
  - workspace chỉ đọc chặn cả kiểm tra STEM và gọi AI.

**Nhãn tạm.** Các mã `BR-NEW-*`, `FR-NEW-*`, `UC-NEW-*`, `TR-NEW-*`, `TC-NEW-*` là nhãn tạm. Nhóm quyết định cấp mã chính thức (ví dụ UC-68, UC-69, FR-74, FR-75) hay gộp vào luật có sẵn. Cột "Đề xuất" chọn cách **gộp vào luật có sẵn** (BR-04, BR-14, BR-16, BR-30, BR-32), nên chỉ cần mã mới cho 2 FR và 2 UC.

**Gợi ý giao việc cho Claude của Nemo:**

> Đọc `STEMotion_BE/docs/REPORT_SYNC_2026-12-04.md` (nhánh `main` sau khi merge) và `docs/review/VIDEO_QA_GATE_2026-12-04.md`. Mở bản Report 3 → 7, slide và file Câu hỏi phản biện mới nhất. Với mỗi dòng ở mục 5: tìm câu "Hiện tại" hoặc câu đã sửa sáng nay, đối chiếu với "Đề xuất", sửa nếu lệch, ưu tiên các dòng [Δ ABC]. Sau đó chạy checklist mục 6 và báo lại các câu chưa khớp. Không đổi số liệu cam kết Review 2 (149 TC, 18 transition); chỉ thêm phần "beyond the Commitment".

## 1. Trạng thái code hiện tại

| Repo | `main` | Gồm |
|---|---|---|
| STEMotion_BE | `126a942` (merge PR #19) | 4 lỗ hổng (PR #17), Phase A `6b0b6ce`, Phase B `c371c89`, Phase C `a379d5b`, cổng QA của Nemo (PR #18) |
| STEMotion_FE | `a215425` | 4 lỗ hổng (PR #13), Phase A + C (PR #15), sửa e2e `2c53e5b`, `a215425` |
| STEMotion_RENDER | `b7a58c2` (merge PR #5) | Route cách ly file video `0d0845e` |

- **Migration.** Chỉ có V30 (vòng đời workspace) và V31 (gỡ xuất bản), đã áp tay lên Supabase ngày 03/12/2026. Phase A, B, C không có migration. V29 (`more_visual_themes`) cũng có trong repo nhưng các Report hiện chỉ ghi tới V28.
- **Deploy.** BE trên Render đã deploy xanh. FE trên Vercel. RENDER đã chạy trên máy Tailscale của Nemo.
- **YouTube OAuth.** Đã khai báo đủ 3 scope trên Google Cloud (Data Access): `youtube.upload`, `youtube.readonly`, `youtube.force-ssl`.
- **Test chạy local** (lấy số chính thức từ lượt CI trên các commit `main` ở trên cho Report 5):
  - BE `mvn clean verify`: 744 test, 0 lỗi, 17 skip. Gộp cả cổng QA của Nemo: 756 test, 0 lỗi.
  - FE Vitest: 428 test.
  - RENDER: 40/40.
  - Playwright: 34 qua, 3 skip.

## 2. Bốn lỗ hổng nghiệp vụ đã vá (03/12/2026)

| # | Lỗ hổng | Trước | Sau | Nhãn |
|---|---|---|---|---|
| 1 | Đổi vai trò giữa chừng dẫn tới tự duyệt (P1) | Leader đổi được vai trò thành viên. Writer có thể thành Reviewer rồi duyệt kịch bản mình viết | Vai trò workspace **cố định**: mọi lần đổi trả 409 `ROLE_LOCKED`, kể cả Admin. Thêm lại người đã có hoạt động phải đúng vai trò cũ (409 `ROLE_HISTORY_CONFLICT`). Vai trò ở project = vai trò ở workspace. Khi duyệt, server so với **người thực sự đã làm**: người đã nộp kịch bản hoặc là owner project không duyệt kịch bản; người gửi clip đi duyệt, sửa composition hay yêu cầu render clip đó không duyệt video. Vi phạm: 403 `SELF_REVIEW_FORBIDDEN`, kể cả Admin. Leader kiêm Writer vẫn tự duyệt **đề xuất** của mình | BR-NEW-A, BR-NEW-B |
| 2 | Xoá workspace là xoá cứng (P2) | `DELETE /workspaces/{id}` xoá dây chuyền project, phiên bản, clip, publication, lịch sử | Bỏ API xoá (405). Workspace có 3 trạng thái `ACTIVE`/`INACTIVE`/`ARCHIVED`, chỉ Admin đổi, bắt buộc lý do (trừ `INACTIVE → ACTIVE`). `INACTIVE`/`ARCHIVED` chỉ đọc: 409 `WORKSPACE_READ_ONLY`. Có render đang chạy thì không tạm ngưng/lưu trữ được (409 `WORKSPACE_RENDER_RUNNING`). V30: FK `clip_projects → workspaces` đổi sang `ON DELETE RESTRICT` | BR-NEW-D |
| 3 | Race khi ra quyết định (P1) | Hai quyết định cùng lúc đều đọc trạng thái cũ: lịch sử có hai quyết định, render chạy hai lần | Mọi thao tác đổi trạng thái project khoá dòng project trước (`SELECT … FOR UPDATE`), rồi mới kiểm tra trạng thái. Request sau chờ rồi thấy trạng thái mới. Quá 5 giây hoặc deadlock: 409 `PROJECT_BUSY`, không đổi gì | BR-NEW-C |
| 4 | Không gỡ được clip đã xuất bản (P3) | Clip sai kiến thức không rút được | `POST /scripts/{id}/withdraw` với lý do bắt buộc (Reviewer của project, Leader, Admin). Video chuyển `PUBLISHED → WITHDRAWN`, là trạng thái cuối. Publication giữ lại, ghi người gỡ, thời điểm, lý do. Clip rời thư viện; API thôi trả mã nhúng LMS. V31 thêm giá trị CHECK và cột `withdrawn_*` | BR-NEW-E |

**Lỗi phát sinh và đã sửa.** Ở P4, "Khớp giọng đọc" trả 500 `LazyInitializationException`; nguyên nhân là bước kiểm workspace mới. Đã sửa, có test hồi quy.

## 3. Ba đợt tiếp theo (04/12/2026)

| Đợt | Thay đổi | Ảnh hưởng nghiệp vụ |
|---|---|---|
| **Phase A** (R1 + R5) | (a) Gỡ được clip của project **đã lưu trữ**; project vẫn lưu trữ. (b) API và màn hình clip đã gỡ hiện **lý do, người gỡ, thời điểm**. (c) Workspace chỉ đọc chặn cả `stem/validate` (vì nó ghi lượt kiểm). (d) Gọi AI bị chặn khi người dùng chỉ có vai trò ở workspace chỉ đọc (409 `WORKSPACE_READ_ONLY`). (e) Sửa test YouTube chập chờn | Thêm câu chữ cho BR-14, BR-16, FR-NEW-A, FR-NEW-B |
| **Phase B** (R3) | Đổi trạng thái workspace chỉ khoá dòng workspace, không khoá mọi project. Thao tác ghi đọc trạng thái workspace bằng `FOR SHARE` | Không đổi luật; chỉ đổi thiết kế khoá (Report 4: sequence, ADR) |
| **Phase C** (R4) | Gỡ xong (sau khi transaction commit) hệ thống tự: (1) chuyển video YouTube sang **private**, giữ nguyên các trường khác và bỏ `publishAt`; (2) gọi worker render **cách ly file MP4** (`POST /videos/:filename/quarantine`), nên mã nhúng LMS đã dán **ngừng phát**. File dùng chung với clip chưa gỡ thì giữ. `POST /scripts/{id}/withdraw/effects` để **thử lại**. Kênh thiếu scope `youtube.force-ssl` thì video chờ, kèm nhắc "Kết nối lại kênh". Upload hoàn tất sau lúc gỡ cũng tự chuyển private | Đổi BR-14, FR-NEW-B, UC-NEW-B, hướng dẫn Report 6, giới hạn ở slide 24, Câu 26 |

## 4. Mười bốn rủi ro sau đợt vá: trạng thái cuối

Mục 8 của `BUSINESS_HARDENING` có 12 rủi ro nghiệp vụ (#1 – #12) và 2 rủi ro kiểm thử (#13, #14).

| # | Rủi ro | Trạng thái | Cần ghi vào Report? |
|---|---|---|---|
| 1 | Mã nhúng LMS đã dán vẫn phát | **Đã xử lý** (Phase C): worker cách ly file. Hệ thống đang chạy không dùng MinIO (`USE_MINIO=false`, video nằm trên đĩa worker), nên không còn đường phát nào khác | Có: BR-14, FR-NEW-B |
| 2 | Video YouTube phải gỡ tay | **Đã xử lý** (Phase C): tự chuyển private. Kênh kết nối trước 04/12 phải kết nối lại một lần | Có: BR-14, Report 6, slide 24 |
| 3 | Gỡ xuất bản vẫn được khi workspace chỉ đọc | **Giữ có chủ ý**: gỡ chỉ thu hẹp phạm vi phát hành | Có: ngoại lệ ở BR-16, FR-NEW-A |
| 4 | Project đã lưu trữ không gỡ được | **Đã xử lý** (Phase A) | Có: FR-NEW-B, UC-NEW-B |
| 5 | Clip đã gỡ chưa hiện lý do | **Đã xử lý** (Phase A) | Có: UC-NEW-B, Report 6 |
| 6 | `validate` STEM mở trong workspace chỉ đọc | **Đã xử lý** (Phase A) | Có: FR-NEW-A |
| 7 | Endpoint AI không gắn project chưa chặn workspace chỉ đọc | **Đã xử lý** (Phase A) | Có: FR-NEW-A |
| 8 | Lịch sử trạng thái workspace chỉ giữ lần đổi cuối (cộng log audit) | **Còn mở**, để sau (R2/V32) | Có: giới hạn (Report 7 mục 5.3 hoặc slide 24 nếu cần) |
| 9 | `workspace_members` vẫn `ON DELETE CASCADE` | **Còn mở**, để sau (R2/V32). Không còn API xoá workspace nên ít rủi ro | Có: **đừng** ghi "mọi FK tới workspaces là RESTRICT" trong Report 4 |
| 10 | Đổi trạng thái workspace khoá mọi project | **Đã xử lý** (Phase B) | Report 4 (thiết kế khoá) |
| 11 | Dữ liệu cũ có `project_members` lệch vai trò | **Đã kiểm** trên Supabase: 0 dòng | Không |
| 12 | Cờ `APP_STEM_ENABLED` production chưa rõ | **Đã xác nhận**: `true` | Không |
| 13 | `YoutubePublishAcceptanceTest` chập chờn | **Đã xử lý** (Phase A) | Không |
| 14 | Hai spec e2e lỗi có sẵn | **Đã xử lý** trên `main`. Sau đó sửa thêm `whitelist-ui` (`2c53e5b`) và WF-04 ghi chú ghim (`a215425`) | Report 5: số Playwright lấy theo CI mới |

**Phát hiện thêm, còn mở** (nên khai báo trung thực ở Report 5 mục Defect và slide 24):

- **Lỗi có sẵn từ trước, đã sửa chiều 04/12 (mục 8).** `YoutubeUploadService.fetchVideoBytes` từng trả nội dung giả khi không đọc được file video, rồi tải nội dung đó lên YouTube. Nay upload chuyển `FAILED` kèm lý do và không gửi gì lên kênh.
- **Kết quả cách ly file không lưu vào DB.** Mở lại trang thì nút "Thử lại" vẫn hiện; bấm lại vô hại.
- **Worker có nhiều máy hoặc đĩa không bền.** Cách ly chỉ đúng khi mọi worker dùng chung một đĩa. Hiện có một worker nên chưa ảnh hưởng.

## 5. Report và slide cần sửa

Ký hiệu:

- **[4LH]**: theo bốn lỗ hổng. Nemo có thể đã sửa sáng nay; chỉ cần đối chiếu.
- **[Δ ABC]**: mới hoặc khác so với mục 9 cũ. Gần như chắc chắn chưa có trong bản sáng nay.

Câu đề xuất viết bằng tiếng Anh theo giọng Report.

### 5.1 Report 3 (SRS) và Report 7 phần III

#### 5.1.1 Business rules (Table 3)

| Mã | Hiện tại | Đề xuất | |
|---|---|---|---|
| BR-02 | Only an Admin adds or removes workspace members, changes a member status or appoints a leader; a Leader only assigns roles in their own workspace. | Only an Admin adds or removes workspace members, changes a member status or appoints a leader; nobody changes a member's role (BR-04). | [4LH] |
| BR-04 | A user belongs to a workspace at most once. *(Fact)* | A user belongs to a workspace at most once, with one role that is fixed from joining to leaving; a user who has acted in the workspace is added back only with that role. *(Constraint; source: Team decision 03/12/2026)* | [4LH] |
| BR-14 | Each publish target is used once per project; YouTube needs a connected workspace channel. | Each publish target is used once per project; YouTube needs a connected workspace channel. A Reviewer of the project, a Leader or an Admin may withdraw a published clip with a reason, also when the project is archived: the clip leaves the library at once and is never rendered, approved or published again; its YouTube video is set to private and its video file on the render worker is blocked, so an LMS embed code pasted elsewhere stops playing. *Exception:* a withdrawn clip is published again only as a new project; while the channel lacks the permission to change privacy, the video stays public until the channel is reconnected and the withdrawal retried. | [Δ ABC] (thay câu "removed by hand … keeps playing") |
| BR-16 | Archiving keeps clips and publications; an archived project is read-only and hidden from lists. | Archiving keeps clips and publications; an archived project is read-only and hidden from lists. A workspace is never deleted: an Admin moves it between ACTIVE, INACTIVE and ARCHIVED with a reason (none is needed from INACTIVE back to ACTIVE); an INACTIVE or ARCHIVED workspace is read-only, including STEM checks and AI requests, and the database refuses to delete a workspace that has projects. *Exception:* a render callback, a render cancellation and a withdrawal still go through. | [4LH] + [Δ ABC] (STEM, AI, ngoại lệ) |
| BR-30 | A project starts from an approved proposal; nobody approves their own script or video. | A project starts from an approved proposal; nobody decides on a script or video they wrote, submitted or produced, whatever role they hold and an Admin included. Decisions on one project are taken one at a time: of two simultaneous decisions exactly one applies. *(Exception unchanged: a Writer who is a Leader approves their own proposal.)* | [4LH] |
| BR-32 | A participant's project role is fixed when approved; revoked participants keep their history but cannot write. | A participant's project role is their workspace role and is fixed when approved; revoked participants keep their history but cannot write, and may request again only with the same role. | [4LH] |

Nếu nhóm muốn luật riêng thay vì mở rộng: tách `BR-NEW-C` ("Decisions on one project are serialised; a decision that cannot start within 5 s is refused and changes nothing.") và `BR-NEW-D` (phần workspace của BR-16).

#### 5.1.2 Actors, business flows

| Chỗ | Hiện tại | Đề xuất | |
|---|---|---|---|
| Actors table (mục 2), dòng Leader | Assign roles, approve proposals and join requests, follow progress | Approve proposals and join requests, follow progress, release edit leases | [4LH] (mục 9 cũ bỏ sót) |
| WF-01 | Afterwards the Leader can change roles, but no change may leave a role uncovered (BR-02, BR-03). | Roles are fixed when members are added (BR-04); only the Admin changes members, and no change may leave a role uncovered (BR-02, BR-03). | [4LH] |
| WF-04, cuối đoạn | … Result: a published clip with its learning card. | … Result: a published clip with its learning card. If an error is found later, a Reviewer, Leader or Admin withdraws the clip with a reason; it leaves the library, its YouTube video turns private and its embed stops playing (BR-14). | [Δ ABC] |
| Activity diagram WF-01 / WF-04 (nếu có trong mục 4.1) | Nhánh Leader đổi vai trò; WF-04 dừng ở PUBLISHED | Bỏ nhánh đổi vai trò; WF-04 thêm nhánh "Error found → Withdraw with reason → WITHDRAWN" | [4LH] |

#### 5.1.3 Use cases (Table 4 và đặc tả)

- **UC-25** "(extended by UC-61 and UC-62)" → "(extended by UC-61, UC-62 and UC-NEW-A)". [4LH]
- **UC-61** "Manage workspace members and roles | Admin, Leader | Add or remove members, change roles (extends UC-25)" → "Manage workspace members | Admin (Leader views) | Add or remove members, change their status or leader designation; roles are fixed (extends UC-25)". [4LH]
- **UC-NEW-A "Change workspace status"** (Admin). [4LH] + [Δ ABC]
  - Normal flow: "1. The Admin chooses Pause, Archive or Reactivate. 2. The Admin enters the reason. 3. The system checks the transition and that no render is running. 4. The system stores the status, the reason and the actor; the workspace becomes read-only unless it is ACTIVE."
  - Exceptions: "E1. No reason: 400. E2. ARCHIVED to INACTIVE: 409. E3. A render is running: 409."
  - Business rules: BR-16.
- **UC-NEW-B "Withdraw a publication"** (Reviewer, Leader, Admin). **[Δ ABC]**: viết lại theo Phase C.
  - Normal flow:
    > 1. The user opens a PUBLISHED clip, presses "Gỡ xuất bản" and reads what the withdrawal reaches.
    > 2. The user enters the reason and confirms.
    > 3. The system locks the project, marks every publication withdrawn, sets WITHDRAWN and records the history.
    > 4. The system sets the YouTube video to private and blocks the clip's video file on the render worker.
    > 5. The studio shows the reason, who withdrew the clip and when, and anything still left to do.
  - Alternative flows:
    > 4a. The channel was connected without the permission to change privacy: the studio asks to reconnect the channel; the user then presses "Thử lại".
    > 4b. The render worker cannot be reached: the studio says so; the user presses "Thử lại" later.
  - Exceptions: "E1. No reason: 400. E2. The clip is not PUBLISHED: 409. E3. A Writer or Producer: 403. E4. Already withdrawn: 409."
  - Business rules: BR-14.

#### 5.1.4 Functional requirements (Table 11)

| FR | Hiện tại | Đề xuất | |
|---|---|---|---|
| FR-07 | Only an Admin shall add or remove members, change a member's status or appoint/revoke a leader (BR-02). | … appoint/revoke a leader; nobody, an Admin included, shall change a member's role (BR-02, BR-04). Kiểm chứng thêm: "Given any user, when it sends a different role for a member, then 409 ROLE_LOCKED and nothing changes." | [4LH] |
| FR-08 | A Leader shall change members' roles inside their own workspace. *(Actor Leader)* | Actor: System. "The system shall keep each member's role fixed from joining the workspace to leaving it; a member who has acted in the workspace shall be added back only with the same role, and a project role shall equal the workspace role (BR-04, BR-32)." Kiểm chứng: "Given a member who submitted a script as WRITER, when an Admin removes them and adds them back as REVIEWER, then 409 ROLE_HISTORY_CONFLICT and nothing is written; a join request with another role gives 409 ROLE_LOCKED." | [4LH] |
| FR-16 | (giữ) | Thêm: "A workspace is not deleted; see FR-NEW-A." | [4LH] |
| FR-24, FR-36 (kiểm chứng) | (giữ) | Thêm: "Given the person who submitted the script (or sent the clip for review, revised its composition or requested its render), when they decide on it under any role, an Admin included, then 403 SELF_REVIEW_FORBIDDEN; given two decisions at the same moment, exactly one applies." FR-36 còn có thay đổi của PR #18 (QA phải pass khi duyệt video): xem `VIDEO_QA_GATE` | [4LH] |
| FR-39, FR-40 (kiểm chứng) | (giữ) | Thêm: "A withdrawn clip is refused (FR-NEW-B)." | [4LH] |
| FR-45 | … then the member holds that role in the project and keeps it when the workspace role changes; … | … then the member holds their workspace role in the project; a request with another role gives 409 ROLE_LOCKED; … | [4LH] |
| **FR-NEW-A** (Must, Admin) | – | "An Admin shall change a workspace status between ACTIVE, INACTIVE and ARCHIVED with a reason (not needed from INACTIVE back to ACTIVE); in INACTIVE or ARCHIVED every write in the workspace, including STEM validation and AI requests, shall be refused with 409 WORKSPACE_READ_ONLY while reading stays open; a workspace with a render running shall not be paused or archived (BR-16)." Kiểm chứng: "Given an ACTIVE workspace, when an Admin archives it with a reason, then it is ARCHIVED, its projects stay readable and a script submit gives 409 WORKSPACE_READ_ONLY; ARCHIVED to INACTIVE gives 409 WORKSPACE_TRANSITION_NOT_ALLOWED; a Leader gets 403; DELETE /workspaces/{id} gives 405." | [4LH] + [Δ ABC] (STEM, AI) |
| **FR-NEW-B** (Must, Reviewer/Leader/Admin) | – | "A Reviewer of the project, a Leader of its workspace or an Admin shall withdraw a published clip with a reason, also in an archived project; the clip leaves the library, its LMS embed code is no longer returned and it cannot be rendered, approved or published again; after the withdrawal is saved the system shall set its YouTube video to private and block its video file on the render worker, show what was reached, and let the user retry what is left (BR-14)." Kiểm chứng: "Given a PUBLISHED clip, when its Reviewer withdraws it with a reason, then the video is WITHDRAWN, the history records PUBLISHED → WITHDRAWN with the reason, the clip is not in the library, the worker URL of its MP4 answers 404 and, on a channel connected with the youtube.force-ssl scope, the YouTube video is private; without the scope the upload stays WITHDRAW_MANUAL_REQUIRED with a reconnect hint; without a reason 400 WITHDRAW_REASON_REQUIRED; a Producer or a Writer gets 403; a second withdrawal, a render or a publish gives 409 PROJECT_WITHDRAWN." | **[Δ ABC]** (thay câu "flagged for removal by hand") |

#### 5.1.5 Role matrix (Table 12)

| Dòng | Đề xuất | |
|---|---|---|
| "Change a member's role in the workspace" (Leader Y, Admin Y) | Đặt "–" cho mọi cột, hoặc xoá dòng và thêm chú thích "Roles are fixed (BR-04)" | [4LH] |
| *(mới)* "Change a workspace status (pause, archive, reactivate)" | Chỉ Admin Y | [4LH] |
| *(mới)* "Withdraw a published clip; retry its YouTube and embed effects" | Reviewer Y (của project), Leader Y, Admin Y; Writer –, Producer – | [4LH] + [Δ ABC] (thử lại) |
| "Approve script or request changes" / "Approve video or send it back" | Thêm chú thích: "never on content one wrote, submitted or produced (BR-30)" | [4LH] |

#### 5.1.6 Entity lifecycle (mục 4.4, Figure 8, Table 13)

- **Câu mở đầu** "The clip project has two business lifecycles: the script status and the video status." Thêm: "A workspace has a third: ACTIVE, INACTIVE and ARCHIVED (Table 13b)." [4LH]
- **Figure 8 (video)**:
  - thêm `PUBLISHED → WITHDRAWN` (nhãn "Reviewer, Leader or Admin withdraws with a reason (BR-14)") và `WITHDRAWN → [*]`;
  - **cùng lúc** thêm `APPROVED → NOT_RENDERED` của PR #18 (Reviewer sends back, BR-07, unpublished, no render running);
  - guard của `IN_QA → APPROVED` thêm "QA passes (BR-08)" (PR #18).
  - [4LH] + PR #18
- **Table 13, dòng mới**: "Video PUBLISHED | Reviewer, Leader or Admin withdraws the clip with a reason | BR-14 | Video WITHDRAWN | Reviewer, Leader, Admin". [4LH]
- **Đoạn "Forbidden transitions"**, thêm trước "Each is refused and changes nothing":
  > "…; withdrawing a clip that is not PUBLISHED, or without a reason (BR-14); any change of a WITHDRAWN clip: render, review, publish or a second withdrawal (BR-14); deciding on content one wrote, submitted or produced, under any role (BR-30); any write in an INACTIVE or ARCHIVED workspace (BR-16)."

  [4LH]
- **Table 13b mới (workspace)**. [4LH]
  - 5 chuyển hợp lệ, Actor Admin, Guard BR-16 và không có render đang chạy:
    - `ACTIVE → INACTIVE` (reason)
    - `INACTIVE → ACTIVE` (no reason)
    - `ACTIVE → ARCHIVED` (reason)
    - `INACTIVE → ARCHIVED` (reason)
    - `ARCHIVED → ACTIVE` (reason)
  - Bị cấm: `ARCHIVED → INACTIVE`; xoá workspace.
- File nguồn sơ đồ: `1_SEP490/diagrams/r3-sm-video.mmd` (không có trong repo), ảnh gốc từ `2_Diagrams/04 State machine diagram.drawio`. Trong repo: `docs/diagrams/07-state-video.mmd`.

#### 5.1.7 Non-screen functions, external interfaces

| Chỗ | Đề xuất | |
|---|---|---|
| Table NS (mục 4.5), dòng mới | "NS-NEW Withdrawal effects | The withdrawal is saved, or the user retries | Video URLs of the clip; YouTube uploads waiting for removal | Worker file blocked (kept if another live clip uses it); YouTube video private; result per file and video | BR-14" | [Δ ABC] |
| Table 20, dòng YouTube Data API | Data exchanged: "MP4, title, description, privacy; video ID and status; privacy change of a withdrawn video". Notes: "Scopes youtube.upload, youtube.readonly and youtube.force-ssl; uploads are private until Google verifies the OAuth app" | [Δ ABC] |

#### 5.1.8 Traceability (Table 23)

| BR | UC | FR | UI |
|---|---|---|---|
| BR-02 | UC-61 | FR-07 *(bỏ FR-08)* | UI-15 |
| BR-04 | UC-25, UC-61, UC-30 | FR-06, FR-07, FR-08, FR-45 | UI-14, UI-15, UI-19 |
| BR-14 | UC-22, UC-NEW-B | FR-39, FR-40, FR-NEW-B | UI-11, UI-08, UI-10 |
| BR-16 | UC-28, UC-NEW-A | FR-16, FR-NEW-A | UI-04, UI-14 |
| BR-30 | UC-29, UC-52, UC-54, UC-55 | FR-17, FR-24, FR-36, FR-68 | UI-08, UI-18, UI-20 |
| BR-32 | UC-30 | FR-08, FR-45 | UI-19 |

UI-08, UI-10: thanh "Gỡ xuất bản" trong studio. Nút đổi trạng thái workspace nằm ở Admin portal (UI-13/UI-14).

#### 5.1.9 Đếm lại

Report 7 Abstract ghi "67 use cases and 73 functional requirements". Nếu cấp mã cho UC-NEW-A/B và FR-NEW-A/B thì thành 69 và 75. Ghi chú UC/FR mới là phần vượt Review 2 Commitment.

### 5.2 Report 4 (SDD) và Report 7 phần V

| Chỗ | Hiện tại | Đề xuất | |
|---|---|---|---|
| Table 1, Core API | … workspace and project lifecycle, … | Giữ; thêm "publication withdrawal" | [4LH] |
| Table 1, Render worker | Queues render jobs, synthesises narration …, renders MP4 … and reports progress by callback. | … and reports progress by callback; blocks the video file of a withdrawn clip on request. Communicates with: thêm "Core API (quarantine request, HTTPS with a service key)" | [Δ ABC] |
| Table 1 / 1.1, YouTube | Core API ↔ YouTube (HTTPS) | Ghi rõ: upload và đổi privacy (videos.update) | [Δ ABC] |
| ADR (tuỳ chọn) | – | **ADR-06** "Pessimistic row lock for decisions": `SELECT … FOR UPDATE` trên project, thứ tự khoá project → script_version → workspace → composition → render_job, timeout 5 s → 409 PROJECT_BUSY; bỏ `@Version` vì gây 409 giả khi lưu nháp và callback. **ADR-07** "Withdrawal effects outside the transaction": gọi YouTube và worker sau khi commit, có thể thử lại, để dịch vụ ngoài chậm không giữ khoá project | [4LH] / [Δ ABC] |
| 2.2 đoạn đầu | … replays the 30 migrations (V1 to V28 and the two auth scripts applied by hand) … | Cập nhật tới V31 (V29 `more_visual_themes`, V30 `workspace_lifecycle`, V31 `publication_withdrawal`); số bảng không đổi (39) | [4LH] |
| 2.2 câu constraint | Business rules that the database can check are constraints: … | Thêm: "… a workspace with projects cannot be deleted (ON DELETE RESTRICT, BR-16); a video status outside the lifecycle, including WITHDRAWN, is refused (CHECK) …". **Không** ghi `workspace_members` là RESTRICT (vẫn CASCADE, rủi ro #9) | [4LH] |
| Table 10, `workspaces` | Subject teams \| … \| – | "Subject teams with a lifecycle status (ACTIVE, INACTIVE, ARCHIVED), its reason, who changed it and when" \| 1 CHECK | [4LH] |
| Table 10, `clip_projects` | workspace_id → workspaces | "workspace_id → workspaces (ON DELETE RESTRICT)"; CHECK video_status thêm WITHDRAWN | [4LH] |
| Table 10, `publications` | Publication per target with upload status (BR-14) | "… and its withdrawal: withdrawn_at, withdrawn_by, withdraw_reason; upload status adds WITHDRAW_MANUAL_REQUIRED and WITHDRAWN" | [4LH] |
| Table 10, `status_histories`, `contribution_events` | (CHECK) | CHECK thêm `WITHDRAWN` / `PUBLICATION_WITHDRAWN` | [4LH] |
| Figure 4a, 4b | ERD từ migration 30/11 | Sinh lại bằng `tools/erd_logical.py` sau V31 | [4LH] |
| 2.3 | … (V1 to V22, V27, V28) and db/bridge-prod (V23 to V26) … | Thêm V29 → V31; V30 và V31 áp tay lên production ngày 03/12/2026 bằng `docs/business-hardening/V30_apply_production.sql`, `V31_apply_production.sql` (có kiểm trước/sau, chạy lại an toàn) | [4LH] |
| Table 11, `WorkspaceAccess` | Admin passes except for content approval | "… except for content approval, and never on content they made (BR-30); a seat counts for writing and AI only in an ACTIVE workspace (BR-16)" | [4LH] + [Δ ABC] |
| Table 11, `WorkspaceService` | BR-01, BR-02, BR-03, BR-04 | Thêm "fixed roles; workspace status changes (BR-04, BR-16)" | [4LH] |
| Table 11, `ScriptService` | BR-05 … BR-10 | Thêm "locks the project row before every decision (BR-30)" | [4LH] |
| Table 11, dòng mới | – | `ReviewIndependenceGuard` (BR-30: decider ≠ who wrote, submitted or produced); `WorkspaceGuard` (BR-16: read-only check with FOR SHARE); `PublicationWithdrawalService` (BR-14: withdraw under the project lock); `PublicationWithdrawalEffects` (BR-14: YouTube private, worker file blocked, retry) | [4LH] + [Δ ABC] |
| Figure 5 (class) | – | Thêm 4 lớp trên | [4LH] + [Δ ABC] |
| Figure 6, 8 (sequence) | – | Ngay sau controller → service: `ScriptService->>DB: lockOrThrow(projectId) SELECT … FOR UPDATE (5 s → 409 PROJECT_BUSY)`, rồi `ReviewIndependenceGuard: 403 SELF_REVIEW_FORBIDDEN`, rồi mới kiểm trạng thái. Figure 8 còn có bước QA gate của PR #18 | [4LH] |
| *(tuỳ chọn)* Figure mới "Withdraw a clip" | – | Reviewer → withdraw → lock → WITHDRAWN, commit → Effects: worker quarantine, YouTube videos.list + videos.update(private) → response; nhánh thiếu scope → RECONNECT_REQUIRED | [Δ ABC] |
| 3.4 đoạn đầu | … all 98 endpoints … | Đếm lại bằng `tools/endpoints_from_code.py` (thêm `PATCH /workspaces/{id}/status`, `POST /scripts/{id}/withdraw`, `POST /scripts/{id}/withdraw/effects`; bỏ `DELETE /workspaces/{id}`) | [4LH] + [Δ ABC] |
| Table 12 (endpoints), `PATCH …/members/{memberId}` | Change a member role \| FR-08 \| Leader, Admin | "Change a member's status or leader designation; the role is fixed (409 ROLE_LOCKED)" \| FR-07 \| Admin | [4LH] |
| Table 12, dòng mới | – | `PATCH /api/v1/workspaces/{id}/status` \| Pause, archive or reactivate a workspace \| FR-NEW-A \| Admin. `POST /api/v1/scripts/{projectId}/withdraw` \| Withdraw a published clip \| FR-NEW-B \| Reviewer, Leader, Admin. `POST /api/v1/scripts/{projectId}/withdraw/effects` \| Retry the YouTube and embed effects \| FR-NEW-B \| Reviewer, Leader, Admin | [4LH] + [Δ ABC] |
| Table 13 (design traceability) | FR-08 \| UI-15 \| WorkspaceService, WorkspaceAccess | FR-08 \| UI-15, UI-19 \| WorkspaceService, ProjectCollabService \| workspace_members, project_members, contribution_events. Thêm FR-NEW-A \| UI-13/14 \| WorkspaceController, WorkspaceService, WorkspaceGuard \| workspaces, clip_projects. FR-NEW-B \| UI-08, UI-10 \| PublishController, PublicationWithdrawalService, PublicationWithdrawalEffects, YoutubeUploadService, RenderServiceClient \| publications, clip_projects, status_histories, contribution_events | [4LH] + [Δ ABC] |

### 5.3 Report 5 (Test) và Report 7 phần VI

Giữ nguyên các số cam kết Review 2 (149 TC, 17 feature, 4 WF, 18 transition, 8 NFR). Phần mới ghi là "beyond the Commitment".

| Chỗ | Đề xuất | |
|---|---|---|
| TC-120 | "Admin creates the team, a member changes the temporary password, the Leader sees the fixed roles and cannot change them (409 ROLE_LOCKED) or remove a member (403)". Test giữ `wf01-team-setup.spec.ts (4 steps in sequence)` | [4LH] |
| TR mới | Clip: TR-NEW-1 `PUBLISHED → WITHDRAWN` (valid), TR-NEW-2 withdraw a clip that is not PUBLISHED (forbidden), TR-NEW-3 any change of a WITHDRAWN clip (forbidden). Workspace: TR-NEW-4 … 8 (5 valid), TR-NEW-9 `ARCHIVED → INACTIVE`, TR-NEW-10 delete a workspace (405, DB RESTRICT). Test theo mục 9.6 của `BUSINESS_HARDENING`. Cộng các chuyển của PR #18 | [4LH] |
| TR-13 | Giữ. Thêm TR riêng: "Forbidden: decide on content one wrote, submitted or produced, under any role, an Admin included" (`ReviewIntegrityPostgresTest`) | [4LH] |
| Câu tổng | Thêm sau câu "… 18 state transitions and 8 NFRs of the Review 2 Commitment": "Beyond the Commitment, the business hardening of 03–04/12/2026 adds 3 clip transitions (1 valid, 2 forbidden) and the workspace lifecycle (5 valid, 2 forbidden); they are tested but not counted against the Commitment." | [4LH] |
| Workbook `Report5_Test Cases.xlsx` | Thêm **TC-NEW-01 → TC-NEW-43** (mục 6.1, 11.2, 12.3, 13.5 của `BUSINESS_HARDENING`): 01–29 cho 4 lỗ hổng, 30–33 Phase A, 34–36 Phase B, 37–43 Phase C. Cộng TC của PR #18. Cập nhật tổng và tỉ lệ ở Test Statistics | [4LH] + **[Δ ABC]** (30–43) |
| Table 3, Test runs | Số cũ: BE c469204 658 test; FE 5d4a2c8 Vitest 300, Playwright 34 + 3; RENDER b5c2073 36. Thay bằng lượt CI trên `main` mới: BE `126a942`, FE `a215425`, RENDER `b7a58c2` (local: BE 756, FE 428, RENDER 40, Playwright 34 qua + 3 skip) | [Δ ABC] |
| Table 4, Defect Summary | Thêm defect phát hiện 03–04/12, lần này ghi mức độ: 4 lỗ hổng nghiệp vụ (Major, đã sửa); `LazyInitializationException` ở sync-durations (Major, phát hiện ở P4, đã sửa); lỗi cổng QA (PR #18); `fetchVideoBytes` tải nội dung giả lên YouTube (Major, có từ trước, đã sửa 04/12, mục 8). Khi PR sửa lỗi này đã merge thì giữ được câu "no open defect" | [Δ ABC] |
| Table 6, Coverage | BR-02, BR-04, BR-14, BR-16, BR-30, BR-32 thêm TC-NEW tương ứng (BR-14 thêm 30, 31, 37–43; BR-16 thêm 32–36) | [4LH] + [Δ ABC] |
| Mục 7, câu "all 18 transitions of Report 3 section 4.4 (11 valid, 7 forbidden)" | Giữ; thêm "and the 3 clip and 7 workspace transitions added on 03/12/2026" | [4LH] |
| Mục 6 Validation, "Changes after feedback" | Thêm: "A business review after the report (03/12/2026) found four rule gaps (role change leading to self-approval, hard delete of a workspace, simultaneous decisions, no way to withdraw a clip); all four are fixed and tested." | [4LH] |

### 5.4 Report 6 (User Guide) và Report 7 phần VII

| Chỗ | Hiện tại | Đề xuất | |
|---|---|---|---|
| Table 1, source commits | STEMotion_BE c469204; STEMotion_FE 5d4a2c8; STEMotion_RENDER b5c2073 | BE `126a942`, FE `a215425`, RENDER `b7a58c2` (hoặc tag phát hành) | [Δ ABC] |
| Table 1, Database scripts | Flyway V1 to V28 | Flyway V1 to V31; V30, V31 có script áp tay ở `docs/business-hardening/` | [4LH] |
| 2.2 bước 2 | … then V23 to V26 from db/bridge-prod …, then V28, … | … then V28 to V31 (V30 and V31 with the production scripts in docs/business-hardening), … | [4LH] |
| 2.3 YouTube | YOUTUBE_CLIENT_ID, … YOUTUBE_RETURN_URL. | Thêm: "The OAuth consent screen must list the scopes youtube.upload, youtube.readonly and youtube.force-ssl (the last one lets a withdrawal make the video private)." | [Δ ABC] |
| Demo accounts, Writer and Leader | Leader of Team Demo: roles, proposals, join requests | Leader of Team Demo: proposals, join requests | [4LH] |
| Mục 3, đoạn giới thiệu | … the Admin creates accounts and workspaces, and a Leader inside the workspace manages roles. | … the Admin creates accounts and workspaces and gives each member a role that stays fixed, and a Leader inside the workspace approves proposals and join requests. | [4LH] |
| WF-01 bước 5 | The Leader opens "Thành viên" to change member roles; adding or removing members stays with the Admin. | Anyone in the team can open "Thành viên" to see each member's role ("Vai trò cố định từ lúc vào workspace"). A role is fixed when the member is added and nobody can change it; adding or removing members, statuses and leaders stays with the Admin. | [4LH] |
| WF-04 bước 2 (kết nối kênh) | Once per workspace, the Producer or the Admin connects the YouTube channel … | Thêm: "The consent screen asks for three permissions, including managing the channel's videos, which a withdrawal needs to make a video private. A channel connected before 04/12/2026 shows a warning with "Kết nối lại kênh": reconnect it once." | [Δ ABC] |
| Mục mới, Admin "Pause, archive or reactivate a workspace" | – | Như mục 9.7 của `BUSINESS_HARDENING` (nút "Tạm ngưng", "Lưu trữ", "Kích hoạt lại", ô "Lý do đổi trạng thái", banner "Chỉ xem: …", ô "Hiện tổ đã lưu trữ") | [4LH] |
| Mục mới trong WF-04, "Withdraw a published clip" | – | Khung bên dưới | **[Δ ABC]**: thay bản mục 9.7 cũ |
| Mục 4, "Updating versions" | … rebuild the Docker images on the team machine. | Thêm: "When a release changes both, update the render worker before the core API (the withdrawal calls a worker route)." | [Δ ABC] |
| Mục 4, "Before a demo" | … reconnect the YouTube channel if it was connected more than about 7 days earlier … | Giữ; thêm "and check that the channel panel shows no "Kết nối lại kênh" warning". | [Δ ABC] |
| Table 4, Troubleshooting | – | Thêm các dòng bên dưới | [4LH] + [Δ ABC] |

**Hướng dẫn "Withdraw a published clip" (bản sau Phase C):**

> **Who:** the Reviewer of the project, a Leader or the Admin. **When:** an error is found in a published clip.
>
> **Steps:**
> 1. Open the clip and press "Gỡ xuất bản". The dialog says the YouTube video will be made private, not deleted, and that LMS embed codes already pasted will stop playing.
> 2. Enter the reason in "Lý do gỡ xuất bản" and press "Xác nhận gỡ xuất bản".
>
> **Expected result:** the bar shows "Đã gỡ xuất bản" with the reason, who withdrew the clip and when. The clip leaves the library at once and cannot be rendered, reviewed or published again. Its YouTube video is private, and its video file is blocked, so embeds stop playing. The project may also be an archived one.
>
> **If something is left:** the bar and the message say what. If the YouTube video is still public because the channel must be reconnected, the Producer or Admin presses "Kết nối lại kênh" in the channel panel. Then press "Thử lại: ẩn video YouTube và chặn file video". If the render worker was unreachable, press the same button later. To publish a corrected clip, archive this project and start a new one.

**Dòng thêm vào Troubleshooting:**

| Problem | Cause | Resolution |
|---|---|---|
| 409 ROLE_LOCKED when saving a member or joining a project | Roles are fixed | Keep the role; to change who does a job, add another member |
| 409 ROLE_HISTORY_CONFLICT when adding a member | The person already acted in this team with another role | Add them back with that role |
| 403 SELF_REVIEW_FORBIDDEN when approving | You wrote, submitted or produced this content | Another Reviewer decides |
| 409 PROJECT_BUSY | Someone else is deciding on the same project | Reload and try again |
| 409 WORKSPACE_READ_ONLY (also for STEM checks and AI) | The team is paused or archived | Ask the Admin to reactivate it |
| 409 PROJECT_WITHDRAWN | The clip was withdrawn | Archive the project and start a new one |
| After a withdrawal, "Video YouTube vẫn công khai: cần kết nối lại kênh …" | The channel was connected before the permission to change privacy was requested | Reconnect the channel ("Kết nối lại kênh"), then "Thử lại" on the withdrawn clip |
| "Máy render chưa chặn được file video …" | The render worker was down or runs an older version | Start the worker (section 4), then "Thử lại" |

**Ảnh chụp lại:**

- `ManageMembersModal` (vai trò dạng nhãn).
- Admin portal (nút đổi trạng thái).
- Hộp thoại "Gỡ xuất bản" và thanh "Đã gỡ xuất bản" (có lý do, kết quả YouTube và file).
- Panel kênh YouTube có cảnh báo "Kết nối lại kênh".

### 5.5 Report 7, các phần riêng (không sao chép từ Report 3 → 6)

| Chỗ | Hiện tại | Đề xuất | |
|---|---|---|---|
| Abstract | … 67 use cases and 73 functional requirements … 149 registered test cases … 658 back-end, 300 front-end and 37 browser tests … | Cập nhật số UC/FR (5.1.9) và số test theo CI mới (5.3). Có thể thêm một câu: "A business review after the report closed four rule gaps: roles are now fixed, nobody decides on their own content, a workspace is archived instead of deleted, and a published clip can be withdrawn everywhere it was released." | [4LH] + [Δ ABC] |
| Phần I mục 10, Table 9 (Changes from register) | – | Dòng mới: "Business rules \| Leader changes roles; workspace hard delete; no withdrawal \| Fixed roles and self-review check; workspace lifecycle; publication withdrawal (YouTube private, embed blocked) \| Found in the business review of 03/12/2026 \| *(ngày nhóm báo thầy)*" | [4LH] + [Δ ABC] |
| Phần II mục 6, R-04 | The YouTube OAuth app is not verified: uploads stay private and the channel token expires after about 7 days | Giữ; Mitigation thêm "a channel connected before 04/12/2026 is reconnected once to grant the youtube.force-ssl scope used by withdrawals" | [Δ ABC] |
| Phần II mục 6, rủi ro mới (tuỳ chọn) | – | "R-09 Rules in the reports drift from the code after late fixes \| Medium \| Medium \| One change list per fix (`docs/REPORT_SYNC_2026-12-04.md`), reports checked against it before submission \| A report sentence contradicts an API answer" | [Δ ABC] |
| Phần I mục 5.3 Limitations | LI-01 → LI-10 | Không bắt buộc đổi. Nếu cần, thêm các giới hạn ở 5.6 (kênh cũ phải kết nối lại, lịch sử workspace) | [Δ ABC] |

### 5.6 Slide `Defense Slides_FA26SE054.pptx`

| Slide | Hiện tại | Đề xuất | |
|---|---|---|---|
| 5 Main Actors, Leader | Assign roles, approve proposals and join requests, release edit leases | Approve proposals and join requests, release edit leases (roles are fixed) | [4LH] (mục 9 cũ bỏ sót) |
| 5, ghi chú người nói | … Leader là cờ trên một thành viên, không phải role riêng. | Thêm: "Vai trò cố định từ lúc vào workspace; không ai đổi được, kể cả Admin." | [4LH] |
| 7 Business Flow | Result: clip approved, then published after QA and the STEM check (BR-13, BR-ST14) | "… published after QA and the STEM check; withdrawn with a reason if an error is found (BR-13, BR-ST14, BR-14)". Exceptions thêm: "a decision by whoever made the content is refused (BR-30)" | [4LH] |
| 8 State Machine | Hình vòng đời video kết thúc ở PUBLISHED | Vẽ lại: thêm `PUBLISHED → WITHDRAWN` (cuối), `APPROVED → NOT_RENDERED` (PR #18). Ghi chú người nói thêm: "WITHDRAWN là trạng thái cuối; workspace có vòng đời ACTIVE/INACTIVE/ARCHIVED" | [4LH] + PR #18 |
| 12 Sequence | 4 gạch đầu dòng | Thêm: "The project row is locked first: two decisions at once give one result; the other waits or gets 409 PROJECT_BUSY" và "Whoever submitted or produced the content cannot decide on it (403)". Sơ đồ thêm bước `lockOrThrow` | [4LH] |
| 13 Class Design | WorkspaceAccess, ScriptService, RenderService, PublishService | Thêm `ReviewIndependenceGuard` (BR-30), `PublicationWithdrawalService` (BR-14) | [4LH] |
| 15 Database Logical | `video_status … CHECK IN (NOT_RENDERED, RENDERING, IN_QA, APPROVED, PUBLISHED)`; `workspace_id … FK → workspaces ON DELETE CASCADE`; "39 tables from Flyway migrations V1 to V28" | `CHECK IN (…, PUBLISHED, WITHDRAWN)`; `FK → workspaces ON DELETE RESTRICT`; "V1 to V31". Chú thích: "A workspace is never deleted; it is ACTIVE, INACTIVE or ARCHIVED (BR-16)." | [4LH] |
| 16 Traceability | 4 dòng | Thêm: "FR-NEW-B Withdraw a published clip (BR-14) \| UI-08/UI-10 studio \| PublicationWithdrawalService, PublicationWithdrawalEffects \| publications \| TC-NEW-20 to 27, 37 to 43" | [4LH] + [Δ ABC] |
| 17 Demo Plan | WF-01 \| Admin creates the team; Leader assigns roles \| workspace | WF-01 \| Admin creates the team; roles are fixed from joining \| workspace | [4LH] |
| 18 Demo WF-01 | State: … member role changed by the Leader. BR-02 only Admin changes members. Exception: … The Leader removes a member: 403 (DS-01b) | State: "… member roles fixed". BR: "BR-02 only Admin changes members; BR-04 roles are fixed". Exception thêm: "Changing a role: 409 ROLE_LOCKED (DS-01b)". Ghi chú người nói: bỏ "tài khoản Leader … đổi vai trò" | [4LH] |
| 21 Demo WF-04 | State: Video IN_QA → APPROVED → PUBLISHED | "… → PUBLISHED (→ WITHDRAWN with a reason if an error is found)". Exception thêm: "The Producer approving their own clip: 403". Ghi chú người nói (tuỳ chọn): demo gỡ một clip, video YouTube chuyển private, mã nhúng ngừng phát | [4LH] + [Δ ABC] |
| 22 Testing, 23 Achievements, 25 Conclusion | 658 tests; Vitest 300; 36 worker tests; main: BE c469204, FE 5d4a2c8, RENDER b5c2073; "no open Critical or Major defect" | Số và commit theo lượt CI mới (5.3). Câu defect theo Table 4 mới (`fetchVideoBytes` đã sửa, mục 8) | [Δ ABC] |
| 24 Limitations | 3 dòng (mục 9 cũ đề xuất thêm dòng "Withdrawal does not reach YouTube or a pasted LMS embed") | **Không** thêm dòng đó. Nếu muốn một dòng mới: "Withdrawal reaches YouTube only with the newer channel permission \| A channel connected before 04/12 must be reconnected once, until then the video stays public \| Reconnect channels before the defense" | **[Δ ABC]** |
| 26 Appendix, slide dự phòng mới (tuỳ chọn) | – | "A7 Business hardening after the report": bảng 4 lỗ hổng → cách vá → test. Mở khi hội đồng hỏi Câu 38 | [4LH] + [Δ ABC] |

### 5.7 File "Câu hỏi phản biện STEMotion"

| Câu | Hiện tại | Đề xuất | |
|---|---|---|---|
| 26 (Clip đã xuất bản mới phát hiện sai) | "… Hai giới hạn phải nói rõ: video trên YouTube phải gỡ tay vì quyền OAuth hiện chỉ cho upload; mã nhúng LMS trỏ thẳng file MP4 nên chỗ đã nhúng có thể vẫn xem được." Ý bắt buộc: "Ẩn khỏi thư viện; YouTube gỡ tay; LMS còn link" | "… Sau khi gỡ, hệ thống tự chuyển video YouTube sang riêng tư (không xoá, giữ bằng chứng) và yêu cầu máy render cách ly file MP4, nên mã nhúng LMS đã dán ngừng phát. Gỡ được cả khi project đã lưu trữ, và màn hình hiện lý do, người gỡ, thời điểm. Hai giới hạn còn lại: kênh kết nối trước 04/12 phải kết nối lại một lần để cấp quyền đổi chế độ hiển thị; kết quả chặn file chưa lưu vào DB nên màn hình luôn cho bấm Thử lại." Ý bắt buộc: "Ẩn khỏi thư viện; YouTube tự chuyển private; file MP4 bị cách ly, LMS ngừng phát; thử lại được" | **[Δ ABC]** |
| 34 (Thêm WITHDRAWN) | "… Đây là phần làm thêm sau báo cáo, vượt cam kết 18 chuyển trạng thái ở Review 2." | Giữ. Có thể thêm: "Cùng đợt, Reviewer trả được clip đã duyệt nhưng chưa xuất bản về sản xuất (APPROVED → NOT_RENDERED)" (PR #18) | PR #18 |
| 37 (INACTIVE khác ARCHIVED) | "Cả hai đều giữ nguyên dữ liệu, clip đã xuất bản vẫn nằm trong thư viện." | Giữ; thêm "Ở cả hai trạng thái, kiểm tra STEM và gọi AI cũng bị chặn để không tốn phí" | [Δ ABC] |
| 38 (Lỗ hổng phát hiện khi nào) | "… Sau đó nhóm vá bốn điểm …" | Thêm: "Ngày 04/12 nhóm làm tiếp ba đợt: gỡ được clip của project đã lưu trữ và hiện lý do gỡ; đổi trạng thái workspace không còn khoá mọi project; gỡ xuất bản tự chuyển video YouTube sang riêng tư và chặn file video. Mỗi đợt có test (TC-NEW-30 đến 43)." | [Δ ABC] |
| Câu mới (đề xuất) | – | "Gọi YouTube khi gỡ mà YouTube lỗi thì việc gỡ có bị huỷ không?" Trả lời: "Không. Việc gỡ commit trước; YouTube và máy render được gọi sau, ngoài transaction, để không giữ khoá project. Lỗi thì giữ trạng thái chờ, ghi lý do, và người gỡ bấm Thử lại; gọi lại nhiều lần vẫn an toàn." | [Δ ABC] |

### 5.8 Tài liệu kỹ thuật trong repo (không thuộc Report, làm sau)

Như mục 9.9 của `BUSINESS_HARDENING`:

- `docs/diagrams/07-state-video.mmd`, `11-activity-wf01.mmd`, `14-activity-wf04.mmd`, `33-seq-member-role.mmd`, `35-seq-review-script.mmd`, `39-seq-publish.mmd`, `05-erd.mmd`, các sơ đồ lớp;
- `docs/REQUIREMENTS.md`.

Phase C thêm: sơ đồ publish/withdraw cần bước Effects (worker quarantine, YouTube privacy).

## 6. Checklist cho Claude của Nemo

**1. Các cụm từ phải KHÔNG còn** trong Report 3 → 7, slide và file Câu hỏi (trừ khi đứng trong ngữ cảnh "trước đây"):

- "Leader … assigns roles", "change members' roles", "manages roles", "member role changed by the Leader", "Assign roles"
- "keeps it when the workspace role changes"
- "ON DELETE CASCADE" gắn với `clip_projects.workspace_id`
- "removed by hand", "keeps playing", "YouTube gỡ tay", "LMS còn link", "Withdrawal does not reach YouTube"
- "Flyway V1 to V28", "migrations V1 to V28" (khi nói phạm vi hiện tại)
- "MP4 files live in MinIO", "Object storage \| MinIO" (mục 8)
- "a FAIL finding answers 409", "QA not passed … : 409", "then 409 with the number of failed checks" (mục 8)

**2. Các ý phải CÓ:**

- BR-04 vai trò cố định.
- BR-30 "wrote, submitted or produced … Admin included" và "one at a time".
- BR-16 vòng đời workspace và chỉ đọc (kể cả STEM, AI).
- BR-14 gỡ xuất bản kèm YouTube private và chặn file.
- FR-NEW-A, FR-NEW-B, UC-NEW-A, UC-NEW-B (hoặc mã chính thức).
- Role matrix có 2 dòng mới.
- Figure 8 có `WITHDRAWN` và `APPROVED → NOT_RENDERED`; có Table 13b.
- Report 4 Table 12 có 3 endpoint mới; Table 10 có cột mới.
- Report 5 có TC-NEW-01 → 43 (hoặc mã chính thức) và câu "beyond the Commitment".
- Report 6 có hai hướng dẫn mới và 8 dòng troubleshooting.

**3. Nhất quán số liệu:**

- Số UC/FR ở Report 3, Abstract Report 7, slide.
- Số test giữa Report 5 Table 3, Report 7 Abstract, slide 22/25.
- Commit phát hành giữa Report 6 Table 1 và slide 23.

**4. Không đổi:** số cam kết Review 2; các luật STEM BR-ST*; NFR.

**5. Báo lại cho nhóm:** câu nào đã sửa, câu nào đã đúng sẵn, câu nào chưa chắc (ví dụ ngày báo thầy ở Report 7 Table 9).

## 7. Việc còn mở (không chặn Report)

- R2 (V32): `workspace_members` sang `RESTRICT`, bảng lịch sử trạng thái workspace (rủi ro #8, #9). Để sau.
- Kết nối lại kênh YouTube của các workspace đã kết nối trước 04/12. Với clip đã gỡ trước đó, bấm "Thử lại" để chuyển private và chặn file.
- Cấp mã chính thức cho các nhãn `*-NEW-*`.

## 8. Cập nhật sau lần đối chiếu của Claude của Nemo (chiều 04/12/2026)

Claude của Nemo đã đối chiếu tài liệu này với bản Report và slide sửa sáng 04/12. Các phát hiện mới đã được kiểm trong code:

| Phát hiện | Kiểm trong code | Report/slide cần sửa |
|---|---|---|
| MinIO không được dùng trên hệ thống đang chạy | BE không có code MinIO/S3; worker `USE_MINIO=false` (`.env.example`, `docs/HOME_HOSTING.md` của RENDER): video nằm trên đĩa worker, phát qua `/videos/…` | Report 4 Table 1 (dòng Object storage) và Report 7 phần V: ghi "Rendered MP4 files are kept on the render worker's disk; MinIO is optional and off in the hosted release". Report 6 mục 4 "Backup and restore": "Rendered MP4 files live in the render worker's output folder on the team machine …". Câu về MinIO ở mục 4 và 5.6 của tài liệu này đã bỏ |
| QA không đạt lúc xuất bản trả **400**, không phải 409 | `PublishService.java:169` (`badRequest`). Cổng QA khi duyệt video (PR #18) cũng trả 400 `QA_FAILED` | Slide 12. **Cả Report 3 / Report 7 phần III:** FR-38 kiểm chứng "then 409 with the number of failed checks" → "then 400 with the number of failed checks"; UC-22 Exceptions "E1. QA not passed or no STEM decision for this clip: 409" → tách: "E1. QA not passed: 400. E1b. No STEM decision for this clip: 409" |
| `fetchVideoBytes` tải nội dung giả lên YouTube | Có thật (`YoutubeUploadService.java:553` cũ) | **Đã sửa** trên nhánh `fix/youtube-video-bytes-20261204`: video được đọc một lần trước khi mở phiên upload; không đọc được (HTTP khác 200, không có file, rỗng, lỗi mạng) thì publication `FAILED` với lỗi "Could not read the rendered video (…); nothing was sent to YouTube. Check the render worker, then publish again." Test mới `YoutubePublishAcceptanceTest.RF08_UNREADABLE_VIDEO_FAILS_WITHOUT_UPLOADING`; test cũ thôi dùng URL thật ngoài mạng và kiểm đúng nội dung MP4 tới YouTube. Report 5 thêm 1 TC và ghi defect này là Major, đã sửa |
| Số TC cho 4 lỗ hổng: 29 (tài liệu này) và 28 (bản ở máy) | Không kiểm được (workbook ở máy Nemo) | Dò ánh xạ TC-NEW-01 → 29 sang TC-150 → 177. Nhiều khả năng TC-NEW-29 (viết lại DS-01b) đã gộp vào dòng TC-120 |

## 9. Chốt BR-08: 180 giây là mức khuyến nghị (chiều 04/12/2026)

### Bối cảnh

- Từ 20/09, code chỉ **cảnh báo** (WARN) khi clip dài hơn 180 giây. Report 3/7 lại ghi BR-08 là "a clip must be 20 to 180 seconds long to pass QA", loại Hard.
- PR #18 (merge 12:49 ngày 04/12) đổi clip quá 180 giây thành **FAIL**, nên clip bị chặn cả lúc duyệt lẫn lúc xuất bản.
- Cũng ngày 04/12, lúc 12:01, FE commit `2098867` nâng ngưỡng trên studio lên 300 giây. Hệ quả: clip dài 181–300 giây được FE báo hợp lệ nhưng bị BE từ chối duyệt.
- Đơn đăng ký (mục 3.2 c) chỉ yêu cầu QA kiểm tra "duration bounds", **không cho con số**. Mục 3.2 d nhắm clip 60–90 giây; câu "renders < 5 min" là thời gian render, không phải độ dài clip.

### Quyết định của nhóm

- Clip dưới **20 giây**: không đạt QA (FAIL), chặn duyệt và xuất bản. Giữ như cũ.
- **180 giây là mức khuyến nghị.** Clip dài hơn chỉ nhận cảnh báo (WARN), vẫn duyệt và xuất bản được.
- Lý do chọn 180 giây:
  - bằng gấp đôi mức trên của mục tiêu 60–90 giây, đủ chỗ cho bài nhiều bước mà vẫn là clip ngắn;
  - clip 65–89 giây đã mất 218–390 giây để render, nên clip dài hơn nhiều sẽ làm nghẽn một worker duy nhất;
  - số cảnh ít (thường 3–12) giữ số lần gọi TTS nhỏ.

### Code (nhánh `fix/clip-length-recommended-20261204` ở BE và FE)

- **BE `ClipQaService`:**
  - clip quá 180 giây là WARN, với thông báo "Clip dài Ns, vượt mức khuyến nghị 180s.";
  - QA vẫn đạt, nên cổng QA lúc duyệt (PR #18) và lúc xuất bản không chặn clip này.
- **FE:**
  - Writer Studio hiện "Dài hơn khuyến nghị 180s";
  - Producer Studio hiện huy hiệu vàng, không tính là lỗi;
  - ngưỡng 300 giây đã bỏ.

### Report và tài liệu cần sửa

| Chỗ | Hiện tại | Đề xuất |
|---|---|---|
| Report 3 / Report 7 phần III, bảng BR, dòng BR-08 | "A script needs at least one scene before review; a clip must be 20 to 180 seconds long to pass QA." Nguồn "Registration form 3.2 c, QA bounds"; loại Hard | "A script needs at least one scene before review; a clip must be at least 20 seconds long to pass QA, and 180 seconds is the recommended maximum: a longer clip gets a QA warning but can still be approved and published." Nguồn: "Registration form 3.2 c (QA must check duration bounds); the 20 s minimum and the 180 s recommendation were set by the team from the 60–90 s target (3.2 a, d)". Loại: Hard (một cảnh trở lên, tối thiểu 20 giây); khuyến nghị (180 giây) |
| Report 7 phần V, đoạn "Complexity and limits" | "Clips are 20 to 180 seconds (BR-08), so n is small (usually 3 to 12)." | "Clips are at least 20 seconds and recommended to stay under 180 seconds (BR-08), so n is small (usually 3 to 12)." |
| Report 5, các TC của BR-08 (TC-064 → 070) | Không có TC cho trần 180 giây | Thêm 3 TC theo `ClipQaServiceTest`: (1) clip 184 giây chỉ nhận WARN và QA vẫn đạt (`warnsOnTooLongClip`); (2) đúng 180 giây thì không có cảnh báo (`acceptsTheMaximumLength`); (3) QA trên composition cảnh báo, không chặn (`compositionQaWarnsOnTheClipLength`) |
| Figure 8 / Table 13, guard `IN_QA → APPROVED` | "QA passes (BR-08)" (mục 5.1.6) | Giữ. QA vẫn chặn clip dưới 20 giây và các lỗi FAIL khác; chỉ trần 180 giây không chặn |
| Câu hỏi phản biện, Câu 3 (nguồn BR) | "BR-05, BR-06, BR-08, BR-12 lấy từ đơn đăng ký" | "… BR-08: đơn yêu cầu QA có giới hạn thời lượng; con số 20 giây tối thiểu và 180 giây khuyến nghị do nhóm chọn từ mục tiêu 60–90 giây" |
| Câu hỏi phản biện, Câu 25 (điều kiện xuất bản) | – | Nếu thêm ý về QA lúc duyệt: **không** ghi "clip quá 180 giây không đạt". Ghi: "clip dưới 20 giây không đạt; quá 180 giây chỉ cảnh báo" |

Câu trả lời gợi ý khi bị hỏi "180 giây lấy ở đâu":

> "Đơn đăng ký yêu cầu QA kiểm tra giới hạn thời lượng và nhắm clip 60–90 giây, nhưng không cho con số. Nhóm chọn tối thiểu 20 giây là bắt buộc, còn 180 giây là mức khuyến nghị: gấp đôi mục tiêu, để chừa chỗ cho bài nhiều bước mà vẫn giữ thời gian render trên một worker. Clip dài hơn chỉ bị cảnh báo, người duyệt vẫn quyết định."

## 10. TC-113 chạy thật trong CI (chiều 04/12/2026)

### Lỗi

TC-113 là test main path của F-17, Report 5 ghi "Auto" và trỏ `StemP6HttpTest.AI01RealJavaPythonGroundingIsUnverifiedAndDoesNotWriteDraft`.

Trong CI, lớp này **chạy 0 test**:
- Job backend không có Python, nên `assumeTrue` ở `@BeforeAll` bỏ qua cả lớp.
- Log ghi `Tests run: 0`. Lớp không bị tính là skip, nên con số 17 skip không lộ ra lỗi này.

Hệ quả: F-17 thực tế không có test main path chạy trong CI, trái với câu "every mandatory feature has a passing main-path test" của Report 5.

### Sửa

- **`.github/workflows/ci.yml`:**
  - Job backend cài Python 3.12 và `services/ai/requirements.lock`, giống job AI.
  - Đặt `P6_PYTHON` trỏ tới Python đó.
- **`StemP6HttpTest`:** nếu `P6_PYTHON` được đặt mà không phải file thì báo lỗi, không im lặng bỏ qua. Máy local không đặt biến thì vẫn bỏ qua như cũ.

### Lỗ hổng thứ hai: TC-078 (main path F-12)

TC-078 trỏ "live P6 library card and combined paging come from frozen BE projection". Test này nằm trong `STEMotion_FE/src/components/stem/StemFlow.p6-live.test.tsx`.

- Vitest của FE loại các file `*live.test.tsx`.
- Chỉ test Java `P6FrontendIntegrationUsesThisRealBackendAndPython` chạy nó, qua một đường dẫn cứng `phase-04/STEMotion_FE`.
- Vì vậy TC-078 cũng chưa từng chạy trong CI.

Sửa:
- CI backend checkout `STEMotion_FE` (nhánh `main`, repo public), cài Node 24, chạy `npm ci`, rồi đặt `P6_FE_DIR`.
- Test đọc `P6_FE_DIR`. Nếu biến có đặt mà sai thì báo lỗi. Nếu không đặt mà không tìm thấy FE thì skip, và lần này có tính vào số skip.

### Report cần sửa

- **Report 5 mục 3, câu "Test runs":** sau khi CI xanh, ghi số test BE mới và nói rõ `StemP6HttpTest` chạy trong CI. Câu "the skipped tests are the local-only Supabase and studio E2E classes" vẫn đúng.
- **TC-113 và TC-078:** giữ nguyên "Auto".
- **Lưu ý:** CI của BE chạy suite live trên FE `main`. Một thay đổi ở FE có thể làm đỏ CI của BE.
