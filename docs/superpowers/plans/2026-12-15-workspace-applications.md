# Workspace Applications Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An organisation applies for a workspace from the login page; the administrator approves (whitelisting its Gmail addresses) or refuses, and later creates the workspace from the application.

**Architecture:** A new `WorkspaceApplication` aggregate in the BE workspace domain (entity + members, V34), a public submit endpoint and admin review endpoints. Approval reuses `GoogleWhitelistService.add`; creation reuses `WorkspaceService.create` in the same transaction. FE adds a public form route and an admin "Đơn đăng ký" tab that reuses `CreateWorkspaceForm`.

**Tech Stack:** Spring Boot 3.2.5, JPA, Flyway, embedded Postgres tests (zonky), WebMvcTest; React 18, Vite, Tailwind 3.4, Vitest, Playwright.

**Spec:** `STEMotion_BE/docs/WORKSPACE_REQUEST_DESIGN_2026-12-15.md` (read the "Adjustments" section: it overrides the earlier sections).

## Global Constraints

- Statuses: `PENDING`, `APPROVED`, `REJECTED`, `WORKSPACE_CREATED`. Moves: `PENDING→APPROVED`, `PENDING→REJECTED`, `APPROVED→WORKSPACE_CREATED` only.
- Team: contact + other members, 3 to 15 people in all; emails unique (after `GoogleAuthService.gmail` normalisation); Writer, Reviewer and Producer each present at least once.
- Every email must pass `GoogleAuthService.gmail` (Gmail only).
- One `PENDING` application per contact email. Site-wide cap `app.workspace-applications.per-hour`, default 20.
- Honeypot field `website`: non-blank means answer 202 and store nothing.
- Only `ADMIN` reaches `/api/v1/admin/workspace-applications/**`; only `POST /api/v1/public/workspace-applications` is public.
- Migration `V34__workspace_applications.sql`; prod Flyway is off, so the PR must say V34 is applied by hand before the BE deploy.
- No change to Google sign-in, `POST /api/v1/workspaces`, the render-shared Tailwind tokens, `index.css` or `src/remotion`. Existing buttons, labels and logic stay.
- Never commit `.env*`. Push only with `owner-push.sh`. Commit trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. Emails typed with capitals or spaces (`"  Lan.Nguyen@Gmail.com "`) are stored normalised, and a case variant of another member's email is refused as a duplicate.
2. The contact's own email repeated in the member list is refused as a duplicate.
3. Two administrators approving the same application (stale `version`) get 409, and no email is whitelisted twice.
4. A member already ACTIVE on the whitelist (a teacher in another workspace) does not block approval, is not re-added, and shows as signed in with their user id.
5. Vietnamese names at the maximum length are stored intact; one character over gives 400 with a Vietnamese message.

---

## File structure

BE (`STEMotion_BE/src/main/java/com/stemotion/`):
- `resources/db/migration/V34__workspace_applications.sql`: two tables.
- `domain/workspace/entity/WorkspaceApplication.java`, `WorkspaceApplicationMember.java`.
- `domain/workspace/repository/WorkspaceApplicationRepository.java`.
- `domain/workspace/dto/WorkspaceApplicationDtos.java`: all request/response records.
- `domain/workspace/service/WorkspaceApplicationService.java`: submit, list, detail, approve, reject, createWorkspace.
- `domain/workspace/controller/PublicWorkspaceApplicationController.java`, `WorkspaceApplicationAdminController.java`.
- `core/security/PublicFormRateLimiter.java`.
- Modify: `core/config/SecurityConfig.java`, `domain/notification/InAppNotificationService.java`, `domain/auth/repository/GoogleWhitelistRepository.java`.
- Tests: `src/test/java/com/stemotion/domain/workspace/WorkspaceApplicationPostgresTest.java`, `domain/workspace/controller/WorkspaceApplicationAccessTest.java`, extend `domain/notification/InAppNotificationsPostgresTest.java`.

