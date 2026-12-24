"""Context diagram for STEMotion (Report 1, section 3). The system is one black box; the arrows carry data.
Usage: context_svg.py out.svg out.drawio"""
import html, sys

# name: (note, data into STEMotion, data out of STEMotion)
PEOPLE = {
    'Guest': ('a school that applies', 'application: school, team, people with role', 'answer by email'),
    'Leader': ('head of a workspace', 'members, decisions on proposals', 'proposals, join requests, progress'),
    'Writer': ('', 'curriculum outcome, scenes, STEM brief, Excel file', 'review notes, AI suggestions, STEM findings'),
    'Reviewer': ('', 'decisions with reasons, notes with files, scores', 'scripts and clips to review, changes, QA report'),
    'Producer': ('', 'scene layout, render and publish requests', 'preview, render progress, MP4 with file details'),
    'Admin': ('', 'decisions on applications, accounts, AI budget', 'applications, render queue, AI cost'),
    'Library user': ('teacher, team member', 'filters: subject, grade, outcome', 'published clips, learning cards, embed code'),
}
SYSTEMS = {
    'Google Identity': ('OAuth 2.0', 'verified Google identity', 'sign-in request'),
    'LLM provider': ('OpenAI by default', 'draft scenes and suggestions', 'prompt with the script and STEM brief'),
    'TTS provider': ('FPT.AI, Google Cloud TTS, Vbee', 'narration audio', 'narration text and voice'),
    'YouTube Data API': ('', 'video ID, upload status', 'MP4, title, description, privacy'),
    'Email service': ('Brevo', 'delivery status', 'invitation to sign in'),
}
BLUE, BROWN = '#1f4e79', '#7a3b00'
W, ROW, TOP, BOX_W, BOX_H = 1700, 132, 40, 250, 76
SYS_X, SYS_W = 710, 280
H = TOP + ROW * len(PEOPLE) + 50

# (x, y, w, h, title, note, kind), (x1, y1, x2, y2, colour), (x, y, text, colour)
boxes, arrows, labels = [], [], []
height = ROW * len(PEOPLE) - 20
boxes.append((SYS_X, TOP, SYS_W, height, 'STEMotion', 'STEM clip production platform', 'system'))
for group, kind, x, edge in ((PEOPLE, 'person', 30, SYS_X), (SYSTEMS, 'external', W - 30 - BOX_W, SYS_X + SYS_W)):
    step = height / len(group)
    for i, (name, (note, into, out)) in enumerate(group.items()):
        cy = TOP + step * (i + 0.5)
        boxes.append((x, cy - BOX_H / 2, BOX_W, BOX_H, name, note, kind))
        near = x + BOX_W if kind == 'person' else x
        arrows += [(near, cy - 15, edge, cy - 15, BLUE), (edge, cy + 15, near, cy + 15, BROWN)]
        labels += [((near + edge) / 2, cy - 22, into, BLUE), ((near + edge) / 2, cy + 34, out, BROWN)]
FOOT = 'Blue: data into STEMotion. Brown: data out of STEMotion. Rounded boxes: people. Dashed boxes: external systems.'
LOOK = {'system': ('#14233a', '#14233a', '#ffffff', '#cfd8e3', 22), 'person': ('#e8f1fb', BLUE, '#1f2d3d', '#1f2d3d', 14),
        'external': ('#f2f2f2', '#555555', '#1f2d3d', '#1f2d3d', 0)}


def svg():
    out = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" font-family="Segoe UI, Arial, sans-serif">',
           '<defs>' + ''.join(f'<marker id="{i}" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="8" markerHeight="8" orient="auto"><path d="M0,0 L10,5 L0,10 z" fill="{c}"/></marker>'
                              for i, c in (('i', BLUE), ('o', BROWN))) + f'</defs><rect width="{W}" height="{H}" fill="#fff"/>']
    for x1, y1, x2, y2, colour in arrows:
        out.append(f'<line x1="{x1}" y1="{y1:.0f}" x2="{x2}" y2="{y2:.0f}" stroke="{colour}" stroke-width="2" marker-end="url(#{"i" if colour == BLUE else "o"})"/>')
    for x, y, text, colour in labels:
        out.append(f'<text x="{x:.0f}" y="{y:.0f}" font-size="17" text-anchor="middle" fill="{colour}">{html.escape(text)}</text>')
    for x, y, w, h, title, note, kind in boxes:
        fill, line, ink, soft, radius = LOOK[kind]
        dash = ' stroke-dasharray="7 4"' if kind == 'external' else ''
        out.append(f'<rect x="{x}" y="{y:.0f}" width="{w}" height="{h:.0f}" rx="{radius}" fill="{fill}" stroke="{line}" stroke-width="2"{dash}/>')
        cx, cy, big = x + w / 2, y + h / 2, 34 if kind == 'system' else 22
        out.append(f'<text x="{cx}" y="{cy + (0 if note else 8):.0f}" font-size="{big}" font-weight="700" text-anchor="middle" fill="{ink}">{title}</text>')
        if note:
            out.append(f'<text x="{cx}" y="{cy + 24:.0f}" font-size="15" text-anchor="middle" fill="{soft}">{note}</text>')
    out.append(f'<text x="30" y="{H - 14}" font-size="14" fill="#555">{FOOT}</text></svg>')
    return '\n'.join(out) + '\n'


def drawio():
    cells = []
    def cell(value, style, geometry, kind='vertex'):
        cells.append(f'<mxCell id="c{len(cells) + 2}" value="{html.escape(value)}" style="{style}" {kind}="1" parent="1">{geometry}</mxCell>')
    for x1, y1, x2, y2, colour in arrows:
        cell('', f'endArrow=block;endFill=1;html=1;strokeWidth=2;strokeColor={colour};',
             f'<mxGeometry relative="1" as="geometry"><mxPoint x="{x1}" y="{y1:.0f}" as="sourcePoint"/><mxPoint x="{x2}" y="{y2:.0f}" as="targetPoint"/></mxGeometry>', 'edge')
    for x, y, text, colour in labels:
        cell(text, f'text;html=1;align=center;verticalAlign=middle;fontSize=16;fontColor={colour};', f'<mxGeometry x="{x - 210:.0f}" y="{y - 18:.0f}" width="420" height="24" as="geometry"/>')
    for x, y, w, h, title, note, kind in boxes:
        fill, line, ink, _, radius = LOOK[kind]
        cell(f'<b style="font-size:{32 if kind == "system" else 21}px">{title}</b>' + (f'<br>{note}' if note else ''),
             f'rounded={int(radius > 0)};whiteSpace=wrap;html=1;fillColor={fill};strokeColor={line};fontColor={ink};strokeWidth=2;fontSize=14;'
             + ('dashed=1;' if kind == 'external' else 'arcSize=6;' if kind == 'system' else 'arcSize=18;'),
             f'<mxGeometry x="{x}" y="{y:.0f}" width="{w}" height="{h:.0f}" as="geometry"/>')
    cell(FOOT, 'text;html=1;align=left;fontSize=14;fontColor=#555555;', f'<mxGeometry x="30" y="{H - 36}" width="900" height="24" as="geometry"/>')
    return ('<mxfile host="app.diagrams.net"><diagram name="Context diagram" id="context"><mxGraphModel grid="0" page="0"><root><mxCell id="0"/><mxCell id="1" parent="0"/>'
            + ''.join(cells) + '</root></mxGraphModel></diagram></mxfile>\n')


open(sys.argv[1], 'w', encoding='utf-8', newline='\n').write(svg())
open(sys.argv[2], 'w', encoding='utf-8', newline='\n').write(drawio())
