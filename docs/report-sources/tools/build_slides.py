"""Fill the SEP490 presentation template (v2) with the STEMotion defense content.
Usage: build_slides.py template.pptx out.pptx
Slides on screen are in English (same language as Reports 1-7); speaker notes are in Vietnamese."""
import copy, os, re, sys
from pptx import Presentation
from pptx.util import Inches, Pt
from PIL import Image

TPL, OUT = sys.argv[1:3]
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DIA = os.path.join(ROOT, 'diagrams')
UG = os.environ.get('UG_DIR', os.path.join(ROOT, 'diagrams', 'ug'))
prs = Presentation(TPL)
T = list(prs.slides)  # T[0] is template slide 1


# helpers -----------------------------------------------------------------------------
def shp(slide, sid):
    return next(s for s in slide.shapes if s.shape_id == sid)


def by_name(slide, name):
    return next(s for s in slide.shapes if s.name == name)


def set_lines(shape, lines, size=None, first_bold=False):
    """Replace the text of a shape, one paragraph per line, keeping the template run format."""
    tf = shape.text_frame
    body = tf._txBody
    protos = [copy.deepcopy(p._p) for p in tf.paragraphs]
    for p in list(tf.paragraphs):
        body.remove(p._p)
    for i in range(len(lines)):
        body.append(copy.deepcopy(protos[min(i, len(protos) - 1)]))
    for i, (p, line) in enumerate(zip(tf.paragraphs, lines)):
        for br in p._p.findall('{http://schemas.openxmlformats.org/drawingml/2006/main}br'):
            p._p.remove(br)
        runs = p.runs
        if not runs:
            r = p.add_run()
        else:
            r = runs[0]
            for extra in runs[1:]:
                p._p.remove(extra._r)
        r.text = line
        if size:
            r.font.size = Pt(size)
        if first_bold and i == 0:
            r.font.bold = True


def set_title(slide, text):
    set_lines(by_name(slide, 'Title'), [text])


def fill_table(gf, rows, size=None, widths=None, header=None):
    tbl = gf.table
    trs = tbl._tbl.tr_lst
    need = len(rows) + 1
    while len(tbl._tbl.tr_lst) < need:
        tbl._tbl.append(copy.deepcopy(tbl._tbl.tr_lst[-1]))
    while len(tbl._tbl.tr_lst) > need:
        tbl._tbl.remove(tbl._tbl.tr_lst[-1])
    allrows = ([header] if header else [None]) + rows
    for ri, row in enumerate(allrows):
        if row is None:
            if size:
                for c in tbl.rows[0].cells:
                    for r in c.text_frame.paragraphs[0].runs:
                        r.font.size = Pt(size)
            continue
        for ci, val in enumerate(row):
            set_lines(tbl.cell(ri, ci), [val], size=size)
    for r in tbl.rows:
        r.height = Inches(0.36)
    if widths:
        for c, w in zip(tbl.columns, widths):
            c.width = Inches(w)


def place(slide, img, x, y, w, h):
    """Add a picture fitted and centred in the box (inches)."""
    iw, ih = Image.open(img).size
    s = min(w / iw, h / ih)
    pw, ph = iw * s, ih * s
    return slide.shapes.add_picture(img, Inches(x + (w - pw) / 2), Inches(y + (h - ph) / 2), Inches(pw), Inches(ph))


def image_in_box(slide, rect_id, text_id, img, pad=0.15):
    rect = shp(slide, rect_id)
    t = shp(slide, text_id)
    t._element.getparent().remove(t._element)
    x, y, w, h = (v / 914400 for v in (rect.left, rect.top, rect.width, rect.height))
    place(slide, img, x + pad, y + pad, w - 2 * pad, h - 2 * pad)


def remove(slide, sid):
    e = shp(slide, sid)._element
    e.getparent().remove(e)


def move(shape, x=None, y=None, w=None, h=None):
    if x is not None: shape.left = Inches(x)
    if y is not None: shape.top = Inches(y)
    if w is not None: shape.width = Inches(w)
    if h is not None: shape.height = Inches(h)


def clone_shape(slide, shape):
    el = copy.deepcopy(shape._element)
    slide.shapes._spTree.append(el)
    return slide.shapes[-1]


def notes(slide, text):
    slide.notes_slide.notes_text_frame.text = text


def dup_slide(src):
    new = prs.slides.add_slide(src.slide_layout)
    for s in list(new.shapes):
        s._element.getparent().remove(s._element)
    for el in src.shapes._spTree.iterchildren():
        if el.tag.split('}')[1] in ('sp', 'grpSp', 'graphicFrame', 'cxnSp', 'pic'):
            new.shapes._spTree.append(copy.deepcopy(el))
    return new


def kicker(slide, text):
    set_lines(by_name(slide, 'Kicker'), [text])


# duplicate before filling ---------------------------------------------------------------
WF4 = dup_slide(T[24])            # 4th demo slide (template has three)
BACK = [dup_slide(T[7]) for _ in range(6)]   # backup slides use the full-width diagram layout

