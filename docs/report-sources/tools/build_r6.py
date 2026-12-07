"""Build Report 6 on the SEP490 template v2. Usage: build_r6.py template.docx screenshots_dir out.docx"""
import copy, os, sys
from docbuild import Doc

TPL, IMG, OUT = sys.argv[1:4]
D = Doc(TPL)
D.cover()
D.drop_guidance()
D.fill_record([
    ['19/11/2026', 'A', 'Phan Phước Long Trì', 'First version of Report 6: release package, installation guide and user manual for WF-01 to WF-04.'],
    ['23/11/2026', 'M', 'Phan Phước Long Trì', 'Workflow 5 (proposals, project team, edit lock, budgets) and new messages added.'],
    ['29/11/2026', 'M', 'Phan Phước Long Trì', 'Rewritten on the SEP490 template v2: deliverable package with versions, system requirements, numbered installation steps, configuration and demo data, one section per core workflow with expected results and common errors, operation and maintenance, troubleshooting from real incidents.'],
])
n_fig = [0]


def fig(after, name, caption):
    n_fig[0] += 1
    pic, cap = D.figure_after(after, os.path.join(IMG, name), 14.5, f'Figure {n_fig[0]}. {caption}')
    return cap


# 1 ---------------------------------------------------------------------------------
h = D.heading('1. Deliverable Package')
t = D.next_table(h)
D.para_after(h, 'The release is the main branch of the three repositories on 28/11/2026; the same commits run on the hosted system. A Git tag with the same name will be placed on these commits (or on the final fix commits) in all three repositories before the defense, and the hosted system will run exactly that tag.')
D.caption_before(t, 'Table 1. Deliverable package')
D.set_widths(t, [3.8, 3.4, 5.6, 3.1])
D.fill_table(t, [
    ['Core API and AI service source', 'STEMotion_BE c469204', 'https://github.com/STEMotion-Capstone-FALL-2026/STEMotion_BE', 'AI service in services/ai'],
    ['Web application and Remotion templates source', 'STEMotion_FE 5d4a2c8', 'https://github.com/STEMotion-Capstone-FALL-2026/STEMotion_FE', 'Templates in src/remotion'],
    ['Render worker source', 'STEMotion_RENDER b5c2073', 'https://github.com/STEMotion-Capstone-FALL-2026/STEMotion_RENDER', 'Private repository; access given to the supervisor'],
    ['Docker images and compose files', 'Built from the commits above', 'STEMotion_BE: docker-compose.yml, docker-compose.home.yml; STEMotion_RENDER: Dockerfile', 'Images are built locally, not pushed to a registry'],
    ['Database scripts', 'Flyway V1 to V28', 'STEMotion_BE src/main/resources/db/migration and db/bridge-prod; deploy/auth-v2-drafts, deploy/roles-mail-drafts', 'Applied by hand on production (Report 4 section 2.3)'],
    ['STEM demo data and smoke scripts', 'stem-demo-pack.v1', 'STEMotion_BE deploy/stem-demo (pack, smoke-stem.py, verify-quotes.py)', 'Catalogue for three school levels'],
    ['AI models', 'gpt-4.1, gpt-4o-mini (API); faster-whisper small', 'Configured in services/ai/.env; Whisper weights in services/ai/models', 'No model is trained by the team'],
    ['Documents', 'Reports 1 to 7, workbooks, schedule, slides', 'FA26SE054_Final document folder', 'Shared with the supervisor'],
    ['Running system', 'Hosted release', 'https://stemotion.vercel.app (web); https://stemotion-be.onrender.com/api/v1 (API)', 'Render worker and AI service on the team machine'],
])

# 2.1 -------------------------------------------------------------------------------
h = D.heading('2.1 System Requirements')
t = D.next_table(h)
D.caption_before(t, 'Table 2. System requirements')
D.set_widths(t, [3.8, 12.1])
for i, v in enumerate([
    'End user: a desktop or laptop with a 1366 x 768 screen or larger. Server side: any machine able to run Docker with 4 CPU cores and 8 GB RAM for the render worker and the AI service (rendering uses headless Chromium); the core API needs 1 vCPU and 1 GB RAM.',
    'Browser: Chrome, Edge or Firefox 100+, or Safari 15+. Build and run: JDK 17 and Maven 3.9 (core API), Node.js 24 (web application), Docker Desktop or Docker Engine with Compose (AI service, render worker, MinIO), PostgreSQL 16 or later (PostgreSQL 17 on the hosted system), Git.',
    'An LLM API key (OpenAI by default); a TTS account (FPT.AI, Google Cloud TTS or Vbee); a Google Cloud OAuth client for Google sign-in and YouTube publishing (optional); Tailscale Funnel or another public HTTPS address when the render worker and AI service run on a different machine from the core API.',
]):
    D.set_cell(t.rows[1 + i].cells[1], v)

