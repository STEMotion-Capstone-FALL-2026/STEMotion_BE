"""Build Report 4 (SDD) on the SEP490 template v2. Usage: build_r4.py template.docx diagrams_dir schema_dir out.docx"""
import copy, json, os, re, sys
from docx.table import Table
from docbuild import Doc

TPL, DG, SCH, OUT = sys.argv[1:5]
HERE = os.path.dirname(os.path.abspath(__file__))
FRS = json.load(open(os.path.join(HERE, 'r3_frs.json'), encoding='utf-8'))
SCHEMA = json.load(open(os.path.join(SCH, 'schema.json'), encoding='utf-8'))
D = Doc(TPL)
D.cover()
D.drop_guidance()
D.fill_record([
    ['30/10/2026', 'A', 'Nguyễn Việt Hoàng', 'First version of Report 4: system architecture, package diagrams, technology, logical ERD, state machines, class and sequence diagrams per module.'],
    ['09/11/2026', 'M', 'Nguyễn Việt Hoàng', 'STEM domain (RF-10, RF-11) and auth v2 added.'],
    ['22/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Collaboration, edit leases and AI/TTS budgets (UC-29 to UC-34).'],
    ['28/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Rewritten on the SEP490 template v2 (ISO/IEC 29110, 42010 views): component and deployment views, ADR-01 to ADR-05, technology and package structure generated from the code, conceptual, logical and physical data views (schema replayed from the migrations), core class design, four sequence diagrams redrawn from the current code, duration-sync algorithm, API contract generated from the controllers, UI and AI component design, design traceability.'],
    ['30/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Logical ERD redrawn from the migrations: all 39 tables with columns and types in four diagrams (Figures 4a to 4d), replacing the core-table ERD of 30/10/2026.'],
])


def img(n):
    return os.path.join(DG, n)


def after(tbl):
    return type('X', (), {'_element': tbl._tbl})()


def clone_after(prev, src):
    new = copy.deepcopy(src._tbl)
    prev._tbl.addnext(new)
    return Table(new, D.d)


# 1.1 -----------------------------------------------------------------------------
h = D.heading('1.1 System Architecture')
t = D.next_table(h)
p = D.para_after(h, 'STEMotion is split into four deployable parts. The web application talks only to the core API; the core API owns every permission check and state change and drives two worker services, the render worker and the AI service. Rendering is asynchronous: the core API queues a job and the worker reports back by callback. Figure 1 shows the components and the protocol of every connection; users and external systems are those of the context diagram in Report 1.')
pic, cap = D.figure_after(p, img('r4-component.png'), 15.9, 'Figure 1. Component diagram: the four deployable parts, data stores and external systems, with the protocol and the synchronous or asynchronous nature of each connection. Source: 1_SEP490/diagrams/r4-component.mmd.')
D.caption_before(t, 'Table 1. Components')
D.set_widths(t, [2.8, 6.0, 3.6, 3.5])
D.fill_table(t, [
    ['Web application', 'Role studios (Writer, Reviewer, Producer), Admin portal, media library; previews scenes in the Remotion Player with the same composition code the worker renders. Holds no provider keys.', 'React 18, Vite, TypeScript, Tailwind CSS, Remotion Player', 'Core API (REST over HTTPS, synchronous); object storage (MP4 streaming)'],
    ['Core API', 'Authentication, authorization on every endpoint, workspace and project lifecycle, script versions, review decisions, compositions, render orchestration, QA, publishing, STEM checks, AI budgets. The only writer of the database.', 'Spring Boot 3.2, Java 17, Spring Security with JWT, Spring Data JPA', 'Database (JDBC); render worker and AI service (HTTPS with a service key); YouTube and Google (HTTPS)'],
    ['Render worker', 'Queues render jobs, synthesises narration through the configured TTS provider, syncs scene durations, renders MP4 with headless Chromium and reports progress by callback.', 'Node.js 22, Express, Remotion renderer 4.0', 'Core API (callback, asynchronous); AI service (caption alignment); TTS providers; object storage'],
    ['AI service', 'Builds prompts, calls the LLM with schema-validated structured output, refuses non-STEM topics; aligns captions with Whisper.', 'Python, FastAPI, LangChain, faster-whisper', 'Core API and render worker (HTTPS with a service key); LLM provider'],
    ['Database', 'Users, workspaces, projects, versions, compositions, jobs, clips, publications, STEM and collaboration data.', 'PostgreSQL 17 (Supabase)', 'Core API only'],
    ['Object storage', 'Rendered MP4 files and media assets.', 'MinIO (S3 API)', 'Render worker (write); web application (read)'],
])

# 1.2 -----------------------------------------------------------------------------
h = D.heading('1.2 Deployment View')
p = D.para_after(h, 'The release used for testing and the defense runs on free hosting plus one team machine (Figure 2). The web application is a static build on Vercel; the core API runs as a container on Render.com and uses PostgreSQL 17 on Supabase (Singapore). The render worker, the AI service and MinIO run as Docker containers on a team machine; Tailscale Funnel publishes the render worker on port 443 and the AI service on port 8443 over HTTPS so that the hosted core API can reach them. The installation steps are in Report 6 section 2.')
D.figure_after(p, img('r4-deployment.png'), 15.9, 'Figure 2. Deployment diagram: what runs where, with ports and protocols. Source: 1_SEP490/diagrams/r4-deployment.mmd.')

