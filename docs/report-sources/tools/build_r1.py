"""Build Report 1 on the SEP490 template v2 (ISO/IEC 29110). Usage: build_r1.py template.docx context.png out.docx"""
import copy, sys
import docx
from docx.shared import Cm, Pt
from docx.oxml.ns import qn
from docx.text.paragraph import Paragraph
from docx.table import Table

TPL, IMG, OUT = sys.argv[1:4]
d = docx.Document(TPL)
body = d.element.body

# ---------------------------------------------------------------- helpers
def blocks():
    for ch in list(body.iterchildren()):
        if ch.tag == qn('w:p'):
            yield Paragraph(ch, d)
        elif ch.tag == qn('w:tbl'):
            yield Table(ch, d)

def is_blue(p):
    return any(r.font.color is not None and r.font.color.rgb is not None and str(r.font.color.rgb) == '0000FF' for r in p.runs)

def set_cell(cell, text, bold=False):
    paras = cell.paragraphs
    for extra in paras[1:]:
        extra._element.getparent().remove(extra._element)
    p = paras[0]
    for r in list(p.runs):
        r._element.getparent().remove(r._element)
    run = p.add_run(text)
    run.bold = bold

def fill_table(tbl, rows, start=1):
    """rows: list of lists. Grows or trims the table after the header."""
    need = start + len(rows)
    while len(tbl.rows) < need:
        tbl._tbl.append(copy.deepcopy(tbl.rows[-1]._tr))
    while len(tbl.rows) > need:
        tbl._tbl.remove(tbl.rows[-1]._tr)
    for i, vals in enumerate(rows):
        cells = tbl.rows[start + i].cells
        uniq = []
        for c in cells:  # merged cells repeat
            if not uniq or c._tc is not uniq[-1]._tc:
                uniq.append(c)
        for c, v in zip(uniq, vals):
            set_cell(c, v)

def para_after(el, text='', style='Normal', italic=False, bold_prefix=None):
    p = d.add_paragraph(style=style)
    if bold_prefix:
        r = p.add_run(bold_prefix); r.bold = True
    r = p.add_run(text)
    r.italic = italic
    el.addnext(p._element)
    return p

def heading(text):
    for b in blocks():
        if isinstance(b, Paragraph) and b.style.name.startswith('Heading') and b.text.strip() == text:
            return b
    raise KeyError(text)

def next_table(after_par):
    el = after_par._element.getnext()
    while el is not None and el.tag != qn('w:tbl'):
        el = el.getnext()
    return Table(el, d)

def caption_before(tbl, text):
    p = d.add_paragraph(style='Normal')
    r = p.add_run(text); r.italic = True; r.font.size = Pt(10)
    p.paragraph_format.keep_with_next = True
    tbl._tbl.addprevious(p._element)
    return p


def set_widths(tbl, cms):
    from docx.oxml import OxmlElement
    tot = sum(cms); cms = [c * 15.9 / tot for c in cms]
    grid = tbl._tbl.tblGrid
    for gc, w in zip(grid.findall(qn('w:gridCol')), cms):
        gc.set(qn('w:w'), str(int(w * 567)))
    tblPr = tbl._tbl.tblPr
    lay = tblPr.find(qn('w:tblLayout'))
    if lay is None:
        lay = OxmlElement('w:tblLayout'); tblPr.append(lay)
    lay.set(qn('w:type'), 'fixed')
    for row in tbl.rows:
        for c, w in zip(row.cells, cms):
            c.width = Cm(w)

# ---------------------------------------------------------------- cover
for b in blocks():
    if isinstance(b, Paragraph) and '<Campus>' in b.text:
        for r in b.runs[1:]:
            r._element.getparent().remove(r._element)
        b.runs[0].text = '– Ho Chi Minh City, November 2026 –'
        break

# ---------------------------------------------------------------- drop guidance and samples
for b in blocks():
    if isinstance(b, Paragraph) and (is_blue(b) or b.text.strip().startswith('<<Sample')):
        b._element.getparent().remove(b._element)

