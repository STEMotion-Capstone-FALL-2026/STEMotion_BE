"""Build Report 5 on the SEP490 template v2 from the generated Test Cases workbook.
Usage: build_r5.py template.docx test_cases.xlsx unit_test.xlsx out.docx"""
import json, os, re, sys
import openpyxl
from docbuild import Doc

TPL, TCX, UTX, OUT = sys.argv[1:5]
HERE = os.path.dirname(os.path.abspath(__file__))
os.environ.setdefault('R5_ARGS', '|'.join(['', '', os.path.join(HERE, '..', 'schema', 'be_tests.json'), os.environ.get('R5_E2E_LOG', ''), '']))
import build_r5_workbooks as W  # noqa: E402

FRS = json.load(open(os.path.join(HERE, 'r3_frs.json'), encoding='utf-8'))
wb = openpyxl.load_workbook(TCX, data_only=True)
tc = wb['Test Cases']
TC = []
for r in range(6, 306):
    a = tc.cell(r, 1).value
    if a and str(a).startswith('TC-'):
        TC.append({k: tc.cell(r, c).value for k, c in [('id', 1), ('desc', 2), ('covers', 3), ('type', 4), ('wf', 5), ('level', 6), ('tech', 7), ('rel', 8), ('proc', 10), ('exp', 12), ('auto', 13), ('owner', 14), ('res', 15), ('date', 16), ('final', 24), ('note', 26)]})
ts = wb['Test Statistics']
ut = openpyxl.load_workbook(UTX, data_only=True)['Statistics']
ut_total = next((ut.cell(r, 9).value, ut.cell(r, 3).value) for r in range(1, 60) if ut.cell(r, 1).value == 'Sub total')

D = Doc(TPL)
D.cover()
D.drop_guidance()
D.fill_record([
    ['19/11/2026', 'A', 'Phan Thế Trung', 'First version of Report 5 with the system test workbook (61 cases) and the unit test workbook (18 functions).'],
    ['28/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Hosted smoke tests (STEM 15/15, collaboration 43/43) added to the test milestones.'],
    ['30/11/2026', 'M', 'Nguyễn Việt Hoàng', 'NFR-01, NFR-02 and NFR-07 measured on the hosted system and NFR-08 on Edge, Firefox and Safari (runs RUN-08 to RUN-11); section 5 and the conclusion updated: NFR-02 is not met.'],
    ['29/11/2026', 'M', 'Phan Thế Trung', f'Rewritten on the SEP490 template v2: test environment and data, {len(TC)} test cases mapped to the Review 2 Commitment (17 features, 4 workflows, 18 transitions, 8 NFRs) with level and technique, test report from the CI runs of 28/11/2026, defect summary, NFR results, validation on the hosted system and the traceability matrix. Workbooks rebuilt on the v2 templates.'],
])

# 1 environment ------------------------------------------------------------------
h = D.heading('1. Test Environment & Test Data')
t = D.next_table(h)
D.caption_before(t, 'Table 1. Test environment and data')
D.set_widths(t, [3.8, 12.1])
vals = [
    'CI: GitHub Actions (ubuntu-latest) with Java 17 and embedded PostgreSQL for STEMotion_BE, Python for the AI service, Node 24 and Playwright Chromium for STEMotion_FE, Node 20 for STEMotion_RENDER. Hosted system: web on Vercel, API on Render.com, PostgreSQL 17 on Supabase, render worker and AI service on the team machine (Report 4 section 1.2). Load tests: team laptop with k6 0.49 in Docker.',
    'JUnit 5, Spring Boot Test, embedded PostgreSQL (zonky); pytest; Vitest 5; Playwright 1.56 (Chromium); Node test runner; k6 0.49.',
    'Component (unit) and Integration (API on PostgreSQL) on every push to main, owned by the feature owner; System (Playwright E2E per workflow, plus API use-case tests) on every push to main, owned by the workflow owner; NFR measurements by the NFR owner (Report 3 section 7); Acceptance: demo scenarios on the hosted system by the workflow owner before the defense.',
    'STEMotion_BE: mvn -B verify (includes the AI service contract tests in CI); STEMotion_FE: npm test, then npx playwright test; STEMotion_RENDER: npm test. Each repository runs its suite on push to main.',
    'E2E and API tests seed their own accounts, workspaces and projects through the E2E server profile (no personal data); the STEM demo pack (deploy/stem-demo) loads the catalogue; demo accounts per actor exist on the hosted system (Report 6 section 2).',
    'CI starts from an empty embedded database every run. On the hosted system the STEM and collaboration smoke scripts clean up the rows they create; Flyway is off in production, so the schema itself is not reset.',
    'Real Google sign-in and real YouTube uploads in CI (replaced by a fake Google server); payment or LMS integration (out of scope, LI-08, LI-09); browsers other than Chromium in CI (Microsoft Edge run on the team laptop, Firefox and Safari checked by hand, NFR-08); load at the 300 jobs per day target (single render worker, ADR-04).',
]
for i, v in enumerate(vals):
    D.set_cell(t.rows[1 + i].cells[1], v)

