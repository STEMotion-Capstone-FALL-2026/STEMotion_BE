"""Overview use case diagram of STEMotion: all use cases and actors of tools/use_cases.py on one page.
The places of the use cases and actors are searched (simulated annealing) so that no two lines cross, no line runs
through a use case or an actor, and the lines stay short. Usage: uc_overview.py <report-sources/tools> out.drawio [seed] [iterations]"""
import html, math, os, random, sys

sys.path.insert(0, sys.argv[1])
import use_cases as U
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from sa_layout import Layout

OUT = sys.argv[2]
SEED = int(sys.argv[3]) if len(sys.argv) > 3 else 1
ITERS = int(sys.argv[4]) if len(sys.argv) > 4 else 400000

UC = U.UC
REL = []
for page in U.PAGES:
    for r in page[6]:
        if r not in REL:
            REL.append(r)
ACTORS = ['Guest', 'Authorized User', 'Writer', 'Reviewer', 'Producer', 'Leader', 'Admin']
ROLES = ['Writer', 'Reviewer', 'Producer', 'Leader', 'Admin']          # generalise to Authorized User

EW, EH = 200, 60                 # use case ellipse
CP, RP = 250, 100                # column and row pitch (odd columns half a row lower)
NC = int(sys.argv[5]) if len(sys.argv) > 5 else 12
NR = int(sys.argv[6]) if len(sys.argv) > 6 else 12
PAD, TITLE = 40, 56
BW = PAD * 2 + (NC - 1) * CP + EW
BH = TITLE + PAD + (NR - 1) * RP + RP / 2 + EH + PAD
AW, AH = 40, 80                  # actor figure (label below)
GAP = 200                        # actor distance from the boundary

slots, side_of = [], {}
for c in range(NC):
    for r in range(NR):
        slots.append((PAD + c * CP + EW / 2, TITLE + PAD + r * RP + (RP / 2 if c % 2 else 0) + EH / 2))
spots = {'top': [(PAD + c * CP + EW / 2, -GAP) for c in range(NC)],
         'left': [(-GAP, TITLE + PAD + r * RP + EH / 2) for r in range(NR)],
         'right': [(BW + GAP, TITLE + PAD + r * RP + EH / 2) for r in range(NR)],
         'bottom': [(PAD + c * CP + EW / 2, BH + GAP) for c in range(NC)]}
dom = {}
for side, pts in spots.items():
    dom[side] = []
    for p in pts:
        side_of[len(slots)] = side
        dom[side].append(len(slots))
        slots.append(p)
role_dom = dom['left'] + dom['right'] + dom['bottom']
domain = {'Authorized User': dom['top'], 'Guest': dom['left']} | {a: role_dom for a in ROLES}

edges, kinds = [], []
for n, (_, actors, _, _) in UC.items():
    for a in actors.split(','):
        edges.append((a.strip(), f'UC{n}'))
        kinds.append('assoc')
for a, b, kind in REL:
    edges.append((f'UC{a}', f'UC{b}'))
    kinds.append(kind)
sizes = {f'UC{n}': (EW, EH) for n in UC} | {a: (AW + 80, AH + 50) for a in ACTORS}
L = Layout(sizes, slots, edges, margin=8, seed=SEED, length_weight=0.01, ellipse=[f'UC{n}' for n in UC], domain=domain)
cost = L.run(ITERS, t0=600, t1=0.3, log=lambda i, c: print(i, c, flush=True))
probs = L.problems()
print('final cost', round(cost), 'problems', len(probs))
for p in probs:
    print('  ', p)
pos = L.pos
actor_spot = {a: (side_of[L.slot[a]], dom[side_of[L.slot[a]]].index(L.slot[a])) for a in ACTORS}
segs = [(a, b, k) for (a, b), k in zip(edges, kinds)]

# ---- draw.io ----
cells = []
ids = {}


def vertex(key, value, style, x, y, w, h):
    i = f'c{len(cells) + 2}'
    ids[key] = i
    cells.append(f'<mxCell id="{i}" value="{html.escape(value)}" style="{style}" vertex="1" parent="1">'
                 f'<mxGeometry x="{x:.0f}" y="{y:.0f}" width="{w:.0f}" height="{h:.0f}" as="geometry"/></mxCell>')