# ---------------------------------------------------------------- record of changes
roc = next_table(heading('I. Record of Changes'))
set_widths(roc,[2.4,1.3,2.8,9.4])
roc_rows = [
    ['25/09/2026', 'A', 'Nguyễn Việt Hoàng', 'First version of Report 1: overview, product background, existing systems, business opportunity, product vision, scope and limitations.'],
    ['26/09/2026', 'M', 'Nguyễn Việt Hoàng', 'Project team completed; major features aligned with the use case diagram and the conceptual ERD.'],
    ['02/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Aligned with the registration form: Google sign-in for Admin-provisioned accounts, YouTube publishing, internal library publishing.'],
    ['09/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Aligned with Review 2: STEM scope made explicit (register version 2, topic unchanged), STEM features FE-18 to FE-21.'],
    ['19/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Viewers and needs per school level added.'],
    ['28/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Rewritten on the SEP490 template v2 (ISO/IEC 29110): problems PB-01 to PB-04 with a context diagram, solution mapping, functional scope with WF-01 to WF-04, quality summary, objectives OBJ-01 to OBJ-05, deliverables, work packages WP1 to WP6, applied theory and changes from the approved register.'],
]
for i, vals in enumerate(roc_rows):
    cells = roc.rows[1 + i].cells
    for c, v in zip(cells, vals):
        set_cell(c, v)

# ---------------------------------------------------------------- 1. project information
h = heading('1. Project Information')
t = next_table(h)
caption_before(t, 'Table 1. Project information')
set_widths(t,[5,11])
info = [
    ['Project name (English)', 'STEMotion - AI-Assisted STEM Video Production Platform Using Remotion'],
    ['Project name (Vietnamese)', 'STEMotion - Nền Tảng Sản Xuất Clip STEM Có Hỗ Trợ AI Trên Nền Remotion'],
    ['Project code', 'FA26SE054'],
    ['Group name / Class / Semester', 'FA26SE054 / SEP490 / Fall 2026'],
    ['Software type (web, mobile, desktop, AI-enabled)', 'AI-enabled web application: React web app, Spring Boot API, Node.js Remotion render service, Python FastAPI AI service'],
    ['Repository link', 'https://github.com/STEMotion-Capstone-FALL-2026 (repositories STEMotion_BE, STEMotion_FE, STEMotion_RENDER)'],
    ['Running system link', 'https://stemotion.vercel.app (web application); https://stemotion-be.onrender.com/api/v1 (API)'],
    ['Document folder link', 'https://drive.google.com/drive/folders/1AZggCHffL5GTsZhxTLxH5eSNN3iuyvSO'],
]
for i, (k, v) in enumerate(info):
    set_cell(t.rows[1 + i].cells[1], v)

# ---------------------------------------------------------------- 2. project team
h = heading('2. Project Team')
t = next_table(h)
caption_before(t, 'Table 2. Project team')
set_widths(t,[3.2,2.0,2.6,4.0,4.7])
fill_table(t, [
    ['Lại Đức Hùng', '–', 'Supervisor', 'hungld@fpt.edu.vn', 'Supervision and approval of scope changes'],
    ['Nguyễn Việt Hoàng', 'SE182984', 'Leader, back-end', 'hoangnvse182984@fpt.edu.vn', 'WF-02 script authoring and review; core API rules, database, concurrency and authorization'],
    ['Trần Nguyễn Hoàng Lê', 'SE181662', 'Back-end (AI and render), DevOps', 'letnhse181662@fpt.edu.vn', 'WF-03 production and rendering; AI service, TTS, STEM framework; hosting'],
    ['Phan Phước Long Trì', 'SE184536', 'Front-end', 'tripplse184536@fpt.edu.vn', 'WF-01 accounts and workspace team; Writer and Producer studios, Admin portal'],
    ['Phan Thế Trung', 'SE184722', 'Front-end, tester', 'trungptse184722@fpt.edu.vn', 'WF-04 clip review, QA and publishing; media library; test plan and end-to-end tests'],
])

