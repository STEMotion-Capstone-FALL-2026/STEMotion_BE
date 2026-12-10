# Narration synced before video review (2026-12-10)

Branches: BE `fix/narration-sync-before-review-20261210`, FE `fix/narration-before-review-20261210`.

## Problem

A producer could send a clip to video review without running "Khớp giọng đọc". The reviewer watches the
composition in the web player (no MP4 yet), so they heard no voice and saw no captions:

- captions (`captionWords`) are written into the composition only by the narration sync (TTS on the
  worker, then forced alignment of the known narration);
- the producer's TTS audio is a browser blob that is never stored, and the reviewer studio never
  fetched TTS at all.

## Change

| Part | Where | What |
|---|---|---|
| 1. Server refuses | BE `NarrationSync`, `FeedbackService.submitForVideoReview` | `submit-video-review` answers 400 `NARRATION_NOT_SYNCED` with `details.scenes` (1-based) while a narrated scene has no captions, or captions that no longer spell its narration (edited after the sync). Alignment returns exactly the narration's characters, so only whitespace is ignored. Scenes without narration need nothing. |
| 2. Producer is told before sending | FE `utils/narration.ts`, `useCompositionEditor`, `ProducerStudio` | A banner "Chưa thể gửi duyệt" lists the scenes and has a "Đồng bộ giọng đọc & phụ đề" button (runs the existing sync). "Gửi duyệt" checks the same rule and shows a toast instead of sending; a 400 from the server shows the same message. |
| 3. Reviewer hears the voice | FE `ReviewerStudio` | On the web player a bar shows whether narration is loaded, with "Tải giọng đọc" that fetches the same server TTS (`GET /scripts/{id}/tts-preview`, already open to REVIEWER) and plays it in the player; the captions already run from `captionWords`. |

`withPreviewAudio` (moved from ProducerStudio to `utils/narration.ts`) is shared by both studios.

## Tests

- BE: `NarrationSyncTest` (5), `WebFirstReviewTest.submitRefusesUnsyncedNarration`,
  `CompositionServiceTest.keepsSyncedCaptionsThroughEdits`,
  `StemArtifactP5Test.NarrationIsSyncedBeforeVideoReview` (refused with scenes [1,2], then sent after a
  real `applyMeasured` sync).
- BE fixtures: P5 submits go through `NarrationSyncFixture.captionsInPlace` (captions in the same
  revision, so the revision and snapshot counts those tests pin are unchanged);
  `WorkspaceLifecyclePostgresTest` stubs `renderInput` like its `ensure` stub. The E2E fake worker
  now returns captions per narration word.
- BE `mvn -q verify` in a clean worktree (no local `.env`) on 52f1678: 765 run, 0 failures, 17 skipped.
- FE: `utils/narration.test.ts` (6); `npx tsc --noEmit` clean; `npm test` 79 files, 488 tests pass.
- Playwright wf04 + wf05 (E2eServer from the BE branch): 11 of 12 pass. wf04 resubmits after send-back
  through the banner sync; wf05 syncs before rendering. Both then lengthen scenes past the 20 s clip
  minimum (`lengthenScenes`), because the E2E worker times narration at 3 s a scene and wf03 pins that.
  The one failure, DS-04b (YouTube publish 409 instead of 503), comes from the local BE `.env` that
  configures YouTube, the same cause as `StemArtifactP5Test.P03` in the developer checkout; it is not
  touched by this change.

## Limits

- If TTS or alignment fails for a scene, that scene gets no captions and the clip cannot be sent until
  a sync succeeds. This is deliberate: the reviewer would otherwise see the same silent clip.
- Clips that reach review through a finished MP4 render (render callback) are not checked here; the MP4
  carries the worker's own narration.
- The reviewer's TTS is fetched on demand (button), not automatically, so opening a review costs no TTS.