# 01 Overview --------------------------------------------------------------------------------
s = T[0]
set_title(s, 'STEMotion: STEM explainer clips from script to published video, for school content teams')
image_in_box(s, 5, 6, os.path.join(UG, '13_producer_studio.png'))
set_lines(shp(s, 7), ['AI-enabled web application, desktop browsers',
                      'Writers, Reviewers, Producers and Admins of a school or EdTech content team',
                      'Group FA26SE054 · SEP490 · Fall 2026 · Supervisor: Mr. Lại Đức Hùng',
                      'stemotion.vercel.app'], size=17)
notes(s, 'Trình bày: Nguyễn Việt Hoàng (đề xuất, nhóm tự chỉnh phân công).\n'
         'Một câu: STEMotion là nền tảng web giúp nhóm làm nội dung của trường hoặc công ty EdTech đưa một clip giải thích STEM đi từ kịch bản tới video đã xuất bản. '
         'Chỉ vào ảnh: đây là Producer studio đang chạy trên hệ thống thật. Giới thiệu nhóm FA26SE054 và thầy hướng dẫn Lại Đức Hùng.')

# 02 Context ------------------------------------------------------------------------------------
s = T[1]
set_title(s, 'Today a STEM clip passes by hand through four people, over chat and email')
for sid, lines in [(6, ['Scriptwriter', 'writes the script in a document']),
                   (8, ['Motion editor', 'animates every scene by hand']),
                   (11, ['Voice actor', 'records the narration']),
                   (14, ['Editor', 'checks the cut over chat, then publishes'])]:
    set_lines(shp(s, sid), lines, size=16, first_bold=True)
set_lines(shp(s, 16), ['One concept per clip: a formula, a labelled diagram, a data chart or an algorithm. '
                       'A small team ships a few clips a month with a video editor, chat, e-mail and YouTube.'], size=16)
notes(s, 'Kể cách làm hiện nay: bốn người làm tay nối tiếp nhau, trao đổi qua chat và email. '
         'Chưa nói vấn đề, chưa nói giải pháp. Nguồn: Report 1 mục 3 và đơn đăng ký đề tài mục 3.2.')

# 03 Problems (four cards in a 2 x 2 grid) -----------------------------------------------------------
s = T[2]
set_title(s, 'Four problems keep clips slow, unchecked and outside the curriculum')
cards = [
    ('PB-01  Production is slow and manual',
     ['Cause: every scene is animated by hand; narration is re-recorded for each fix',
      'Impact: a few clips a month; small corrections are skipped',
      'Evidence: register 3.2 a; five existing tools compared (Report 1)']),
    ('PB-02  Review leaves no record',
     ['Cause: scripts and cuts are reviewed over chat and e-mail, without versions',
      'Impact: nobody can show which version was approved, or by whom',
      'Evidence: register 3.2 a']),
    ('PB-03  Nothing is checked before publishing',
     ['Cause: no check of duration, caption sync, text overflow or contrast',
      'Impact: errors reach viewers and are fixed only after they notice',
      'Evidence: register 3.2 a and d']),
    ('PB-04  STEM content is not tied to the curriculum',
     ['Cause: a clip has no grade, outcomes or MoET STEM guidance',
      'Impact: a reviewer cannot judge whether it is STEM for that grade',
      'Evidence: Review 2 feedback (03/11/2026); Letters 909, 3089']),
]
rect1, head1, body1 = shp(s, 5), shp(s, 6), shp(s, 7)
rect2, head2, body2 = shp(s, 8), shp(s, 9), shp(s, 10)
groups = [(rect1, head1, body1), (rect2, head2, body2),
          (clone_shape(s, rect1), clone_shape(s, head1), clone_shape(s, body1)),
          (clone_shape(s, rect2), clone_shape(s, head2), clone_shape(s, body2))]
for i, ((r, h, b), (title, body)) in enumerate(zip(groups, cards)):
    x = 0.60 if i % 2 == 0 else 6.84
    y = 2.0 if i < 2 else 4.45
    move(r, x, y, 5.89, 2.3)
    move(h, x + 0.25, y + 0.12, 5.4, 0.45)
    move(b, x + 0.25, y + 0.6, 5.4, 1.65)
    set_lines(h, [title], size=16)
    set_lines(b, body, size=12.5)
notes(s, 'Mỗi vấn đề: nguyên nhân, hậu quả, nguồn. Không nói giải pháp ở slide này. '
         'Nói thẳng: bằng chứng là định tính (đơn đăng ký, so sánh 5 công cụ, góp ý Review 2), nhóm chưa có khảo sát định lượng.')

# 04 Proposed solution -------------------------------------------------------------------------------
s = T[3]
set_title(s, 'One role-based lifecycle answers each problem')
gf = next(x for x in s.shapes if x.has_table)
fill_table(gf, [
    ['PB-01', 'Remotion templates render scenes from data; Vietnamese TTS narration', 'A correction is a re-render, not a re-edit; one visual style'],
    ['PB-02', 'Script versions, review comments, approvals recorded with the reviewer', 'Every published clip has an approved script and an approved video'],
    ['PB-03', 'Automated pre-publish QA; publishing refused when QA fails', 'No clip is published without a passing QA report'],
    ['PB-04', 'STEM catalogue per level, STEM brief, checks and rubric', 'Every STRICT-workspace clip states grade, outcomes and context'],
], size=14, widths=[1.4, 5.6, 5.13])
gf.top = Inches(1.95)
set_lines(shp(s, 6), ['In scope: WF-01 to WF-04, shown in order on the hosted system.   '
                      'Out of scope: mobile apps, TikTok and Facebook, live-action or 3D video, LMS grading, billing (LI-01 to LI-10).'], size=15)