# ---------------------------------------------------------------- 3. context and problems
h = heading('3. Context & Problem Statement')
t = next_table(h)
p1 = para_after(h._element, 'Vietnamese schools, EdTech companies and educational channels publish short STEM explainer clips: one concept per clip, such as a formula derivation, a labelled diagram, a data chart or an algorithm walk-through. STEM teaching in general schools follows the 2018 general education programme and the Ministry of Education and Training guidance for each level: Official Letter 909/BGDĐT-GDTH for primary school and Official Letter 3089/BGDĐT-GDTrH for lower and upper secondary school.')
p2 = para_after(p1._element, 'Today a clip passes through four people working by hand: a scriptwriter, a motion or video editor, a voice actor and an editor who checks the result. Scripts and cuts are exchanged over chat and email. The most affected users are the small content teams of a school media group or an EdTech company, who must keep a lesson library growing with two to five people. Figure 1 shows the data STEMotion exchanges with its users and with external systems.')
pic = para_after(p2._element, '')
pic.alignment = 1
pic.runs[0].add_picture(IMG, width=Cm(23)) if pic.runs else pic.add_run().add_picture(IMG, width=Cm(23))
cap = para_after(pic._element, 'Figure 1. Context diagram: STEMotion as one black box, the five user roles and the four external systems it exchanges data with. Source: 1_SEP490/diagrams/context.svg, generated by context_svg.py.', italic=True)
cap.alignment = 1
# landscape page for the figure: section 1 ends at p2 (portrait), section 2 ends at the caption (landscape)
final_sect = body.find(qn('w:sectPr'))
def end_section_at(par, landscape):
    sp = copy.deepcopy(final_sect)
    t = sp.find(qn('w:type'))
    if t is None:
        from docx.oxml import OxmlElement
        t = OxmlElement('w:type'); sp.insert(0, t)
    t.set(qn('w:val'), 'nextPage')
    if landscape:
        pg = sp.find(qn('w:pgSz'))
        w_, h_ = pg.get(qn('w:w')), pg.get(qn('w:h'))
        pg.set(qn('w:w'), h_); pg.set(qn('w:h'), w_); pg.set(qn('w:orient'), 'landscape')
        mar = sp.find(qn('w:pgMar'))
        for k in ('top', 'bottom'):
            mar.set(qn('w:' + k), '1134')
    par._element.get_or_add_pPr().append(sp)
end_section_at(p2, False)
end_section_at(cap, True)
caption_before(t, 'Table 3. Problems')
set_widths(t,[1.4,2.6,3.6,4.2,4.7])
fill_table(t, [
    ['PB-01', 'Clip production is slow and manual', 'Each clip is animated by hand in a video editor and narrated by a voice actor; nothing is reused between clips', 'A small team ships only a few clips a month; a small correction means re-editing and re-recording, so the flawed version is often published; visual style drifts between clips', 'Approved register 3.2 a (Context); analysis of Synthesia, Lumen5 and Pictory, Frame.io and Remotion in the first version of this report (25/09/2026): none renders formulas or diagrams from data without a programmer'],
    ['PB-02', 'Review is informal and leaves no record', 'Scripts and cuts are reviewed over chat and email, without version history or an approval step', 'Nobody can show which script version was approved, which comment was resolved, or who approved the clip', 'Approved register 3.2 a; Frame.io offers timestamped review but has no scripting or production stage'],
    ['PB-03', 'Nothing checks a clip before it is published', 'There is no checklist or tool for clip duration, caption sync, on-screen text overflow or contrast', 'Unsynchronised captions or unreadable text reach the audience and are fixed only after viewers notice', 'Approved register 3.2 a and d; none of the four tools above checks a clip before publishing'],
    ['PB-04', 'STEM content cannot be checked against the curriculum', 'Clips are not linked to a grade, curriculum outcomes or the Ministry STEM guidance of a level', 'A reviewer cannot tell whether a clip is STEM content for a given grade and usage context', 'Review 2 committee feedback (03/11/2026) asking for STEM entities per level and a STEM opening and closing; Official Letters 909/BGDĐT-GDTH and 3089/BGDĐT-GDTrH'],
])

# ---------------------------------------------------------------- 4. proposed solution
h = heading('4. Proposed Solution')
t = next_table(h)
para_after(h._element, 'STEMotion is a web platform that carries a clip through one role-based lifecycle. A Writer drafts the script scene by scene, with an optional AI assistant; a Reviewer approves it; a Producer turns it into a Remotion composition, renders it and submits the clip; the Reviewer approves the clip; and the Producer publishes it to the internal library and YouTube. Scenes are rendered from data with reusable templates, every review decision is recorded on a version, an automated check runs before publishing, and every clip carries a STEM brief tied to the curriculum of its level. Unlike the current practice, no clip is edited by hand in a video editor and no clip is published without a named reviewer.')
caption_before(t, 'Table 4. Problems mapped to the solution')
set_widths(t,[2.1,8.9,5.2])
fill_table(t, [
    ['PB-01', 'Remotion template library of 13 scene types that renders scenes from data; a composition generated from the approved script; Vietnamese TTS narration with scene durations set from the measured speech; queued rendering to a 1080p MP4', 'A correction becomes a re-render instead of a manual re-edit; all clips share one visual style'],
    ['PB-02', 'Script versions with autosave and stale-save detection; comments pinned to scenes; approvals and change requests recorded with the reviewer; timestamped notes on the clip; status history per project', 'Every published clip has an approved script version and an approved video with a named reviewer'],
    ['PB-03', 'Automated pre-publish QA of scene structure, clip and scene duration, narration pacing, caption sync, on-screen text overflow, contrast and render freshness; publishing is refused until the approved video passes QA', 'No clip is published without a passing QA report'],
    ['PB-04', 'STEM catalogue per level (source documents, curriculum outcomes, policies, rubrics); STEM brief with S-T-E-M evidence per scene; rule checks and a reviewer rubric; a learning card frozen with each publication', 'Every clip of a STRICT workspace states its grade, outcomes and usage context and has passed the STEM checks'],
])

