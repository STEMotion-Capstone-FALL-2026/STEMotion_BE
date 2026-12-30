"""Overview class diagram on one page: every class of diagrams/r4-class-core.mmd and every relation between them.
The classes show their name only (their attributes and operations are on the two detailed pages of Report 4).
Usage: class_overview.py <report-sources> out.drawio [seed] [iterations]"""
import html, math, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from sa_layout import Layout

RS, OUT = sys.argv[1], sys.argv[2]
SEED = int(sys.argv[3]) if len(sys.argv) > 3 else 1
ITERS = int(sys.argv[4]) if len(sys.argv) > 4 else 150000
src = open(os.path.join(RS, 'diagrams', 'r4-class-core.mmd'), encoding='utf-8').read()
classes = re.findall(r'^\s*class (\w+)', src, re.M)
rels = []
for m in re.finditer(r'^\s*(\w+)\s*(?:"([^"]+)")?\s*(-->|\.\.>)\s*(?:"([^"]+)")?\s*(\w+)\s*:\s*(.+)$', src, re.M):
    a, ma, arrow, mb, b, label = m.groups()
    rels.append((a, ma, arrow, mb, b, label.strip()))
assert all(a in classes and b in classes for a, _, _, _, b, _ in rels), 'relation to an unknown class'
is_service = lambda c: c.endswith(('Service', 'Access', 'Guard', 'Effects'))

W, H = 250, 64
MW, MH = 180, 46
DX, DY, NC, NR = 460, 200, 7, 6
slots = [(c * DX + W / 2, r * DY + H / 2) for r in range(NR) for c in range(NC)]
L = Layout({c: (W, H) for c in classes}, slots, [(a, b) for a, _, _, _, b, _ in rels], mid=(MW, MH), margin=12, seed=SEED, length_weight=0.02)
cost = L.run(ITERS, log=lambda i, c: print(i, c, flush=True))
probs = L.problems()
print('final', round(cost), 'problems', len(probs))
for p in probs:
    print('  ', p)

cells, ids = [], {}


def vertex(key, value, style, x, y, w, h):
    i = f'c{len(cells) + 2}'
    if key:
        ids[key] = i
    cells.append(f'<mxCell id="{i}" value="{html.escape(value)}" style="{style}" vertex="1" parent="1">'
                 f'<mxGeometry x="{x:.0f}" y="{y:.0f}" width="{w:.0f}" height="{h:.0f}" as="geometry"/></mxCell>')
    return i


def wrap(t, n=24):
    out, cur = [], ''
    for w in t.split(' '):
        if cur and len(cur) + 1 + len(w) > n:
            out.append(cur)
            cur = w
        else:
            cur = (cur + ' ' + w).strip()
    return '<br>'.join(out + [cur])


for c in classes:
    x, y = L.pos[c]
    head = ('<i>«service»</i><br>' if is_service(c) else '') + f'<b>{c}</b>'
    fill = 'fillColor=#fff2cc;strokeColor=#b38600;' if is_service(c) else 'fillColor=#dae8fc;strokeColor=#6c8ebf;'
    vertex(c, head, 'rounded=0;whiteSpace=wrap;html=1;fontSize=15;' + fill, x - W / 2, y - H / 2, W, H)
for a, ma, arrow, mb, b, label in rels:
    dashed = arrow == '..>'
    style = ('endArrow=open;endFill=0;endSize=12;html=1;strokeColor=#333333;fontSize=13;labelBackgroundColor=#ffffff;'
             + ('dashed=1;' if dashed else ''))
    e = f'c{len(cells) + 2}'
    cells.append(f'<mxCell id="{e}" value="{html.escape(wrap(label))}" style="{style}" edge="1" parent="1" source="{ids[a]}" '
                 f'target="{ids[b]}"><mxGeometry relative="1" as="geometry"/></mxCell>')
    (xa, ya), (xb, yb) = L.pos[a], L.pos[b]
    d = math.hypot(xb - xa, yb - ya)
    ux, uy = (xb - xa) / d, (yb - ya) / d
    for (x, y), m, sx, sy in (((xa, ya), ma, ux, uy), ((xb, yb), mb, -ux, -uy)):
        if not m:
            continue
        s = min((W / 2 + 18) / abs(sx) if abs(sx) > 1e-9 else 1e9, (H / 2 + 18) / abs(sy) if abs(sy) > 1e-9 else 1e9)
        px, py = -sy, sx
        if py > 0 or (abs(py) < 1e-9 and px < 0):
            px, py = -px, -py
        cx, cy = x + sx * s + px * 14, y + sy * s + py * 14
        vertex(None, m, 'text;html=1;align=center;verticalAlign=middle;fontSize=14;fontStyle=1;', cx - 20, cy - 11, 40, 22)
maxy = max(y for _, y in L.pos.values())
vertex(None, 'Blue: domain entity. Yellow «service»: a service and the business rules it enforces. Solid line with arrow: association '
       'with multiplicities. Dashed arrow: dependency (the service uses or guards the class). Attributes and operations: Report 4, '
       'class diagram pages 1 and 2.', 'text;html=1;align=left;fontSize=13;fontColor=#555555;whiteSpace=wrap;', 0, maxy + H / 2 + 40, 1500, 40)
open(OUT, 'w', encoding='utf-8', newline='\n').write(
    '<mxfile host="app.diagrams.net"><diagram name="Class diagram overview" id="clsall"><mxGraphModel grid="0" page="0"><root>'
    f'<mxCell id="0"/><mxCell id="1" parent="0"/>{"".join(cells)}</root></mxGraphModel></diagram></mxfile>\n')
print(len(classes), 'classes,', len(rels), 'relations')