move(shp(s, 6), y=4.75, h=0.9)
notes(s, 'Đọc bảng theo hàng: vấn đề → giải pháp → giá trị kỳ vọng. Nói rõ 4 workflow sẽ demo, và các giới hạn LI-01 đến LI-10 trong Report 1 mục 5.3.')

# 05 Actors --------------------------------------------------------------------------------------------
s = T[4]
set_title(s, 'Five roles work inside a workspace that an Admin sets up')
fill_table(next(x for x in s.shapes if x.has_table), [
    ['Writer', 'Teacher or content author', 'Create projects, write scenes with AI help, fill the STEM brief, submit'],
    ['Reviewer', 'Subject expert of the workspace', 'Approve or return scripts and clips with a reason; score the STEM rubric'],
    ['Producer', 'Motion or video producer', 'Edit the composition and narration, render, publish to library and YouTube'],
    ['Leader', 'A member with the leader flag', 'Assign roles, approve proposals and join requests, release edit leases'],
    ['Admin', 'Platform administrator', 'Provision accounts and workspaces, templates, STEM policies, AI budgets'],
], size=14, widths=[1.6, 3.3, 7.23])
notes(s, 'Mỗi actor: là ai, được làm gì. Danh sách khớp ma trận phân quyền ở Report 3 và context diagram. '
         'Hệ thống ngoài: Google đăng nhập, nhà cung cấp LLM, TTS, YouTube Data API. Leader là cờ trên một thành viên, không phải role riêng.')

# 06 Workflows (four cards) -------------------------------------------------------------------------------
s = T[5]
set_title(s, 'Four workflows carry a clip from team to publication')
wfs = [('WF-01  Set up a workspace team', ['Admin, Leader', 'Trigger: a new subject team', 'Result: Writer, Reviewer and Producer active']),
       ('WF-02  Write and approve a STEM script', ['Writer, Reviewer', 'Trigger: a new clip topic', 'Result: script APPROVED with a valid STEM brief']),
       ('WF-03  Produce and render a clip', ['Producer', 'Trigger: script approved', 'Result: 1080p MP4, video IN_QA']),
       ('WF-04  Review and publish a clip', ['Reviewer, Producer', 'Trigger: clip rendered', 'Result: PUBLISHED in the library and on YouTube'])]
trip = [(shp(s, 5), shp(s, 6), shp(s, 7)), (shp(s, 8), shp(s, 9), shp(s, 10)), (shp(s, 11), shp(s, 12), shp(s, 13))]
trip.append(tuple(clone_shape(s, x) for x in trip[2]))
cw = (12.13 - 3 * 0.3) / 4
for i, ((r, h, b), (title, body)) in enumerate(zip(trip, wfs)):
    x = 0.6 + i * (cw + 0.3)
    move(r, x, 2.0, cw, 3.6)
    move(h, x + 0.2, 2.2, cw - 0.4, 1.0)
    move(b, x + 0.2, 3.3, cw - 0.4, 2.2)
    set_lines(h, [title], size=16)
    set_lines(b, body, size=14)
notes(s, 'Mỗi workflow một câu từ trigger tới kết quả. Kết quả của workflow trước là đầu vào của workflow sau. Đây là 4 workflow sẽ demo ở slide 18 đến 21.')

# 07 Business flow -------------------------------------------------------------------------------------------
s = T[6]
set_title(s, 'A clip moves from Writer to Reviewer to Producer, with a rule at every hand-off')
for sid, lines in [(6, ['Writer', 'writes scenes and the STEM brief, then submits (BR-08, BR-ST01 to ST07)']),
                   (8, ['Reviewer', 'approves the script or returns it with a reason (BR-07, BR-30)']),
                   (11, ['Producer', 'builds the composition, narrates and renders (BR-09, BR-10)']),
                   (14, ['Result', 'clip approved, then published after QA and the STEM check (BR-13, BR-ST14)'])]:
    set_lines(shp(s, sid), lines, size=14, first_bold=True)
set_lines(shp(s, 16), ['Exceptions: a stale save answers 409; a failed render retries 3 times and returns to NOT_RENDERED; an open note or a failed QA blocks publishing.',
                       'Full swimlane activity diagrams of WF-01 to WF-04: Report 3, section 3 (backup in Report 7).'], size=15)
notes(s, 'Trình bày: Nguyễn Việt Hoàng. Đi từ trái sang phải; tại mỗi chỗ chuyển giao chỉ vào mã BR. Sơ đồ hoạt động đầy đủ nằm ở Report 3.')