# 2 test cases ----------------------------------------------------------------------
h = D.heading('2. Test Cases & Test Procedures')
t = D.next_table(h)
D.para_after(h, f'The Test Cases workbook (Report5_Test Cases.xlsx) registers {len(TC)} test cases against the {len(W.FEATURES)} mandatory features, {len(W.WFS)} main workflows, {len(W.TRS)} state transitions and {len(W.NFRS)} NFRs of the Review 2 Commitment; every row names the automated test that implements it (file and method), its level, design technique and owner. Each mandatory feature has 7 test cases: main path, alternative flow, three rule tests and two rejected-input or permission tests. The Unit Test workbook (Report5_Unit Test.xlsx) holds the component test design of 18 functions ({ut_total[0]} cases). Table 2 lists the test cases of the main workflows, state transitions and the main path of each feature; the remaining rows are in the workbook with the same TC IDs.')
rows = []
for x in TC:
    if x['type'] in ('E2E workflow', 'State transition', 'Feature: main path', 'NFR'):
        where = (x['proc'] or '').replace('Run ', '', 1)
        short = where.split(' :: ')[0].split('/')[-1] + (' :: ' + where.split(' :: ')[1] if ' :: ' in where else '')
        rows.append([x['id'], x['desc'], x['level'], x['tech'], f"{x['covers']}{'; ' + x['rel'] if x['rel'] and x['type'] != 'NFR' else ''}", short, x['exp'], x['auto']])
D.caption_before(t, 'Table 2. Test cases of the main workflows, transitions, feature main paths and NFRs')
D.set_widths(t, [1.5, 3.6, 1.8, 1.9, 2.3, 3.2, 2.4, 1.4])
D.fill_table(t, rows)

# 3 report --------------------------------------------------------------------------
h = D.heading('3. Test Report')
t = D.next_table(h)


def tsrow(r):
    return [ts.cell(r, c).value for c in range(2, 10)]


