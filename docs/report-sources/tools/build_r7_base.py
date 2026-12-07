"""Prepare the R7 template: Abstract, research chapter, chapter VIII. Word then inserts R1-R6 (build_r7.ps1).
Usage: build_r7_base.py template.docx tracking.xlsx out.docx"""
import collections, subprocess, sys
import openpyxl
from docx.text.paragraph import Paragraph
from docbuild import Doc

TPL, TRACK, OUT = sys.argv[1:4]
D = Doc(TPL)


def body_after(heading_text, paras):
    h = D.heading(heading_text)
    el = h._element.getnext()
    while el is not None and el.tag.endswith('}p') and D.is_blue(Paragraph(el, D.d)):
        nxt = el.getnext()
        el.getparent().remove(el)
        el = nxt
    return D.paras_after(h, paras)


def clear_blue_after(heading_text):
    h = D.heading(heading_text)
    el = h._element.getnext()
    while el is not None and el.tag.endswith('}p') and D.is_blue(Paragraph(el, D.d)):
        nxt = el.getnext()
        el.getparent().remove(el)
        el = nxt
    return h


# Abstract -------------------------------------------------------------------------
body_after('Abstract', [
    'Vietnamese schools and EdTech teams need short STEM explainer clips, but each clip is animated by hand, reviewed informally over chat and published without any check, and its link to the curriculum cannot be verified. STEMotion is a web platform that carries a clip through one role-based lifecycle: a Writer writes the script scene by scene with an optional AI assistant, a Reviewer approves it, a Producer renders it from data with Remotion templates and Vietnamese narration, the Reviewer approves the clip, and the Producer publishes it to an internal library with an LMS embed code and to YouTube. Every script carries a STEM brief tied to the curriculum outcomes of its school level, and an automated check runs before publishing.',
    'The release covers four core workflows, 67 use cases and 73 functional requirements. It is verified by 149 registered test cases across unit, API, system and end-to-end levels, 148 of them passing, plus 658 back-end, 300 front-end and 37 browser tests in continuous integration with no failure. On the hosted system the STEM checks passed 15 of 15 smoke scenarios and the collaboration features 43 of 43, and a lesson clip went from script to a YouTube upload in one session. On the hosted system the AI analysis calls answered within 15 seconds at the 95th percentile (12.2 s), but only two of five renders of a 60 to 90 second clip finished within the 5-minute target (218 to 390 s).',
])
# Research ----------------------------------------------------------------------------
h = D.heading('IV. Research Component: <Research Topic>')
h.runs[0].text = 'IV. Research Component'
for r in h.runs[1:]:
    r.text = ''
el = h._element.getnext()
while el is not None:
    if el.tag.endswith('}p'):
        p = Paragraph(el, D.d)
        if p.style.name == 'Heading 1':
            break
    nxt = el.getnext()
    el.getparent().remove(el)
    el = nxt
D.para_after(h, 'Not applicable: the registered topic has no research component; no research question was registered with the supervisor.')

# VIII.1 ----------------------------------------------------------------------------------
h = clear_blue_after('1. Achievements vs Objectives')
t = D.next_table(h)
D.para_after(h, 'The system runs on the hosted environment described in section VII (web on Vercel, API on Render.com, PostgreSQL on Supabase, render worker and AI service on the team machine). Each objective of section I.6 is compared with the measured result.')
D.caption_before(t, 'Table VIII-1. Achievements against objectives')
D.set_widths(t, [1.7, 3.4, 5.0, 2.1, 3.7])
D.fill_table(t, [
    ['OBJ-01', '100 % of published clips rendered from a composition; 60 to 90 s clip in ≤ 5 min', 'Every clip is rendered by the worker from a frozen composition. Five hosted renders of 65 to 89 s clips took 218, 295, 305, 333 and 390 s, so only two met 5 minutes (NFR-02 not met); the latest, on 28/11/2026, took 218 s.', 'Partly met', 'Render jobs 3a0de8a3, 3d9c6d47 and three others; Report 5 section 5 (RUN-10)'],
    ['OBJ-02', '0 clips published without recorded approvals; 0 silent overwrites', 'Publishing needs an approved video and approvals are stored with the reviewer; stale saves always answer 409 (NFR-04).', 'Met', 'TC-134 (TR-11) and TC-145 (NFR-04), CI run 46116448700'],
    ['OBJ-03', '0 publications without a passing QA report', 'Publishing is refused when QA fails; the hosted publication of 28/11/2026 passed QA with one warning.', 'Met', 'TC-140 (TR-17); publication 0d70dcff'],
    ['OBJ-04', '100 % of STRICT-workspace clips with brief, checks and learning card', 'STRICT-mode checks, rubric and learning-card snapshots pass in CI and in the hosted STEM smoke test (15 of 15) on Team Demo. No real classroom clip has been published from the STRICT workspace yet.', 'Met on test data', 'Hosted smoke 28/11/2026; F-14 to F-17 test cases'],
    ['OBJ-05', '4 of 4 core workflows end to end on the deployed system', 'WF-01 to WF-04 pass end to end in CI on every push; WF-02 to WF-04 also passed on the hosted system on 28/11/2026; WF-01 has not been repeated on the hosted system.', 'Partly met', 'CI run 46118025922; demo scenarios in Report 5 section 6'],
])