# 08 State machine -----------------------------------------------------------------------------------------------
s = T[7]
set_title(s, 'Two linked lifecycles: the script and the video')
remove(s, 6)
place(s, os.path.join(DIA, 'r3-sm-script.png'), 0.8, 2.2, 6.9, 4.35)
place(s, os.path.join(DIA, 'r3-sm-video.png'), 7.9, 2.15, 4.7, 4.45)
notes(s, 'Bên trái: vòng đời kịch bản DRAFT → IN_REVIEW → APPROVED hoặc CHANGE_REQUESTED. Bên phải: vòng đời video NOT_RENDERED → RENDERING → IN_QA → APPROVED → PUBLISHED. '
         'Nhấn vào guard: phiên bản đã nộp không sửa được (BR-06), không ai tự duyệt nội dung của mình (BR-30), không publish khi QA lỗi (BR-ST14). '
         'Chuyển trạng thái bị cấm có test riêng: TR-12 đến TR-18.')

# 09 Architecture -------------------------------------------------------------------------------------------------
s = T[8]
set_title(s, 'Four services around one core API that owns every rule')
remove(s, 6)
rect = shp(s, 5)
move(rect, 0.6, 2.0, 12.13, 3.85)
place(s, os.path.join(DIA, 'r4-component.png'), 0.75, 2.1, 11.83, 3.65)
side = shp(s, 7)
move(side, 0.6, 5.95, 12.13, 0.95)
set_lines(side, ['The core API checks role and workspace on every endpoint (BR-20); the render worker and AI service are separate and called with a service key.',
                 'ADR-01: Remotion in a separate worker, so preview and render share code, at the cost of an asynchronous callback. ADR-04: free hosting tiers; the team machine is a single point of failure (deployment view: backup slide 32).'], size=13)
notes(s, 'Trình bày: Trần Nguyễn Hoàng Lê. Đi theo đường dữ liệu: web (Vercel) → core API (Render.com) → PostgreSQL (Supabase); render worker, AI service và MinIO chạy Docker trên máy của nhóm, nối qua Tailscale Funnel. '
         'Đọc ADR-01 và đánh đổi của nó; ADR-04 là lý do hệ thống phụ thuộc một máy (giới hạn ở slide 24).')

# 10 Technology -------------------------------------------------------------------------------------------------------
s = T[9]
set_title(s, 'Each technology and its job')
fill_table(next(x for x in s.shapes if x.has_table), [
    ['Frontend', 'React 18, TypeScript, Vite, Tailwind CSS', 'Role studios, Admin portal, media library'],
    ['Video', 'Remotion 4.0 (Player, renderer), KaTeX', 'Scene templates, preview, rendering, formulas'],
    ['Backend', 'Java 17, Spring Boot 3.2, Spring Security (JWT), JPA, Flyway', 'Core API, authorization, persistence, migrations'],
    ['Render worker', 'Node.js 22, Express; FPT.AI, Google or Vbee TTS', 'Render queue, narration, status callback'],
    ['AI', 'Python FastAPI, LangChain, gpt-4o-mini and gpt-4.1, faster-whisper', 'Drafting, grounded suggestions, caption alignment'],
    ['Data', 'PostgreSQL 17 (Supabase), MinIO (S3 API)', 'Relational data, MP4 and media storage'],
    ['DevOps and test', 'Docker, GitHub Actions, Vercel, Render.com; JUnit 5, Vitest, Playwright, k6', 'Build, CI, hosting; unit, API, E2E and load tests'],
], size=13, widths=[2.0, 5.6, 4.53])
notes(s, 'Trình bày: Trần Nguyễn Hoàng Lê. Đi nhanh từng nhóm; dừng ở Remotion (video dựng từ dữ liệu bằng React, ADR-01) và LangChain với output có schema (ADR-03). Chỉ nêu công nghệ đã dùng thật.')

# 11 UI -------------------------------------------------------------------------------------------------------------------------
s = T[10]
set_title(s, 'One studio per role, reached from the pipeline board')
image_in_box(s, 5, 6, os.path.join(DIA, 'r3-screenflow.png'))
set_lines(shp(s, 7), ['• Pipeline board UI-04 shows every project by status',
                      '• Writer UI-06, Reviewer UI-08 and Producer UI-10 studios; the Admin portal UI-13 is separate',
                      '• Review 2 asked for STEM to be visible: the STEM brief panel was added to the Writer studio',
                      '• 20 screens, UI-01 to UI-20 (Report 3)'], size=13)
notes(s, 'Trình bày: Phan Phước Long Trì. Trình bày cấu trúc điều hướng theo vai trò. Phản hồi người dùng làm thay đổi thiết kế: góp ý Review 2 (03/11/2026) về STEM dẫn tới panel STEM brief và 6 bước bài học.')

# 12 Sequence ----------------------------------------------------------------------------------------------------------------------
s = T[11]
set_title(s, 'Approve and publish: every refusal happens on the server')
image_in_box(s, 5, 6, os.path.join(DIA, 'r4-seq-publish.png'))
set_lines(shp(s, 7), ['• An open note blocks approval with 400 (BR-13)',
                      '• QA runs again at publish time; a FAIL finding answers 409 (BR-ST14)',
                      '• Each target is published once (BR-14)',
                      '• The YouTube upload is asynchronous: PENDING, then UPLOADED or FAILED'], size=13)
notes(s, 'Trình bày: Phan Thế Trung. Đi theo thứ tự message; chỉ vào ba nhánh lỗi: còn ghi chú mở, QA lỗi, publish trùng target. Đây là luồng demo ở slide 21.')