lv = {r: tsrow(r) for r in (35, 36, 37, 38)}
D.caption_before(t, 'Table 3. Results by test level (Test Statistics sheet, runs of 28/11/2026)')
D.set_widths(t, [5.0, 1.8, 1.8, 1.8, 1.8, 3.7])
D.fill_table(t, [
    ['Component', str(lv[35][2]), str(lv[35][3]), str(lv[35][4]), str((lv[35][5] or 0) + (lv[35][6] or 0)), 'CI runs RUN-03 to RUN-05; plus the Unit Test workbook: %s of %s passed' % (ut_total[1], ut_total[0])],
    ['Integration', str(lv[36][2]), str(lv[36][3]), str(lv[36][4]), str((lv[36][5] or 0) + (lv[36][6] or 0)), 'CI run RUN-03 (embedded PostgreSQL)'],
    ['System', str(lv[37][2]), str(lv[37][3]), str(lv[37][4]), str((lv[37][5] or 0) + (lv[37][6] or 0)), 'RUN-06 Playwright; RUN-07 to RUN-11 hosted, Edge, Firefox and Safari; failed = NFR-02'],
    ['Acceptance', str(lv[38][2]), str(lv[38][3]), str(lv[38][4]), str((lv[38][5] or 0) + (lv[38][6] or 0)), 'Demo scenarios are reported in section 6'],
])
pass_rate = ts.cell(14, 4).value
auto_rate = ts.cell(15, 4).value
D.paras_after(t._tbl, [
    ('Test runs. ', 'All counted automated tests come from the last CI runs on main: STEMotion_BE c469204 on 28/11/2026 (658 tests, 0 failed, 17 skipped; the skipped tests are the local-only Supabase and studio E2E classes, none of them counted), AI service contract 92 passed, STEMotion_FE 5d4a2c8 on 28/11/2026 (Vitest 300 passed; Playwright 34 passed and 3 YouTube tests passed in a second job), STEMotion_RENDER b5c2073 on 12/11/2026 (36 passed). The hosted system was exercised on 28/11/2026 (STEM smoke 15/15, collaboration smoke 43/43, and WF-02 to WF-04 with one clip). On 30/11/2026 the open NFRs were measured: cross-origin requests against the hosted API (RUN-08), WF-01 to WF-04 on Microsoft Edge (RUN-09) and by hand on Firefox and Safari (RUN-11), and the AI latency and render times recorded by the hosted system (RUN-10). Links are in the Test Runs sheet.'),
    ('Eligibility thresholds. ', f'Test cases {len(TC)} against 82 committed; pass rate {pass_rate:.1%} (at least 75 %); automated in CI {auto_rate:.1%} (at least 50 %); every mandatory feature has a passing main-path test; 67 of 67 use cases of Report 3 are implemented; no open defect. The only threshold not met is the exception demo scenarios on the hosted system (0 of 4 run there yet; all four pass as Playwright tests in CI); they are planned for the rehearsal before 06/12/2026.'),
    ('Conclusion against Report 2. ', 'QO-01, QO-02 and QO-04 are met; QO-03 is met in CI and partly on the hosted system; QO-05 is partly met (NFR-01 and NFR-03 to NFR-08 pass; NFR-02 is not met, three of five hosted renders of 60 to 90 s clips took 305 to 390 s against 300 s; section 5); QO-06 is met for Reports 1 to 4. The render time and the exception demo scenarios on the hosted system are the items to close before the release tag.'),
])

# 4 defects --------------------------------------------------------------------------
h = D.heading('4. Defect Summary')
t = D.next_table(h)
D.para_after(h, 'Severities: Critical is a show-stopper (a user cannot complete a use case); Major is an obvious logic defect (High in the Review 2 Commitment); Minor does not block a use case; Cosmetic affects only presentation. The Defects sheet of the Project Tracking workbook records 98 defects found by tests and reviews between 14/09 and 28/11/2026; all 98 are closed with the commit that fixed them. Severity was not recorded when they were logged, so the table gives the open count per severity, which is zero for each.')
D.caption_before(t, 'Table 4. Defects by severity')
D.set_widths(t, [4.0, 4.0, 4.0, 3.9])
D.fill_table(t, [['Critical', 'not recorded', 'not recorded', '0'], ['Major', 'not recorded', 'not recorded', '0'], ['Minor', 'not recorded', 'not recorded', '0'], ['Cosmetic', 'not recorded', 'not recorded', '0'], ['All severities', '98', '98', '0']])

# 5 NFR ------------------------------------------------------------------------------------
h = D.heading('5. Non-Functional Test Results')
t = D.next_table(h)
NFR_T = {'NFR-01': '≤ 15 s (p95)', 'NFR-02': '≤ 5 min', 'NFR-03': '≤ 3 s (p95); constant queries', 'NFR-04': '0 silent overwrites', 'NFR-05': '100 % 401/403', 'NFR-06': '0 plaintext; 24 h tokens', 'NFR-07': '0 % accepted', 'NFR-08': '4 browsers'}
rows = []
for nid, name, owner, refx, exp, auto, res, d, tester, note in W.NFRS:
    cond = {'NFR-01': 'Hosted system, real AI provider: 31 analysis calls logged from 17/10 to 14/11/2026', 'NFR-02': 'Hosted render worker: 5 renders at 1080p of 65 to 89 s clips, 17/10 to 28/11/2026', 'NFR-03': 'Local, 200 VUs for 5 min, 150 projects (Report 3: 200 projects on the hosted system)',
            'NFR-04': 'CI, embedded PostgreSQL', 'NFR-05': 'CI, every protected endpoint', 'NFR-06': 'CI', 'NFR-07': 'Hosted API, 30/11/2026: 4 foreign origins, 16 requests', 'NFR-08': 'Chromium in CI; Edge 158 on the team laptop; Firefox and Safari by hand; MP4 files of the hosted worker'}[nid]
    result = {'NFR-01': 'p95 12.15 s; max 14.83 s', 'NFR-02': '218, 295, 305, 333, 390 s (2 of 5 ≤ 300 s)', 'NFR-03': 'p95 19.10 ms; query count constant', 'NFR-04': 'All stale saves 409', 'NFR-05': 'All refused', 'NFR-06': 'Pass', 'NFR-07': '16 of 16 refused (403)', 'NFR-08': '4 browsers pass; H.264 1080p 30 fps'}[nid]
    pf = {'Passed': 'Pass', 'Failed': 'Fail', 'Pending': 'Partly measured'}[res]
    rows.append([nid, NFR_T[nid], cond, result, pf, refx])
