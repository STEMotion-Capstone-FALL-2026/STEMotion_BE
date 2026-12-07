"""Build Report 2 on the SEP490 template v2. Usage: build_r2.py template.docx gantt.png out.docx"""
import sys
from docbuild import Doc

TPL, GANTT, OUT = sys.argv[1:4]
D = Doc(TPL)
D.cover()
D.drop_guidance()
D.fill_record([
    ['26/09/2026', 'A', 'Nguyễn Việt Hoàng', 'First version of Report 2: scope and estimation, objectives, risks, management approach, deliverables, responsibilities, communications and configuration management.'],
    ['19/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Deployment updated to the hosted staging actually used (Render, Vercel, Supabase, team machine).'],
    ['21/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Database corrected to PostgreSQL 17 on Supabase; Redis optional for the render queue.'],
    ['23/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Packages 9 (STEM integration) and 10 (collaboration) added; 297 man-days in total.'],
    ['28/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Rewritten on the SEP490 template v2 (ISO/IEC 29110): quality objectives, tasks per work package, iterations with a Gantt chart, responsibility matrix, tools, project risks, verification, AI usage policy, version control, deliverables and project records.'],
])

# 1. objectives ---------------------------------------------------------------
h = D.heading('1. Project Objectives')
t = D.next_table(h)
D.para_after(h, 'Project objectives OBJ-01 to OBJ-05 are in Report 1 section 6. The quality objectives below are the targets the team tracks during the project; the thresholds for tests and defects are those agreed in the Review 2 Commitment (09/11/2026).')
D.caption_before(t, 'Table 1. Quality objectives')
D.set_widths(t, [1.6, 6.6, 3.8, 4.4])
D.fill_table(t, [
    ['QO-01', 'Committed functional test cases written and run on the release version', 'At least 82, of which at least 52 automated in CI', 'Test Cases workbook (sheet Commitment); GitHub Actions runs'],
    ['QO-02', 'Test pass rate on the release version', 'At least 90 % overall; 100 % of main-path tests of mandatory features F-01 to F-17', 'Test Cases workbook (sheet Test Runs); CI run of the release tag'],
    ['QO-03', 'Core workflows and demo scenarios running on the hosted system', 'WF-01 to WF-04 end to end; 100 % of main and at least 80 % of exception scenarios', 'Playwright E2E workflow; sheet Demo Scenarios'],
    ['QO-04', 'Open defects at release', 'No open Critical or High defect', 'Defects sheet of the Project Tracking workbook'],
    ['QO-05', 'Non-functional requirements measured with the committed method', 'NFR-01 to NFR-05 each measured and reported pass or fail', 'Report 5 section 5; request metrics log; CI'],
    ['QO-06', 'Report deadlines', 'Every report submitted on or before its date in section 3', 'Schedule workbook (milestones)'],
])

# 2. tasks -------------------------------------------------------------------
h = D.heading('2. Tasks & Estimation')
t = D.next_table(h)
D.para_after(h, 'Tasks come from the work packages WP1 to WP6 of Report 1 section 8. Each task was estimated in person-days by expert judgement with a complexity rating (Simple, Medium, Complex) when the plan was made on 26/09/2026; the detailed list of 58 work items is the WBS sheet of the Project Tracking workbook. Team capacity is four members over fourteen weeks of five working days, 280 person-days. The baseline of 247 person-days used 88 % of capacity; Packages 9 and 10, added after Review 2, raised the total to 297 person-days, 6 % above nominal capacity, and were absorbed because Packages 5 and 6 finished ahead of plan. The estimates contain no reduction for AI-assisted coding.')
D.caption_before(t, 'Table 2. Tasks and estimates per work package')
D.set_widths(t, [3.4, 6.6, 1.9, 2.4, 2.6])
D.fill_table(t, [
    ['WP1 Accounts and workspace team', 'Sign-in with JWT and Google, role checks on every endpoint, user and role management, template management, render and AI monitoring (WBS 1.4, 1.5, 6.1 to 6.3)', '24 days', 'Person-days, expert judgement', 'Phan Phước Long Trì'],
    ['WP2 Script authoring and review', 'Clip project, scene editor with versions, workflow state machine, pipeline board, script review, feedback, version comparison (WBS 2.1 to 2.7)', '41 days', 'Person-days, expert judgement', 'Nguyễn Việt Hoàng'],
    ['WP2 AI assistance', 'AI service skeleton and contract, scene segmentation, concept and readability analysis, suggestions in the editor, AI request accounting (WBS 3.1 to 3.4, 3.6)', '31 days', 'Person-days, expert judgement', 'Nguyễn Việt Hoàng'],
    ['WP2 Project collaboration (extension)', 'Proposals, join requests and project roles, edit lease, contributions, Leader dashboard, AI and TTS budgets, production migration (Package 10)', '20 days', 'Person-days, expert judgement', 'Nguyễn Việt Hoàng'],
    ['WP3 Production and rendering', 'Vietnamese TTS and captions, Remotion template library, script-to-composition mapping, scene editor with Player preview, render queue and worker (WBS 3.5, 4.1 to 4.5)', '49 days', 'Person-days, expert judgement', 'Trần Nguyễn Hoàng Lê'],
    ['WP4 Clip review, QA and publishing', 'Timestamped clip review, automated pre-publish QA, YouTube publishing, media library (WBS 5.1 to 5.4)', '27 days', 'Person-days, expert judgement', 'Phan Thế Trung'],
    ['WP5 STEM framework', 'STEM catalogue for three levels, production schema, STRICT mode and rubric, STEM brief panel and learning card, STEM acceptance tests (Package 9)', '30 days', 'Person-days, expert judgement', 'Trần Nguyễn Hoàng Lê'],
    ['WP6 Deployment, testing and documentation', 'Repository, CI, Docker and schema (17); integration and testing (18); deployment, documents and presentation (19); planning, tracking and reports (21)', '75 days', 'Person-days, expert judgement', 'Nguyễn Việt Hoàng'],
    ['Total', '', '297 days', 'Capacity 280 person-days', ''],
])

