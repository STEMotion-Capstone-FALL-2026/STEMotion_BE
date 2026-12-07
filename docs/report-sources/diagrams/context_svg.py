"""Context diagram for STEMotion (Report 1, section 3). System = one black box; arrows carry data."""
import math, sys

W, H = 1700, 1060
CX, CY, BW, BH = 850, 530, 300, 150

people = {  # name: (x, y)
    'Writer': (190, 200), 'Reviewer': (190, 530), 'Producer': (190, 860),
    'Admin': (850, 85), 'Library user\n(teacher, team member)': (850, 980),
}
systems = {
    'Google Identity\n(OAuth 2.0)': (1510, 130), 'LLM provider\n(OpenAI by default)': (1510, 395),
    'TTS provider\n(FPT.AI, Google Cloud TTS, Vbee)': (1510, 665), 'YouTube Data API': (1510, 930),
}
# (entity, data into STEMotion, data out of STEMotion)
flows = [
    ('Writer', 'scenes, narration text, STEM brief', 'review comments, AI suggestions, STEM findings'),
    ('Reviewer', 'approval decisions, comments, rubric scores', 'scripts and clips to review, QA report'),
    ('Producer', 'scene edits, render and publish requests', 'preview, render progress, MP4 clip'),
    ('Admin', 'accounts, Google whitelist, workspaces, STEM catalogue, templates, AI budgets', 'render queue, job success rate, AI cost'),
    ('Library user\n(teacher, team member)', 'level, grade and outcome filters', 'published clips, learning cards, LMS embed codes'),
    ('Google Identity\n(OAuth 2.0)', 'verified Google identity', 'sign-in request'),
    ('LLM provider\n(OpenAI by default)', 'draft scenes and suggestions', 'prompt with script and STEM brief'),
    ('TTS provider\n(FPT.AI, Google Cloud TTS, Vbee)', 'narration audio', 'narration text and voice'),
    ('YouTube Data API', 'video ID and upload status', 'MP4 file, title, description; withdrawn video set private'),
]
EW, EH = 260, 82
out = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" font-family="Segoe UI, Arial, sans-serif">',
       '<defs><marker id="a" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="9" markerHeight="9" orient="auto-start-reverse"><path d="M0,0 L10,5 L0,10 z" fill="#333"/></marker></defs>',
       f'<rect width="{W}" height="{H}" fill="#ffffff"/>']

def edge_point(x0, y0, w, h, tx, ty):
    dx, dy = tx - x0, ty - y0
    s = min((w / 2) / abs(dx) if dx else 1e9, (h / 2) / abs(dy) if dy else 1e9)
    return x0 + dx * s, y0 + dy * s

def label(x, y, text, color):
    lines = text.split('\n')
    w = max(len(l) for l in lines) * 8.5 + 12
    h = 21 * len(lines) + 6
    out.append(f'<rect x="{x - w / 2:.0f}" y="{y - h / 2:.0f}" width="{w:.0f}" height="{h}" rx="4" fill="#ffffff" fill-opacity="0.93"/>')
    for i, l in enumerate(lines):
        out.append(f'<text x="{x:.0f}" y="{y - h / 2 + 19 + i * 21:.0f}" font-size="17" text-anchor="middle" fill="{color}">{l}</text>')

def wrap(t, n=34):
    words, lines, cur = t.split(), [], ''
    for wd in words:
        if len(cur) + len(wd) + 1 > n and cur:
            lines.append(cur); cur = wd
        else:
            cur = (cur + ' ' + wd).strip()
    lines.append(cur)
    return '\n'.join(lines)

pos = {**people, **systems}
for name, inn, outt in flows:
    ex, ey = pos[name]
    ang = math.atan2(CY - ey, CX - ex)
    nx, ny = -math.sin(ang), math.cos(ang)  # normal
    for k, (txt, to_sys, col) in enumerate([(inn, True, '#1f4e79'), (outt, False, '#7a3b00')]):
        off = 13 if k == 0 else -13
        ax, ay = edge_point(ex, ey, EW, EH, CX, CY)
        bx, by = edge_point(CX, CY, BW, BH, ex, ey)
        ax, ay, bx, by = ax + nx * off, ay + ny * off, bx + nx * off, by + ny * off
        x1, y1, x2, y2 = (ax, ay, bx, by) if to_sys else (bx, by, ax, ay)
        out.append(f'<line x1="{x1:.0f}" y1="{y1:.0f}" x2="{x2:.0f}" y2="{y2:.0f}" stroke="{col}" stroke-width="2" marker-end="url(#a)"/>')
        t = 0.5
        mx, my = ax + (bx - ax) * t, ay + (by - ay) * t
        side = 1 if k == 0 else -1
        vertical = abs(math.cos(ang)) < 0.35
        if name == 'Admin':
            my -= 95
        if vertical:
            label(mx + side * 150, my, wrap(txt, 30), col)
        else:
            yt = name == 'YouTube Data API'
            label(mx + nx * 30 * side + (40 if yt else 0), my + ny * 30 * side + (25 if yt else 0), wrap(txt, 22 if yt else 34), col)

for name, (x, y) in people.items():
    out.append(f'<rect x="{x - EW / 2}" y="{y - EH / 2}" width="{EW}" height="{EH}" rx="16" fill="#e8f1fb" stroke="#1f4e79" stroke-width="2"/>')
    lines = name.split('\n')
    for i, l in enumerate(lines):
        out.append(f'<text x="{x}" y="{y - (len(lines) - 1) * 10 + 6 + i * 20}" font-size="{22 if i == 0 else 16}" font-weight="{700 if i == 0 else 400}" text-anchor="middle" fill="#1f2d3d">{l}</text>')
for name, (x, y) in systems.items():
    out.append(f'<rect x="{x - EW / 2}" y="{y - EH / 2}" width="{EW}" height="{EH}" fill="#f2f2f2" stroke="#555" stroke-width="2" stroke-dasharray="7 4"/>')
    lines = name.split('\n')
    out.append(f'<text x="{x}" y="{y - EH / 2 + 17}" font-size="12" text-anchor="middle" fill="#555">«external system»</text>')
    for i, l in enumerate(lines):
        out.append(f'<text x="{x}" y="{y - 2 + i * 19}" font-size="{21 if i == 0 else 15}" font-weight="{700 if i == 0 else 400}" text-anchor="middle" fill="#1f2d3d">{l}</text>')
out.append(f'<rect x="{CX - BW / 2}" y="{CY - BH / 2}" width="{BW}" height="{BH}" rx="22" fill="#14233a" stroke="#14233a"/>')
out.append(f'<text x="{CX}" y="{CY - 6}" font-size="30" font-weight="700" text-anchor="middle" fill="#ffffff">STEMotion</text>')
out.append(f'<text x="{CX}" y="{CY + 26}" font-size="15" text-anchor="middle" fill="#cfd8e3">STEM clip production platform</text>')
out.append(f'<text x="24" y="{H - 18}" font-size="13" fill="#555">Blue arrows: data into STEMotion. Brown arrows: data out of STEMotion. Rounded boxes: user roles. Dashed boxes: external systems.</text>')
out.append('</svg>')
open(sys.argv[1], 'w', encoding='utf-8').write('\n'.join(out))
