# Video approval QA gate and send-back from APPROVED (04/12/2026)

Branches: BE `fix/video-qa-gate-20261204`, FE `fix/video-send-back-approved-20261204`.

## The bug

A clip that failed pre-publish QA could still be approved with `POST /api/v1/scripts/{projectId}/approve-video`.
`FeedbackService.approveVideo` never ran `ClipQaService`. Once the clip was `APPROVED`:

- the Producer had read-only access;
- `PublishService.publish` ran QA and refused (`qa.passed() == false`);
- `sendBackToProduction` accepted only `IN_QA`.

The clip was stuck for good.

Even with a gate at approval, a clip can still reach `APPROVED` and then fail QA. In the web-first flow the reviewer
approves the composition before any MP4 exists. `renderApproved` renders it afterwards, and only then can a
render-dependent check fail, such as `CAPTION_SYNC`. Both fixes are needed.

The reported example (total 184 s > 180 s) also showed a third mismatch:

- `ClipQaService` treated a clip over 180 s as a **WARN**, so it never blocked publishing.
- Report 3 (BR-08) says a clip must be 20 to 180 seconds long to pass QA.
- The studio (FE commit daa8e45) already shows over 180 s as a blocking error.

## Changes (BE)

### 1. QA gate on video approval (`FeedbackService.approveVideo`)

After the existing guards and checks, and before anything is written:

- lock, active workspace, reviewer seat, BR-30 independence;
- the STEM preparation;
- the `IN_QA` check and the open-notes check.

QA then runs, and every `FAIL` refuses the approval:

- **A rendered clip of the reviewed revision exists:** full QA, `ClipQaService.run`. This is the same check that
  publishing runs.
- **No such clip (approval in the web player):** `ClipQaService.runOnComposition` checks the composition itself
  and reads nothing of any render. A render of an earlier revision may still be the project's `videoUrl`, and its
  frozen scenes or captions must not judge the new composition. `RENDER_FRESHNESS` is not counted in this case,
  because the approval is what renders the MP4. Render-dependent checks run again when the clip is published.

Refusal: `400 QA_FAILED`. Nothing changes: the status stays `IN_QA`, no history row, no contribution, no render.

```json
{
  "code": "QA_FAILED",
  "message": "Kiểm tra tự động chưa đạt (1 lỗi). Trả clip về sản xuất để sửa rồi gửi duyệt lại.",
  "details": {
    "failCount": 1,
    "findings": [
      { "check": "DURATION_BOUNDS", "sceneId": null,
        "message": "Clip dài 184s, vượt mức tối đa 180s.",
        "suggestion": "Rút ngắn các phân cảnh hoặc tách thành nhiều clip ngắn." }
    ]
  }
}
```

A QA refusal is thrown inside the approval transaction, after `stem.prepare`. `prepare` writes only through that
transaction, so the refusal rolls it back with everything else, and a retry after the fix runs as a fresh approval.

### 2. Send-back from `APPROVED` (`FeedbackService.sendBackToProduction`)

- Allowed from `IN_QA` **and** `APPROVED`.
- `NOT_RENDERED`, `RENDERING`, `PUBLISHED` and `WITHDRAWN` still get 400: "Chỉ trả về sản xuất được clip đang chờ duyệt hoặc đã duyệt nhưng chưa xuất bản".
- Extra checks from `APPROVED`:
  - `409 RENDER_IN_PROGRESS` while a render job is `QUEUED` or `PROCESSING` (`RenderService.hasActiveRender`).
    Otherwise the approved render's COMPLETED callback would find `NOT_RENDERED` and move the clip straight back
    to `IN_QA`, skipping the Producer's fix.
  - `409 ALREADY_PUBLISHED` if the project has any publication row. This is defensive: an `APPROVED` clip has none.
- Unchanged:
  - required reason, then `NOT_RENDERED`;
  - a `REJECTED` review-decision history row with the reason;
  - the `REVIEW_DECIDED` contribution;
  - the same guards (lock, active workspace, reviewer seat, BR-30).

New transition: **`APPROVED → NOT_RENDERED`**, made by an independent Reviewer with a reason. It is allowed only while
the clip is unpublished and no render is running.

### 3. A clip over 180 s fails QA (`ClipQaService.checkClipDuration`), later reverted

`DURATION_BOUNDS` for a total over 180 s changed from WARN to **FAIL** (BR-08). The message is now
"Clip dài Ns, vượt mức tối đa 180s.". A clip of exactly 180 s (after rounding) still passes. The per-scene length
warning (over 900 frames) is unchanged.