# 13 Class ------------------------------------------------------------------------------------------------------------------------------
s = T[12]
set_title(s, 'Business rules live in the services, guarded by WorkspaceAccess')
image_in_box(s, 5, 6, os.path.join(DIA, 'r4-class-core.png'))
notes(s, 'Trình bày: Nguyễn Việt Hoàng. Chỉ các class cốt lõi. WorkspaceAccess kiểm quyền trên mọi endpoint (BR-20, BR-30); ScriptService giữ BR-05 đến BR-10; RenderService BR-09; PublishService BR-14, BR-ST14. Tên class khớp mã nguồn STEMotion_BE.')

# 14 Conceptual ERD ------------------------------------------------------------------------------------------------------------------------
s = T[13]
set_title(s, 'The business entities and how they relate')
erd = os.path.join(DIA, 'r4-erd-conceptual-slide.png')
im = Image.open(os.path.join(DIA, 'r4-erd-conceptual.png'))
im.crop((0, 0, im.width, int(im.height * 0.855))).save(erd)
image_in_box(s, 5, 6, erd, pad=0.08)
set_lines(shp(s, 7), ['• A workspace holds clip projects; a project owns script versions',
                      '• An approved version has one composition of scenes built from templates',
                      '• A composition triggers render jobs; a job produces one clip',
                      '• A clip is published as publications with a frozen learning card',
                      '• A STEM brief describes a version and cites sources and outcomes'], size=13)
notes(s, 'Trình bày: Nguyễn Việt Hoàng. Đọc mỗi quan hệ thành một câu nghiệp vụ. Màu xanh lá: luồng nội dung; màu cam: miền STEM thêm sau Review 2.')

# 15 Logical / physical ------------------------------------------------------------------------------------------------------------------------
s = T[14]
set_title(s, 'The lifecycle is enforced by the database as well')
fill_table(next(x for x in s.shapes if x.has_table), [
    ['id', 'VARCHAR(36)', 'PRIMARY KEY'],
    ['script_status', 'VARCHAR(30)', 'CHECK IN (DRAFT, IN_REVIEW, APPROVED, CHANGE_REQUESTED)'],
    ['video_status', 'VARCHAR(30)', 'CHECK IN (NOT_RENDERED, RENDERING, IN_QA, APPROVED, PUBLISHED)'],
    ['workspace_id', 'VARCHAR(36)', 'NOT NULL, FK → workspaces ON DELETE CASCADE'],
    ['owner_id', 'VARCHAR(36)', 'NOT NULL, FK → users'],
], size=14, widths=[3.0, 2.2, 6.93], header=['clip_projects · PostgreSQL 17', 'Type', 'Constraint'])
set_lines(shp(s, 6), ['Rule in the database: compositions.script_version_id is UNIQUE, so an approved version has exactly one composition.   '
                      '39 tables from Flyway migrations V1 to V28; full schema in Report 4.'], size=14)
move(shp(s, 6), y=4.6, h=0.9)
notes(s, 'Trình bày: Nguyễn Việt Hoàng. Một bảng tiêu biểu từ logic sang vật lý; nhấn vào CHECK cho trạng thái và UNIQUE giữ quy tắc một composition cho mỗi phiên bản đã duyệt. Schema đầy đủ ở Report 4 và phụ lục.')

# 16 Traceability -------------------------------------------------------------------------------------------------------------------------------
s = T[15]
set_title(s, 'Each requirement traced to screen, class, table and test')
fill_table(next(x for x in s.shapes if x.has_table), [
    ['FR-13 Autosave with revision; 409 when stale (BR-10)', 'UI-06 Writer Studio', 'ScriptService', 'script_versions, scenes', 'TC-015 to 021; TC-145 (NFR-04)'],
    ['FR-32 Render; one job per project (BR-09)', 'UI-10 Producer Studio', 'RenderService', 'render_jobs, clips', 'TC-050 to 056; TC-129, TC-138'],
    ['FR-39 Publish once per target after QA (BR-14, BR-ST14)', 'UI-11 Publish', 'PublishService', 'publications', 'TC-071 to 077; TC-134, TC-140'],
    ['FR-64 STEM brief with context and S-T-E-M (BR-ST04 to ST06)', 'UI-06 Writer Studio', 'StemService', 'stem_briefs', 'TC-099 to 105'],
], size=13, widths=[4.4, 2.0, 1.9, 2.0, 1.83])
notes(s, 'Trình bày: Phan Thế Trung. Đọc một hàng từ trái sang phải để chứng minh thiết kế nhất quán, ví dụ FR-39 → màn hình Publish → PublishService → bảng publications → TC-134 và TC-140. Bảng đầy đủ: Report 4 mục truy vết và Report 5.')

# 17 Demo plan (four boxes) ------------------------------------------------------------------------------------------------------------------------
s = T[21]
set_title(s, 'One clip, four workflows: each result feeds the next')
boxes = [(shp(s, 5), shp(s, 6)), (shp(s, 7), shp(s, 8)), (shp(s, 10), shp(s, 11))]
boxes.append((clone_shape(s, boxes[2][0]), clone_shape(s, boxes[2][1])))
cons = [shp(s, 9), shp(s, 12)]
cons.append(clone_shape(s, cons[1]))
bw = (12.13 - 3 * 0.45) / 4
texts = [['WF-01', 'Admin creates the team; Leader assigns roles', 'workspace'],
         ['WF-02', 'Writer drafts a KHTN 8 script; Reviewer approves', 'script version'],
         ['WF-03', 'Producer renders the 1080p clip', 'render job, clip'],
         ['WF-04', 'Reviewer approves; Producer publishes', 'publication, YouTube video']]