# 3. schedule ----------------------------------------------------------------
h = D.heading('3. Schedule & Iterations')
t = D.next_table(h)
D.para_after(h, 'Week 1 starts on 14/09/2026. Each iteration ends with a demonstration to the supervisor of the goal in the table; report deadlines and the two reviews are the gates. The planned and actual status of every work item is kept in the schedule workbook (Report2_Project Schedule_FA26SE054.xlsx).')
D.caption_before(t, 'Table 3. Iterations')
D.set_widths(t, [1.6, 2.5, 4.5, 4.5, 3.3])
D.fill_table(t, [
    ['It1', '14/09 – 25/09', 'Sign-in and role checks run (foundation of WF-01)', 'Repository, CI, Docker, schema, JWT and Google sign-in, role checks', 'R1 25/09; Review 1 26/09'],
    ['It2', '28/09 – 09/10', 'A Writer writes a script, submits it and a Reviewer approves it (core of WF-02)', 'Scene editor with versions, state machine, review and comments', 'R2 02/10'],
    ['It3', '12/10 – 30/10', 'AI assistance and Vietnamese narration work in the editor', 'AI service, segmentation and analysis, TTS and captions', 'R3 16/10; R4 30/10'],
    ['It4', '02/11 – 13/11', 'WF-03 runs end to end: a composition is rendered to MP4', 'Template library, composition editor, render worker; STEM catalogue starts', 'Review 2 03/11'],
    ['It5', '16/11 – 27/11', 'WF-04 publishes a clip; STEM checks and collaboration run on the hosted system', 'Clip review, QA, library and YouTube; Packages 9 and 10', 'Package to supervisor 19/11; hosted smoke tests 28/11'],
    ['It6', '30/11 – 11/12', 'WF-01 to WF-04 pass on the hosted system with the demo data', 'Integration, test workbooks, NFR measurements, fixes', 'R5 11/12'],
    ['It7', '14/12 – 18/12', 'Release tag, user guide, final report and defense rehearsal', 'Deployment, R6, R7, slides', 'R6, R7 and slides 18/12'],
])
gp, gcap = D.figure_after(t._tbl, GANTT, 23.5, 'Figure 1. Gantt chart: seven iterations with their demo goals, the two packages added after Review 2, and the report deadlines and reviews. Source: 1_SEP490/diagrams/gantt.svg, generated by tools/gantt_svg.py from the schedule workbook.')
D.end_section_at(D.para_after(t._tbl, 'Figure 1 on the next page shows the same plan as a Gantt chart.'), False)
D.end_section_at(gcap, True)