# 1.3 ADR ---------------------------------------------------------------------------
h = D.heading('1.3 Architecture Decisions')
t = D.next_table(h)
ADRS = [
    ['ADR-01 Render clips programmatically with Remotion in a separate worker', 'STEM clips need formulas, diagrams and charts drawn from data, and a correction should be a re-render (PB-01). Rendering takes minutes and needs Node.js and Chromium.', 'Scenes are React components rendered by Remotion; rendering runs in a separate Node.js worker that receives a frozen composition and reports by callback.', 'Template video editors or AI video generators: cannot draw a formula from data, output not reproducible. Rendering inside the core API: blocks request threads and mixes Java with a Node.js toolchain.', 'Reproducible output and one visual style; preview and render use the same code. Costs: a second deployable service and an asynchronous status protocol; new templates need code (LI-07).', 'Accepted; planned in Report 2 (26/09/2026)'],
    ['ADR-02 Optimistic concurrency with revisions, plus short edit leases', 'Writers, Reviewers and Producers work on the same project; a lost edit is unacceptable (NFR-04).', 'Every draft and composition save names its base revision; the server compares and writes in one transaction and answers 409 STALE_REVISION. An edit lease of 90 s gives one member the write right at a time (BR-31).', 'Pessimistic locks held during editing: block other users when a browser is left open. Last write wins: silently loses work.', 'No silent overwrite (verified by PostgresConcurrencyTest); clients must handle 409 and offer reload and compare.', 'Accepted; edit lease added with the collaboration build (23/11/2026)'],
    ['ADR-03 AI as a separate, advisory service with validated output', 'AI helps the Writer but may be wrong or unavailable; every call has a cost (LI-05, BR-12).', 'A FastAPI service calls the LLM with structured output validated against JSON schemas; the core API stores results as suggestions, never writes them into the script, logs model, tokens and cost and enforces a monthly and per-clip budget.', 'Calling the LLM from the web application: exposes keys and cannot be audited. Writing AI output directly into the script: removes human control.', 'AI can be switched off or replaced without changing the workflow; extra latency of one hop; schema changes must be kept in step (contract tests in CI).', 'Accepted; built in Package 3 (12/10 to 30/10/2026)'],
    ['ADR-04 Host on free tiers with workers on a team machine', 'The semester budget pays for AI and TTS calls but not for cloud render workers (C-04).', 'Web on Vercel, core API on Render.com, PostgreSQL on Supabase; render worker, AI service and MinIO on a team machine published through Tailscale Funnel.', 'GCP Cloud Run or AWS EC2 worker pool, as in the register: paid, not needed for the demo load.', 'Free and close to the intended topology; one machine is a single point of failure (risk R-02) and the render-time target is measured on it; the worker API allows a cloud pool later.', 'Accepted; reported with the document package of 19/11/2026'],
    ['ADR-05 STEM as a dark-launched domain bound to content fingerprints', 'The STEM framework was added after Review 2 on a production database that already held projects.', 'STEM tables were added by guarded migrations (V23 to V26) behind feature flags; each review decision stores the fingerprint of the content it approved, and render, review and publish compare fingerprints (BR-ST12, BR-ST13).', 'Re-reviewing every project on any change: slow and noisy. Trusting the status only: a scientific change after approval would be published unchecked.', 'Old projects keep working (legacy mapping, BR-ST15); scientific changes always reach a reviewer; the fingerprint must exclude presentation-only fields.', 'Accepted; STEM schema applied to production on 14/11/2026'],
]
prev = t
for i, a in enumerate(ADRS):
    tb = t if i == 0 else clone_after(prev, t)
    D.caption_before(tb, f'Table {2 + i}. {a[0].split(" ", 1)[0]}')
    D.set_widths(tb, [3.6, 12.3])
    for r, v in enumerate(a):
        D.set_cell(tb.rows[r + 1].cells[1], v)
    prev = tb