# ---------------------------------------------------------------- 5.1 functional scope
h = heading('5.1 Functional Scope')
t = next_table(h)
caption_before(t, 'Table 5. Functional scope')
set_widths(t,[7.4,2.8,3.6,2.4])
fill_table(t, [
    ['Accounts and workspace team: Admin-provisioned accounts, username or whitelisted Google sign-in, workspaces with Writer, Reviewer and Producer roles', 'Admin, Leader, all users', 'WF-01 Set up a workspace team', 'MVP'],
    ['Script authoring and review: scene editor with versions, AI assistance, STEM brief and checks, review and approval', 'Writer, Reviewer', 'WF-02 Write and approve a STEM script', 'MVP'],
    ['Production and rendering: composition editor with live preview, TTS narration, render queue with progress and retry', 'Producer', 'WF-03 Produce and render a clip', 'MVP'],
    ['Clip review and publishing: timestamped notes, pre-publish QA, internal library with LMS embed code, YouTube', 'Reviewer, Producer, all members', 'WF-04 Review and publish a clip', 'MVP'],
    ['Administration and STEM catalogue: users and whitelist, templates, STEM policies, render and AI cost monitoring, AI budgets', 'Admin', 'Supports WF-01 to WF-04', 'MVP'],
    ['Project collaboration: project proposals, project team roles, edit lease, contribution log, Leader dashboard (UC-29 to UC-34)', 'Writer, Leader', '–', 'Extension (section 10)'],
])
para_after(t._tbl, 'The four core workflows are demonstrated in order, because the result of each one is the input of the next: WF-01 builds the team, WF-02 produces an approved script, WF-03 renders it, and WF-04 publishes the clip. Use cases and functional requirements are detailed in Report 3.')

# ---------------------------------------------------------------- 5.2 quality summary
h = heading('5.2 Quality Requirements Summary')
q = [
    ('Performance. ', 'Writers wait for AI analysis while they edit and Producers wait for renders, so AI responses, render time of a 60 to 90 second clip and dashboard loading must stay short.'),
    ('Reliability. ', 'Several roles edit the same project; a stale save must be refused, never silently overwrite another person\'s work, and a failed render must be retried.'),
    ('Security. ', 'Accounts are created only by an Admin and every endpoint checks the role and the workspace, because unpublished scripts and clips belong to one team.'),
    ('Compatibility. ', 'Teachers open the platform in current desktop browsers and the output must play anywhere, so the clip is exported as MP4 (H.264, 1080p, 30 fps).'),
]
last = h._element
for k, v in q:
    last = para_after(last, v, bold_prefix=k)._element
para_after(last, 'Metrics and thresholds (NFR-01 to NFR-05) are in Report 3 section 7.')