# 4. responsibilities ----------------------------------------------------------
h = D.heading('4. Team & Responsibilities')
t = D.next_table(h)
D.para_after(h, 'D: does the work and is accountable for it (one per row). R: reviews it before it is accepted; the reviewer is never the person who did the work. S: supports. I: informed. The supervisor reviews every report before submission.')
D.caption_before(t, 'Table 4. Responsibility matrix')
D.set_header(t, ['Work item', 'Nguyễn Việt Hoàng', 'Trần Nguyễn Hoàng Lê', 'Phan Phước Long Trì', 'Phan Thế Trung', 'Supervisor'])
D.set_widths(t, [5.6, 2.1, 2.1, 2.1, 2.1, 2.0])
D.fill_table(t, [
    ['Report 1 Project Introduction', 'D', 'S', 'S', 'R', 'R'],
    ['Report 2 Project Management Plan', 'D', 'R', 'S', 'S', 'R'],
    ['Report 3 Software Requirement Specification', 'D', 'S', 'S', 'R', 'R'],
    ['Report 4 Software Design Document', 'D', 'S', 'S', 'R', 'R'],
    ['Report 5 Test Documentation and workbooks', 'R', 'S', 'S', 'D', 'R'],
    ['Report 6 Software User Guides', 'R', 'S', 'D', 'S', 'R'],
    ['Report 7 Final Report and slides', 'D', 'S', 'S', 'R', 'R'],
    ['WF-01 Set up a workspace team (F-01, F-02, F-13)', 'R', 'I', 'D', 'S', 'I'],
    ['WF-02 Write and approve a STEM script (F-03 to F-05)', 'D', 'S', 'R', 'S', 'I'],
    ['WF-03 Produce and render a clip (F-06 to F-08)', 'R', 'D', 'S', 'S', 'I'],
    ['WF-04 Review and publish a clip (F-09 to F-12)', 'S', 'R', 'S', 'D', 'I'],
    ['STEM framework (F-14 to F-17)', 'R', 'D', 'S', 'S', 'I'],
    ['Project collaboration (UC-29 to UC-34)', 'D', 'S', 'R', 'S', 'I'],
    ['Hosting, deployment and YouTube channel', 'R', 'D', 'S', 'S', 'I'],
    ['CI and automated tests', 'R', 'S', 'S', 'D', 'I'],
])

# 5. tools -------------------------------------------------------------------
h = D.heading('5. Resources, Tools & Infrastructure')
t = D.next_table(h)
D.caption_before(t, 'Table 5. Tools and infrastructure used')
D.set_widths(t, [3.0, 4.6, 5.4, 3.4])
D.fill_table(t, [
    ['IDE', 'IntelliJ IDEA; Visual Studio Code', 'Java back end; TypeScript, Python', 'Current versions'],
    ['Repository', 'GitHub organisation STEMotion-Capstone-FALL-2026', 'Source code of STEMotion_BE, STEMotion_FE, STEMotion_RENDER', 'Free plan'],
    ['CI', 'GitHub Actions', 'Build and tests on every push and pull request to main; Playwright workflow tests', 'Free plan'],
    ['Hosting', 'Vercel; Render.com; Supabase', 'Web application; core API; PostgreSQL 17 and storage', 'Free tiers'],
    ['Team machine', 'Docker Desktop and Tailscale Funnel on a team laptop', 'AI service and render worker reached by the hosted API', 'Docker Desktop, Tailscale free'],
    ['External APIs', 'OpenAI API; FPT.AI, Google Cloud TTS, Vbee; YouTube Data API; Google OAuth', 'AI assistance in the product; narration; publishing; sign-in', 'Pay-as-you-go and free quotas'],
    ['AI assistant', 'Claude Code (Anthropic)', 'Code changes, tests, report drafting and consistency checks, diagram generation', 'Team leader account'],
    ['AI assistant', 'Google Antigravity (agent mode)', 'Implementing tasks from written prompts with hard rules and a self-check', 'Team leader account'],
    ['Tracking', 'Excel workbooks (WBS, Issues, Defects, Q&A, weekly reports, schedule)', 'Progress, issues, defects, questions to the supervisor', 'Microsoft 365'],
    ['Communication', 'Discord; Messenger; Google Meet', 'Team meetings and supervisor meetings', 'Free'],
])