# 2.2 -------------------------------------------------------------------------------
h = D.heading('2.2 Installation Steps')
steps = [
    'Clone the three repositories (branch main): git clone https://github.com/STEMotion-Capstone-FALL-2026/STEMotion_BE.git, then the same for STEMotion_FE and STEMotion_RENDER.',
    'Create an empty PostgreSQL database. With the default profile the core API runs the Flyway migrations at start-up. With the cloud profile (Flyway off), apply V1 to V22 and V27 from db/migration, then V23 to V26 from db/bridge-prod after a rehearsal on a copy, then V28, each checked before and after in one transaction.',
    'Copy STEMotion_BE/.env.example to .env and fill the variables of Table 3 (no value is stored in this report).',
    'Build and start the core API: mvn -DskipTests package, then java -jar target/stemotion-be-*.jar.',
    'Start the AI service, the render worker and MinIO from STEMotion_BE: docker compose -f docker-compose.yml -f docker-compose.home.yml up -d --build. The AI service reads its environment file (AI_SERVICE_ENV_FILE, by default services/ai/.env); set WHISPER_MODEL=faster-whisper-small.',
    'Build the web application in STEMotion_FE: npm ci, set VITE_API_BASE_URL (for example https://stemotion-be.onrender.com/api/v1) and VITE_GOOGLE_CLIENT_ID if Google sign-in is used, then npm run build and deploy the dist folder (vercel.json already serves index.html for every route). For local work: npm run dev.',
    'Create the first Admin by setting system_role = ADMIN on one account in the database (migration V2 shows the statement); the Admin creates every other account in the web application.',
    'Load the STEM demo catalogue as Admin: POST /api/v1/stem/catalog/import with {"pack":"stem-demo-pack.v1","idempotencyKey":"demo-pack-v1"}; a second call reports every record as skipped.',
    'Check the installation: GET /actuator/health/readiness on the core API answers UP; GET /health on the render worker and GET /ready on the AI service answer 200; sign in as Admin and complete WF-01 (section 3.1).',
]
last = h
for i, s in enumerate(steps, 1):
    last = D.para_after(last, s, bold_prefix=f'{i}. ')
D.para_after(last, 'These steps follow the installation used for the hosted system on 23/11/2026. They have not yet been repeated on a clean machine by someone outside the team; that check is planned before the defense and its date will be recorded here.')

# 2.3 -------------------------------------------------------------------------------
h = D.heading('2.3 Configuration & Demo Data')
t = D.next_table(h)
D.paras_after(h, [
    ('Core API variables. ', 'DB_URL, DB_USERNAME, DB_PASSWORD (database); JWT_SECRET (signing key of the 24-hour session token); CORS_ORIGINS (allowed web origins); SPRING_PROFILES_ACTIVE (cloud on a host); AI_SERVICE_URL and AI_SERVICE_KEY; RENDER_SERVICE_URL, RENDER_SERVICE_KEY and RENDER_CALLBACK_URL; EMBED_BASE_URL (LMS embed links); APP_STEM_ENABLED and APP_STEM_ARTIFACT_ENABLED (STEM checks); APP_YOUTUBE_ENABLED with YOUTUBE_CLIENT_ID, YOUTUBE_CLIENT_SECRET, YOUTUBE_TOKEN_KEY (32-byte key that encrypts channel tokens), YOUTUBE_REDIRECT_URI and YOUTUBE_RETURN_URL.'),
    ('AI service and render worker variables. ', 'AI_PROVIDER, OPENAI_API_KEY, AI_SERVICE_SHARED_KEY, WHISPER_MODEL; RENDER_SERVICE_KEY, API_CALLBACK_URL, TTS_PROVIDER and the key of that provider, ALIGNMENT_URL and ALIGNMENT_KEY, and the MinIO settings. Secret values are kept only in the environment of each process.'),
    ('Demo data. ', 'The hosted system has two demo workspaces: Team Demo (Natural Sciences, STEM mode STRICT, lower-secondary policy) and Test1 (STEM off). The STEM demo pack loads the catalogue; the smoke scripts in deploy/stem-demo and the collaboration smoke create and clean up their own rows. Passwords of the demo accounts are handed to the committee on the demo day and are not written in documents.'),
])
D.caption_before(t, 'Table 3. Demo accounts per actor')
D.set_widths(t, [2.6, 4.6, 3.6, 5.1])
D.fill_table(t, [
    ['Admin', 'admin1@stemotion.vn', 'Given on the demo day', 'Accounts, workspaces, templates, STEM policies, AI budgets, monitoring'],
    ['Writer', 'writer1@stemotion.vn', 'Given on the demo day', 'WF-02: write the script and the STEM brief in Team Demo'],
    ['Writer and Leader', 'Team member account of Trần Nguyễn Hoàng Lê', 'Given on the demo day', 'Leader of Team Demo: roles, proposals, join requests'],
    ['Reviewer', 'Team member account of Phan Thế Trung', 'Given on the demo day', 'WF-02 and WF-04 decisions with the rubric'],
    ['Producer', 'producer_577694@stemotion.vn', 'Given on the demo day', 'WF-03 and WF-04: render and publish in Team Demo'],
])