> **Superseded (04/12/2026, afternoon), branch `fix/clip-length-recommended-20261204`.** The team decided that
> 180 s is a **recommended** maximum, not a hard limit. A clip over 180 s is a **WARN** again ("Clip dài Ns, vượt
> mức khuyến nghị 180s."): it can be approved and published. The 20 s minimum is still a FAIL. The studio shows the
> same rule: a yellow, non-blocking notice over 180 s (it had moved to 300 s in FE commit 2098867). BR-08 in
> Report 3/7 is reworded accordingly: see `docs/REPORT_SYNC_2026-12-04.md`, section 9. The QA gate on approval and
> the send-back from `APPROVED` (sections 1 and 2) are unchanged.

### Other code

- `RenderService.hasActiveRender(projectId)` (new).
- `PublicationRepository.existsByProjectId` (new derived query).
- `FeedbackService` takes `ClipQaService` and `PublicationRepository` as required constructor arguments.
- No migration.

## Changes (FE)

In `ReviewerStudio` / `useReviewerStudio`:

- **"Trả về sản xuất" on an approved clip:** a new button for `APPROVED` clips, not for `PUBLISHED` or
  `WITHDRAWN`. It opens the same required-reason dialog as the IN_QA send-back. It is disabled, with "Đợi kết xuất
  MP4 xong để trả về", while the MP4 renders.
- **QA_FAILED notice:** when an approval is refused with `QA_FAILED`, a notice titled "Clip chưa qua kiểm tra tự
  động" lists each failure's message and suggestion (no internal check names), with a "Trả về sản xuất" button.
  The QA panel reloads at the same time.
- **RENDER_IN_PROGRESS:** shows "Đang kết xuất MP4; đợi xong rồi trả về sản xuất.".
- Already on main before this change (daa8e45): the approve button is disabled while the loaded QA report has a FAIL.
  The server gate covers a report that is stale or not loaded.

## Tests

New (BE):

- `WebFirstReviewTest`:
  - 184 s composition refused with `QA_FAILED`, with the findings and nothing changed;
  - web-first approval runs composition QA and ignores the missing render;
  - a rendered clip with a caption FAIL is refused;
  - send-back from APPROVED records REJECTED;
  - `RENDER_IN_PROGRESS`;
  - `ALREADY_PUBLISHED`;
  - PUBLISHED, WITHDRAWN, NOT_RENDERED and RENDERING are still refused.
- `ClipQaServiceTest`:
  - over 180 s fails;
  - exactly 180 s passes;
  - composition QA reads no render (no freshness, no caption sync from an old MP4, no clip lookup);
  - composition QA still catches 184 s.
- `ReviewIntegrityPostgresTest.producerCannotReviewOwnClip` (Postgres): after approval, the producer's send-back
  gets 403 `SELF_REVIEW_FORBIDDEN` and the status stays APPROVED. The independent reviewer's send-back gives
  NOT_RENDERED, with history decisions APPROVED then REJECTED.

New (FE), in `ReviewerStudio.test.tsx`:

- send-back from APPROVED with a reason;
- no button on PUBLISHED or WITHDRAWN;
- locked while rendering;
- the QA_FAILED notice lists messages and suggestions without enum names.

Existing tests changed, and why:

- `FeedbackService` constructor: `WebFirstReviewTest`, `ProjectAndNoteGuardsTest`, `ReviewIntegrityPostgresTest`,
  `WorkspaceLifecyclePostgresTest`, `StemPostgresTest` and `StemRf11AcceptanceTest` now pass a QA service and a
  publication repository. The tests not about QA use `ClipQaServiceStubs.passing()`; the Postgres tests use the real
  `PublicationRepository` where they have one.
- `ReviewIntegrityPostgresTest.approveVideoAndSendBackAtOnce` used to say "exactly one wins". Under the new rule,
  a send-back after an approval is a valid second decision. The test now checks what the lock guarantees:
  - the decisions run one after the other;
  - the send-back always applies;
  - the approval applies only if it ran first, and is otherwise refused because it reads `NOT_RENDERED`;
  - the history has one row per decision that applied;
  - the final status is `NOT_RENDERED`.

- `StemArtifactP5Test.G05ExistingMediaFailHardBlocksOffMode` set every scene to 1 frame and then approved the
  composition, which the gate now refuses. It is split in two:
  - **G05:** a valid composition is approved and rendered, and the rendered clip's captions fail. QA fails, and
    publishing is still 400 with no publication.
  - **G05b** (new): the 1-frame composition is refused at approval with `QA_FAILED`. The clip stays `IN_QA`, with no
    render job and no approval snapshot, and the reviewer then sends it back to `NOT_RENDERED`.

## Verification

- BE `mvn -o verify` on 450b5bd: 741 tests, 0 failures, 0 errors, 17 skipped (the unused profiles, as on main).
  BUILD SUCCESS.
- The run used `APP_YOUTUBE_ENABLED=false`. The developer's local `.env` (loaded by spring-dotenv) sets it to `true`,
  which makes `StemArtifactP5Test.P03YoutubeUnavailableAtomicNoWrite` get 409 `YOUTUBE_NOT_CONNECTED` instead of
  503. That is unrelated to this change, and CI has no `.env`.
- FE on b66f7d2: `tsc --noEmit` passes, `npm test` 424 of 424 (68 files), `npm run build` succeeds.

## Unsticking clips on production after deploy

A Reviewer opens the clip in Reviewer Studio (video mode), presses "Trả về sản xuất" and gives the reason.
The equivalent API call is `POST /api/v1/scripts/{projectId}/send-back` with a `note`.

No SQL is needed and none should be run.

## Documentation to update (1_SEP490 reports)

- **State machine of `videoStatus` (Report 3/7 Figure 8):** add `APPROVED → NOT_RENDERED: Reviewer sends back
  [BR-07], unpublished, no render running`.
- **Table 13:** add the same transition.
- **Approval guards:** add "QA passes (BR-08)".
- **API error list:** add `QA_FAILED`, `RENDER_IN_PROGRESS`, `ALREADY_PUBLISHED`.
- **Report 5:** add test cases for the new rules.

## Blocker

None. The BE self-check is in `.git/claude-review/SELF_CHECK.md`. The FE self-check is in FE `docs/review/SELF_CHECK_VIDEO_QA_GATE.md`.
