# STEMotion core API endpoints generated from the controllers (132 endpoints)

| Method | Path | Handler | Authorization | Summary |
|---|---|---|---|---|
| GET | /api/v1/admin/ai-settings | CollabController.aiSettings | authenticated | AI/TTS providers, voices and budgets (Admin) |
| PUT | /api/v1/admin/ai-settings | CollabController.saveAiSettings | authenticated | Save AI/TTS providers, voices and budgets (Admin) |
| GET | /api/v1/admin/ai-usage | AiUsageController.usage | authenticated |  |
| GET | /api/v1/admin/ai-usage/summary | AiUsageController.summary | authenticated |  |
| GET | /api/v1/admin/google-whitelist | GoogleWhitelistController.list | authenticated |  |
| POST | /api/v1/admin/google-whitelist | GoogleWhitelistController.add | authenticated |  |
| PATCH | /api/v1/admin/google-whitelist/{id} | GoogleWhitelistController.update | authenticated |  |
| POST | /api/v1/admin/google-whitelist/{id}/notifications/resend | GoogleWhitelistController.resend | authenticated |  |
| GET | /api/v1/admin/metrics | AdminController.metrics | authenticated | Render queue, throughput and host resource usage |
| GET | /api/v1/admin/overview | AdminController.overview | authenticated | Complete FE-17 operational overview: metrics, AI cost/usage, render jobs and STEM subject distribution |
| GET | /api/v1/admin/render-jobs | AdminController.renderJobs | authenticated | List recent render jobs for queue monitoring |
| GET | /api/v1/admin/workspace-applications | WorkspaceApplicationAdminController.list | authenticated | Applications, newest first, optionally of one status |
| GET | /api/v1/admin/workspace-applications/{id} | WorkspaceApplicationAdminController.detail | authenticated | One application, with each person's whitelist state and user id once they have signed in |
| POST | /api/v1/admin/workspace-applications/{id}/approve | WorkspaceApplicationAdminController.approve | authenticated | Approve a pending application: its Gmail addresses go on the Google login whitelist (409 if one is revoked) |
| POST | /api/v1/admin/workspace-applications/{id}/reject | WorkspaceApplicationAdminController.reject | authenticated | Refuse a pending application with a reason |
| POST | /api/v1/admin/workspace-applications/{id}/workspace | WorkspaceApplicationAdminController.createWorkspace | authenticated | Create the workspace of an approved application (same body and rules as POST /workspaces) |
| GET | /api/v1/ai/health | AiController.health | authenticated | Whether an AI key is configured on this environment |
| POST | /api/v1/ai/internal/transcribe/align | AiAlignmentController.workerAlign | authenticated |  |
| PUT | /api/v1/ai/requests/{requestId}/decision | AiController.decision | authenticated | Accept or ignore an owned AI suggestion (does not save script content) |
| POST | /api/v1/ai/script/action | AiController.action | authenticated | Run resegment, grade, extract or terms over a script |
| POST | /api/v1/ai/script/approaches | AiController.approaches | authenticated | Suggest three different ways to lead a video through one lesson |
| POST | /api/v1/ai/script/generate | AiController.generate | authenticated | Draft a full STEM script from a topic |
| POST | /api/v1/ai/scripts/{projectId}/grounded | StemGroundedAiController.grounded | authenticated |  |
| POST | /api/v1/ai/transcribe/align | AiAlignmentController.align | @workspaceAccess.hasWritableRoleAnywhere(authentication.name, 'WRITER', 'PRODUCER') |  |
| POST | /api/v1/auth/change-password | AuthController.changePassword | authenticated | Change password for the authenticated user |
| POST | /api/v1/auth/google | AuthController.google | authenticated | Sign in with a verified Google identity in the active Gmail whitelist |
| POST | /api/v1/auth/google/challenge | AuthController.challenge | authenticated |  |
| GET | /api/v1/auth/google/enabled | AuthController.googleEnabled | authenticated | Whether Google sign-in is configured on this server |
| POST | /api/v1/auth/login | AuthController.login | authenticated | Exchange username and password for a JWT |
| GET | /api/v1/auth/me | AuthController.me | authenticated | Return the profile of the authenticated user |
| POST | /api/v1/auth/register | AuthController.register | authenticated | Disabled: accounts are provisioned by administrators |
| POST | /api/v1/join-requests/{id}/approve | CollabController.approveJoin | authenticated | Approve a join request (Leader) |
| POST | /api/v1/join-requests/{id}/reject | CollabController.rejectJoin | authenticated | Reject a join request (Leader) |
| GET | /api/v1/leader/dashboard | CollabController.dashboard | authenticated | Leader inbox and progress board |
| GET | /api/v1/library/clips | LibraryController.findClips | authenticated | Published snapshot-backed learning cards with server filtering and paging |
| GET | /api/v1/library/clips/{projectId} | LibraryController.findClip | authenticated | One published clip, with its export links |
| GET | /api/v1/library/filters | LibraryController.filters | authenticated | Frozen metadata facets using the same filters as the list |
| GET | /api/v1/notifications | NotificationController.inbox | authenticated | The 30 newest notifications and the unread count |
| POST | /api/v1/notifications/read-all | NotificationController.markAllRead | authenticated | Mark all my notifications read |
| POST | /api/v1/notifications/{notificationId}/read | NotificationController.markRead | authenticated | Mark one of my notifications read |
| GET | /api/v1/profile | ProfileController.get | authenticated |  |
| PATCH | /api/v1/profile | ProfileController.rename | authenticated |  |
| POST | /api/v1/profile/google/link | ProfileController.link | authenticated |  |
| POST | /api/v1/profile/google/link-challenge | ProfileController.challenge | authenticated |  |
| GET | /api/v1/projects/{id}/contributions | CollabController.contributions | authenticated | Contributions of a project, per member and per type |
| GET | /api/v1/projects/{id}/join-requests | CollabController.joinRequests | authenticated | Join requests of a project (Leader: all; others: their own) |
| POST | /api/v1/projects/{id}/join-requests | CollabController.requestJoin | authenticated | Ask to join a project with one's workspace role (the role may be left out; another role is 409 ROLE_LOCKED) |
| DELETE | /api/v1/projects/{id}/leases/{type} | CollabController.release | authenticated | Release the edit lease; force=true lets a Leader or an Admin release someone else's |
| GET | /api/v1/projects/{id}/leases/{type} | CollabController.lease | authenticated | Who holds the edit lease of the script draft or the composition |
| POST | /api/v1/projects/{id}/leases/{type} | CollabController.acquire | authenticated | Acquire or renew the edit lease (renew every 30 s; it expires 90 s after the last renewal) |
| DELETE | /api/v1/projects/{id}/members/{memberId} | CollabController.revoke | authenticated | Revoke a project member (Leader); the history stays |
| GET | /api/v1/projects/{id}/team | CollabController.team | authenticated | Project members and missing roles |
| POST | /api/v1/proposals/{id}/approve | CollabController.approve | authenticated | Approve a proposal (Leader); creates the project in DRAFT |
| POST | /api/v1/proposals/{id}/reject | CollabController.reject | authenticated | Reject a proposal with a reason (Leader) |
| POST | /api/v1/public/workspace-applications | PublicWorkspaceApplicationController.submit | authenticated | An organisation applies for a workspace; no sign-in, grants nothing until an administrator approves |
| DELETE | /api/v1/qa-comments/{commentId} | FeedbackController.delete | authenticated |  |
| PUT | /api/v1/qa-comments/{commentId}/reopen | FeedbackController.reopen | @workspaceAccess.hasCommentRole(#commentId, authentication.name, 'REVIEWER') |  |
| POST | /api/v1/qa-comments/{commentId}/replies | FeedbackController.reply | @workspaceAccess.hasCommentRole(#commentId, authentication.name, 'WRITER', 'PRODUCER', 'REVIEWER') | Reply under a review note |
| PUT | /api/v1/qa-comments/{commentId}/resolve | FeedbackController.resolve | @workspaceAccess.hasCommentRole(#commentId, authentication.name, 'WRITER', 'PRODUCER', 'REVIEWER') |  |
| POST | /api/v1/render/callback | RenderController.callback | authenticated | Progress update pushed by the render worker (secured by X-Render-Api-Key header) |
| DELETE | /api/v1/render/jobs/{jobId} | RenderController.cancel | @workspaceAccess.hasJobRole(#jobId, authentication.name, 'PRODUCER') |  |
| POST | /api/v1/render/jobs/{jobId}/retry | RenderController.retry | @workspaceAccess.hasJobRole(#jobId, authentication.name, 'PRODUCER') |  |
| GET | /api/v1/render/projects/{projectId}/jobs | RenderController.history | authenticated | Render history of a project |
| POST | /api/v1/render/projects/{projectId}/start | RenderController.start | @workspaceAccess.hasProjectRole(#projectId, authentication.name, 'PRODUCER') | Queue a render of the approved script |
| GET | /api/v1/render/status/{jobId} | RenderController.status | authenticated | Poll render progress |
| GET | /api/v1/scenes/{sceneId}/comments | FeedbackController.findByScene | authenticated | Inline comments on one scene |
| GET | /api/v1/scripts/mine | ScriptController.findMine | authenticated | Scripts owned by the authenticated writer |
| GET | /api/v1/scripts/review-queue | ScriptController.reviewQueue | @workspaceAccess.isReviewerAnywhere(authentication.name) | Scripts waiting for an editorial decision |
| DELETE | /api/v1/scripts/{id} | ScriptController.delete | @workspaceAccess.canArchiveProject(#id, authentication.name) |  |
| GET | /api/v1/scripts/{id} | ScriptController.findById | authenticated | Full script with its ordered scenes |
| PUT | /api/v1/scripts/{id} | ScriptController.update | @workspaceAccess.hasProjectRole(#id, authentication.name, 'WRITER') | Save the working draft, replacing the scene list |
| POST | /api/v1/scripts/{id}/approve | ScriptController.approve | @workspaceAccess.hasProjectRole(#id, authentication.name, 'REVIEWER') | Reviewer approves the script |
| GET | /api/v1/scripts/{id}/diff | ScriptController.diff | authenticated | Two versions side by side for the diff view |
| POST | /api/v1/scripts/{id}/request-changes | ScriptController.requestChanges | @workspaceAccess.hasProjectRole(#id, authentication.name, 'REVIEWER') | Reviewer returns the script and opens a new version |
| POST | /api/v1/scripts/{id}/submit-review | ScriptController.submitForReview | @workspaceAccess.hasProjectRole(#id, authentication.name, 'WRITER') | Writer submits the draft for review |
| GET | /api/v1/scripts/{id}/versions | ScriptController.versions | authenticated | Version history of a script |
| POST | /api/v1/scripts/{projectId}/ai/storyboard | VideoStoryboardController.suggest | @workspaceAccess.hasProjectRole(#projectId, authentication.name, 'WRITER', 'PRODUCER') |  |
| POST | /api/v1/scripts/{projectId}/approve-video | FeedbackController.approveVideo | @workspaceAccess.hasProjectRole(#projectId, authentication.name, 'REVIEWER') | Sign off the rendered clip once every note is resolved |
| GET | /api/v1/scripts/{projectId}/composition | CompositionController.get | authenticated | Open the approved script as a production draft (scenes mapped to templates) |
| PUT | /api/v1/scripts/{projectId}/composition | CompositionController.update | @workspaceAccess.hasProjectRole(#projectId, authentication.name, 'PRODUCER') | Save the producer's per-scene edits as the next composition version |
| GET | /api/v1/scripts/{projectId}/publications | PublishController.history | authenticated |  |
| POST | /api/v1/scripts/{projectId}/publish | PublishController.publish | @workspaceAccess.hasProjectRole(#projectId, authentication.name, 'PRODUCER') | Publish an approved clip to the selected targets |
| GET | /api/v1/scripts/{projectId}/qa-comments | FeedbackController.findByProject | authenticated | Review notes (with their replies); clipId keeps one render's notes plus unscoped ones |
| POST | /api/v1/scripts/{projectId}/qa-comments | FeedbackController.create | authenticated | Pin a note at a timecode or on a scene |
| GET | /api/v1/scripts/{projectId}/qa-report | FeedbackController.qaReport | authenticated | Run the automated pre-publish checks |
| GET | /api/v1/scripts/{projectId}/review-history | FeedbackController.reviewHistory | authenticated | Reviewer decisions on scripts, clips and composition revisions, newest first |
| POST | /api/v1/scripts/{projectId}/send-back | FeedbackController.sendBack | @workspaceAccess.hasProjectRole(#projectId, authentication.name, 'REVIEWER') | Return the clip to the producer for a re-render |
| GET | /api/v1/scripts/{projectId}/stem-artifact-status | StemArtifactController.status | authenticated |  |
| POST | /api/v1/scripts/{projectId}/submit-video-review | FeedbackController.submitVideoReview | @workspaceAccess.hasProjectRole(#projectId, authentication.name, 'PRODUCER') | Send the composition to the reviewer for review in the web player, without rendering first |
| POST | /api/v1/scripts/{projectId}/sync-durations | NarrationToolsController.syncDurations | @workspaceAccess.hasProjectRole(#projectId, authentication.name, 'WRITER', 'PRODUCER') | Time every scene from its TTS audio (and Whisper word timings) and save it |
| GET | /api/v1/scripts/{projectId}/tts-preview | NarrationToolsController.ttsPreview | @workspaceAccess.hasProjectRole(#projectId, authentication.name, 'WRITER', 'PRODUCER', 'REVIEWER') | Narration audio of a text or of a scene (sceneId), synthesised like a render |
| GET | /api/v1/scripts/{projectId}/video-metadata | VideoMetadataController.videoMetadata | authenticated | Duration, resolution, size, render and publication facts of the current clip |
| POST | /api/v1/scripts/{projectId}/withdraw | PublishController.withdraw | @workspaceAccess.canWithdrawPublication(#projectId, authentication.name) | Withdraw a published clip: library, YouTube video set to private, worker video file blocked |
| POST | /api/v1/scripts/{projectId}/withdraw/effects | PublishController.applyWithdrawalEffects | @workspaceAccess.canWithdrawPublication(#projectId, authentication.name) | Retry hiding a withdrawn clip's YouTube video and blocking its worker video file |
| GET | /api/v1/scripts/{project}/versions/{version}/stem | StemController.get | authenticated |  |
| POST | /api/v1/scripts/{project}/versions/{version}/stem | StemController.create | authenticated |  |
| PUT | /api/v1/scripts/{project}/versions/{version}/stem | StemController.save | authenticated |  |
| POST | /api/v1/scripts/{project}/versions/{version}/stem/validate | StemController.validate | authenticated |  |
| GET | /api/v1/stem/catalog | StemController.catalog | authenticated |  |
| POST | /api/v1/stem/catalog/import | StemController.importCatalog | authenticated |  |
| GET | /api/v1/stem/frameworks | StemController.frameworks | authenticated |  |
| GET | /api/v1/templates | TemplateController.findAll | authenticated |  |
| POST | /api/v1/templates | TemplateController.create | hasRole('ADMIN') |  |
| DELETE | /api/v1/templates/{id} | TemplateController.delete | hasRole('ADMIN') |  |
| GET | /api/v1/templates/{id} | TemplateController.findById | authenticated |  |
| PUT | /api/v1/templates/{id} | TemplateController.update | hasRole('ADMIN') |  |
| GET | /api/v1/users | UserController.findAll | hasRole('ADMIN') |  |
| POST | /api/v1/users | UserController.create | hasRole('ADMIN') |  |
| DELETE | /api/v1/users/{id} | UserController.delete | hasRole('ADMIN') |  |
| GET | /api/v1/users/{id} | UserController.findById | hasRole('ADMIN') or #id == authentication.name |  |
| PATCH | /api/v1/users/{id} | UserController.update | hasRole('ADMIN') |  |
| GET | /api/v1/workspaces | WorkspaceController.findAll | authenticated | Workspaces the user can open: all of them for an administrator, memberships otherwise |
| POST | /api/v1/workspaces | WorkspaceController.create | hasRole('ADMIN') | Admin creates a workspace with a leader and at least 3 members covering WRITER, REVIEWER and PRODUCER |
| GET | /api/v1/workspaces/mine | WorkspaceController.findMine | authenticated | Workspaces the authenticated user belongs to |
| GET | /api/v1/workspaces/{id} | WorkspaceController.findById | authenticated |  |
| PUT | /api/v1/workspaces/{id} | WorkspaceController.update | hasRole('ADMIN') |  |
| GET | /api/v1/workspaces/{id}/candidates | WorkspaceController.candidates | hasRole('ADMIN') | List active users eligible to be added to this workspace |
| GET | /api/v1/workspaces/{id}/members | WorkspaceController.members | authenticated |  |
| POST | /api/v1/workspaces/{id}/members | WorkspaceController.addMember | hasRole('ADMIN') | Administrator assigns an existing user to this workspace |
| DELETE | /api/v1/workspaces/{id}/members/{memberId} | WorkspaceController.removeMember | hasRole('ADMIN') | Administrator removes a member from this workspace |
| PATCH | /api/v1/workspaces/{id}/members/{memberId} | WorkspaceController.updateMember | authenticated | Administrator changes a member's status or appoints the Leader (one per workspace: appointing transfers it); the role is fixed when the member joins (409 ROLE_LOCKED if a different role is sent) |
| PATCH | /api/v1/workspaces/{id}/status | WorkspaceController.changeStatus | hasRole('ADMIN') | Administrator moves a workspace between ACTIVE, INACTIVE and ARCHIVED (never deleted);  |
| GET | /api/v1/workspaces/{workspaceId}/proposals | CollabController.proposals | authenticated | Proposals of a workspace |
| POST | /api/v1/workspaces/{workspaceId}/proposals | CollabController.propose | authenticated | Propose a project (Writer) |
| GET | /api/v1/workspaces/{workspaceId}/scripts | ScriptController.findByWorkspace | authenticated | List the scripts of a workspace |
| POST | /api/v1/workspaces/{workspaceId}/scripts | ScriptController.create | @workspaceAccess.hasWorkspaceRole(#workspaceId, authentication.name, 'WRITER') | Create a clip project and its first script version |
| DELETE | /api/v1/workspaces/{workspaceId}/youtube | YoutubeOAuthController.disconnect | @workspaceAccess.hasWorkspaceRole(#workspaceId, authentication.name, 'PRODUCER') or @workspaceAccess.isAdmin(authentication.name) | Revoke YouTube channel connection for workspace |
| GET | /api/v1/workspaces/{workspaceId}/youtube | YoutubeOAuthController.status | authenticated | Get YouTube channel connection status for workspace |
| POST | /api/v1/workspaces/{workspaceId}/youtube/connect | YoutubeOAuthController.connect | @workspaceAccess.hasWorkspaceRole(#workspaceId, authentication.name, 'PRODUCER') or @workspaceAccess.isAdmin(authentication.name) | Initiate YouTube OAuth channel connection for workspace |
| GET | /api/v1/workspaces/{workspace}/stem-settings | StemController.settings | authenticated |  |
| PUT | /api/v1/workspaces/{workspace}/stem-settings | StemController.settings | authenticated |  |
| GET | /api/v1/youtube/oauth/callback | YoutubeOAuthController.callback | authenticated | Handle OAuth callback from Google |
