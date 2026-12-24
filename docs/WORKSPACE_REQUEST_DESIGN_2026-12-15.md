# Workspace requests: an organisation applies, the administrator approves

Status: approved 15/12/2026, with the adjustments in the last section.

> Changed on 23/12/2026: approving a request opens the workspace in the same transaction and keeps a seat for every Gmail in it.
> The separate "create the workspace from the request" step is gone. From then on the Leader manages the members, not the administrator.
> See rules BR-02, BR-37 and BR-40 in `DOI_CHIEU_SO_DO_2026-12-24.md`.

## Why

STEMotion is a platform shared by many schools, not one school's system. Today the platform administrator creates workspaces with no record of who asked for them, so nothing answers "on what basis did the administrator create this workspace for that school?". After this change every workspace an organisation asked for has a request that says who asked, who approved it, and when.

## Goals

- A school's representative can apply for a workspace without an account, from the login page.
- The administrator approves or refuses each request, with a reason when refusing.
- Approval lets the people named in the request sign in, and the workspace is created from the request.
- Keep today's rule: a workspace starts with a Leader and at least 3 members covering Writer, Reviewer and Producer.

## Non-goals

- No "organisation" entity and no organisation administrators (that is the two-level model, kept as future work for the report).
- No self-registration with a password, no invitations, no CAPTCHA.
- A request cannot be edited after it is sent; a new one is sent instead.
- No status page for the applicant; they hear back by email.

## Anti-goals

- The public form must not become a way to get into the platform without an administrator: sending a request grants nothing.
- No change to Google sign-in or to how accounts are created.
- The administrator's existing create-workspace path keeps working unchanged for workspaces created without a request.

## Approaches considered