D.caption_before(t, 'Table 5. NFR results')
D.set_widths(t, [1.5, 2.3, 4.2, 2.8, 2.0, 3.1])
D.fill_table(t, rows)
D.paras_after(t._tbl, [
    ('How the hosted figures were taken. ', 'NFR-01 and NFR-02 use what the hosted system recorded, not new calls: every AI provider call stores its latency in ai_requests, and every render job stores its QUEUED and COMPLETED times in render_jobs (read-only query in the Supabase SQL editor on 30/11/2026). The clip length comes from the MP4 the render worker wrote; each file was written 0 to 4 s before the job turned COMPLETED. The latency is the provider call time; the API adds about 12 ms (local baseline of 13/11/2026). NFR-03 was measured locally, not under the hosted condition of Report 3.'),
    ('Not met and open. ', 'NFR-02 fails: three of the five renders took longer than 5 minutes (305, 333 and 390 s, all in October); the latest render on 28/11/2026, a 65 s clip, took 218 s. Scene segmentation, which is outside NFR-01, is also slow (p95 21.18 s, 10 of 20 calls over 15 s). The production CORS list also allows http://localhost:5173; it is not a foreign origin under NFR-07, but it should be removed. Firefox and Safari were checked by hand without recording their versions (NFR-08), and the web build targets Firefox 114+ and Safari 16.4+, so the Firefox 100+ and Safari 15+ floor of Report 3 is not proven.'),
])

# 6 validation --------------------------------------------------------------------------------
h = D.heading('6. Validation Results')
D.paras_after(h, [
    ('Participants. ', 'The four team members acted as the Writer, Reviewer, Producer and Admin of the Team Demo and Test1 workspaces; there was no external customer, so validation is with representative users from the team and the supervisor reviews. This is a limitation: no teacher outside the team has used the system yet.'),
    ('Scenarios on the hosted system. ', 'Main scenarios DS-02a, DS-03a and DS-04a passed on 28/11/2026 with one KHTN 8 clip (project 3be1421f): the script was submitted and approved, the composition rendered to a 1080p MP4 in about 2 minutes, the video approved, and the clip published to the library and to YouTube as a private video (hoxd5S1phco). DS-01a and the four exception scenarios DS-01b to DS-04b pass as Playwright tests in CI but have not been run on the hosted system yet. The STEM smoke test (15/15) and the collaboration smoke test (43/43) passed on the hosted Team Demo workspace on 28/11/2026.'),
    ('Against the objectives of Report 1. ', 'OBJ-01: clips are rendered from compositions without an external editor (render-time target not met: 2 of 5 hosted renders of 60 to 90 s clips within 5 minutes, NFR-02). OBJ-02: every approval is recorded with the reviewer, and concurrent edits never overwrite (NFR-04 pass). OBJ-03: publishing is refused without a passing QA report (TR-17 pass). OBJ-04: STRICT-mode STEM checks and learning cards pass the hosted STEM smoke test. OBJ-05: WF-01 to WF-04 pass end to end in CI; WF-02 to WF-04 also on the hosted system.'),
    ('Changes after feedback. ', 'The Review 2 committee feedback (03/11/2026) led to the STEM framework (Packages 9) and the supervisor request of 26/10/2026 to the collaboration features (Package 10); the hosted run of 28/11/2026 found that an Admin video list did not play approved clips, fixed in STEMotion_FE pull request #5.'),
])

# 7 traceability -----------------------------------------------------------------------------
h = D.heading('7. Coverage & Traceability Matrix')
t = D.next_table(h)