# 3 workflows -------------------------------------------------------------------------
h31 = D.heading('3.1 WF-01 <Workflow name>')
h32 = D.heading('3.2 WF-02 <Workflow name>')
h31.runs[0].text = '3.1 WF-01 Set up a workspace team'
for r in h31.runs[1:]:
    r.text = ''
h32.runs[0].text = '3.2 WF-02 Write and approve a STEM script'
for r in h32.runs[1:]:
    r.text = ''
intro = D.para_after(D.heading('3. User Documentation by Workflow'), 'STEMotion turns a STEM lesson idea into a short narrated Vietnamese video. A workspace (subject team) has at least a Writer, a Reviewer and a Producer; the Admin creates accounts and workspaces, and a Leader inside the workspace manages roles. Each workflow below says who uses it, when, the steps, the expected result and the common errors. The screen names are those of the web application (in Vietnamese).')

WF = {
    'WF-01': ('Who and when. ', 'The Admin, when a subject team starts using STEMotion; each new member once, at the first sign-in.', [
        ('Sign in with the Admin account; the Admin portal opens on "Người Dùng & Phân Quyền".', 'image2.png', 'Sign-in screen (UI-01)'),
        ('Create each account with full name, username, temporary password and system role, and give the member the temporary password.', 'image3.png', 'Admin portal: accounts and workspaces (UI-13)'),
        ('In the workspace form enter the name and subject, choose the Leader and add members until WRITER, REVIEWER and PRODUCER are covered; the form shows "Đội ngũ hợp lệ" when the team is valid. Press "Tạo không gian làm việc".', 'image4.png', 'Creating a workspace with a valid team (UI-14)'),
        ('Each new member signs in with the temporary password and changes it in "Đổi Mật Khẩu Lần Đầu" before anything else.', 'image5.png', 'First sign-in: changing the temporary password (UI-02)'),
        ('The Leader opens "Thành viên" to change member roles; adding or removing members stays with the Admin.', None, None)],
        'A workspace whose active members cover the three roles; every member has changed the temporary password.',
        'The form names the missing role and the button stays disabled: add a member with that role. "Tài khoản không nằm trong hệ thống": the Gmail address is not on the whitelist; the Admin adds it. "Password change is required": change the temporary password first.'),
    'WF-02': ('Who and when. ', 'The Writer, for every new clip; the Reviewer, when the script reaches the review queue.', [
        ('The Writer signs in and sees the project board of the workspace.', 'image6.png', 'Writer dashboard (UI-04)'),
        ('Press "Tạo Kịch Bản Mới", enter the topic, subject and level; tick "Nhờ AI gợi ý bản nháp kịch bản" for an AI draft and press "Xem bản nháp AI".', 'image7.png', 'New project with an AI draft request (UI-05)'),
        ('Read the AI draft; nothing is saved until "Dùng bản nháp này". Then edit scenes, narration and properties; the draft saves itself.', 'image9.png', 'Writer studio (UI-06)'),
        ('Open "Hồ Sơ STEM" and complete the brief: context, objectives, tasks, the 6 lesson steps and the S-T-E-M evidence; press "Kiểm tra quy tắc", then "Lưu hồ sơ".', 'image10.png', 'STEM brief of the script version (UI-06)'),
        ('Press "Gửi Kịch Bản Cho Reviewer"; the version becomes read-only.', None, None),
        ('The Reviewer opens the script, pins comments to scenes, scores the STEM rubric and presses "Duyệt Kịch Bản ➔ Chuyển Producer", or requests changes with a reason.', 'image13.png', 'STEM rubric drawer (UI-08)')],
        'The script version is approved and the composition is ready for the Producer; a change request gives the Writer a new draft with the reason.',
        '"phiên bản mới hơn" (STALE_REVISION): another tab saved first; reload, local edits are kept. STEM_VALIDATION_FAILED in STRICT mode: fix the listed fields of the brief. STEM_RUBRIC_REQUIRED: score every rubric criterion. An Admin can approve only when also a Reviewer of the project.'),
    'WF-03': ('Who and when. ', 'The Producer, after the script is approved.', [
        ('Open the approved project; the first composition revision is built from the approved scenes. Change the theme, scene properties and media and preview them.', 'image14.png', 'Producer studio (UI-10)'),
        ('Press "Tự Khớp Giọng Đọc" to synthesise the narration and fit each scene to the measured speech.', None, None),
        ('Press "Kết xuất bản dựng" and choose the resolution; follow "Lịch sử Render". A failed job is retried automatically and can be retried or cancelled.', 'image15.png', 'Render history with status and attempts (UI-10)')],
        'A rendered MP4 of the composition; the clip waits for video review.',
        '"A render is already running": wait for the current job. A failed render: check that the render worker is up (section 4) and retry. TTS quota error (429): change the voice or provider in "AI & ngân sách" or retry later.'),
    'WF-04': ('Who and when. ', 'The Reviewer, when a clip waits for review; the Producer, after the video is approved.', [
        ('The Reviewer plays the clip, reads the QA report and pins notes with "Ghim Vào Clip"; then approves the video, or sends it back with a reason.', 'image16.png', 'Video review with a timestamped note (UI-08)'),
        ('Once per workspace, the Producer or the Admin connects the YouTube channel from the workspace menu, "Kênh YouTube…", "Kết nối kênh YouTube".', 'image19.png', 'YouTube channel panel after connecting'),
        ('Press "Xuất bản (đã duyệt)", choose the targets and, for YouTube, the title, description and privacy (private by default); press "Xuất bản vào thư viện & lấy mã nhúng LMS".', 'image20.png', 'Publish dialog with the YouTube form (UI-11)'),
        ('The LMS embed code appears and the YouTube status moves to posted with a link; everyone finds the clip in "Thư Viện Media" with level, grade and outcome filters.', 'image22.png', 'Media library (UI-12)')],
        'The clip is published in the library with an LMS embed code and a learning card, and on YouTube as a private video.',
        '"Resolve the open review notes": resolve them before approval. "Workspace chưa kết nối kênh YouTube": connect the channel. LEGACY_ACK_REQUIRED: a clip made before its STEM brief needs the acknowledgement tick. Publishing refused with failed QA checks: fix the clip and render again. Never press "Ngắt kết nối" on a shared channel: it revokes the channel for every workspace.'),
}
order = [('WF-01', h31), ('WF-02', h32)]
prev_heading = h32
for code, title in [('WF-03', '3.3 WF-03 Produce and render a clip'), ('WF-04', '3.4 WF-04 Review and publish a clip')]:
    newh = copy.deepcopy(h32._element)
    order.append((code, newh, title))
