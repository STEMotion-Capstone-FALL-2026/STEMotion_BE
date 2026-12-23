# STEMotion schema replayed from 41 Flyway migrations (V1__initial_schema.sql to 01_expand_roles_and_notifications.sql)

## account_security_audit (since 01_expand_roles_and_notifications.sql)
- columns: id, actor_id, user_id, action, old_role, new_role, old_status, new_status, created_at
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 0

## ai_provider_settings (since V28)
- columns: id, allowed_ai_providers, allowed_models, allowed_voices, monthly_budget_usd, per_clip_cap_usd, revision, updated_by, created_at, updated_at
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 1

## ai_requests (since V12)
- columns: id, requester_id, request_type, script_version_id, scene_id, clip_id, model, response_data, decision, cost_tokens, latency_ms, created_at, updated_at, request_data, call_status, input_tokens, output_tokens, monetary_cost, cost_currency, pricing_version, pricing_input_per_million, pricing_output_per_million, project_id
- primary key: id
- foreign keys: clip_id -> clips; requester_id -> users; scene_id -> scenes; script_version_id -> script_versions
- unique: -
- check constraints: 5

## app_notifications (since V33)
- columns: id, recipient_id, actor_id, project_id, type, title, body, created_at, read_at
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 0

## clip_projects (since V1)
- columns: id, created_at, updated_at, title, subject, grade_level, fps, total_duration_seconds, script_status, video_status, video_url, archived, owner_id, workspace_id, curriculum_code
- primary key: id
- foreign keys: owner_id -> users; workspace_id -> workspaces
- unique: -
- check constraints: 5

## clips (since V10)
- columns: id, render_job_id, video_url, duration_sec, qa_status, qa_report, created_at, updated_at, file_size_bytes, width, height, fps
- primary key: id
- foreign keys: render_job_id -> render_jobs
- unique: render_job_id
- check constraints: 5

## compositions (since V19)
- columns: id, script_version_id, producer_id, resolution, fps, created_at, updated_at, project_id, revision, scenes, visual_theme
- primary key: id
- foreign keys: producer_id -> users; project_id -> clip_projects; script_version_id -> script_versions
- unique: script_version_id
- check constraints: 4

## contribution_events (since V28)
- columns: id, project_id, actor_id, project_role, event_type, target_id, occurred_at, created_at, updated_at
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 2

## edit_leases (since V28)
- columns: id, resource_type, resource_id, holder_id, acquired_at, renewed_at, expires_at, released_by, created_at, updated_at
- primary key: id
- foreign keys: -
- unique: resource_type, resource_id
- check constraints: 1

## feedback_comments (since V1)
- columns: id, created_at, updated_at, project_id, scene_id, author_id, timestamp_sec, content, tag, status, target_type, script_version_id, scene_key, timestamp_val, clip_id, parent_id, resolved_by, resolved_at, attachment_name, attachment_type, attachment_size, attachment_key
- primary key: id
- foreign keys: author_id -> users; parent_id -> feedback_comments; project_id -> clip_projects; resolved_by -> users; scene_id -> scenes
- unique: -
- check constraints: 2

## google_auth_challenges (since 01_expand.sql)
- columns: id, nonce_hash, secret_hash, purpose, user_id, auth_version, expires_at, consumed_at, created_at, updated_at
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 2

## google_identities (since 01_expand.sql)
- columns: id, user_id, whitelist_id, google_subject, email, linked_at, last_login_at, created_at, updated_at
- primary key: id
- foreign keys: user_id -> users; whitelist_id -> google_login_whitelist
- unique: email; google_subject; user_id; whitelist_id
- check constraints: 0

## google_login_whitelist (since 01_expand.sql)
- columns: id, email, status, created_by, updated_by, created_at, updated_at, revoked_at, version, grant_revision
- primary key: id
- foreign keys: -
- unique: email
- check constraints: 2

## notification_audit (since 01_expand_roles_and_notifications.sql)
- columns: id, event_id, actor_id, action, created_at
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 0