# 1.4 tech ----------------------------------------------------------------------------
h = D.heading('1.4 Technology Stack')
t = D.next_table(h)
D.para_after(h, 'Versions are taken from pom.xml, package.json and requirements.txt of the three repositories on 29/11/2026.')
D.caption_before(t, 'Table 7. Technology stack')
D.set_widths(t, [2.4, 4.6, 4.6, 4.3])
D.fill_table(t, [
    ['Frontend', 'React 18.3, TypeScript 5.6, Vite 8, Tailwind CSS 3.4', 'Role studios, Admin portal, media library', 'Team knowledge; same React code as the Remotion templates'],
    ['Video', 'Remotion 4.0.526 (Player), @remotion/renderer 4.0.527, KaTeX 0.18', 'Scene templates, preview, rendering, formulas', 'Programmatic, reproducible video (ADR-01)'],
    ['Backend', 'Java 17, Spring Boot 3.2.5, Spring Security, Spring Data JPA, Flyway', 'Core API, authorization, persistence, migrations', 'Register option chosen by the team for typed domain logic and transactions'],
    ['Render worker', 'Node.js 22, Express, TypeScript', 'Render queue, TTS adapters, callback', 'Remotion requires Node.js'],
    ['AI', 'Python, FastAPI, LangChain (OpenAI, Google GenAI), faster-whisper 1.2.1; models gpt-4o-mini and gpt-4.1', 'Drafting, analysis, grounded suggestions, caption alignment', 'Structured output and provider switching (ADR-03)'],
    ['Data', 'PostgreSQL 17 (Supabase), MinIO S3 API', 'Relational data, MP4 storage', 'Transactions and constraints for the workflow rules'],
    ['DevOps', 'Docker, Docker Compose, GitHub Actions, Vercel, Render.com, Tailscale Funnel', 'Build, CI, hosting', 'Free tiers (ADR-04)'],
    ['Test', 'JUnit 5 with embedded PostgreSQL, Vitest 5, Playwright 1.56, pytest, k6', 'Unit, integration, E2E and load tests', 'One test runner per codebase, all in CI'],
])

# 1.5 packages -------------------------------------------------------------------------
h = D.heading('1.5 Package / Module Structure')
t = D.next_table(h)
D.para_after(h, 'The structure below was listed from the source folders of the three repositories on 29/11/2026 (directory listing of main). It matches the components of section 1.1: the core API and the AI service live in STEMotion_BE, the web application and the Remotion templates in STEMotion_FE, the render worker in STEMotion_RENDER.')
D.caption_before(t, 'Table 8. Packages and modules')
D.set_widths(t, [6.0, 9.9])
D.fill_table(t, [
    ['BE com.stemotion.core (config, security, web, exception, metrics, entity, enums, support)', 'Security filter chain, JWT, WorkspaceAccess authorization, error envelope, request metrics, base entity, shared enums'],
    ['BE com.stemotion.domain.auth, workspace, project', 'Accounts, Google whitelist and sign-in; workspaces and members; status history'],
    ['BE com.stemotion.domain.script, review', 'Clip projects, script versions and scenes, submit and review; notes, video review, QA engine, review history'],
    ['BE com.stemotion.domain.production, youtube, library', 'Compositions, narration tools, render orchestration, clips, publishing; YouTube OAuth and upload; media library'],
    ['BE com.stemotion.domain.stem', 'STEM catalogue, settings, brief, validation, assessment, fingerprints and learning-card snapshots'],
    ['BE com.stemotion.domain.ai, collab, admin, notification', 'AI gateway and usage log; proposals, project roles, edit leases, contributions, Leader dashboard, AI settings; admin metrics; whitelist e-mail outbox'],
    ['BE services/ai/app (main, prompting, providers, schemas, validation, grounding, alignment)', 'FastAPI AI service: endpoints, prompts, provider clients, output schemas and validation, grounded suggestions, Whisper alignment'],
    ['FE src/components (views, collab, stem, youtube, modals, layout)', 'Screens UI-01 to UI-20 and shared components'],
    ['FE src/services, hooks, types', 'REST clients of the core API, React hooks, shared types'],
    ['FE src/remotion (compositions, flat, lego, composed, captions, director)', 'Scene templates, theme and variation, editable blocks, captions, composition entry for preview and render'],
    ['RENDER src (server, queue, renderer, tts, narrationTiming, captions, callback, storage, security)', 'Render API, job queue, Remotion rendering, TTS adapters (FPT.AI, Google Cloud, Vbee), duration sync, caption alignment client, callback, S3 storage, service key check'],
])

# 2.1 conceptual -------------------------------------------------------------------------
h = D.heading('2.1 Conceptual Data Model')
t = D.next_table(h)
p = D.para_after(h, 'Figure 3 shows the business entities and their relationships. Read as sentences: a Workspace has members and owns Clip projects; a Clip project has one or more Script versions; an approved Script version becomes one Composition of Scenes; a Composition triggers Render jobs; a Render job produces a Clip; an approved Clip is released as Publications, each with a Learning card; a STEM brief describes one Script version and targets Outcomes defined in Sources.')
D.figure_after(p, img('r4-erd-conceptual.png'), 15.9, 'Figure 3. Conceptual ERD (Chen notation): actors, content and pipeline entities, and STEM core entities. Source: draw.io file of Report 1, version of 09/11/2026.')
D.caption_before(t, 'Table 9. Business entities')
D.set_widths(t, [3.2, 7.4, 5.3])
D.fill_table(t, [
    ['Workspace', 'A subject team that produces clips', 'name, department, members, STEM settings'],
    ['Clip project', 'The production of one clip from script to publication', 'title, subject, grade, script status, video status'],
    ['Script version', 'A numbered version of the script; frozen once submitted', 'version number, current flag, review note'],
    ['Scene', 'One part of the clip', 'template type, title, narration, duration'],
    ['Composition', 'The production description of an approved script', 'revision, resolution, theme'],
    ['Render job', 'One request to render a frozen composition', 'status, progress, attempts'],
    ['Clip', 'The MP4 produced by a render job', 'video URL, QA status'],
    ['Publication', 'Release of an approved clip to one target', 'platform, upload status, external URL'],
    ['Feedback comment', 'A reviewer note on a scene or at a time in the clip', 'target, timestamp, status'],
    ['STEM brief', 'The STEM description of a script version', 'grade, subjects, outcomes, usage context, S-T-E-M evidence'],
    ['Outcome', 'A curriculum outcome quoted from a source document', 'subject, grade, text, source'],
    ['Learning card', 'Frozen STEM data stored with a publication', 'grade, outcomes, sources, reviewer, date'],
])