def edge(a, b, style, label='', points=()):
    via = ''.join(f'<mxPoint x="{x:.0f}" y="{y:.0f}"/>' for x, y in points)
    via = f'<Array as="points">{via}</Array>' if via else ''
    cells.append(f'<mxCell id="c{len(cells) + 2}" value="{html.escape(label)}" style="{style}" edge="1" parent="1" '
                 f'source="{ids[a]}" target="{ids[b]}"><mxGeometry relative="1" as="geometry">{via}</mxGeometry></mxCell>')


vertex('box', 'STEMotion', 'rounded=0;fillColor=#fbfcfe;strokeColor=#1f2d3d;strokeWidth=2;verticalAlign=top;fontStyle=1;fontSize=20;spacingTop=10;html=1;', 0, 0, BW, BH)
for n, (name, *_r) in UC.items():
    x, y = pos[f'UC{n}']
    vertex(f'UC{n}', f'<b>UC-{n:02d}</b><br>{name}', 'ellipse;whiteSpace=wrap;html=1;fillColor=#e8f1fb;strokeColor=#1f4e79;fontSize=13;', x - EW / 2, y - EH / 2, EW, EH)
ACTOR = 'shape=umlActor;verticalLabelPosition=bottom;verticalAlign=top;html=1;outlineConnect=0;fontSize=16;fontStyle=1;strokeWidth=2;'
for a in ACTORS:
    x, y = pos[a]
    vertex(a, a, ACTOR, x - AW / 2, y - AH / 2, AW, AH)
for a, b, kind in segs:
    if kind == 'assoc':
        edge(a, b, 'endArrow=none;html=1;strokeColor=#333333;')
    else:
        edge(a, b, 'endArrow=open;dashed=1;html=1;strokeColor=#7a3b00;fontColor=#7a3b00;fontSize=12;labelBackgroundColor=#ffffff;', f'«{kind}»')

# generalisation Writer/Reviewer/... -> Authorized User, routed outside the boundary in nested lanes
au = pos['Authorized User']
lane = {'left': 0, 'right': 0, 'bottom': 0}
order = sorted(ROLES, key=lambda r: (actor_spot[r][0], actor_spot[r][1]))
GEN = 'endArrow=block;endFill=0;endSize=14;html=1;strokeColor=#1f2d3d;edgeStyle=none;'
for r in sorted(ROLES, key=lambda r: {'left': 0, 'bottom': 1, 'right': 2}[actor_spot[r][0]]):
    side, i = actor_spot[r]
    x, y = pos[r]
    k = lane[side]
    lane[side] += 1
    if side == 'left':
        lx = -GAP - 70 - k * 24
        pts = [(lx, y), (lx, au[1] + 20 + k * 6)]
    elif side == 'right':
        lx = BW + GAP + 70 + k * 24
        pts = [(lx, y), (lx, au[1] + 20 + k * 6)]
    else:
        ly = BH + GAP + 90 + k * 24
        lx = -GAP - 140 - k * 24 if x < BW / 2 else BW + GAP + 140 + k * 24
        pts = [(x, ly), (lx, ly), (lx, au[1] + 20 + k * 6)]
    edge(r, 'Authorized User', GEN, points=pts)
vertex('note', 'Hollow arrow: generalisation (Writer, Reviewer, Producer, Leader and Admin are Authorized Users). '
       'Plain line: the actor carries out the use case. «include»: always part of it. «extend»: optional addition.',
       'text;html=1;align=left;fontSize=13;fontColor=#555555;', 0, BH + GAP + 200, 1500, 24)
xml = (f'<mxfile host="app.diagrams.net"><diagram name="Use case overview" id="ucall"><mxGraphModel grid="0" page="0"><root>'
       f'<mxCell id="0"/><mxCell id="1" parent="0"/>{"".join(cells)}</root></mxGraphModel></diagram></mxfile>\n')
open(OUT, 'w', encoding='utf-8', newline='\n').write(xml)
print('actors at', {a: actor_spot[a] for a in ACTORS})