# insert WF-03/WF-04 headings before heading 4 later; write WF-01, WF-02 first
anchor = D.heading('4. Operation & Maintenance')


def write_wf(head_el, code):
    who_b, who, steps_, result, errors = WF[code]
    last = D.para_after(head_el, who, bold_prefix=who_b)
    for i, (text, img, cap) in enumerate(steps_, 1):
        last = D.para_after(last, text, bold_prefix=f'{i}. ')
        if img:
            last = fig(last, img, cap)
    last = D.para_after(last, result, bold_prefix='Expected result. ')
    last = D.para_after(last, errors, bold_prefix='Common errors. ')
    return last


write_wf(h31, 'WF-01')
write_wf(h32, 'WF-02')
from docx.text.paragraph import Paragraph  # noqa: E402
for code, title in [('WF-03', '3.3 WF-03 Produce and render a clip'), ('WF-04', '3.4 WF-04 Review and publish a clip'), ('OTHER', '3.5 Other functions')]:
    el = copy.deepcopy(h32._element)
    anchor._element.addprevious(el)
    p = Paragraph(el, D.d)
    p.runs[0].text = title
    for r in p.runs[1:]:
        r.text = ''
    if code != 'OTHER':
        write_wf(p, code)
    else:
        last = D.para_after(p, 'Collaboration (UC-29 to UC-34): a Writer proposes a project with "Đề xuất dự án"; the Leader approves or rejects it in "Bảng điều phối", which also lists join requests and the progress board; "Thành viên" on a project card shows the project team and contributions; only one person edits a draft or composition at a time (read-only with the editor\'s name, free again at most 90 s after they leave). Administration: "AI & ngân sách" sets providers, models, voices and budgets; "Chính sách STEM" imports and reviews the STEM catalogue.')
        last = fig(last, 'image24.png', 'Leader dashboard: inbox and progress board (UI-20)')