# 2.2 logical ------------------------------------------------------------------------------
h = D.heading('2.2 Logical Data Model')
t = D.next_table(h)
DESC = {
    'users': 'Accounts with system role and status', 'google_login_whitelist': 'Gmail addresses allowed to sign in with Google', 'google_identities': 'Google accounts linked to users',
    'google_auth_challenges': 'Single-use Google sign-in and link challenges', 'notification_outbox': 'Queued whitelist e-mails', 'notification_audit': 'Delivery attempts of notifications',
    'workspaces': 'Subject teams', 'workspace_members': 'Membership with role, status and leader flag (BR-01 to BR-04)', 'clip_projects': 'Projects with script and video status',
    'script_versions': 'Versions with draft revision (BR-06, BR-10)', 'scenes': 'Scenes of a version', 'compositions': 'Production description of an approved version',
    'render_jobs': 'Render requests with status, progress and attempts (BR-09)', 'clips': 'Rendered MP4 with QA status and report', 'publications': 'Publication per target with upload status (BR-14)',
    'publish_records': 'Earlier publish log kept for history', 'feedback_comments': 'Inline and timestamped notes (BR-13, BR-15)', 'status_histories': 'Who changed which status, when and why',
    'remotion_templates': 'Scene template catalogue', 'ai_requests': 'Every AI call with model, tokens, cost and decision', 'ai_provider_settings': 'Allowed providers, models, voices and budgets',
    'youtube_channel_connections': 'Encrypted YouTube tokens per workspace', 'project_proposals': 'Project proposals and decisions (BR-30)', 'project_join_requests': 'Requests to join a project',
    'project_members': 'Project roles fixed at approval (BR-32)', 'edit_leases': 'Exclusive write right with expiry (BR-31)', 'contribution_events': 'Contribution log',
    'stem_catalog': 'Versioned STEM catalogue items (sources, outcomes, policies, rubrics)', 'stem_settings': 'STEM mode and allowed policies per workspace', 'stem_briefs': 'STEM brief of a script version',
    'stem_evidence': 'S-T-E-M evidence per scene', 'stem_validation_runs': 'Append-only results of STEM checks', 'stem_assessments': 'Reviewer rubric decisions with fingerprint',
    'stem_p5_snapshots': 'Frozen artifacts and learning cards (BR-ST12)', 'stem_p5_compatibility': 'Legacy project mapping (BR-ST15)', 'stem_receipts': 'Idempotency receipts of STEM writes',
    'stem_validation_limits': 'Rate limit of validations per actor and version', 'stem_audit': 'Audit of STEM changes',
}
rows = []
for name in sorted(SCHEMA['tables']):
    tt = SCHEMA['tables'][name]
    cons = []
    if tt['unique']:
        cons.append('UNIQUE ' + '; '.join(tt['unique'][:3]))
    if tt['checks']:
        cons.append(f'{tt["checks"]} CHECK')
    idx = [i['name'] for i in SCHEMA['indexes'] if i['table'] == name]
    if idx:
        cons.append('indexes: ' + ', '.join(idx[:3]) + (' …' if len(idx) > 3 else ''))
    rows.append([name, DESC.get(name, ''), ', '.join(tt['pk']) or '–', '; '.join(f.replace(' -> ', ' → ') for f in tt['fk'][:5]) + (' …' if len(tt['fk']) > 5 else '') or '–', '; '.join(cons) or '–'])