for i, ((r, t), lines) in enumerate(zip(boxes, texts)):
    x = 0.6 + i * (bw + 0.45)
    move(r, x, 2.3, bw, 2.0)
    move(t, x + 0.12, 2.3, bw - 0.24, 2.0)
    set_lines(t, lines, size=15, first_bold=True)
    if i < 3:
        move(cons[i], x + bw + 0.06, 3.3, 0.33, 0)
set_lines(shp(s, 13), ['Seed: STEM demo pack and the Test1 workspace · one account per role (passwords are not shown) · '
                       'reset: the smoke scripts clean up their rows · backup: CI end-to-end run and Report 6 screenshots'], size=15)
move(shp(s, 13), y=4.75, h=0.9)
notes(s, 'Trình bày: Nguyễn Việt Hoàng. Kể câu chuyện demo: kết quả của workflow trước là đầu vào của workflow sau. Dữ liệu mẫu cố định. '
         'Việc cần làm trước buổi bảo vệ: chạy thử 4 kịch bản ngoại lệ DS-01b đến DS-04b trên hệ thống thật và quay video dự phòng.')

# 18-21 Demo WF-01..WF-04 ------------------------------------------------------------------------------------------------------------------------------
demo = [
    (T[22], 'WF-01: an Admin builds a team that can produce a clip',
     ['Admin: a new subject team', 'UI-14 Create Workspace, UI-15 Members', 'BR-01 three roles covered; BR-02 only Admin changes members', 'Workspace with 3 ACTIVE members'],
     ['User mustChangePassword true → false; member role changed by the Leader',
      'Create without a PRODUCER: 400 missing [PRODUCER], nothing created. The Leader removes a member: 403 (DS-01b)',
      'DS-01a, DS-01b; wf01-team-setup.spec.ts in CI; TC-120, TC-008 to TC-014'],
     'Trình bày: Phan Phước Long Trì, tài khoản Admin rồi tài khoản Leader. Đi luồng chính, rồi cố ý tạo workspace thiếu PRODUCER để thấy lỗi 400 và Leader xóa thành viên để thấy 403. Video chỉ là dự phòng.'),
    (T[23], 'WF-02: a STEM script is written, checked and approved',
     ['Writer: a new KHTN 8 topic', 'UI-06 Writer Studio, UI-08 Reviewer Studio', 'BR-ST01 to ST07 brief in STRICT mode; BR-30 no self-approval', 'Script APPROVED'],
     ['Script DRAFT → IN_REVIEW → APPROVED',
      'Two tabs save from the same revision: 409 STALE_REVISION. Change request without a reason: 400 (DS-02b)',
      'Project 3be1421f on the hosted system (28/11/2026); TC-121; TC-125, TC-126'],
     'Trình bày: Nguyễn Việt Hoàng, tài khoản Writer rồi Reviewer. Cho AI gợi ý một cảnh, điền STEM brief, nộp; Reviewer chấm rubric và duyệt. Ngoại lệ: mở hai tab cùng lưu để thấy 409.'),
    (T[24], 'WF-03: the approved script becomes a 1080p clip',
     ['Script approved', 'UI-10 Producer Studio', 'BR-09 one render at a time; BR-11 measured durations', 'MP4 ready, video IN_QA'],
     ['Video NOT_RENDERED → RENDERING → IN_QA',
      'Worker stopped: FAILED after 3 retries, back to NOT_RENDERED. A second start while one runs: 409 (DS-03b)',
      'Render job 66b0bfa3 on the hosted system (28/11/2026); TC-122; TC-129, TC-130'],
     'Trình bày: Trần Nguyễn Hoàng Lê, tài khoản Producer. Kiểm tra máy render và TTS đang chạy trước khi demo; render mất khoảng 3 phút cho clip 25 giây, trong lúc chờ thì giải thích tiến độ và retry. Ngoại lệ: bấm render lần hai để thấy 409.'),
    (WF4, 'WF-04: the clip is approved and published after QA',
     ['Clip IN_QA', 'UI-08 Reviewer Studio, UI-11 Publish', 'BR-13 no open note; BR-ST14 QA and STEM pass; BR-14', 'PUBLISHED; private YouTube upload'],
     ['Video IN_QA → APPROVED → PUBLISHED',
      'Approve with an open note: 400. Publish to YouTube with the channel disconnected: refused with a reconnect message (DS-04b)',
      'Publication 0d70dcff, YouTube video hoxd5S1phco (28/11/2026); TC-123; TC-132, TC-134'],
     'Trình bày: Phan Thế Trung, tài khoản Reviewer rồi Producer. Thêm ghi chú theo mốc thời gian, thử duyệt khi ghi chú còn mở để thấy lỗi, giải quyết rồi duyệt; Producer xuất bản lên thư viện và YouTube (video để private vì app OAuth chưa được Google xác minh).'),
]
for s, title, flow, table, note in demo:
    set_title(s, title)
    for sid, line in zip((6, 8, 11, 14), flow):
        set_lines(shp(s, sid), [line], size=14)
    gf = next(x for x in s.shapes if x.has_table)
    for ri, val in enumerate(table):
        set_lines(gf.table.cell(ri, 1), [val], size=14)
    for ri in range(3):
        set_lines(gf.table.cell(ri, 0), [gf.table.cell(ri, 0).text], size=14)
    gf.table.columns[0].width = Inches(1.7)
    gf.table.columns[1].width = Inches(10.43)
    notes(s, note)