## notification_outbox (since 01_expand_roles_and_notifications.sql)
- columns: id, whitelist_id, grant_revision, event_type, template_version, recipient, provider, status, attempt_count, next_attempt_at, lease_until, claim_token, provider_message_id, error_code, created_at, updated_at, accepted_at, resend_day, resend_count
- primary key: id
- foreign keys: whitelist_id -> google_login_whitelist
- unique: whitelist_id,grant_revision,event_type
- check constraints: 2

## project_join_requests (since V28)
- columns: id, project_id, user_id, role, status, reason, decided_by, decided_at, version, created_at, updated_at
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 2

## project_members (since V28)
- columns: id, project_id, user_id, role, status, revoked_by, revoked_at, created_at, updated_at
- primary key: id
- foreign keys: -
- unique: project_id, user_id
- check constraints: 2

## project_proposals (since V28)
- columns: id, workspace_id, proposer_id, title, subject, grade_level, requested_roles, status, decision_reason, decided_by, decided_at, project_id, version, created_at, updated_at, curriculum_code
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 1

## publications (since V13)
- columns: id, clip_id, publisher_id, platform, metadata, published_at, project_id, created_at, updated_at, external_id, external_url, upload_status, upload_error, attempts, withdrawn_at, withdrawn_by, withdraw_reason
- primary key: id
- foreign keys: clip_id -> clips; project_id -> clip_projects; publisher_id -> users
- unique: project_id,platform
- check constraints: 1

## publish_records (since V1)
- columns: id, created_at, updated_at, project_id, published_by, targets, title, description, lms_embed_code, youtube_url
- primary key: id
- foreign keys: project_id -> clip_projects; published_by -> users
- unique: -
- check constraints: 0

## remotion_templates (since V1)
- columns: id, created_at, updated_at, name, category, props_schema, preview_url, is_active, subject, asset_pack, slots, recommended_subjects, default_visual_theme
- primary key: id
- foreign keys: -
- unique: name
- check constraints: 4

## render_jobs (since V1)
- columns: id, created_at, updated_at, project_id, version_id, requested_by, external_job_id, status, progress, stage, video_url, error_message, resolution, fps, tts_voice, attempt_count, composition_id, composition_revision, input_props
- primary key: id
- foreign keys: composition_id -> compositions; project_id -> clip_projects; requested_by -> users; version_id -> script_versions
- unique: -
- check constraints: 4

## scenes (since V1)
- columns: id, created_at, updated_at, order_no, scene_type, title, narration, duration_in_frames, props, version_id, order_index, lineage_id
- primary key: id
- foreign keys: version_id -> script_versions
- unique: -
- check constraints: 3

## script_versions (since V1)
- columns: id, created_at, updated_at, version_no, title, summary, status, review_note, is_current, project_id, created_by, draft_revision
- primary key: id
- foreign keys: created_by -> users; project_id -> clip_projects
- unique: project_id, version_no
- check constraints: 2

## status_histories (since V1)
- columns: id, created_at, updated_at, project_id, from_status, to_status, note, changed_by, event_type, target_type, target_id, decision, reason
- primary key: id
- foreign keys: changed_by -> users; project_id -> clip_projects
- unique: -
- check constraints: 6

## stem_assessments (since V24)
- columns: id, version_id, brief_id, decision_id, actor_id, phase, brief_revision, script_revision, mode_revision, composition_revision, payload, verification_status, freshness
- primary key: id
- foreign keys: actor_id -> users; brief_id -> stem_briefs; decision_id -> status_histories; version_id -> script_versions
- unique: decision_id
- check constraints: 2

## stem_audit (since V24)
- columns: id, actor_id, target, event, payload, created_at
- primary key: id
- foreign keys: actor_id -> users
- unique: -
- check constraints: 0

## stem_briefs (since V24)
- columns: id, version_id, revision, status, readiness, payload, policy_id, topic_id, copied_from
- primary key: id
- foreign keys: copied_from -> stem_briefs; policy_id -> stem_catalog; topic_id -> stem_catalog; version_id -> script_versions
- unique: version_id
- check constraints: 3

## stem_catalog (since V24)
- columns: id, kind, logical_key, version_no, revision, parent_id, source_id, status, data
- primary key: id
- foreign keys: parent_id -> stem_catalog; source_id -> stem_catalog
- unique: kind, logical_key, version_no
- check constraints: 5