p = D.para_after(h, f'The logical model has {len(rows)} tables. Table 10 was generated by tools/schema_from_migrations.py, which replays the {len(SCHEMA["migrations"])} migrations (V1 to V28 and the two auth scripts applied by hand) in order; every conceptual entity of Table 9 maps to a table. Business rules that the database can check are constraints: one membership per user and workspace (BR-04), a unique version number per project, one publication per project and target (BR-14), one lease per resource (BR-31), one clip per render job and one composition per script version. Figures 4a to 4d show all {len(rows)} tables with their columns and types, in four groups. Solid lines are FOREIGN KEY constraints; dashed lines are id columns marked "ref, no FK", which point to a table without a constraint, because the V27 and V28 scripts create their tables without foreign keys on purpose. A table of another group is drawn with its key only. The diagrams were generated by tools/erd_logical.py from the same schema as Table 10.')
SRC = ' Source: 1_SEP490/diagrams/{}.mmd, generated from the migrations on 30/11/2026.'
_, cap = D.figure_after(p, img('r4-erd-logical-2-content.png'), 15.9, 'Figure 4a. Logical ERD: projects, scripts, production, review and publishing (12 tables).' + SRC.format('r4-erd-logical-2-content'))
D.end_section_at(cap, False)
_, cap = D.figure_after(cap, img('r4-erd-logical-1-accounts.png'), 22.5, 'Figure 4b. Logical ERD: accounts, workspaces, Google sign-in, notifications and settings (11 tables).' + SRC.format('r4-erd-logical-1-accounts'))
_, cap = D.figure_after(cap, img('r4-erd-logical-3-stem.png'), 22.5, 'Figure 4c. Logical ERD: STEM framework (11 tables).' + SRC.format('r4-erd-logical-3-stem'))
_, cap = D.figure_after(cap, img('r4-erd-logical-4-collab.png'), 22.5, 'Figure 4d. Logical ERD: project collaboration added by V28 (5 tables).' + SRC.format('r4-erd-logical-4-collab'))
D.end_section_at(cap, True)
D.caption_before(t, 'Table 10. Tables (generated from the migrations on 29/11/2026)')
D.set_widths(t, [3.4, 3.9, 1.6, 3.6, 3.4])
D.fill_table(t, rows)

# 2.3 physical --------------------------------------------------------------------------------
h = D.heading('2.3 Physical Schema')
important = [i for i in SCHEMA['indexes'] if i['unique'] or i['where']][:10]
D.paras_after(h, [
    'The physical schema is defined by the Flyway migrations in STEMotion_BE/src/main/resources/db/migration (V1 to V22, V27, V28) and db/bridge-prod (V23 to V26, the STEM domain), plus deploy/auth-v2-drafts/01_expand.sql and deploy/roles-mail-drafts/01_expand_roles_and_notifications.sql, which were applied to production by hand because Flyway is switched off there. The replayed schema is kept in 1_SEP490/schema/schema.md (generated 29/11/2026); the application validates the schema at start-up (spring.jpa.hibernate.ddl-auto = validate), so a mismatch stops the release.',
    'Important indexes: ' + '; '.join(f'{i["name"]} on {i["table"]}({i["columns"]}){" unique" if i["unique"] else ""}{" " + i["where"] if i["where"] else ""}' for i in important) + '. Together with the unique constraints of Table 10 they keep each frozen STEM artifact unique per job, clip, publication and decision (BR-ST12) and usernames unique; the remaining indexes serve the review queue, dashboard and library queries (NFR-03).',
])

# 3.1 classes ---------------------------------------------------------------------------------
h = D.heading('3.1 Core Class Design')
t = D.next_table(h)
p = D.para_after(h, 'Figure 5 shows the core domain classes and the services that hold the business rules. Names match the source code (package com.stemotion.domain); getters and setters are omitted.')
D.figure_after(p, img('r4-class-core.png'), 15.9, 'Figure 5. Core class diagram: domain entities and the services that enforce the business rules. Source: 1_SEP490/diagrams/r4-class-core.mmd.')
D.caption_before(t, 'Table 11. Core classes')
D.set_widths(t, [3.6, 2.0, 6.4, 3.9])
D.fill_table(t, [
    ['WorkspaceAccess', 'Security service', 'Decides on every endpoint whether the user holds the required workspace or project role; Admin passes except for content approval', 'BR-20, BR-30 (D-ADM)'],
    ['WorkspaceService', 'Service', 'Creates workspaces and changes members under the team rules', 'BR-01, BR-02, BR-03, BR-04'],
    ['ScriptService', 'Service', 'Creates projects, saves drafts with revisions, submits, approves and requests changes', 'BR-05, BR-06, BR-07, BR-08, BR-10'],
    ['CompositionService', 'Service', 'Builds composition revision 1 from the approved script and saves edits with revisions', 'BR-10, BR-11'],
    ['RenderService', 'Service', 'Starts, retries and cancels render jobs and applies worker callbacks', 'BR-09, BR-ST12'],
    ['FeedbackService', 'Service', 'Notes, submit for video review, approve video, send back', 'BR-07, BR-13, BR-15'],
    ['ClipQaService', 'Service', 'Runs the pre-publish checks on the composition as rendered', 'BR-08, BR-12'],
    ['PublishService', 'Service', 'Publishes an approved clip to the chosen targets after QA and the STEM check', 'BR-14, BR-ST14'],
    ['StemService, StemArtifactService', 'Service', 'STEM brief, validation, assessment, fingerprints and snapshots', 'BR-ST01 to BR-ST15'],
    ['EditLeaseService', 'Service', 'Acquires, renews and releases edit leases', 'BR-31'],
    ['AiScriptService, AiSettingsService', 'Service', 'AI actions through the AI service within the budget; results stored as suggestions', 'BR-12, BR-ST11'],
    ['ClipProject, ScriptVersion, Scene, Composition, RenderJob, Clip, Publication', 'Entity', 'Persistent state of the workflow (Figure 5)', 'Status fields guarded by the services above'],
])