1. **Request and approval** (chosen). The organisation applies; the administrator approves. Small change on top of what exists, and every workspace has a basis.
2. Two-level administrators (platform admin creates an organisation, the organisation's admin creates workspaces). The right long-term model, but it needs an organisation table, data separation and new permissions in many places. Too large before the defence.
3. Self-service (anyone signed in creates a workspace). Drops the 3-role rule and leaves the platform without control over who uses it.

Within approach 1:

- **Who sends the request:** a public form on the login page (chosen), because accounts are provisioned by administrators and a new school's representative cannot sign in yet. "Signed-in users only" was refused: it brings back the same question for the account itself.
- **The 3-role rule:** approval in two steps (chosen). Step 1 puts every email in the request on the Google login whitelist; step 2, once they have signed in, creates the workspace. "Approve once" (pre-create accounts and link them at first Google sign-in) was refused because it changes Google sign-in, which is security-sensitive.

## The flow

1. **Apply.** On the login page, "Đăng ký cho tổ chức" opens a form: school name, team name (e.g. "Tổ KHTN"), representative's full name, email and phone, what they will use STEMotion for, and the team: at least 3 people including the representative, each with full name, email and role, covering Writer, Reviewer and Producer. The representative is the future Leader. Up to 15 people.
2. **Received.** The request is stored as `PENDING`. Administrators get an in-app notice (the V33 bell). The page tells the applicant the request was received and that they will hear back by email.
3. **Approve (step 1).** In the admin portal, "Đơn đăng ký" lists requests by status. The administrator opens one, checks it and approves. Every email in the request is added to the Google login whitelist (the existing add path, which sends its existing email). Emails already on the whitelist and active are left as they are. If any email is on the whitelist but revoked, approval is refused with the list of those emails: the administrator decides in the whitelist screen first. Status becomes `APPROVED`.
4. **Wait for sign-in.** The request page shows each person as "đã đăng nhập" or "chưa đăng nhập" (the whitelist entry has a linked Google identity, hence a user).
5. **Create the workspace (step 2).** Once everyone needed has signed in, "Tạo workspace" opens the existing create dialog filled from the request: name from the school and team, the representative as Leader, the others with their roles. The administrator can still change it before saving. Saving goes through the existing create path, with the request's id; the request becomes `WORKSPACE_CREATED` and keeps the workspace id.
6. **Refuse.** At `PENDING` the administrator can refuse with a reason (required). Status becomes `REJECTED` and the representative gets an email with the reason. A refused request grants nothing.

Statuses: `PENDING → APPROVED → WORKSPACE_CREATED`, or `PENDING → REJECTED`. No other moves.

## Data (migration V34)

- `workspace_requests`: id, organisation name, team name, contact full name, contact email, contact phone, purpose, status, reject reason, reviewed by, reviewed at, workspace id (once created), created at, a hash of the sender's IP, version.
- `workspace_request_members`: id, request id, full name, email, role, whether this is the contact.
- Emails are stored lower-cased and trimmed, the same way the whitelist stores them.

Production runs with Flyway off: V34 has to be applied by hand on the production database before the back end with this change is deployed.

## Rules the back end enforces

- At least 3 people, at most 15; the contact is one of them; emails unique within the request; each of Writer, Reviewer and Producer appears at least once.
- Field lengths are bounded; phone is digits, spaces and `+` only.
- Abuse limits on the public endpoint: at most 5 requests per IP per hour, and at most one `PENDING` request per contact email. A hidden honeypot field silently drops bot submissions. Use the existing `AuthRateLimiter` style.
- Only `ADMIN` can list, read, approve, refuse or create from a request.
- Approve only from `PENDING`; create only from `APPROVED`; refuse only from `PENDING`. Each transition is checked under the row's version so two administrators cannot both act on one request.

## Endpoints

- `POST /api/v1/public/workspace-requests` (no sign-in): sends a request.
- `GET /api/v1/admin/workspace-requests?status=`: list.
- `GET /api/v1/admin/workspace-requests/{id}`: detail, with each person's whitelist state, whether they have signed in, and their user id once they have.
- `POST /api/v1/admin/workspace-requests/{id}/approve`.
- `POST /api/v1/admin/workspace-requests/{id}/reject` with `{ reason }`.
- `POST /api/v1/workspaces` gains an optional `requestId`; when given, the request must be `APPROVED` and becomes `WORKSPACE_CREATED` in the same transaction.

## Front end

- Login page: a "Đăng ký cho tổ chức" link under the sign-in form, opening the form (its own route, so it can be linked). Same visual language as the login page; no change to the render-shared Tailwind tokens, `index.css` or `src/remotion`.
- Admin portal: a "Đơn đăng ký" tab with a count of pending requests, a list, a detail view with Approve / Refuse / Create workspace, and the sign-in state of each person.
- Existing buttons, labels and logic stay as they are.

## Tests

- Back end: the validation rules, the limits, each status move and each refused move, approval with already-active and revoked whitelist emails, create-from-request linking, and that a public request alone cannot sign anyone in.
- Front end: the form's validation and success state, the admin tab's actions.
- E2E: apply from the login page, approve, sign in as the listed people (the existing test sign-in helpers), create the workspace from the request.

## Left to the builder

- Wording of the emails, within the existing email templates.
- Exact layout of the form and the admin tab.
- Whether the honeypot and rate limit live in a filter or the controller.

## Adjustments found while planning (15/12/2026)

- **Gmail only.** The Google login whitelist accepts only `@gmail.com` addresses (`GoogleAuthService.gmail`), so every email in an application must be a Gmail address. The form says so beside the field.
- **No refusal email from the platform.** The email queue (`notification_outbox`) only carries whitelist grants. Instead of a new email type, the refused application's page has a "Gửi email báo kết quả" link that opens the administrator's own mail client with the reason filled in. The approval email is the existing whitelist email.
- **Creating the workspace** goes through `POST /api/v1/admin/workspace-applications/{id}/workspace`, which takes the same body as `POST /api/v1/workspaces` and calls the same service in one transaction. `POST /api/v1/workspaces` itself is left unchanged.
- **Names in code.** "Workspace application" (`WorkspaceApplication`, table `workspace_applications`, paths `/workspace-applications`), so it does not clash with the existing `WorkspaceDtos.WorkspaceRequest`.
- **Rate limit.** Behind Render's proxy every client has the same remote address, and the existing limiter rightly ignores forwarding headers. The per-address limit therefore acts as a site-wide cap: 20 applications an hour by default (`app.workspace-applications.per-hour`), plus one pending application per contact email.
- **E2E** covers applying, approving (the emails appear on the whitelist) and refusing. Signing in with Google cannot run in E2E, so creating the workspace from an application is covered by the back-end tests.
