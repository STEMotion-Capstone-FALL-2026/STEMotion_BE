"""Overview conceptual ERD (Chen notation) on one page: every entity and relationship of the three pages of
tools/conceptual_erd.py, each entity once. Usage: erd_concept_overview.py <report-sources> out.drawio [seed] [iterations]"""
import html, json, math, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from sa_layout import Layout

RS = sys.argv[1]
OUT = sys.argv[2]
SEED = int(sys.argv[3]) if len(sys.argv) > 3 else 1
ITERS = int(sys.argv[4]) if len(sys.argv) > 4 else 150000

# read PAGES from conceptual_erd.py without running it (it needs arguments)
src = open(os.path.join(RS, 'tools', 'conceptual_erd.py'), encoding='utf-8').read()
PAGES = eval(re.search(r'^PAGES = (\[.*?^\])', src, re.S | re.M).group(1))
LOOK = {'team': ('#e1d5e7', '#9673a6'), 'content': ('#d5e8d4', '#5b9a4a'), 'stem': ('#ffe6cc', '#d79b00')}
TABLES = json.load(open(os.path.join(RS, 'schema', 'schema.json'), encoding='utf-8'))['tables']

ent, rel = {}, []
for _, entities, relations in PAGES:
    for e, (_, _, table, group) in entities.items():
        ent.setdefault(e, (table, group))
    for r in relations:
        if r not in rel:
            rel.append(r)
missing = [t for t, _ in ent.values() if not t.startswith('(') and t not in TABLES]
assert not missing, missing

W, H, DW, DH = 210, 62, 156, 62
DX, DY, NC, NR = 430, 220, 7, 6
slots = [(c * DX + W / 2, r * DY + H / 2) for r in range(NR) for c in range(NC)]
L = Layout({e: (W, H) for e in ent}, slots, [(a, b) for a, _, _, _, b in rel], mid=(DW, DH), margin=14, seed=SEED, length_weight=0.02)
cost = L.run(ITERS, log=lambda i, c: print(i, c, flush=True))
probs = L.problems()
print('final', round(cost), 'problems', len(probs))
for p in probs:
    print('  ', p)

cells = []


def vertex(value, style, x, y, w, h):
    cells.append(f'<mxCell id="c{len(cells) + 2}" value="{html.escape(value)}" style="{style}" vertex="1" parent="1">'
                 f'<mxGeometry x="{x:.0f}" y="{y:.0f}" width="{w:.0f}" height="{h:.0f}" as="geometry"/></mxCell>')


def line(x1, y1, x2, y2):
    cells.append(f'<mxCell id="c{len(cells) + 2}" style="endArrow=none;html=1;strokeColor=#444444;strokeWidth=1.5;" edge="1" parent="1">'
                 f'<mxGeometry relative="1" as="geometry"><mxPoint x="{x1:.0f}" y="{y1:.0f}" as="sourcePoint"/>'
                 f'<mxPoint x="{x2:.0f}" y="{y2:.0f}" as="targetPoint"/></mxGeometry></mxCell>')


def exit_point(cx, cy, tx, ty, w, h):
    dx, dy = tx - cx, ty - cy
    s = min((w / 2) / abs(dx) if dx else 1e9, (h / 2) / abs(dy) if dy else 1e9)
    return cx + dx * s, cy + dy * s


marks = []
for a, na, name, nb, b in rel:
    (xa, ya), (xb, yb) = L.pos[a], L.pos[b]
    mx, my = (xa + xb) / 2, (ya + yb) / 2
    line(xa, ya, xb, yb)          # drawn under the boxes and the diamond
    for (x, y), n, (tx, ty) in (((xa, ya), na, (xb, yb)), ((xb, yb), nb, (xa, ya))):
        d = math.hypot(tx - x, ty - y)
        ux, uy = (tx - x) / d, (ty - y) / d
        # first point of the line that is clear of the box by 20 px, then 13 px beside the line
        s = min((W / 2 + 20) / abs(ux) if abs(ux) > 1e-9 else 1e9, (H / 2 + 20) / abs(uy) if abs(uy) > 1e-9 else 1e9)
        px, py = -uy, ux
        if py > 0 or (abs(py) < 1e-9 and px < 0):
            px, py = -px, -py                 # always the upper (or right) side of the line
        marks.append((n, x + ux * s + px * 13, y + uy * s + py * 13))
    marks.append((name, mx, my))
for text, x, y in marks:
    if len(text) > 1:
        vertex(text, 'rhombus;whiteSpace=wrap;html=1;fillColor=#dae8fc;strokeColor=#6c8ebf;fontSize=13;spacing=6;', x - DW / 2, y - DH / 2, DW, DH)
for e, (table, group) in ent.items():
    fill, stroke = LOOK[group]
    x, y = L.pos[e]
    vertex(f'<b style="font-size:16px">{e}</b><br><span style="font-size:11px">{table}</span>',
           f'rounded=0;whiteSpace=wrap;html=1;fillColor={fill};strokeColor={stroke};strokeWidth=1.5;', x - W / 2, y - H / 2, W, H)
for text, x, y in marks:
    if len(text) == 1:
        vertex(f'<b>{text}</b>', 'text;html=1;align=center;verticalAlign=middle;fontSize=17;', x - 12, y - 12, 24, 24)
maxy = max(y for _, y in L.pos.values())
vertex('Rectangle: entity with its table. Diamond: relationship. 1 and N: how many at that end. Purple: people and team. '
       'Green: content. Orange: STEM framework.', 'text;html=1;align=left;fontSize=13;fontColor=#555555;', 0, maxy + H / 2 + 40, 1100, 24)
open(OUT, 'w', encoding='utf-8', newline='\n').write(
    '<mxfile host="app.diagrams.net"><diagram name="Conceptual ERD overview" id="erdall"><mxGraphModel grid="0" page="0"><root>'
    f'<mxCell id="0"/><mxCell id="1" parent="0"/>{"".join(cells)}</root></mxGraphModel></diagram></mxfile>\n')
print(len(ent), 'entities,', len(rel), 'relationships')