# VIII.2 -------------------------------------------------------------------------------------
h = clear_blue_after('2. Limitations & Future Work')
t = D.next_table(h)
D.caption_before(t, 'Table VIII-2. Limitations and next steps')
D.set_widths(t, [4.2, 2.0, 4.4, 1.6, 3.7])
D.fill_table(t, [
    ['The render worker and the AI service run on one team machine', 'Technology', 'A restart of that machine stops rendering and AI (it happened on 28/11/2026); throughput is one render at a time, far from the 300 jobs per day of the register', 'High', 'Deploy the worker image to a cloud container service and add workers behind the existing render API (ADR-04)'],
    ['The YouTube OAuth app is not verified by Google', 'Product', 'Uploads stay private and the channel token expires after about 7 days', 'Medium', 'Submit the app for Google verification and publish with public visibility'],
    ['Render time misses NFR-02 (3 of 5 hosted renders of 60 to 90 s clips over 5 minutes), and no teacher outside the team has used the product', 'Testing', 'A teacher may wait more than 5 minutes for a clip; usability for teachers is not proven', 'High', 'Profile the render stages (narration, frames, encoding) on the worker and time three new renders; run a session with 3 teachers (NFR-12 of the earlier SRS)'],
])

# VIII.3 ----------------------------------------------------------------------------------------
h = clear_blue_after('3. AI Usage Statement')
t = D.next_table(h)
D.para_after(h, 'Compared with the policy of section II.8 there were no differences in the tools; AI was used more for code and documents than planned, and every AI-made commit went through the same review and CI. The team designed the architecture and the business rules, chose and verified every curriculum source, and can explain and run every part of the code and the tests. AI inside the product (OpenAI models for drafting and suggestions, Whisper for caption alignment) is separate and is described in sections III.4.6 and V.3.6.')
D.caption_before(t, 'Table VIII-3. AI usage by work item')
D.set_widths(t, [3.6, 3.4, 5.4, 3.5])
D.fill_table(t, [
    ['Source code (core API, web, worker, AI service)', 'Claude Code; Google Antigravity', 'Many changes drafted by AI agents from written prompts; 116 commits on main carry the Claude Code co-author line', 'Nguyễn Việt Hoàng and the feature owner, by diff review, CI and the agent self-check'],
    ['Automated tests', 'Claude Code; Google Antigravity', 'Test drafts for unit, API and Playwright tests', 'Feature owner; every test runs in CI'],
    ['Reports 1 to 7, workbooks, diagrams', 'Claude Code', 'Restructuring to the SEP490 template v2, drafting text, generating diagrams and tables from the code and the schema', 'Report owners in section II.4; facts checked against the code, CI runs and records'],
    ['STEM catalogue sources', 'None', 'Quotations taken from the Ministry documents by the team', 'Trần Nguyễn Hoàng Lê; checked by verify-quotes.py'],
    ['Review decisions, test results, measurements', 'None', 'Not produced by AI', '–'],
])

# VIII.4 ------------------------------------------------------------------------------------------
h = clear_blue_after('4. Individual Contribution')
t = D.next_table(h)
wb = openpyxl.load_workbook(TRACK, data_only=True)
ws = wb['Defects']
rows = [r for r in ws.iter_rows(values_only=True)]
hi = next(i for i, r in enumerate(rows) if r and 'Assign To' in [str(c) for c in r])
ai = [str(c) for c in rows[hi]].index('Assign To')
fixed = collections.Counter(str(r[ai]).strip() for r in rows[hi + 1:] if any(r) and r[ai])
D.para_after(h, 'Generated on 29/11/2026 with git log --no-merges on the main branch of the three repositories (authors mapped to members: nemobutnoem and nemonguyen0712 to Nguyễn Việt Hoàng, LeTran30 to Trần Nguyễn Hoàng Lê, longtri123199 to Phan Phước Long Trì, phantrung208 and trung118 to Phan Thế Trung) and gh pr list --state merged. Pull requests were merged without GitHub review records, and the team tracked defects in the Defects sheet of the Project Tracking workbook instead of GitHub issues, so the last column counts the defects closed by each member. Commits made by AI agents are counted under the member who ran them.')
D.caption_before(t, 'Table VIII-4. Individual contribution')
D.set_widths(t, [3.4, 5.2, 1.7, 1.7, 1.8, 2.1])
D.fill_table(t, [
    ['Nguyễn Việt Hoàng', 'Leader; WF-02; core API rules, database, concurrency; reports and planning', '172', '16', '0', str(fixed.get('Nguyễn Việt Hoàng', 0)) + ' defects'],
    ['Trần Nguyễn Hoàng Lê', 'WF-03; render worker, TTS, AI service, STEM framework; hosting and YouTube setup', '98', '1', '0', str(fixed.get('Trần Nguyễn Hoàng Lê', 0)) + ' defects'],
    ['Phan Phước Long Trì', 'WF-01; Writer and Producer studios, Admin portal, authentication UI; user guide', '68', '0', '0', str(fixed.get('Phan Phước Long Trì', 0)) + ' defects'],
    ['Phan Thế Trung', 'WF-04; Reviewer studio, QA report, media library; test documentation and E2E tests', '16', '2', '0', str(fixed.get('Phan Thế Trung', 0)) + ' defects'],
])

# VIII.5 ----------------------------------------------------------------------------------------------
h = clear_blue_after('5. Acceptance Record')
D.para_after(h, 'Not applicable: the project has no external customer or partner; the product was accepted through the supervisor reviews and the defense.')
D.save(OUT)
print('saved', OUT, dict(fixed))