def expand_br(s):
    out = set()
    for m in re.finditer(r'BR-(ST)?(\d+)( to BR-(ST)?(\d+))?', s or ''):
        st, a, b = m.group(1) or '', int(m.group(2)), m.group(5)
        for k in range(a, int(b) + 1 if b else a + 1):
            out.add(f'BR-{st}{k:02d}')
    return out


def expand_fr(s):
    out = set()
    for m in re.finditer(r'FR-(\d+)( to FR-(\d+))?', s or ''):
        a, b = int(m.group(1)), m.group(3)
        for k in range(a, int(b) + 1 if b else a + 1):
            out.add(f'FR-{k:02d}')
    return out


EXTRA_BR = {'F-02': 'BR-20', 'F-05': 'BR-30', 'F-09': 'BR-15', 'F-16': 'BR-30', 'F-17': 'BR-ST14'}
br_tc, fr_tc = {}, {}
for fid, name, wf, owner, related, rows_ in W.FEATURES:
    ids = [x['id'] for x in TC if x['covers'] == fid]
    for br in expand_br(related + ' ' + EXTRA_BR.get(fid, '')):
        br_tc.setdefault(br, []).extend(ids)
    for fr in expand_fr(related):
        fr_tc.setdefault(fr, []).extend(ids)
ALL_BR = ['BR-01', 'BR-02', 'BR-03', 'BR-04', 'BR-05', 'BR-06', 'BR-07', 'BR-08', 'BR-09', 'BR-10', 'BR-11', 'BR-12', 'BR-13', 'BR-14', 'BR-15', 'BR-16', 'BR-20', 'BR-30', 'BR-31', 'BR-32'] + [f'BR-ST{k:02d}' for k in range(1, 16)]
NOT_COUNTED = {'BR-16': 'ProjectArchiveTest, ProjectAndNoteGuardsTest (CI, not counted)', 'BR-31': 'CollabPostgresTest (CI, not counted; collaboration extension)', 'BR-32': 'CollabPostgresTest (CI, not counted; collaboration extension)',
               'BR-ST15': 'StemArtifactP5Test P02 legacy acknowledgement (CI, not counted); hosted publish of 28/11 needed the acknowledgement'}
rows = []
covered = 0
for br in ALL_BR:
    ids = sorted(set(br_tc.get(br, [])), key=lambda s: int(s[3:]))
    if ids:
        covered += 1
        fr = ', '.join(sorted({f for f, v in fr_tc.items() if set(v) & set(ids)}, key=lambda s: int(s[3:]))[:6])
        rows.append([br, fr or '–', (', '.join(ids) if len(ids) <= 4 else ', '.join(ids[:3]) + f' … {ids[-1]}') + f' ({len(ids)} cases)', 'Passed'])
    else:
        rows.append([br, '–', NOT_COUNTED.get(br, 'Not covered'), 'Passed in CI' if br in NOT_COUNTED else '–'])
for tid, name, owner, ref in W.TRS:
    ids = [x['id'] for x in TC if x['covers'] == tid]
    rows.append([f'{tid} {name.split(":")[0]}', '–', ', '.join(ids), next((x['final'] for x in TC if x['covers'] == tid), '')])
must = [f['id'] for f in FRS if f['id'] not in {'FR-17', 'FR-31', 'FR-44', 'FR-45', 'FR-46', 'FR-47'}]
must_cov = sum(1 for f in must if f in fr_tc)
D.para_after(h, f'Coverage is counted by conditions: {covered} of {len(ALL_BR)} business rules have counted test cases and the other {len(ALL_BR) - covered} are covered by automated tests in CI that are not counted against the Commitment; all {len(W.TRS)} transitions of Report 3 section 4.4 (11 valid, 7 forbidden) have a passing test; {must_cov} of {len(must)} Must functional requirements fall inside the requirement ranges of the counted features (Table 6). The full matrix FR → UI → class → entity is in Report 4 section 4; the test case per row is in the Test Cases workbook.')
D.caption_before(t, 'Table 6. Coverage of business rules and transitions')
D.set_widths(t, [3.8, 4.0, 6.0, 2.1])
D.fill_table(t, rows)

D.save(OUT)
print('saved', OUT, len(TC), 'TC;', covered, 'BR covered;', must_cov, '/', len(must), 'Must FR')