# 6. risks -------------------------------------------------------------------
h = D.heading('6. Risks')
t = D.next_table(h)
D.caption_before(t, 'Table 6. Project risks')
D.set_widths(t, [1.5, 3.6, 2.1, 2.0, 4.3, 2.8])
D.fill_table(t, [
    ['R-01', 'The free FPT.AI TTS quota answers 429, so narration cannot be produced', 'High (occurred W4)', 'High', 'Provider adapters for Google Cloud TTS and Vbee chosen by configuration; scene durations set from measured audio', '429 responses in the render log'],
    ['R-02', 'The AI service and render worker run on one team machine; when it restarts, renders and AI features stop', 'Medium (occurred 28/11)', 'High', 'Containers restart with Docker; health of both services checked over Tailscale before every demo; backup demo video', 'Render jobs stay QUEUED; health endpoint not 200'],
    ['R-03', 'Production migrations run by hand because Flyway is off on production; the schema can drift from the code', 'Medium', 'High', 'Rehearsal on a production dump; guarded SQL with checks before and after (V23 to V28)', 'New endpoints answer 500; checks before the migration fail'],
    ['R-04', 'The YouTube OAuth app is not verified: uploads stay private and the channel token expires after about 7 days', 'High', 'Medium', 'Private uploads declared as a limitation; channel reconnected within 7 days of the defense', 'Upload status FAILED with invalid_grant'],
    ['R-05 (AI)', 'AI suggestions in the product contain wrong STEM content or terms', 'Medium', 'High', 'Suggestions are advisory, grounded in the STEM brief and its sources, accepted one by one; the Reviewer approves with a rubric', 'Reviewer requests changes on accepted AI scenes'],
    ['R-06 (AI)', 'An AI coding agent commits changes that break rules, leak a secret or push unreviewed code', 'Medium', 'High', 'Local git hooks block forbidden changes; pushes are disabled for agents; every agent task ends with a self-check report reviewed against the diff before merge', 'Self-check not ALL PASS; hook or push-guard warnings'],
    ['R-07', 'Scope added after Review 2 (STEM framework, collaboration) squeezes testing and documents', 'High', 'Medium', 'Re-estimated as Packages 9 and 10; STEM released behind feature flags; testing and reports kept in It6 and It7', 'A milestone slips by more than three working days'],
    ['R-08', 'Free hosting sleeps when idle and wakes slowly during a demo', 'High', 'Medium', 'Readiness endpoint opened ten minutes before a demo; demo script starts with a warm-up call', 'Readiness call takes more than 60 seconds'],
])

# 7. V&V ---------------------------------------------------------------------
h = D.heading('7. Verification & Validation')
D.paras_after(h, [
    ('Definition of Done. ', 'A task is done when its change is on main, the CI workflow of the repository is green, every acceptance criterion and business rule it touches has a passing test, and the result has been shown in the iteration demo.'),
    ('Review and merge. ', 'Larger changes go through a pull request into main (STEMotion_BE #1 to #12, STEMotion_FE #1 to #5, STEMotion_RENDER #1 and #2); a pull request is merged after its CI run is green and its diff has been read by the team leader or the workflow owner. GitHub approvals are not used. Changes made by AI coding agents are reviewed through their self-check report and the diff before they are merged, and agents cannot push. Branch protection is not enabled on GitHub, so these rules are kept by the team and by local git hooks rather than by the platform.'),
    ('CI gates. ', 'STEMotion_BE: AI service contract tests, back-end compile and unit tests, authentication schema check on PostgreSQL, package. STEMotion_FE: build and Vitest tests, and the Playwright workflow tests WF-01 to WF-04. STEMotion_RENDER: render service tests. A change is not merged while its run is red.'),
    ('Supervisor reviews. ', 'Weekly meetings with the supervisor; Review 1 on 26/09/2026; Review 2 with the committee on 03/11/2026 and the Review 2 Commitment; the full document package sent on 19/11/2026. Each report is reviewed by the member marked R in section 4 before submission.'),
    ('Validation. ', 'Hosted smoke tests on the Team Demo workspace (STEM 15/15 and collaboration 43/43 on 28/11/2026) and the demo scenarios DS-01 to DS-04 on the hosted system.'),
])

# 8. AI usage ----------------------------------------------------------------
h = D.heading('8. AI Usage & Verification Policy')
t = D.next_table(h)
D.caption_before(t, 'Table 7. AI usage and verification')
D.set_widths(t, [3.0, 2.9, 4.0, 2.6, 3.9])
D.fill_table(t, [
    ['Requirements writing', 'Claude Code', 'Rewording and restructuring requirement text; checking that IDs match across reports', 'Report owner (section 4)', 'Every statement checked against the code, the register or the Commitment; reviewer marked R signs off'],
    ['Code generation', 'Claude Code; Google Antigravity', 'Implementing features and fixes from written prompts', 'Nguyễn Việt Hoàng and the feature owner', 'Diff review in the pull request; CI green; agent self-check report at the reviewed commit'],
    ['Test generation', 'Claude Code; Google Antigravity', 'Drafting unit, API and Playwright tests', 'Feature owner', 'Each test must assert an acceptance criterion or business rule; tests are run in CI'],
    ['Diagrams / documents', 'Claude Code', 'Diagram scripts generated from the code (context diagram, Gantt chart), report drafts', 'Report owner', 'Element names compared with the code and the schedule workbook; sources kept in 1_SEP490/diagrams'],
    ['AI in the product', 'OpenAI models through the AI service', 'Scene drafts and suggestions for Writers', 'Writer and Reviewer', 'Suggestions are accepted one by one; the Reviewer approves every script (LI-05)'],
])
D.para_after(t._tbl, 'AI is not used for: approval decisions in the product; the text of curriculum outcomes and STEM sources (quoted from the Ministry documents and checked by deploy/stem-demo/verify-quotes.py); test results and measurements (taken from CI runs and logs); credentials and passwords.')