# ---------------------------------------------------------------- 5.3 limitations
h = heading('5.3 Limitations & Exclusions')
lims = [
    ('LI-01 Vietnamese only. ', 'Narration and captions are produced in Vietnamese; the target users are Vietnamese schools and teams.'),
    ('LI-02 YouTube is the only external channel. ', 'TikTok and Facebook publishing are excluded; the register names YouTube, and each platform needs its own API approval.'),
    ('LI-03 Motion graphics from templates only. ', 'Live-action footage, green-screen compositing, character rigging and 3D animation are out of scope; they cannot be generated from data.'),
    ('LI-04 Desktop web only. ', 'There is no native mobile or desktop application; writing and reviewing scripts is desk work.'),
    ('LI-05 AI is advisory. ', 'The system never approves a script, passes a check or publishes a clip on its own; a human Reviewer approves every script and clip.'),
    ('LI-06 Render-time target for 60 to 90 second clips. ', 'Longer clips render but are not covered by the render-time requirement.'),
    ('LI-07 New templates are a development task. ', 'Writers and Producers use the existing template library; authoring a new Remotion template needs code.'),
    ('LI-08 No LMS or student features. ', 'There is no integration with Moodle or Google Classroom beyond an embed code, and no student accounts; quizzes are a scene type, not graded activities.'),
    ('LI-09 No billing. ', 'The platform is built for an internal content team and has no subscription or payment module.'),
    ('LI-10 No stock-media catalogue. ', 'Teams upload their own images and data; the platform does not verify the copyright of uploaded material.'),
]
last = h._element
for k, v in lims:
    last = para_after(last, v, bold_prefix=k)._element

# ---------------------------------------------------------------- 6. objectives
h = heading('6. Project Objectives')
t = next_table(h)
caption_before(t, 'Table 6. Project objectives')
set_widths(t,[1.7,2.6,2.1,4.4,2.5,3.3])
fill_table(t, [
    ['OBJ-01', 'Produce a clip without manual video editing', 'PB-01', 'Published clips rendered from a composition, without an external video editor; render time of a 60 to 90 second clip at 1080p', '100 % of published clips; render time ≤ 5 minutes (NFR-02)', 'Render job records on the hosted system; three timed renders of 60 to 90 second clips'],
    ['OBJ-02', 'Make every approval traceable', 'PB-02', 'Published clips without an approved script version and an approved video recorded with the reviewer; silent overwrites under concurrent edits', '0 and 0 (NFR-04)', 'Query of status history and publications on the hosted system; concurrency tests in CI'],
    ['OBJ-03', 'Check every clip before publishing', 'PB-03', 'Publications without a passing pre-publish QA report', '0', 'API test that publishing is refused without a passing report; query of publications on the hosted system'],
    ['OBJ-04', 'Tie every STEM clip to the curriculum', 'PB-04', 'Clips published from a STRICT workspace that have a STEM brief, passed STEM checks and a learning card', '100 %', 'Hosted STEM smoke test (deploy/stem-demo/smoke-stem.py); query of learning cards'],
    ['OBJ-05', 'Run the whole lifecycle on the hosted system', 'PB-01, PB-02', 'Core workflows WF-01 to WF-04 passing end to end on the deployed system', '4 of 4', 'Playwright end-to-end suite in CI and the demo scenarios on the hosted system'],
])

# ---------------------------------------------------------------- 7. deliverables
h = heading('7. Deliverables')
t = next_table(h)
caption_before(t, 'Table 7. Deliverables')
set_widths(t,[4.4,3.8,5.0,3.0])
fill_table(t, [
    ['STEMotion web application', 'Deployed web application (React, Vite)', 'https://stemotion.vercel.app', '18/12/2026'],
    ['Core API service', 'Deployed Spring Boot service', 'https://stemotion-be.onrender.com/api/v1', '18/12/2026'],
    ['Remotion render service and AI service', 'Docker images and compose files', 'Repositories STEMotion_RENDER and STEMotion_BE (services/ai)', '18/12/2026'],
    ['Source code with automated tests', 'Git repositories with GitHub Actions CI', 'https://github.com/STEMotion-Capstone-FALL-2026', '18/12/2026'],
    ['Deployment package and demo data', 'Compose files, environment templates, STEM demo pack, seed and smoke scripts', 'STEMotion_BE repository (deploy/, docs/)', '18/12/2026'],
    ['Reports 1 to 7', 'Word documents', 'Document folder (section 1)', 'Report 2 schedule; final version 18/12/2026'],
    ['Test workbooks (Test Cases, Unit Test)', 'Excel workbooks', 'Document folder and repository', '11/12/2026'],
    ['Defense slides', 'PowerPoint', 'Document folder (section 1)', '18/12/2026'],
])