# 3.2 sequences ---------------------------------------------------------------------------------
h = D.heading('3.2 Key Interactions')
seqs = [
    ('r4-seq-review.png', 'Submit and review a script. ', 'Chosen because it carries the most business rules of WF-02 and the authorization exception for Admins: STRICT STEM checks can block a submit, the version freezes, and only a Reviewer who is not the author decides.', 'Figure 6. Sequence: submit and review a script. Source: 1_SEP490/diagrams/r4-seq-review.mmd.'),
    ('r4-seq-render.png', 'Render a clip and receive the result. ', 'Chosen because it is asynchronous and crosses two processes over the network: the core API must refuse a second render and stale content, and must stay correct when the worker fails or reports late.', 'Figure 7. Sequence: render and callback. Source: 1_SEP490/diagrams/r4-seq-render.mmd.'),
    ('r4-seq-publish.png', 'Approve the video and publish it. ', 'Chosen because it is the final quality gate and calls an external service: open notes block approval, publishing needs a passing QA report and a STEM decision for the same clip, and the YouTube upload runs in the background.', 'Figure 8. Sequence: approve the video and publish it. Source: 1_SEP490/diagrams/r4-seq-publish.mmd.'),
    ('r4-seq-ai.png', 'Request AI assistance. ', 'Chosen because the AI may be slow, wrong or over budget: the budget is checked before the provider is called, malformed or non-STEM output is refused, every call is logged, and nothing reaches the script without the Writer.', 'Figure 9. Sequence: request AI assistance. Source: 1_SEP490/diagrams/r4-seq-ai.mmd.'),
]
last = h
for f, b, txt, cap in seqs:
    p = D.para_after(last, txt, bold_prefix=b)
    pic, last = D.figure_after(p, img(f), 15.9, cap)

# 3.3 algorithm ---------------------------------------------------------------------------------
h = D.heading('3.3 Algorithm Design')
algo = [
    ('Problem. ', 'Scene durations written by the Writer are estimates; if the narration is longer than the scene it is cut, if shorter the scene drags. Input: the scenes of a draft or composition with their narration, the frame rate and the voice. Output: each scene with durationInFrames set from the measured length of its narration. Constraint: durations are applied only if the draft or composition is still at the measured revision (BR-11).'),
    ('Algorithm 1 SyncSceneDurations ', '(render worker, src/server.ts and src/narrationTiming.ts; called by POST /sync-durations and before every render).'),
]
last = D.paras_after(h, algo)
code = ['1  for each scene s in scenes:', '2      if s.narration is empty: continue', '3      key ← hash(text, voice settings)', '4      if audio file tts_key.mp3 is not cached:',
        '5          call the TTS provider; if no audio is produced: stop with an error', '6      speech ← measured length of the audio in seconds', '7      needed ← ceil(max(2.5, speech + 0.6) × fps)',
        '8      if this is a render: needed ← max(s.durationInFrames, needed)', '9      s.durationInFrames ← needed', '10 return scenes; the core API applies them only if the revision is unchanged (else 409)']
for line in code:
    last = D.para_after(last, line, style='Normal')
    last.runs[0].font.name = 'Consolas'
last = D.paras_after(last, [
    ('Complexity and limits. ', 'One TTS call per scene with narration, so O(n) provider calls for n scenes; cached audio makes a repeated sync cost only n file reads. Clips are 20 to 180 seconds (BR-08), so n is small (usually 3 to 12).'),
    ('Bad input and failure. ', 'A scene without narration keeps its duration; a provider error or quota limit (429) stops the sync with a message and changes nothing; a revision changed during the measurement gives 409 and nothing is written (BR-11). The 0.6 s pause and the 2.5 s minimum keep a short narration readable.'),
])
D.figure_after(last, img('r4-algo-sync.png'), 7.5, 'Figure 10. Flowchart of SyncSceneDurations, matching the pseudocode. Source: 1_SEP490/diagrams/r4-algo-sync.mmd.')