# 22 Testing --------------------------------------------------------------------------------------------------------------------------------------
s = T[25]
set_title(s, '149 test cases and four CI suites show the system works')
fill_table(next(x for x in s.shapes if x.has_table), [
    ['Component (unit)', 'Test Cases workbook; Unit Test workbook (18 functions)', '51 of 51; 206 of 206 passed'],
    ['Integration (API on PostgreSQL)', '64 test cases; BE CI run 46116448700: 658 tests', '64 of 64; 0 failed, 17 skipped (unused profiles)'],
    ['System (E2E, NFR)', 'Playwright CI run 46118025922 (34 + 3 YouTube); Edge, Firefox, Safari; NFR-01 to 08', '33 of 34; NFR-02 failed'],
    ['Front-end and worker unit', 'Vitest CI run 46118025923; render worker tests', '300 and 36 passed'],
    ['Demo on staging', '8 demo scenarios, DS-01a to DS-04b', '3 of 4 main passed; exceptions not yet run'],
], size=13, widths=[3.0, 5.4, 3.73])
set_lines(shp(s, 6), ['Pass rate 99.3 % (148 of 149) · 96 % automated in CI · open Critical 0, Major 0 (98 defects found, 98 closed)'], size=16)
move(shp(s, 6), y=4.7)
notes(s, 'Trình bày: Phan Thế Trung. Đọc bảng theo test level; số liệu lấy từ sheet Test Statistics của Report5_Test Cases.xlsx, lần chạy CI ngày 28/11/2026 trên main. '
         'Nói chủ động: NFR-02 chưa đạt (3 trên 5 lần render clip 60 đến 90 giây trên hệ thống thật vượt 5 phút: 305, 333, 390 giây; lần mới nhất 218 giây); NFR-01 đạt (p95 12,2 giây), NFR-07 đạt (16/16 origin lạ bị chặn), NFR-08 đạt trên Chromium, Edge, Firefox và Safari (Trung thử tay Firefox và Safari); kịch bản ngoại lệ trên staging chưa chạy, là ngưỡng duy nhất chưa đạt (cần ≥ 50 %). Mức độ nghiêm trọng của 98 defect chưa được ghi lại.')

# 23 Achievements --------------------------------------------------------------------------------------------------------------------------------------
s = T[26]
set_title(s, 'Each objective against its measured result')
fill_table(next(x for x in s.shapes if x.has_table), [
    ['OBJ-01 Clip without manual editing', '100 % rendered; 60 to 90 s clip ≤ 5 min', 'Partly met: all clips rendered from a composition; 2 of 5 hosted renders of 60 to 90 s clips within 5 min (218 to 390 s)', 'Render jobs, RUN-10'],
    ['OBJ-02 Traceable approvals', '0 unapproved publications; 0 silent overwrites', 'Met: approvals stored with the reviewer; stale saves answer 409', 'TC-134, TC-145'],
    ['OBJ-03 Check before publishing', '0 publications without a passing QA', 'Met: publishing refused when QA fails', 'TC-140; publication 0d70dcff'],
    ['OBJ-04 Tie STEM clips to the curriculum', '100 % of STRICT clips with brief, checks, card', 'Met on test data: hosted STEM smoke 15 of 15', 'smoke-stem.py, 28/11/2026'],
    ['OBJ-05 Whole lifecycle hosted', '4 of 4 workflows end to end', 'Partly met: 4 of 4 in CI; WF-02 to WF-04 on the hosted system', 'CI run 46118025922; DS-02a to 04a'],
], size=12.5, widths=[2.9, 2.9, 4.0, 2.33])
set_lines(shp(s, 6), ['Runs at stemotion.vercel.app (API on Render.com) · main: BE c469204, FE 5d4a2c8, RENDER b5c2073'], size=15)
move(shp(s, 6), y=5.75)
notes(s, 'Trình bày: Nguyễn Việt Hoàng. Đọc từng mục tiêu, kết quả đo và minh chứng. Chủ động nói hai mục tiêu mới đạt một phần: OBJ-01 (chỉ 2 trên 5 lần render clip 60 đến 90 giây xong trong 5 phút) và OBJ-05 (WF-01 chưa chạy lại trên hệ thống thật). '
         'Tag phát hành sẽ được tạo trước buổi bảo vệ.')