# ---------------------------------------------------------------- 8. work packages
h = heading('8. Work Packages')
t = next_table(h)
caption_before(t, 'Table 8. Work packages')
set_widths(t,[3.3,5.3,4.9,2.9])
fill_table(t, [
    ['WP1 Accounts and workspace team', 'Admin-provisioned accounts, whitelisted Google sign-in, workspace team rules', 'WF-01 running end to end; Admin portal', 'Phan Phước Long Trì'],
    ['WP2 Script authoring and review', 'Scene editor with versions, AI assistance, review and approval; project collaboration extension', 'WF-02 running end to end', 'Nguyễn Việt Hoàng'],
    ['WP3 Production and rendering', 'Composition editor, TTS narration, render service with progress and retry', 'WF-03 producing a 1080p MP4', 'Trần Nguyễn Hoàng Lê'],
    ['WP4 Clip review, QA and publishing', 'Timestamped review, pre-publish QA, media library, YouTube publishing', 'WF-04 publishing to the library and YouTube', 'Phan Thế Trung'],
    ['WP5 STEM framework', 'STEM catalogue per level, STEM brief, checks, rubric and learning card', 'STEM checks in WF-02 to WF-04; hosted STEM smoke test passing', 'Trần Nguyễn Hoàng Lê'],
    ['WP6 Deployment, testing and documentation', 'Hosted environment, CI, test suites, reports', 'Hosted system, CI pipeline, Reports 1 to 7', 'Nguyễn Việt Hoàng'],
])

# ---------------------------------------------------------------- 9. applied theory
h = heading('9. Applied Theory & Practice')
theory = [
    'Apply a finite state machine with guards to the clip lifecycle: Draft, Script Review, Approved, In Production, Clip Review, Published.',
    'Apply UML 2 modelling (use case, activity, state machine, class, sequence diagrams) to Reports 3 and 4.',
    'Apply optimistic concurrency (revision numbers, 409 on a stale save) to script and composition editing.',
    'Apply programmatic video composition with Remotion and React to the STEM scene templates.',
    'Apply prompting grounded in the STEM brief and its source documents to the AI suggestions.',
    'Apply ISTQB test design (equivalence partitioning, boundary values, state transition, use case testing) to Report 5.',
    'Apply iterative development with pull requests and GitHub Actions CI to every repository.',
]
last = h._element
for line in theory:
    last = para_after(last, line, style='List Paragraph')._element

# ---------------------------------------------------------------- 10. changes
h = heading('10. Changes from Approved Register')
t = next_table(h)
para_after(h._element, 'Baseline: register version 2, approved at Review 2 on 03/11/2026 (version 1 with the STEM scope made explicit; topic unchanged).')
caption_before(t, 'Table 9. Changes from the approved register')
set_widths(t,[2.9,3.1,3.8,3.7,2.9])
fill_table(t, [
    ['Functional requirements', 'Not in the register; listed as out of scope in the Review 2 Commitment (09/11/2026)', 'Project proposals, project team roles, edit lease, contribution log and Leader dashboard (UC-29 to UC-34) added as an extension', 'Requested by the supervisor for managing larger production teams; built and deployed by 23/11/2026', '26/10/2026 (supervisor request)'],
    ['Theory & Practical: rendering', 'BullMQ and Redis queue with a scalable worker pool', 'One render worker with an in-process queue, run in Docker on a team machine and reached by the hosted API over Tailscale Funnel', 'No budget for paid cloud workers this semester; the render API and job model are unchanged, so a worker pool can be added later', 'Reported in the document package sent to the supervisor on 19/11/2026'],
    ['Theory & Practical: deployment', 'GCP Cloud Run or AWS EC2 containers', 'Web application on Vercel, core API on Render, PostgreSQL on Supabase; AI service and render worker in Docker', 'Free tiers fit the semester budget; CI on GitHub Actions kept', 'Reported in the document package sent to the supervisor on 19/11/2026'],
    ['Theory & Practical: Vietnamese TTS', 'FPT.AI TTS or Google Cloud TTS, with viXTTS or Coqui as an open-source fallback', 'Adapters for FPT.AI, Google Cloud TTS and Vbee, chosen by configuration; no open-source model', 'The FPT.AI free quota answers 429, so a second commercial provider was added instead of hosting a TTS model', 'Reported in weekly reports W4 (week of 05/10/2026) and W7 (week of 26/10/2026)'],
    ['Theory & Practical: AI models', 'LangChain with GPT-4o-mini and GPT-4o', 'LangChain with gpt-4o-mini for light tasks and gpt-4.1 for drafting; the provider is configurable', 'gpt-4o-mini keeps light tasks cheap; drafting uses the current model of the same provider', 'Reported in weekly report W4 (week of 05/10/2026)'],
])

d.save(OUT)
print('saved', OUT)