FE (`STEMotion_FE/src/`):
- `services/workspaceApplicationService.ts` (+ test).
- `components/WorkspaceApplicationForm.tsx` (+ test): the public page.
- `components/views/AdminPortal/WorkspaceApplicationsPanel.tsx` (+ test).
- Modify: `App.tsx`, `components/LoginScreen.tsx`, `components/views/AdminPortal/CreateWorkspaceForm.tsx` (+ test), `AdminPortal.tsx`, `useAdminPortal.ts`.
- `e2e/wf07-workspace-application.spec.ts`.

---

### Task 1: BE data model and the public submit

**Files:** V34, both entities, repository, `WorkspaceApplicationDtos`, `WorkspaceApplicationService.submit`, `PublicFormRateLimiter`, `PublicWorkspaceApplicationController`, `SecurityConfig`; test `WorkspaceApplicationPostgresTest`.

**Interfaces — produces:**
- `enum WorkspaceApplication.Status { PENDING, APPROVED, REJECTED, WORKSPACE_CREATED }`
- `WorkspaceApplication extends BaseEntity`: `organizationName`(200), `teamName`(120), `contactName`(120), `contactEmail`(254), `contactPhone`(20), `purpose`(1000), `status`, `rejectReason`(500), `reviewedBy`(36), `reviewedAt`, `workspaceId`(36), `@Version long version`, `@OneToMany(mappedBy="application", cascade=ALL, orphanRemoval=true) @OrderBy("position") List<WorkspaceApplicationMember> members`.
- `WorkspaceApplicationMember extends BaseEntity`: `application`, `position int`, `fullName`(120), `email`(254), `role WorkspaceRole`, `contact boolean`.
- `WorkspaceApplicationRepository`: `boolean existsByContactEmailAndStatus(String, Status)`, `List<WorkspaceApplication> findAllByOrderByCreatedAtDesc()`, `List<WorkspaceApplication> findByStatusOrderByCreatedAtDesc(Status)`, `@Lock(PESSIMISTIC_WRITE) @Query Optional<WorkspaceApplication> lockById(String id)`.
- DTOs: `ApplicantMember(@NotBlank @Size(max=120) String fullName, @NotBlank String email, @NotNull WorkspaceRole role)`; `SubmitApplication(organizationName, teamName, contactName, contactEmail, contactPhone, @NotNull WorkspaceRole contactRole, purpose, @NotNull @Size(min=2,max=14) List<@Valid ApplicantMember> members, String website)` with the length limits above, phone `@Pattern("^[0-9 +]{8,20}$")`.
- `WorkspaceApplicationService.submit(SubmitApplication body, String clientKey): void`.
- `PublicFormRateLimiter.check(String key)`: sliding window of one hour, `max = ${app.workspace-applications.per-hour:20}`, same bounding (10 000 keys) and 429 `TOO_MANY_ATTEMPTS` as `AuthRateLimiter`.
- `POST /api/v1/public/workspace-applications` → `202 {"status":"RECEIVED"}`; key `"ip:" + request.getRemoteAddr()`.