# 4 operation ----------------------------------------------------------------------------
h = D.heading('4. Operation & Maintenance')
D.paras_after(h, [
    ('Monitoring. ', 'Health checks: core API /actuator/health/readiness, render worker /health, AI service /ready (all reached over HTTPS; the last two through Tailscale Funnel). On the team machine docker ps must list stemotion-render, stemotion_be-ai-service-1 and stemotion-minio as healthy; the AI service container is set to restart with Docker. The Admin portal shows the render queue, job success rate and AI cost against the budget; Render.com keeps the core API logs.'),
    ('Backup and restore. ', 'Before every production migration a dump of the database is taken and the migration is rehearsed on a copy (done for V23 to V28). Rendered MP4 files live in MinIO on the team machine and can be re-rendered from their composition revision if lost.'),
    ('Updating versions. ', 'Merge to main, wait for a green CI run, apply any new migration by hand with checks before and after, then redeploy the core API on Render.com (auto deploy is off), let Vercel redeploy the web application, and rebuild the Docker images on the team machine. AI models and TTS voices are changed in "AI & ngân sách" without a release; the Whisper model is a folder under services/ai/models.'),
    ('Before a demo. ', 'Open /actuator/health/readiness about ten minutes before (the free host sleeps), check the three containers, and reconnect the YouTube channel if it was connected more than about 7 days earlier (the Google app is in testing mode).'),
])

# 5 troubleshooting -----------------------------------------------------------------------
h = D.heading('5. Troubleshooting')
t = D.next_table(h)
D.caption_before(t, 'Table 4. Problems met during installation and demos')
D.set_widths(t, [4.4, 5.6, 5.9])
D.fill_table(t, [
    ['AI features and captions stop working; renders have no word-timed captions', 'The AI service container stopped when Docker restarted (28/11/2026) and was not set to restart', 'docker start stemotion_be-ai-service-1; the container now restarts with Docker (unless-stopped)'],
    ['Narration fails with 429', 'The free FPT.AI TTS quota is used up', 'Switch TTS_PROVIDER to Google Cloud TTS or Vbee, or retry later'],
    ['The first request after a pause takes about a minute', 'The free Render.com service sleeps when idle', 'Call /actuator/health/readiness before using the system'],
    ['YouTube upload FAILED with invalid_grant', 'The channel token of an unverified Google app expires after about 7 days', 'Reconnect the channel in the workspace menu; do not press "Ngắt kết nối", which revokes it for every workspace'],
    ['Publishing answers 409 STEM_STALE_TARGET (LEGACY_ACK_REQUIRED)', 'The clip belongs to a workspace without STEM or was made before its STEM brief', 'Tick the acknowledgement in the publish dialog'],
    ['An Admin gets 403 when approving a script or a video', 'An Admin approves only as an active Reviewer member of the project (D-ADM)', 'Sign in as a Reviewer of the project, or add the Admin as a Reviewer'],
    ['Sign-in refused after several attempts', 'At most 10 sign-in attempts per 5 minutes per username', 'Wait five minutes and check the username (sign-in uses the username, not the e-mail address unless they are equal)'],
    ['The STEM brief cannot be created', 'Only a member with an active WRITER seat creates the STEM brief', 'Sign in as a Writer of the workspace'],
    ['The render worker is unreachable from the hosted API', 'Docker or Tailscale is not running on the team machine', 'Start Docker Desktop and Tailscale; check /health over the Funnel address'],
])

D.save(OUT)
print('saved', OUT, n_fig[0], 'figures')