## stem_evidence (since V24)
- columns: id, brief_id, scene_id, original_scene_id, task_key, objective_key, component, retired, explanation, copied_from, status
- primary key: id
- foreign keys: brief_id -> stem_briefs; scene_id -> scenes
- unique: -
- check constraints: 3

## stem_p5_compatibility (since V25)
- columns: id, approval_id, before_id, after_id, proof_version, result, proof, created_at
- primary key: id
- foreign keys: after_id -> stem_p5_snapshots; approval_id -> stem_p5_snapshots; before_id -> stem_p5_snapshots
- unique: approval_id, before_id, after_id, proof_version
- check constraints: 2

## stem_p5_snapshots (since V25)
- columns: id, stage, project_id, version_id, workspace_id, actor_id, composition_id, composition_revision, job_id, clip_id, publication_id, decision_id, assessment_id, parent_id, approval_id, semantic_hash, contract_hash, input_hash, classification, assurance, payload, frozen_input, dedupe_key, created_at
- primary key: id
- foreign keys: actor_id -> users; approval_id -> stem_p5_snapshots; assessment_id -> stem_assessments; clip_id -> clips; composition_id -> compositions; decision_id -> status_histories; job_id -> render_jobs; parent_id -> stem_p5_snapshots; project_id -> clip_projects; publication_id -> publications; version_id -> script_versions; workspace_id -> workspaces
- unique: dedupe_key
- check constraints: 14

## stem_receipts (since V24)
- columns: actor_id, operation, target, request_key, request_digest, response, expires_at
- primary key: actor_id, operation, request_key
- foreign keys: actor_id -> users
- unique: -
- check constraints: 0

## stem_settings (since V24)
- columns: workspace_id, revision, mode, policy_ids, default_policy_id, legacy_modes
- primary key: workspace_id
- foreign keys: default_policy_id -> stem_catalog; workspace_id -> workspaces
- unique: -
- check constraints: 4

## stem_validation_limits (since V24)
- columns: actor_id, version_id, bucket, requests
- primary key: actor_id, version_id
- foreign keys: actor_id -> users; version_id -> script_versions
- unique: -
- check constraints: 0

## stem_validation_runs (since V24)
- columns: id, brief_id, phase, brief_revision, script_revision, mode_revision, findings, created_at
- primary key: id
- foreign keys: brief_id -> stem_briefs
- unique: -
- check constraints: 1

## users (since V1)
- columns: id, created_at, updated_at, full_name, email, google_id, password_hash, role, status, display_name, must_change_password, username, auth_version, system_role, version
- primary key: id
- foreign keys: -
- unique: email; google_id; username
- check constraints: 4

## workspace_application_members (since V34)
- columns: id, application_id, position, full_name, email, role, contact, created_at, updated_at
- primary key: id
- foreign keys: application_id -> workspace_applications
- unique: application_id, email
- check constraints: 1

## workspace_applications (since V34)
- columns: id, organization_name, team_name, contact_name, contact_email, contact_phone, purpose, status, reject_reason, reviewed_by, reviewed_at, workspace_id, version, created_at, updated_at
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 1

## workspace_members (since V1)
- columns: id, created_at, updated_at, workspace_id, user_id, role, status, is_leader
- primary key: id
- foreign keys: user_id -> users; workspace_id -> workspaces
- unique: workspace_id, invited_email; workspace_id, user_id
- check constraints: 5

## workspace_pending_members (since V39)
- columns: id, workspace_id, full_name, email, role, leader, invited_by, created_at, updated_at
- primary key: id
- foreign keys: -
- unique: workspace_id, email
- check constraints: 1

## workspaces (since V1)
- columns: id, created_at, updated_at, name, department, created_by, status, status_reason, status_changed_by, status_changed_at
- primary key: id
- foreign keys: created_by -> users
- unique: -
- check constraints: 1

## youtube_channel_connections (since V27)
- columns: id, workspace_id, channel_id, channel_title, refresh_token_ciphertext, scopes, connected_by, connected_at, revoked_at, created_at, updated_at
- primary key: id
- foreign keys: -
- unique: -
- check constraints: 0