# 9. version control -----------------------------------------------------------
h = D.heading('9. Version Control Strategy')
D.paras_after(h, [
    ('Repositories. ', 'STEMotion_BE (core API, AI service in services/ai, deployment files in deploy/ and docs/), STEMotion_FE (web application and Remotion templates in src/remotion), STEMotion_RENDER (render worker); organisation STEMotion-Capstone-FALL-2026.'),
    ('Branches. ', 'main holds the deployable state. Work branches are named by type and topic, for example feat/collab-v28-20261122, fix/admin-video-url-20261128, data/stem-rf09-math-sources and test/e2e-youtube-fake; deploy/render-staging feeds the hosted API.'),
    ('Commits. ', 'Conventional Commits (feat, fix, docs, test, chore) with a scope, for example "fix(stem-demo): smoke test sends the real STEM settings revision". Commits made with Claude Code carry a Co-Authored-By trailer.'),
    ('Protection of main. ', 'GitHub branch protection is not enabled (the private RENDER repository is on the free plan); main is protected by pull-request review and by local git hooks that block forbidden changes. AI agents cannot push: the push URL of each repository is disabled for them and only the owner pushes.'),
    ('Tags. ', 'review-2 marks the version shown at Review 2 in all three repositories; backup-before-restore-20260920 marks the state before a restore. The release shown at the defense will be tagged in all three repositories.'),
    ('Documents and diagrams. ', 'Reports, workbooks and slides are kept in the team document folder (1_SEP490); diagram sources and the scripts that generate them are in 1_SEP490/diagrams and 1_SEP490/tools; earlier versions are kept in dated backup folders.'),
])

# 10. deliverables -------------------------------------------------------------
h = D.heading('10. Deliverables & Delivery Instructions')
t = D.next_table(h)
D.caption_before(t, 'Table 8. Deliverables and delivery')
D.set_widths(t, [5.4, 3.2, 3.6, 4.2])
D.fill_table(t, [
    ['Report 1 to Report 4', '25/09, 02/10, 16/10, 30/10/2026; final versions 18/12/2026', 'Word (.docx)', 'Document folder shared with the supervisor; course submission'],
    ['Report 5 with the Test Cases and Unit Test workbooks', '11/12/2026', 'Word and Excel', 'Document folder; course submission'],
    ['Report 6 and Report 7', '18/12/2026', 'Word (.docx)', 'Document folder; course submission'],
    ['Release package: web application, core API, render and AI services', '18/12/2026', 'Deployed system; tagged source code', 'https://stemotion.vercel.app; GitHub organisation STEMotion-Capstone-FALL-2026'],
    ['Defense slides and backup demo video', '18/12/2026', 'PowerPoint; MP4', 'Document folder'],
])

# 11. records -----------------------------------------------------------------
h = D.heading('11. Project Records')
t = D.next_table(h)
D.caption_before(t, 'Table 9. Project records')
D.set_widths(t, [3.4, 5.8, 7.2])
D.fill_table(t, [
    ['Progress status', 'Weekly report workbook generated from the git history of the three repositories; schedule workbook with planned and actual status', 'Project Weekly Report_FA26SE054.xlsx (W1 to W11); Report2_Project Schedule_FA26SE054.xlsx'],
    ['Meeting records', 'Q&A sheet of the Project Tracking workbook (date, question, answer); Review 2 Commitment', 'Report3_Project Tracking.xlsx, sheet Q&A; Review2_submission'],
    ['Change requests', 'Issues sheet of the Project Tracking workbook; Report 1 section 10 for scope changes', 'Report3_Project Tracking.xlsx, sheet Issues'],
    ['Defect register', 'Defects sheet of the Project Tracking workbook; fix/ pull requests on GitHub', 'Report3_Project Tracking.xlsx, sheet Defects; github.com/STEMotion-Capstone-FALL-2026'],
])

D.save(OUT)
print('saved', OUT)