# 3.4 API -------------------------------------------------------------------------------------------
h = D.heading('3.4 Interface / API Contract')
t = D.next_table(h)
D.para_after(h, 'The full contract is the OpenAPI description generated by springdoc at https://stemotion-be.onrender.com/v3/api-docs. A list of all 98 endpoints with their authorization rule, generated from the controllers by tools/endpoints_from_code.py on 29/11/2026, is in 1_SEP490/schema/api_endpoints.md. Every error uses one envelope {status, code, message, timestamp, details}; lists return paging headers. Table 12 lists the endpoints of the core workflows.')
D.caption_before(t, 'Table 12. Main endpoints')
D.set_widths(t, [2.0, 5.6, 3.9, 1.9, 2.5])
D.fill_table(t, [
    ['POST', '/api/v1/auth/login', 'Sign in with username and password', 'FR-01', 'Guest'],
    ['POST', '/api/v1/workspaces', 'Create a workspace with its team', 'FR-06', 'Admin'],
    ['PATCH', '/api/v1/workspaces/{id}/members/{memberId}', 'Change a member role', 'FR-08', 'Leader, Admin'],
    ['POST', '/api/v1/workspaces/{workspaceId}/scripts', 'Create a clip project and its first script', 'FR-11', 'Writer'],
    ['PUT', '/api/v1/scripts/{id}', 'Save the draft with its base revision', 'FR-12, FR-13', 'Writer'],
    ['POST', '/api/v1/scripts/{id}/submit-review', 'Submit the draft for review', 'FR-14', 'Writer'],
    ['POST', '/api/v1/scripts/{id}/approve', 'Approve the script', 'FR-24', 'Reviewer'],
    ['POST', '/api/v1/scripts/{id}/request-changes', 'Return the script with a reason', 'FR-24', 'Reviewer'],
    ['GET, PUT', '/api/v1/scripts/{projectId}/composition', 'Open and save the composition', 'FR-26 to FR-28', 'Producer'],
    ['POST', '/api/v1/render/projects/{projectId}/start', 'Queue a render', 'FR-32', 'Producer'],
    ['GET', '/api/v1/scripts/{projectId}/qa-report', 'Run the pre-publish checks', 'FR-38', 'Authenticated'],
    ['POST', '/api/v1/scripts/{projectId}/approve-video', 'Approve the video', 'FR-36', 'Reviewer'],
    ['POST', '/api/v1/scripts/{projectId}/send-back', 'Send the video back', 'FR-37', 'Reviewer'],
    ['POST', '/api/v1/scripts/{projectId}/publish', 'Publish to library, LMS and YouTube', 'FR-39, FR-40', 'Producer, Admin'],
    ['POST', '/api/v1/workspaces/{workspaceId}/youtube/connect', 'Connect the workspace YouTube channel', 'FR-40', 'Producer, Admin'],
    ['GET', '/api/v1/library/clips', 'Published clips with STEM filters', 'FR-41, FR-72', 'Authenticated'],
    ['POST', '/api/v1/projects/{id}/leases/{type}', 'Acquire or renew an edit lease', 'FR-31', 'Writer, Producer'],
])

# 3.5 UI ----------------------------------------------------------------------------------------------
h = D.heading('3.5 UI Design')
last = D.paras_after(h, [
    ('Design system. ', 'Tailwind CSS utility classes with the Plus Jakarta Sans typeface (JetBrains Mono for code and formulas), one accent colour per role studio, and shared components for dialogs, toasts (ToastContainer) and the error boundary. The screen codes are those of Report 3 section 5.'),
    ('States. ', 'Every list shows an empty state with the next action; every action shows a pending state and disables double submission; errors appear as a toast with the server message and keep the user\'s input; a 409 conflict offers reload and compare instead of retrying; a successful save or decision updates the status badge at once.'),
    ('Prototype. ', 'No separate Figma file was kept; the running application (https://stemotion.vercel.app) is the prototype. Figures 11 to 13 show three screens of the core workflows.'),
])
for f, cap in [('image9.png', 'Figure 11. UI-06 Writer Studio (WF-02): scenes, narration and preview.'), ('image12.png', 'Figure 12. UI-08 Reviewer Studio (WF-02, WF-04): a script in review with per-scene notes.'), ('image14.png', 'Figure 13. UI-10 Producer Studio (WF-03): composition, theme and preview.')]:
    pic, last = D.figure_after(last, os.path.join(DG, 'r6img', f), 15.0, cap)

# 3.6 AI ------------------------------------------------------------------------------------------------
h = D.heading('3.6 AI Component Design')
D.paras_after(h, [
    ('Data flow. ', 'The core API sends the AI service the topic, grade, scenes and, for grounded suggestions, the STEM brief with its outcomes and source quotations; the AI service returns JSON validated against a schema. The render worker sends narration audio and text for caption alignment. No account data leaves the system.'),
    ('Models and where they run. ', 'The AI service runs in Docker on the team machine. Drafting uses gpt-4.1 and light tasks use gpt-4o-mini through LangChain (provider configurable; Google GenAI supported). Caption alignment uses faster-whisper (small model) inside the container, so audio is not sent outside.'),
    ('Guardrails. ', 'Structured output with a JSON schema per action, and rejection of output that fails validation; refusal of topics that are not STEM; grounded suggestions may cite only outcomes and sources of the brief and are marked UNVERIFIED; a monthly and per-clip budget checked before any call (429 when used up); every result is a suggestion that the Writer accepts or ignores (BR-12, BR-ST11).'),
    ('Fallback. ', 'On timeout, provider error or invalid output the user sees a message and the script is unchanged; the workflow continues without AI. If alignment is unavailable the clip renders without word-timed captions and QA reports a warning.'),
    ('Logging. ', 'Every call is stored in ai_requests with model, tokens, cost, latency, status and the user\'s accept or ignore decision; the Admin portal shows cost against the budget. These records are the data for evaluating the AI features later.'),
])

