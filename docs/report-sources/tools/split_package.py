"""Copy the final package: the reports (one folder each), the draw.io diagrams (one per type) and the NFR evidence.
Usage: split_package.py final_dir diagrams_dir evidence_dir out_dir"""
import os, re, shutil, sys
import docx
from docx.oxml.ns import qn

FINAL, DG, EVID, OUT = sys.argv[1:5]
if os.path.exists(OUT):
    shutil.rmtree(OUT)

FOLDERS = [
    ('Report1_Project Introduction', ['Report1_Project Introduction.docx'], ['context']),
    ('Report2_Project Management Plan', ['Report2_Project Management Plan.docx', 'Report2_Project Schedule_FA26SE054.pdf',
                                         'Report2_Project Schedule_FA26SE054.xlsx', 'Report2_Project Schedule_FA26SE054.xml'], ['gantt']),
    ('Report3_Software Requirement Specification', ['Report3_Software Requirement Specification.docx', 'Report3_Project Tracking.xlsx'], ['r3-']),
    ('Report4_Software Design Document', ['Report4_Software Design Document.docx'], ['r4-']),
    ('Report5_Test Documentation', ['Report5_Test Documentation.docx', 'Report5_Test Cases.xlsx', 'Report5_Unit Test.xlsx'], []),
    ('Report6_Software User Guides', ['Report6_Software User Guides.docx'], []),
    ('Report7_Final Project Report', ['Report7_Final Project Report.docx'], []),
    ('Defense Slides', ['Defense Slides_FA26SE054.pptx'], []),
    ('Project Weekly Report', ['Project Weekly Report_FA26SE054.xlsx'], []),
]
SKIP_SRC = {'r4-erd-logical', 'r4-erd-conceptual-slide'}  # old ERD (no longer used) and the slide crop


def safe(s, n=90):
    s = re.sub(r'[\\/:*?"<>|]', '-', s).strip().rstrip('.')
    return s[:n].rstrip()


def figures(path, out_dir):
    d = docx.Document(path)
    paras = list(d.element.body.iter(qn('w:p')))
    text = [''.join(t.text or '' for t in p.iter(qn('w:t'))).strip() for p in paras]
    seen, n = set(), 0
    for i, p in enumerate(paras):
        for blip in p.iter(qn('a:blip')):
            rid = blip.get(qn('r:embed'))
            if not rid or rid in seen:
                continue
            seen.add(rid)
            part = d.part.related_parts[rid]
            cap = next((text[j] for j in range(i, min(i + 5, len(paras))) if re.match(r'^Figure \S+', text[j])), '')
            if not cap:  # the cover logo of the template has no caption
                continue
            n += 1
            ext = os.path.splitext(part.partname)[1] or '.png'
            if cap:
                m = re.match(r'^Figure (\S+?)[.:]?\s+(.*)$', cap)
                num, rest = m.group(1), m.group(2)
                rest = rest.split('. Source:')[0]
                name = f'Figure {num} - {safe(rest)}{ext}'
            else:
                name = f'Image {n:02d}{ext}'
            os.makedirs(out_dir, exist_ok=True)
            open(os.path.join(out_dir, name), 'wb').write(part.blob)
    return n


REP = os.path.join(OUT, '1_Reports')
DIA = os.path.join(OUT, '2_Diagrams')
for folder, files, prefixes in FOLDERS:
    dst = os.path.join(REP, folder)
    os.makedirs(dst, exist_ok=True)
    for f in files:
        shutil.copy2(os.path.join(FINAL, f), dst)
    if folder.startswith('Report5'):
        shutil.copytree(EVID, os.path.join(OUT, '3_NFR evidence 30-11-2026'))
# one draw.io file per diagram type for the whole project (tools/gen_drawio.py), with a PNG preview of each
os.makedirs(DIA)
for x in sorted(os.listdir(os.path.join(DG, 'drawio'))):
    if x.endswith(('.drawio', '.png')):
        shutil.copy2(os.path.join(DG, 'drawio', x), DIA)
print('diagrams:', len(os.listdir(DIA)))

open(os.path.join(OUT, 'README.txt'), 'w', encoding='utf-8').write(
    'FA26SE054 STEMotion - final package.\n'
    '1_Reports: the documents, one folder per report (docx, xlsx, pdf, pptx).\n'
    '2_Diagrams: one diagram per type for the whole project, as an editable draw.io file (open in draw.io or\n'
    '            app.diagrams.net) with a PNG preview of the same name. The use case diagram has all 67 use cases;\n'
    '            the logical ERD has all 39 tables. Two files have several pages, as the SEP490 guideline asks:\n'
    '            Activity = overall flow + one page per core workflow WF-01 to WF-04; Sequence = four pages (3 to 5 allowed).\n'
    '            Each page has its own PNG.\n'
    '3_NFR evidence 30-11-2026: the NFR measurement evidence cited in Report 5.\n')
print('done', OUT)