- [ ] **Step 1: Write V34** — `workspace_applications` and `workspace_application_members` with `id uuid PRIMARY KEY`, `created_at/updated_at timestamp NOT NULL`, `version bigint NOT NULL DEFAULT 0` on the parent, `status varchar(24) NOT NULL CHECK (status IN (...))`, members `application_id uuid NOT NULL REFERENCES workspace_applications(id) ON DELETE CASCADE`, `role varchar(16)`, `contact boolean NOT NULL`, unique `(application_id, email)`, index on `(status, created_at DESC)` and on `contact_email`. `reviewed_by` and `workspace_id` are `varchar(36)` without foreign keys (V33's reason). Header comment with rollback, like V33.

- [ ] **Step 2: Write failing tests** in `WorkspaceApplicationPostgresTest` (setup as `InAppNotificationsPostgresTest`, `@Import(WorkspaceApplicationService.class)` plus what it needs, `@MockBean` for `WorkspaceService`, `NotificationService`):
  - `submitStoresNormalisedApplicationAsPending`: contact `"  Lan.Nguyen@Gmail.com "`, two members → one row `PENDING`, 3 members, contact first with `contact=true`, emails lower-cased.
  - `submitRefusesTeamWithoutProducer` → `ApiException` 400, message contains `"Sản xuất"`.
  - `submitRefusesDuplicateEmailIgnoringCase` (member `LAN.NGUYEN@gmail.com` equals contact) → 400.
  - `submitRefusesNonGmail` (`a@thpt.edu.vn`) → 400.
  - `submitRefusesSecondPendingForSameContact` → 409 `"Đã có một đơn đang chờ duyệt cho email này."`
  - `submitWithHoneypotStoresNothing` → no row, no exception.
  - `submitKeepsVietnameseNamesAtMaxLength` (120 × `"Ễ"`) → stored equal.
  - `submitAnnouncesToAdministrators`: verify `InAppNotificationService.announceToAdministrators("WORKSPACE_APPLICATION_SUBMITTED", ...)` (mock it here; Task 2 makes it real).

- [ ] **Step 3: Run** `./mvnw -q test -Dtest=WorkspaceApplicationPostgresTest` → compile failure / FAIL.
- [ ] **Step 4: Implement** entities, repository, DTOs, `submit` (role coverage message lists missing roles by Vietnamese name: Biên kịch, Duyệt, Sản xuất), limiter, controller, `SecurityConfig` permitAll for that one POST path. `announceToAdministrators` signature from Task 2: add it as an empty method now if Task 2 is not done.
- [ ] **Step 5: Run** the test class → PASS.
- [ ] **Step 6: Access test** `WorkspaceApplicationAccessTest` (pattern of `WorkspaceLifecycleAccessTest`): anonymous `POST /api/v1/public/workspace-applications` → 202; anonymous `GET /api/v1/admin/workspace-applications` → 401; `USER` → 403. Run → PASS.
- [ ] **Step 7: Commit** `feat(workspace): organisations apply for a workspace from a public form`.

### Task 2: Notify administrators in the bell

**Files:** `InAppNotificationService.java`; test in `InAppNotificationsPostgresTest`.

**Interfaces — produces:** `void announceToAdministrators(String type, String title, String body)`: publishes a package-private `record AdminNotice(String type, String title, String body)`; an `@TransactionalEventListener(AFTER_COMMIT, fallbackExecution=true)` writes one `app_notifications` row with `project_id` null for each user with `system_role='ADMIN' and status='ACTIVE'`, in its own transaction, logging and swallowing failures like `deliver`.

- [ ] **Step 1: Failing test** `administratorsHearAboutApplications`: one ACTIVE admin, one INACTIVE admin, one USER → only the active admin's inbox has the notice, `projectId` null.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** the class → PASS; un-mock it in Task 1's test if mocked.
- [ ] **Step 5: Commit** `feat(notification): tell administrators when an organisation applies`.

### Task 3: BE review — list, detail, approve, refuse

**Files:** `WorkspaceApplicationService`, `WorkspaceApplicationAdminController`, `GoogleWhitelistRepository`; tests in `WorkspaceApplicationPostgresTest`, `WorkspaceApplicationAccessTest`.

**Interfaces:**
- Consumes: `GoogleWhitelistService.add(String email, String actor)`.
- Produces DTOs: `ApplicationSummary(id, organizationName, teamName, contactName, contactEmail, status, int people, LocalDateTime createdAt)`; `MemberState(fullName, email, role, boolean contact, String whitelist /* NONE|ACTIVE|REVOKED */, String userId /* null until signed in */)`; `ApplicationDetail(id, organizationName, teamName, contactName, contactEmail, contactPhone, purpose, status, rejectReason, reviewedBy, reviewedAt, workspaceId, long version, LocalDateTime createdAt, List<MemberState> members)`; `ApproveApplication(@NotNull Long version)`; `RejectApplication(@NotNull Long version, @NotBlank @Size(max=500) String reason)`.
- Service: `List<ApplicationSummary> list(Status statusOrNull)`, `ApplicationDetail detail(String id)`, `ApplicationDetail approve(String id, long version, String adminId)`, `ApplicationDetail reject(String id, RejectApplication body, String adminId)`.
- `GoogleWhitelistRepository.findByEmailIn(Collection<String>)`.
- Endpoints under `/api/v1/admin/workspace-applications`, class-level `@PreAuthorize("hasRole('ADMIN')")`: `GET ?status=`, `GET /{id}`, `POST /{id}/approve`, `POST /{id}/reject`.

- [ ] **Step 1: Failing tests:**
  - `approveWhitelistsEveryEmailAndMarksApproved` → 3 ACTIVE whitelist rows created by the admin; status `APPROVED`, `reviewedBy`, `reviewedAt` set.
  - `approveKeepsAlreadyActiveEmailAndShowsItsUser`: one member pre-seeded ACTIVE with a `GoogleIdentity` and user → no second row, detail shows `whitelist=ACTIVE`, that `userId`.
  - `approveRefusesWhenAnEmailIsRevoked` → 409 naming the email; nothing whitelisted; still `PENDING`.
  - `approveWithStaleVersionIsRefused` → 409; whitelist count unchanged.
  - `approveOrRejectOnlyFromPending` (approve an APPROVED one, reject an APPROVED one) → 409.
  - `rejectStoresReason` → `REJECTED`, reason, reviewer.
  - `listFiltersByStatusNewestFirst`.
  - `pendingApplicationAloneGrantsNothing` → no whitelist rows after submit.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement** (approve: lock row, check version and status, look up all emails, refuse if any REVOKED before adding any, `add` the missing ones). **Step 4: Run** → PASS.
- [ ] **Step 5: Access test:** `USER` → 403 on approve/reject; `ADMIN` → 200 (service mocked). Run → PASS.
- [ ] **Step 6: Commit** `feat(workspace): administrators approve or refuse applications`.

### Task 4: BE create the workspace from an application

**Interfaces:**
- Consumes: `WorkspaceService.create(WorkspaceRequest request, String currentUserId): WorkspaceResponse`.
- Produces: `WorkspaceResponse createWorkspace(String id, WorkspaceRequest body, String adminId)`; `POST /api/v1/admin/workspace-applications/{id}/workspace` → 201.

- [ ] **Step 1: Failing tests:** `createWorkspaceFromApprovedApplication` (mocked `WorkspaceService.create` returns a response with id `w1`) → status `WORKSPACE_CREATED`, `workspaceId="w1"`; `createWorkspaceOnlyFromApproved` (PENDING) → 409 and `create` never called; `createWorkspaceFailureLeavesApplicationApproved` (`create` throws 400) → still `APPROVED`.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement** in one `@Transactional`. **Step 4: Run** → PASS; access test for the new path (`USER` → 403).
- [ ] **Step 5: Full suite** `./mvnw -q verify` → 0 failures (814 + the new tests); `sh .git/claude-review/check.sh` → ALL PASS.
- [ ] **Step 6: Commit** `feat(workspace): create the workspace from an approved application`.

### Task 5: FE public application form

**Files:** `services/workspaceApplicationService.ts` (+test), `components/WorkspaceApplicationForm.tsx` (+test), `App.tsx`, `LoginScreen.tsx`.

**Interfaces — produces:** `workspaceApplicationService.submit(body: SubmitApplicationBody): Promise<void>` (POST without auth token), `.list(status?)`, `.detail(id)`, `.approve(id, version)`, `.reject(id, version, reason)`, `.createWorkspace(id, body)`; types mirroring Task 3 DTOs. Route `/dang-ky-to-chuc` in the unauthenticated branch of `AppRoutes`; everything else there still renders `LoginScreen`.

- [ ] **Step 1: Failing tests** (`WorkspaceApplicationForm.test.tsx`): `sends the team with the contact's role`; `shows which roles are missing` (no Sản xuất → text `Còn thiếu vai: Sản xuất`, submit disabled); `refuses a non-Gmail address beside the field`; `refuses a duplicate email ignoring case`; `shows the received message after sending` (`Đã nhận đơn`); `shows the server's message when refused` (409 text). Service test: `submit posts to /public/workspace-applications`.
- [ ] **Step 2: Run** `npx vitest run src/components/WorkspaceApplicationForm.test.tsx src/services/workspaceApplicationService.test.ts` → FAIL.
- [ ] **Step 3: Implement.** Form fields: Tên trường/tổ chức, Tên tổ, Họ tên, Gmail, Số điện thoại, Vai của bạn, Mục đích sử dụng, rows of members (Họ tên, Gmail, Vai) with "Thêm người" / remove, a visually hidden `website` input (`tabIndex=-1`, `aria-hidden`), help text `Chỉ dùng địa chỉ @gmail.com` tied with `aria-describedby`. Login page: under the existing provisioning note add `<Link to="/dang-ky-to-chuc">Đăng ký cho tổ chức</Link>` with lead-in `Trường hoặc tổ chuyên môn chưa có workspace?`. Same visual language as the login page.
- [ ] **Step 4: Run** → PASS; `npx tsc --noEmit -p .` clean.
- [ ] **Step 5: Commit** `feat(login): organisations apply for a workspace from the login page`.

### Task 6: FE admin "Đơn đăng ký" tab

**Files:** `CreateWorkspaceForm.tsx` (+test), `WorkspaceApplicationsPanel.tsx` (+test), `AdminPortal.tsx`, `useAdminPortal.ts`.

**Interfaces:** `CreateWorkspaceForm` gains `initial?: { name: string; department?: string; leaderUserId: string; leaderRole: Role; members: InitialWorkspaceMember[] }` (used instead of the first-users defaults) and `submit?: (body) => Promise<WorkspaceSummary>` (used instead of `workspaceService.createWorkspace`). Tab id `'APPLICATIONS'`, label `Đơn đăng ký`, with the pending count.

- [ ] **Step 1: Failing tests:** form `uses the initial team and the given submit`; panel `lists pending applications first`, `approves with the current version`, `refuses only with a reason`, `offers an email link with the reason after refusing` (`mailto:` to contact, subject and body contain the reason), `shows who has not signed in and keeps Tạo workspace disabled until all have`, `creates the workspace with the contact as leader`.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** the full `npx vitest run` → all pass; tsc clean.
- [ ] **Step 5: Commit** `feat(admin): review workspace applications in the admin portal`.

### Task 7: E2E, review, ship

- [ ] **Step 1:** `e2e/wf07-workspace-application.spec.ts`: from the login page open the form, fill a team (unique Gmail addresses per run), send, see `Đã nhận đơn`; admin signs in, opens `Đơn đăng ký`, opens it, approves, then the Google whitelist tab lists the three emails; a second application is refused with a reason and shows `Đã từ chối`.
- [ ] **Step 2:** `APP_YOUTUBE_ENABLED=false npx playwright test` → previous 34 passed + the new ones, 3 skipped.
- [ ] **Step 3:** Screenshots (form, admin tab) into `D:/CapstoneFall2026/ui-refs/stemotion-v10-applications/`.
- [ ] **Step 4:** Whole-branch review by a fresh reviewer; fix findings.
- [ ] **Step 5:** BE PR then FE PR (FE depends on BE endpoints; E2E in FE CI runs against BE main, so merge BE first). PR bodies state: apply V34 by hand on prod, then deploy BE, then FE.