# 4. traceability ------------------------------------------------------------------------------------------
h = D.heading('4. Design Traceability')
t = D.next_table(h)
GRP = {
    '3.1': ('AuthService, UserService, GoogleAuthService, GoogleWhitelistService', 'users, google_login_whitelist, google_identities'),
    '3.2': ('WorkspaceService, WorkspaceAccess', 'workspaces, workspace_members'),
    '3.3': ('ScriptService, StatusHistoryService', 'clip_projects, script_versions, scenes'),
    '3.4': ('AiScriptService, AiRequestLogService', 'ai_requests'),
    '3.5': ('ScriptService, FeedbackService, ReviewHistoryService', 'script_versions, feedback_comments, status_histories'),
    '3.6': ('CompositionService, NarrationToolsService', 'compositions, scenes'),
    '3.7': ('RenderService, ClipArtifactService', 'render_jobs, clips'),
    '3.8': ('FeedbackService, ClipQaService', 'feedback_comments, clips'),
    '3.9': ('PublishService, LibraryService', 'publications'),
    '3.10': ('TemplateService, AdminMetricsService, AiUsageService', 'remotion_templates, render_jobs, ai_requests'),
    '3.11': ('ProjectCollabService, ContributionService, LeaderDashboardService', 'project_join_requests, project_members, contribution_events'),
    '3.12': ('StemService, StemArtifactService', 'stem_catalog, stem_briefs, stem_validation_runs, stem_assessments'),
}
OVR = {'FR-17': ('ProjectCollabService', 'project_proposals'), 'FR-31': ('EditLeaseService', 'edit_leases'), 'FR-44': ('AiSettingsService', 'ai_provider_settings'),
       'FR-40': ('YoutubeOAuthService, YoutubeUploadService', 'youtube_channel_connections, publications'), 'FR-56': ('GoogleWhitelistService', 'google_login_whitelist'),
       'FR-61': ('NotificationService', 'notification_outbox'), 'FR-66': ('StemGroundedAiService', 'stem_briefs, ai_requests'), 'FR-71': ('StemArtifactService', 'stem_p5_snapshots'),
       'FR-62': ('StemService', 'stem_catalog, stem_settings'), 'FR-65': ('StemService', 'stem_evidence'), 'FR-73': ('StemService', 'stem_p5_compatibility'), 'FR-48': ('WorkspaceService', 'workspace_members'),
       'FR-49': ('ScriptService', 'clip_projects'), 'FR-38': ('ClipQaService, PublishService', 'clips'), 'FR-53': ('Render worker (captions.ts), AI service alignment', 'scenes'),
       'FR-29': ('NarrationToolsService, render worker', 'scenes, compositions')}
UIMAP = {'UI-01': 'FR-01 FR-02 FR-60', 'UI-02': 'FR-04 FR-59', 'UI-03': 'FR-48', 'UI-04': 'FR-10 FR-16 FR-49', 'UI-05': 'FR-11 FR-18 FR-63',
         'UI-06': 'FR-12 FR-13 FR-14 FR-19 FR-20 FR-21 FR-25 FR-29 FR-31 FR-64 FR-65 FR-66 FR-67 FR-73', 'UI-07': 'FR-15', 'UI-08': 'FR-23 FR-24 FR-35 FR-36 FR-37 FR-38 FR-50 FR-51 FR-68 FR-70',
         'UI-09': 'FR-55', 'UI-10': 'FR-26 FR-27 FR-28 FR-29 FR-30 FR-31 FR-32 FR-33 FR-34 FR-52 FR-53 FR-54 FR-69', 'UI-11': 'FR-39 FR-40 FR-71', 'UI-12': 'FR-41 FR-72',
         'UI-13': 'FR-03 FR-05 FR-42 FR-43 FR-44 FR-56 FR-61 FR-62', 'UI-14': 'FR-06 FR-09', 'UI-15': 'FR-07 FR-08 FR-09 FR-10', 'UI-16': 'FR-42 FR-52', 'UI-17': 'FR-57 FR-58 FR-59',
         'UI-18': 'FR-17', 'UI-19': 'FR-45 FR-46', 'UI-20': 'FR-17 FR-47'}
FR_UI = {}
for ui, frs in UIMAP.items():
    for fr in frs.split():
        FR_UI.setdefault(fr, []).append(ui)
rows = []
for f in sorted(FRS, key=lambda x: int(x['id'][3:])):
    fid, grp = f['id'], f['group'].split(' ')[0]
    svc, ent = OVR.get(fid, GRP.get(grp, ('', '')))
    rows.append([fid, ', '.join(FR_UI.get(fid, [])) or '– (server only)', svc, ent])
D.para_after(h, 'Table 13 extends the matrix of Report 3 section 9 with the service that implements each functional requirement and the tables it writes. A dash in the UI column means the requirement has no screen of its own (for example FR-22 AI usage logging, a server rule). Report 5 adds the test cases.')
D.caption_before(t, 'Table 13. Design traceability: FR to screen, class or service and entity')
D.set_widths(t, [1.5, 2.6, 6.4, 5.4])
D.fill_table(t, rows)

D.save(OUT)
print('saved', OUT, len(rows), 'FR rows,', len(SCHEMA['tables']), 'tables')