# 24 Limitations ----------------------------------------------------------------------------------------------------------------------------------------
s = T[27]
set_title(s, 'What the product does not do yet, and its effect')
fill_table(next(x for x in s.shapes if x.has_table), [
    ['Render worker and AI service run on one team machine', 'A restart stops rendering and AI; one render at a time', 'Deploy the worker image to a cloud container service and add workers behind the same render API'],
    ['YouTube OAuth app not verified by Google', 'Uploads stay private; the channel token expires after about 7 days', 'Submit the app for Google verification'],
    ['Render time misses NFR-02 (3 of 5 renders over 5 min); no teacher outside the team has used it', 'A teacher may wait over 5 minutes; usability is not proven', 'Profile the render stages and time new renders; a session with 3 teachers'],
], size=13, widths=[4.2, 3.7, 4.23])
notes(s, 'Trình bày: Trần Nguyễn Hoàng Lê. Nêu giới hạn trước khi bị hỏi: tác động và bước tiếp theo. Ngày 28/11/2026 máy của nhóm khởi động lại làm dừng render và AI, đó là bằng chứng của giới hạn thứ nhất.')

# 25 Conclusion ---------------------------------------------------------------------------------------------------------------------------------------------
s = T[28]
set_title(s, 'STEMotion makes every STEM clip traceable from script to publication')
set_lines(shp(s, 7), ['One role-based lifecycle replaces hand animation, chat review and unchecked publishing; each STEM clip carries a brief tied to curriculum outcomes.'], size=14)
set_lines(shp(s, 10), ['Four workflows run on the hosted system: a KHTN 8 clip went from script to a YouTube upload on 28/11/2026.'], size=14)
set_lines(shp(s, 13), ['149 test cases, 97 % passed; 658 back-end, 300 front-end and 37 browser tests green in CI; no open Critical or Major defect.'], size=14)
set_lines(shp(s, 14), ['stemotion.vercel.app   ·   github.com/STEMotion-Capstone-FALL-2026'], size=16)
notes(s, 'Trình bày: Nguyễn Việt Hoàng. Ba câu chốt theo ba ô, cảm ơn thầy hướng dẫn và hội đồng, mời hội đồng hỏi. Để slide này trên màn hình trong phần hỏi đáp.')

# 26 Appendix index and backup slides 27-31 -------------------------------------------------------------------------------------------------------------
backups = [
    ('Context: STEMotion and the systems it exchanges data with', os.path.join(DIA, 'context.png'), 'Which systems and people the product talks to'),
    ('Schedule: fourteen weeks, plan against actual', os.path.join(DIA, 'gantt.png'), 'Planning, milestones and delays'),
    ('STEM brief in the Writer studio', os.path.join(UG, '09_stem_brief.png'), 'How curriculum outcomes and S-T-E-M evidence are entered'),
    ('Render: queue, retries and status callback', os.path.join(DIA, 'r4-seq-render.png'), 'How a render job runs, fails and retries'),
    ('Collaboration extension: proposals, project team, edit lease', os.path.join(UG, 'grid_collab.png'), 'The extension added after the register (UC-29 to UC-34)'),
    ('Deployment: where each service runs', os.path.join(DIA, 'r4-deployment.png'), 'Hosting, ports and the Tailscale link to the team machine'),
]
s = T[29]
fill_table(next(x for x in s.shapes if x.has_table),
           [['%02d  %s' % (27 + i, b[0]), b[2]] for i, b in enumerate(backups)], size=14, widths=[6.6, 5.53])
notes(s, 'Không trình chiếu. Mỗi slide phụ lục trả lời một câu hỏi dự kiến; người phụ trách nắm vị trí slide: 27 và 28 Hoàng, 29 Lê, 30 Lê, 31 Hoàng, 32 Lê.')
for b, (title, img, _) in zip(BACK, backups):
    set_title(b, title)
    image_in_box(b, 5, 6, img, pad=0.1)
    notes(b, 'Slide dự phòng, chỉ mở khi hội đồng hỏi: ' + title + '.')

# order, delete research slides, renumber ----------------------------------------------------------------------------------------------------------------
order = T[:16] + T[21:25] + [WF4] + T[25:30] + BACK
lst = prs.slides._sldIdLst
ids = {prs.part.related_part(x.rId): x for x in list(lst)}
for r in T[16:21]:
    sid = ids[r.part]
    prs.part.drop_rel(sid.rId)
    lst.remove(sid)
for x in list(lst):
    lst.remove(x)
for sl in order:
    lst.append(ids[sl.part])

KICK = {17: 'DEMO  ·  17  Demo Plan', 18: 'DEMO  ·  18  Demo WF-01', 19: 'DEMO  ·  19  Demo WF-02', 20: 'DEMO  ·  20  Demo WF-03',
        21: 'DEMO  ·  21  Demo WF-04', 22: 'PROOF  ·  22  Testing', 23: 'PROOF  ·  23  Achievements',
        24: 'PROOF  ·  24  Limitations & Next Steps', 25: 'PROOF  ·  25  Conclusion', 26: 'APPENDIX  ·  26  Appendix'}
for n, sl in enumerate(order, 1):
    if n in KICK:
        kicker(sl, KICK[n])
    elif n > 26:
        kicker(sl, 'APPENDIX  ·  A%d  %s' % (n - 26, backups[n - 27][0].split(':')[0]))
    set_lines(by_name(sl, 'Slide number'), ['%02d' % n])
prs.save(OUT)
print('saved', OUT, len(prs.slides), 'slides')