## Indexes
- idx_clip_projects_workspace on clip_projects(workspace_id, created_at DESC) 
- idx_clip_projects_owner on clip_projects(owner_id, created_at DESC) 
- idx_clip_projects_script_status on clip_projects(script_status) 
- idx_script_versions_project on script_versions(project_id, version_no DESC) 
- idx_scenes_version on scenes(version_id, order_no) 
- idx_feedback_project on feedback_comments(project_id, timestamp_sec) 
- idx_feedback_scene on feedback_comments(scene_id) 
- idx_render_jobs_project on render_jobs(project_id, created_at DESC) 
- idx_render_jobs_external on render_jobs(external_job_id) 
- idx_publish_project on publish_records(project_id, created_at DESC) 
- idx_status_histories_project on status_histories(project_id, created_at DESC) 
- uk_workspace_invitation_token on workspace_members(invitation_token_hash) UNIQUE WHERE invitation_token_hash IS NOT NULL
- idx_status_history_target on status_histories(target_type,target_id,created_at) 
- idx_ai_request_requester_created on ai_requests(requester_id,created_at) 
- idx_ai_usage_created_model_user on ai_requests(created_at, model, requester_id) 
- idx_compositions_project on compositions(project_id) 
- idx_render_jobs_composition on render_jobs(composition_id) 
- idx_feedback_comments_parent on feedback_comments(parent_id) 
- idx_feedback_comments_clip on feedback_comments(clip_id) 
- idx_clip_projects_workspace on clip_projects(workspace_id, created_at DESC) 
- idx_clip_projects_owner on clip_projects(owner_id, created_at DESC) 
- idx_clip_projects_script_status on clip_projects(script_status) 
- idx_clip_projects_video_status on clip_projects(video_status) 
- idx_script_versions_project on script_versions(project_id, version_no DESC) 
- idx_scenes_version on scenes(version_id, order_no) 
- idx_feedback_project on feedback_comments(project_id, timestamp_sec) 
- idx_feedback_scene on feedback_comments(scene_id) 
- idx_render_jobs_project on render_jobs(project_id, created_at DESC) 
- idx_render_jobs_external on render_jobs(external_job_id) 
- idx_publish_project on publish_records(project_id, created_at DESC) 
- idx_status_histories_project on status_histories(project_id, created_at DESC) 
- idx_workspace_members_user on workspace_members(user_id) 
- stem_evidence_brief_idx on stem_evidence(brief_id) 
- stem_assessments_version_idx on stem_assessments(version_id) 
- stem_p5_job_unique on stem_p5_snapshots(job_id) UNIQUE WHERE stage = 'RENDER_INPUT'
- stem_p5_clip_unique on stem_p5_snapshots(clip_id) UNIQUE WHERE stage = 'CLIP'
- stem_p5_publication_unique on stem_p5_snapshots(publication_id) UNIQUE WHERE stage = 'PUBLICATION'
- stem_p5_decision_unique on stem_p5_snapshots(decision_id) UNIQUE WHERE stage = 'APPROVAL'
- stem_p5_target_idx on stem_p5_snapshots(project_id, version_id, stage) 
- idx_youtube_channel_conn_workspace_id on youtube_channel_connections(workspace_id) 
- idx_project_proposals_workspace_status on project_proposals(workspace_id, status) 
- idx_project_members_user on project_members(user_id) 
- idx_join_requests_project_status on project_join_requests(project_id, status) 
- idx_contribution_events_project on contribution_events(project_id, occurred_at) 
- idx_ai_requests_project on ai_requests(project_id) 
- idx_app_notifications_inbox on app_notifications(recipient_id, created_at DESC) 
- idx_workspace_applications_status on workspace_applications(status, created_at DESC) 
- idx_workspace_applications_contact on workspace_applications(contact_email) 
- uk_workspace_applications_pending_contact on workspace_applications(contact_email) UNIQUE WHERE status = 'PENDING'
- idx_workspace_pending_members_email on workspace_pending_members(email) 
- uk_users_username on users(username) UNIQUE 
- idx_google_challenges_expiry on google_auth_challenges(expires_at) 
- idx_outbox_due on notification_outbox(status,next_attempt_at) 
- idx_outbox_whitelist on notification_outbox(whitelist_id,created_at DESC) 
