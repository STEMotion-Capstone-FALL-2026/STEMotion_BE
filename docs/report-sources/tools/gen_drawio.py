"""Build the editable draw.io files of the diagrams that have a Mermaid source.
Usage: gen_drawio.py out_dir cache_dir [activity state screen component deployment erd class sequence algo]
Files 01, 02 and 08 have their own generators: diagrams/context_svg.py, tools/use_cases.py and tools/conceptual_erd.py.
Graph layouts come from mermaid (tools/mmd_layout.py) or are set by hand here; the sequence diagrams are laid out here."""
import html, json, math, os, re, subprocess, sys, xml.etree.ElementTree as ET
from xml.sax.saxutils import quoteattr

HERE = os.path.dirname(os.path.abspath(__file__))
DG = os.path.join(os.path.dirname(HERE), 'diagrams')
OUT, CACHE = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
os.makedirs(CACHE, exist_ok=True)
FONT = 'fontFamily=Helvetica;fontSize=14;'


def layout(name, code):
    mp, jp = os.path.join(CACHE, name + '.mmd'), os.path.join(CACHE, name + '.json')
    if not (os.path.exists(jp) and os.path.exists(mp) and open(mp, encoding='utf-8').read() == code):
        open(mp, 'w', encoding='utf-8').write(code)
        r = subprocess.run([sys.executable, os.path.join(HERE, 'mmd_layout.py'), mp, jp], capture_output=True, text=True)
        if r.returncode:
            sys.exit(f'layout of {name} failed: {r.stdout} {r.stderr}')
    return json.load(open(jp, encoding='utf-8'))


def wrapt(t, n):
    out, cur = [], ''
    for w in t.split(' '):
        if cur and len(cur) + 1 + len(w) > n:
            out.append(cur)
            cur = w
        else:
            cur = (cur + ' ' + w).strip()
    out.append(cur)
    return '<br>'.join(out)


def lab(t):
    """mermaid label text -> draw.io html label"""
    t = html.unescape(t or '').replace('<br/>', '<br>').replace('<br />', '<br>').replace('\n', '<br>')
    return t.strip().strip('"')


class Doc:
    def __init__(self, name):
        self.name, self.cells, self.n = name, [], 0

    def nid(self):
        self.n += 1
        return f'c{self.n}'

    def v(self, value, style, x, y, w, h, parent='1', extra=''):
        i = self.nid()
        self.cells.append(f'<mxCell id="{i}" value={quoteattr(value)} style={quoteattr(style)} vertex="1" parent="{parent}"{extra}>'
                          f'<mxGeometry x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h:.1f}" as="geometry"/></mxCell>')
        return i

    def e(self, value, style, src=None, tgt=None, pts=(), sp=None, tp=None, parent='1', offset=None):
        i = self.nid()
        a = (f' source="{src}"' if src else '') + (f' target="{tgt}"' if tgt else '')
        g = ''
        if sp:
            g += f'<mxPoint x="{sp[0]:.1f}" y="{sp[1]:.1f}" as="sourcePoint"/>'
        if tp:
            g += f'<mxPoint x="{tp[0]:.1f}" y="{tp[1]:.1f}" as="targetPoint"/>'
        if pts:
            g += '<Array as="points">' + ''.join(f'<mxPoint x="{x:.1f}" y="{y:.1f}"/>' for x, y in pts) + '</Array>'
        if offset:
            g += f'<mxPoint x="{offset[0]:.1f}" y="{offset[1]:.1f}" as="offset"/>'
        self.cells.append(f'<mxCell id="{i}" value={quoteattr(value)} style={quoteattr(style)} edge="1" parent="{parent}"{a}>'
                          f'<mxGeometry relative="1" as="geometry">{g}</mxGeometry></mxCell>')
        return i

    def end_label(self, edge, text, x, dx=0, dy=-10, align='center'):
        """a label glued to one end of an edge (x=-1 source end, x=1 target end)"""
        i = self.nid()
        st = f'edgeLabel;resizable=0;html=1;align={align};verticalAlign=middle;labelBackgroundColor=#ffffff;{FONT}fontSize=13;'
        self.cells.append(f'<mxCell id="{i}" value={quoteattr(text)} style={quoteattr(st)} vertex="1" connectable="0" parent="{edge}">'
                          f'<mxGeometry x="{x}" relative="1" as="geometry"><mxPoint x="{dx}" y="{dy}" as="offset"/></mxGeometry></mxCell>')

    def diagram(self, did):
        body = ''.join(self.cells)
        return (f'<diagram name={quoteattr(self.name)} id="{did}">'
                '<mxGraphModel dx="1400" dy="900" grid="1" gridSize="10" guides="1" tooltips="1" connect="1" arrows="1" fold="1" '
                'page="0" pageScale="1" pageWidth="1169" pageHeight="827" math="0" shadow="0"><root><mxCell id="0"/><mxCell id="1" parent="0"/>'
                f'{body}</root></mxGraphModel></diagram>')

    def save(self, fname):
        save_pages(fname, [self])


def save_pages(fname, docs):
    xml = ('<mxfile host="Electron" agent="STEMotion gen_drawio.py">' +
           ''.join(d.diagram(f'd{i + 1}') for i, d in enumerate(docs)) + '</mxfile>')
    ET.fromstring(xml)  # well-formed check
    open(os.path.join(OUT, fname), 'w', encoding='utf-8').write(xml)
    print('wrote', fname, len(docs), 'page(s)', sum(d.n for d in docs), 'cells')


# ------------------------------------------------------------------ flowchart-like diagrams from a mermaid layout
SHAPES = {
    'square': 'rounded=0;whiteSpace=wrap;html=1;',
    'round': 'rounded=1;whiteSpace=wrap;html=1;',
    'stadium': 'rounded=1;arcSize=50;whiteSpace=wrap;html=1;',
    'diamond': 'rhombus;whiteSpace=wrap;html=1;',
    'cylinder': 'shape=cylinder3;whiteSpace=wrap;html=1;boundedLbl=1;backgroundOutline=1;size=12;',
    'subroutine': 'shape=process;whiteSpace=wrap;html=1;backgroundOutline=1;size=0.06;',
    'circle': 'ellipse;whiteSpace=wrap;html=1;aspect=fixed;',
}


def node_box(lay, vid, prefix='flowchart-'):
    rx = re.compile('^' + re.escape(prefix + vid) + r'-\d+$')
    for n in lay['nodes']:
        if rx.match(n['id']):
            return n
    raise KeyError(vid)


def flow(doc, lay, ox=0, oy=0, style_of=None, lane_style=None, full_lanes=False, edge_style=None, waypoints=False,
         container_title=None):
    """Draw a mermaid flowchart layout into doc at (ox, oy). Returns {vertex id: cell id}."""
    db = lay['db']
    V, E, SG = db['vertices'], db['edges'], db['subgraphs']
    parent_of, cl = {}, {c['id']: c for c in lay['clusters']}
    boxes = {}
    if full_lanes and cl:
        top = min(c['y'] for c in cl.values())
        bot = max(c['y'] + c['h'] for c in cl.values())
        for c in cl.values():
            c['y'], c['h'] = top, bot - top
    lane_cell = {}
    for sg in SG:
        c = cl[sg['id']]
        lane_cell[sg['id']] = doc.v(lab(sg['title']), lane_style or ('swimlane;startSize=30;html=1;whiteSpace=wrap;rounded=0;'
                                    'fillColor=#f5f8fc;strokeColor=#6c8ebf;fontStyle=1;' + FONT),
                                    c['x'] + ox, c['y'] + oy, c['w'], c['h'])
        for nv in sg['nodes']:
            parent_of[nv] = sg['id']
    ids = {}
    for vid, v in V.items():
        b = node_box(lay, vid)
        st = (style_of(vid, v) if style_of else None) or SHAPES.get(v['type'], SHAPES['square'])
        if 'fontSize' not in st:
            st += FONT
        x, y, w, h = b['x'] + ox, b['y'] + oy, b['w'], b['h']
        if v['type'] == 'diamond':
            x, y, w, h = x - 10, y - 4, w + 20, h + 8
        boxes[vid] = (x, y, w, h)
        p = parent_of.get(vid)
        if p:
            c = cl[p]
            ids[vid] = doc.v(lab(v['text']), st, x - (c['x'] + ox), y - (c['y'] + oy), w, h, parent=lane_cell[p])
        else:
            ids[vid] = doc.v(lab(v['text']), st, x, y, w, h)
    paths = [p for p in lay.get('paths', []) if 'flowchart-link' in (p['cls'] or '')]
    for k, e in enumerate(E):
        st = edge_style or 'endArrow=block;endFill=1;html=1;rounded=1;labelBackgroundColor=#ffffff;' + FONT + 'fontSize=13;'
        if e.get('stroke') == 'dotted':
            st += 'dashed=1;'
        if e.get('type') == 'arrow_open':
            st = st.replace('endArrow=block', 'endArrow=none')
        pts = []
        if waypoints and k < len(paths) and len(paths) == len(E):
            raw = [(x + ox, y + oy) for x, y in paths[k]['pts']][1:-1]
            # keep the bends only
            for q in raw:
                if not pts or math.dist(pts[-1], q) > 12:
                    pts.append(q)
            pts = [q for q in pts if not any(bx <= q[0] <= bx + bw and by <= q[1] <= by + bh
                                             for bx, by, bw, bh in (boxes[e['start']], boxes[e['end']]))]
        else:
            st += 'edgeStyle=orthogonalEdgeStyle;'
        doc.e(lab(e.get('text', '')), st, ids[e['start']], ids[e['end']], pts=pts)
    return ids


def manual(doc, db, pos, style_of, containers=(), tune=None, edge_font=13, wrap_at=0, font=14):
    """Draw a mermaid flowchart model at hand-picked positions.
    pos: vertex -> (x, y, w, h) absolute; containers: (title, x, y, w, h, style, [vertices]);
    tune: (start, end) -> extra edge style (exit/entry points, waypoints as 'pts')."""
    V, E = db['vertices'], db['edges']
    parent, ids = {}, {}
    for title, x, y, w, h, st, members in containers:
        c = doc.v(title, st, x, y, w, h)
        for m in members:
            parent[m] = (c, x, y)
    for vid, v in V.items():
        x, y, w, h = pos[vid]
        st = style_of(vid, v)
        if 'fontSize' not in st:
            st += FONT.replace('14', str(font))
        if vid in parent:
            c, cx, cy = parent[vid]
            ids[vid] = doc.v(lab(v['text']), st, x - cx, y - cy, w, h, parent=c)
        else:
            ids[vid] = doc.v(lab(v['text']), st, x, y, w, h)
    for e in E:
        st = 'edgeStyle=orthogonalEdgeStyle;endArrow=block;endFill=1;html=1;rounded=1;labelBackgroundColor=#ffffff;' + FONT + f'fontSize={edge_font};'
        if e.get('stroke') == 'dotted':
            st += 'dashed=1;'
        t = (tune or {}).get((e['start'], e['end']), {})
        if isinstance(t, list):
            t = t.pop(0)
        st += t.get('style', '')
        text = t.get('label', lab(e.get('text', '')))
        if wrap_at:
            text = wrapt(text, wrap_at)
        doc.e(text, st, ids[e['start']], ids[e['end']], pts=t.get('pts', ()), offset=t.get('offset'))
    return ids


def read(name):
    return open(os.path.join(DG, name), encoding='utf-8').read()


# ------------------------------------------------------------------ 03 activity: swimlanes on a grid, placed by hand
# page: source, title, columns per lane, {node: (column, row)}, {edge: route}. A route is "out in" (sides T, B, L, R), then for a
# loop the gutter to use: x3 = the border left of column 3, y5 = the space above row 5. Neighbours in a row or a column need no route.
ACT = [
 ('r3-act-overall.mmd', 'Overall business flow', [1, 1, 1, 1, 1, 1],
  {'a1': (0, 0), 'a2': (0, 1), 'l1': (1, 1), 'w1': (2, 1), 'w2': (2, 2), 's1': (5, 2), 'r1': (3, 3), 'p1': (4, 4), 'p2': (4, 5), 's2': (5, 5), 'r2': (3, 6),
   'p3': (4, 7), 's3': (5, 7), 's4': (5, 8)},
  {'s1 r1': 'B T y3', 'r1 w1': 'L L x2', 'r1 p1': 'R T', 's2 r2': 'B R', 'r2 p1': 'T L', 'r2 p3': 'B L', 's3 p3': 'T T y7'}),
 ('r3-act-wf01.mmd', 'WF-01 Set up a workspace team', [1, 1, 2, 1, 1],
  {'g0': (0, 0), 'g1': (0, 1), 's1': (2, 1), 'sx': (3, 1), 's2': (2, 2), 'a1': (1, 3), 'a2': (1, 4), 'sr': (1, 5), 's3': (2, 3), 'sy': (3, 3), 's4': (2, 4),
   's5': (2, 5), 's7': (3, 5), 's6': (2, 6), 'm1': (4, 6), 'm2': (4, 7), 'l1': (5, 6), 'l2': (5, 8), 's8': (3, 8), 'sz': (2, 8), 's9': (3, 9)},
  {'s2 a1': 'L T', 's7 m1': 'R T', 'm2 l1': 'R B', 'm2 l2': 'R T', 'l1 s5': 'T T y5'}),
 ('r3-act-wf02.mmd', 'WF-02 Write and approve a STEM script', [2, 2, 2],
  {'w0': (0, 0), 'w1': (0, 1), 'w7': (1, 1), 'w2': (0, 2), 's1': (2, 2), 'sx': (3, 2), 'w3': (0, 3), 'sg': (2, 3), 'sgx': (3, 3), 's2': (2, 4), 'w4': (0, 4),
   'w5': (0, 5), 's3': (2, 5), 's4': (3, 5), 's5': (2, 6), 'r1': (4, 6), 'r2': (4, 7), 'r4': (5, 7), 'r3': (4, 8), 's7': (2, 8), 'w6': (0, 8), 's8': (3, 9)},
  {'sx w2': 'T T y2', 's1 w3': 'B T y3', 'sgx w7': 'R R x4', 's4 w2': 'T L y5 x0', 'r4 s8': 'B R', 'w6 w5': 'T B'}),
 ('r3-act-wf03.mmd', 'WF-03 Produce and render a clip', [2, 2, 1],
  {'p0': (0, 0), 'p1': (0, 1), 'p2': (0, 2), 's1': (2, 2), 'x1': (3, 2), 'p3': (0, 3), 's2': (2, 3), 'x2': (3, 3), 'p4': (0, 4), 'p5': (1, 4), 's3': (2, 4), 'x3': (3, 4),
   's4': (2, 5), 'rw1': (4, 5), 's6': (2, 6), 'x6': (3, 6), 's7': (2, 7), 's9': (3, 7), 'p6': (0, 8), 's5': (2, 8), 'x5': (2, 9)},
  {'s1 p3': 'B T y3', 's2 p4': 'B T y4', 'rw1 s6': 'B T y6', 'p4 p6': 'B T', 's5 s9': 'R B'}),
 ('r3-act-wf04.mmd', 'WF-04 Review and publish a clip', [1, 2, 1, 1, 1],
  {'r0': (0, 0), 'r1': (0, 1), 'r2': (0, 2), 'r3': (0, 3), 's0': (1, 3), 'sz': (2, 3), 'sd': (1, 4), 's3': (2, 4), 's1': (1, 5), 'sx': (2, 5), 's2': (1, 6), 'p1': (3, 6),
   's4': (1, 7), 'sy': (2, 7), 's5': (1, 8), 's6': (2, 8), 'u1': (4, 8), 'r6': (5, 8), 's7': (2, 9)},
  {'p1 s4': 'B T y7', 'r6 s7': 'B R'}),
]


def activity_page(mmd, name, widths, place, routes):
    db = layout(os.path.splitext(mmd)[0], read(mmd))['db']
    V, E, SG = db['vertices'], db['edges'], db['subgraphs']
    assert set(place) == set(V), (name, set(place) ^ set(V))
    d = Doc(name)
    CW, BW, DW, GAP = 256, 200, 210, 48
    TOP = 62 if max(len(sg['title']) * 11 / (n * CW) for sg, n in zip(SG, widths)) < 1 else 84  # a long lane title takes two lines
    first = [sum(widths[:i]) for i in range(len(widths) + 1)]
    for i, sg in enumerate(SG):
        for v in sg['nodes']:
            assert first[i] <= place[v][0] < first[i + 1], f'{name}: {v} is outside its lane {sg["title"]}'
    start = next(v for v, vv in V.items() if vv['text'].strip() == 'Start')
    size = {}
    for v, vv in V.items():
        n = len(vv['text'])
        size[v] = (30, 30) if v == start else (DW, 70 + 30 * math.ceil(n / 15)) if vv['type'] == 'diamond' else (BW, max(52, 36 + 23 * math.ceil(n / 15) if vv['type'] == 'stadium' else 20 + 23 * math.ceil(n / 17)))
    rows = max(r for _, r in place.values()) + 1
    high = [max((size[v][1] for v in V if place[v][1] == r), default=40) for r in range(rows)]
    top = [TOP + sum(high[:r]) + GAP * r for r in range(rows + 1)]
    cx = {v: (place[v][0] + 0.5) * CW for v in V}
    cy = {v: top[place[v][1]] + high[place[v][1]] / 2 for v in V}
    pos = {v: (cx[v] - size[v][0] / 2, cy[v] - size[v][1] / 2, *size[v]) for v in V}
    SIDE = {'T': (0.5, 0), 'B': (0.5, 1), 'L': (0, 0.5), 'R': (1, 0.5)}
    taken = {(c, r): v for v, (c, r) in place.items()}
    tune = {}
    for e in E:
        a, b = e['start'], e['end']
        (ca, ra), (cb, rb) = place[a], place[b]
        spec = routes.get(f'{a} {b}')
        if not spec:  # neighbours: straight along the row or down the column, with nothing between them
            assert ca == cb and ra < rb or ra == rb, f'{name}: {a} {b} needs a route'
            between = [taken.get((ca, r)) for r in range(ra + 1, rb)] if ca == cb else [taken.get((c, ra)) for c in range(min(ca, cb) + 1, max(ca, cb))]
            assert not any(between), f'{name}: {a} {b} runs over {between}'
            spec = 'B T' if ca == cb else 'R L' if ca < cb else 'L R'
        out, into, *via = spec.split()
        pts = []
        gx = [int(g[1:]) * CW + (9 if g != 'x0' else 11) * (-1 if int(g[1:]) == first[-1] or out == 'R' else 1) for g in via if g[0] == 'x']
        gy = [top[int(g[1:])] - GAP / 2 for g in via if g[0] == 'y']
        if gy and gx:
            pts = [(cx[a], gy[0]), (gx[0], gy[0]), (gx[0], cy[b])]
        elif gy:
            pts = [(cx[a], gy[0]), (cx[b], gy[0])]
        elif gx:
            pts = [(gx[0], cy[a]), (gx[0], cy[b])]
        elif out in 'TB' and into in 'LR':
            pts = [(cx[a], cy[b])]
        elif out in 'LR' and into in 'TB':
            pts = [(cx[b], cy[a])]
        tune[(a, b)] = {'style': ex(SIDE[out], SIDE[into]), 'pts': pts}
    H = top[rows] - GAP + 30
    lane = f'swimlane;startSize={TOP - 26};'\
        'html=1;whiteSpace=wrap;fillColor=#eef3f9;swimlaneFillColor=#fbfcfe;strokeColor=#6c8ebf;fontStyle=1;' + FONT + 'fontSize=19;'
    conts = [(sg['title'], first[i] * CW, 0, widths[i] * CW, H, lane, sg['nodes']) for i, sg in enumerate(SG)]

    def style(vid, v):
        if vid == start:
            return 'ellipse;html=1;shape=startState;fillColor=#000000;strokeColor=#000000;'
        big = f'fontFamily=Helvetica;fontSize={16 if v["type"] == "diamond" else min(18, int((BW - 16) / 0.7 / max(map(len, v["text"].split()))))};'
        if v['type'] == 'stadium':
            refused = re.match(r'4\d\d|Refused|Failed', v['text'])
            return 'rounded=1;arcSize=50;whiteSpace=wrap;html=1;strokeWidth=3;spacing=8;' + ('fillColor=#fdecea;strokeColor=#b3261e;' if refused else 'fillColor=#e6f4ea;strokeColor=#1e7b34;') + big
        if v['type'] == 'diamond':
            return 'rhombus;whiteSpace=wrap;html=1;spacingLeft=26;spacingRight=26;fillColor=#fff8e1;strokeColor=#b38600;' + big
        return 'rounded=1;arcSize=20;whiteSpace=wrap;html=1;spacing=4;fillColor=#ffffff;strokeColor=#1f4e79;' + big

    for v in V.values():  # a rule number never breaks at its hyphen
        v['text'] = re.sub(r'\b(BR|UC|WF)-', '\\1\u2011', v['text'])
    V[start]['text'] = ''
    manual(d, db, pos, style, conts, tune, wrap_at=16, edge_font=16)
    return d


def activity():
    save_pages('03 Activity diagram.drawio', [activity_page(*page) for page in ACT])


# ------------------------------------------------------------------ 04 state machine: both status fields of ClipProject
def sm_to_flow(src, prefix):
    lines, n = [], 0
    for ln in src.splitlines():
        m = re.match(r'\s*(\[\*\]|\w+)\s*-->\s*(\[\*\]|\w+)\s*(?::\s*(.*))?$', ln)
        if not m:
            continue
        a, b, t = m.groups()
        if a == '[*]':
            a = prefix + 'start'
        else:
            a = prefix + a
        if b == '[*]':
            b = prefix + 'end'
        else:
            b = prefix + b
        lines.append((a, b, (t or '').strip()))
    return lines


def state_page(mmd, title, W, pos, tune, notes):
    """pos: state -> (x, y); start and end are the round marks. notes: (x, y, w, h, text taken from the source)"""
    src = read(mmd)
    code = ['flowchart TB']
    tr = sm_to_flow(src, '')
    for nm in sorted({x for a, b, _ in tr for x in (a, b)}):
        code.append(f'    {nm}_(( ))' if nm in ('start', 'end') else f'    {nm}("{nm}")')
    for a, b, t in tr:
        a, b = (x + '_' if x in ('start', 'end') else x for x in (a, b))
        code.append(f'    {a} -->|"{t}"| {b}' if t else f'    {a} --> {b}')
    db = layout(os.path.splitext(mmd)[0], '\n'.join(code) + '\n')['db']
    d = Doc(title)

    def style(vid, v):
        if vid == 'start_':
            return 'ellipse;html=1;shape=startState;fillColor=#000000;strokeColor=#000000;'
        if vid == 'end_':
            return 'ellipse;html=1;shape=endState;fillColor=#000000;strokeColor=#000000;'
        return 'rounded=1;arcSize=30;whiteSpace=wrap;html=1;fillColor=#eef5ff;strokeColor=#1f4e79;fontStyle=1;'

    for v in ('start_', 'end_'):
        if v in db['vertices']:
            db['vertices'][v]['text'] = ''
    box = {v: (x - 15, y, 30, 30) if v.endswith('_') else (x - W / 2, y, W, 52) for v, (x, y) in pos.items()}
    manual(d, db, box, style, (), tune, wrap_at=30)
    found = [' '.join(m.split()) for m in re.findall(r'note right of \w+\n(.*?)end note', src, flags=re.S)]
    for (x, y, w, h), text in zip(notes, found, strict=True):
        d.v(text, 'shape=note;whiteSpace=wrap;html=1;size=14;fillColor=#fff9c4;strokeColor=#b38600;align=left;spacingLeft=8;' + FONT + 'fontSize=13;', x, y, w, h)
    return d


def state():
    script = state_page('r3-sm-script.mmd', 'Script status', 210,
        {'start_': (300, 0), 'DRAFT': (300, 100), 'IN_REVIEW': (300, 260), 'CHANGE_REQUESTED': (760, 260), 'APPROVED': (300, 430), 'end_': (300, 550)},
        {('IN_REVIEW', 'CHANGE_REQUESTED'): {'style': ex((1, 0.2), (0, 0.2)), 'offset': (0, -20)},
         ('CHANGE_REQUESTED', 'IN_REVIEW'): {'style': ex((0, 0.8), (1, 0.8)), 'offset': (0, 22)}}, [])
    video = state_page('r3-sm-video.mmd', 'Video status', 210,
        {'start_': (640, 0), 'NOT_RENDERED': (640, 100), 'RENDERING': (180, 280), 'IN_QA': (640, 440), 'APPROVED': (640, 600), 'PUBLISHED': (640, 780),
         'WITHDRAWN': (1080, 780), 'end_': (640, 920)},
        {('NOT_RENDERED', 'RENDERING'): {'style': ex((0, 0.25), (0.3, 0)), 'pts': [(138, 113)], 'offset': (0, 0)},
         ('RENDERING', 'NOT_RENDERED'): {'style': ex((0.8, 0), (0, 0.8)), 'pts': [(243, 141.6)], 'offset': (70, 40)},
         ('RENDERING', 'IN_QA'): {'style': ex((0.5, 1), (0, 0.5)), 'pts': [(180, 466)]},
         ('NOT_RENDERED', 'IN_QA'): {'style': ex((0.5, 1), (0.5, 0))},
         ('IN_QA', 'NOT_RENDERED'): {'style': ex((1, 0.5), (1, 0.75)), 'pts': [(890, 466), (890, 139)]},
         ('APPROVED', 'NOT_RENDERED'): {'style': ex((1, 0.5), (1, 0.25)), 'pts': [(1080, 626), (1080, 113)]},
         ('PUBLISHED', 'WITHDRAWN'): {'style': ex((1, 0.5), (0, 0.5))},
         ('WITHDRAWN', 'end_'): {'style': ex((0.5, 1), (1, 0.5)), 'pts': [(1080, 935)]}},
        [(100, 585, 330, 84), (1230, 770, 250, 72)])
    team = state_page('r3-sm-workspace.mmd', 'Workspace status', 210,
        {'start_': (480, 0), 'ACTIVE': (480, 110), 'INACTIVE': (480, 300), 'ARCHIVED': (480, 480)},
        {('ACTIVE', 'INACTIVE'): {'style': ex((0.25, 1), (0.25, 0)), 'offset': (-70, 0)},
         ('INACTIVE', 'ACTIVE'): {'style': ex((0.75, 0), (0.75, 1)), 'offset': (70, 0)},
         ('ACTIVE', 'ARCHIVED'): {'style': ex((0, 0.5), (0, 0.5)), 'pts': [(120, 136), (120, 506)]},
         ('ARCHIVED', 'ACTIVE'): {'style': ex((1, 0.5), (1, 0.5)), 'pts': [(840, 506), (840, 136)]}},
        [(630, 560, 330, 78)])
    save_pages('04 State machine diagram.drawio', [script, video, team])


# ------------------------------------------------------------------ 05 screen flow, 06 component, 07 deployment, 12 flowchart
def simple(mmd, title, fname, style=None, lane_style=None):
    lay = layout(os.path.splitext(mmd)[0], read(mmd))
    d = Doc(title)
    flow(d, lay, style_of=style, lane_style=lane_style)
    d.save(fname)


def screen_style(vid, v):
    return 'rounded=1;arcSize=8;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#1f4e79;shadow=0;'


def comp_style(vid, v):
    t = v['type']
    if t == 'cylinder':
        return SHAPES['cylinder'] + 'fillColor=#fff2cc;strokeColor=#b38600;'
    if t == 'subroutine':
        return 'rounded=0;whiteSpace=wrap;html=1;dashed=1;fillColor=#f2f2f2;strokeColor=#555555;'
    if t == 'stadium':
        return 'rounded=1;arcSize=50;whiteSpace=wrap;html=1;fillColor=#e8f1fb;strokeColor=#1f4e79;'
    return 'rounded=0;spacing=6;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#1f4e79;'


def dep_style(vid, v):
    t = v['type']
    if t == 'cylinder':
        return SHAPES['cylinder'] + 'fillColor=#fff2cc;strokeColor=#b38600;'
    if t == 'subroutine':
        return 'rounded=0;whiteSpace=wrap;html=1;dashed=1;fillColor=#f2f2f2;strokeColor=#555555;'
    if t == 'stadium':
        return 'rounded=1;arcSize=50;whiteSpace=wrap;html=1;fillColor=#e8f1fb;strokeColor=#1f4e79;'
    return 'rounded=0;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#1f4e79;'


def algo_style(vid, v):
    if v['type'] == 'stadium':
        return 'rounded=1;arcSize=50;whiteSpace=wrap;html=1;fillColor=#e6f4ea;strokeColor=#1e7b34;'
    if v['type'] == 'diamond':
        return 'rhombus;whiteSpace=wrap;html=1;fillColor=#fff8e1;strokeColor=#b38600;'
    return 'rounded=0;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#1f4e79;'


# ------------------------------------------------------------------ 06 component and 07 deployment, laid out by hand
def ex(a, b):
    """exit/entry constraint style: a=(x, y) on the source, b=(x, y) on the target"""
    return (f'exitX={a[0]};exitY={a[1]};exitDx=0;exitDy=0;' if a else '') + (f'entryX={b[0]};entryY={b[1]};entryDx=0;entryDy=0;' if b else '')


def screenflow():
    lay = layout('r3-screenflow', read('r3-screenflow.mmd'))
    d = Doc('Screen flow')
    R, H = 84, 62
    row = lambda i, f=0.5: i * R + H * f
    c2, c3, c5 = (240, 230), (520, 240), (1390, 200)
    pos = {'UI01': (0, 5 * R, 160, 70), 'UI02': (c2[0], 3 * R, c2[1], H), 'UI03': (c3[0], 4 * R, c3[1], H), 'UI04': (850, 5 * R, 190, 70),
           'UI13': (c2[0], 7 * R, c2[1], H), 'UI22': (c2[0], 10 * R, c2[1], H), 'UI14': (c3[0], 6 * R + 14, c3[1], H), 'UI16': (c3[0], 7 * R + 14, c3[1], H), 'UI23': (c3[0], 8 * R + 14, c3[1], H)}
    main = ['UI06', 'UI05', 'UI18', 'UI19', 'UI20', 'UI15', 'UI17', 'UI21', 'UI08', 'UI10', 'UI12']
    for i, v in enumerate(main):
        pos[v] = (1090, i * R, 240, H)
    for v, i in {'UI24': 0, 'UI07': 4, 'UI09': 8, 'UI11': 9}.items():
        pos[v] = (c5[0], i * R, c5[1], H)
    tune = {('UI01', 'UI02'): {'style': ex((0.5, 0), (0, 0.5)), 'pts': [(80, row(3))]},
            ('UI01', 'UI03'): {'style': ex((1, 0.2), (0, 0.5)), 'pts': [(200, 5 * R + 14), (200, row(4))]},
            ('UI02', 'UI03'): {'style': ex((1, 0.5), (0.5, 0))},
            ('UI03', 'UI04'): {'style': ex((1, 0.5), (0.5, 0))},
            ('UI01', 'UI04'): {'style': ex((1, 0.6), (0, 0.6))},
            ('UI01', 'UI13'): {'style': ex((0.7, 1), (0, 0.5)), 'pts': [(112, row(7))]},
            ('UI01', 'UI22'): {'style': ex((0.3, 1), (0, 0.5)), 'pts': [(48, row(10))]},
            ('UI22', 'UI23'): {'style': ex((1, 0.5), (0.5, 1))},
            ('UI05', 'UI06'): {'style': ex((0.5, 0), (0.5, 1))},
            ('UI06', 'UI24'): {'style': ex((1, 0.3), (0, 0.3))},
            ('UI06', 'UI07'): {'style': ex((1, 0.75), (0, 0.3)), 'pts': [(1360, row(0, .75)), (1360, row(4, .3))]},
            ('UI08', 'UI07'): {'style': ex((1, 0.25), (0, 0.7)), 'pts': [(1360, row(8, .25)), (1360, row(4, .7))]},
            ('UI08', 'UI09'): {'style': ex((1, 0.7), (0, 0.7))},
            ('UI10', 'UI11'): {'style': ex((1, 0.5), (0, 0.5))},
            ('UI11', 'UI12'): {'style': ex((0.5, 1), (1, 0.5))}}
    for v in main:
        tune[('UI04', v)] = {'style': ex((1, 0.5), (0, 0.5))}
    for v in ('UI14', 'UI16', 'UI23'):
        tune[('UI13', v)] = {'style': ex((1, 0.5), (0, 0.5))}
    manual(d, lay['db'], pos, screen_style, (), tune, edge_font=16, wrap_at=18, font=17)
    d.save('05 Screen flow diagram.drawio')


def algo():
    lay = layout('r4-algo-sync', read('r4-algo-sync.mmd'))
    d = Doc('Flowchart - SyncSceneDurations')
    pos = {'a': (300, 0, 200, 44), 'b': (310, 80, 180, 90), 'z': (0, 102, 240, 46),
           'c': (300, 220, 200, 100), 'd': (270, 370, 260, 50), 'e': (290, 460, 220, 110),
           'f': (0, 600, 260, 50), 'g': (40, 700, 180, 96), 'x': (0, 850, 260, 46),
           'h': (260, 820, 280, 50), 'i': (260, 910, 280, 56), 'k': (300, 1006, 200, 100), 'm': (0, 1031, 230, 50), 'j': (260, 1156, 280, 50)}
    tune = {('b', 'z'): {'style': ex((0, 0.5), (1, 0.5))},
            ('c', 'b'): {'style': ex((1, 0.5), (0.85, 0.65)), 'pts': [(580, 270), (580, 138.5)]},
            ('j', 'b'): {'style': ex((1, 0.5), (1, 0.5)), 'pts': [(640, 1181), (640, 125)]},
            ('k', 'm'): {'style': ex((0, 0.5), (1, 0.5))},
            ('k', 'j'): {'style': ex((0.5, 1), (0.5, 0))},
            ('m', 'j'): {'style': ex((0.5, 1), (0, 0.5)), 'pts': [(115, 1181)]},
            ('e', 'f'): {'style': ex((0, 0.5), (0.5, 0))},
            ('e', 'h'): {'style': ex((0.5, 1), (0.5, 0))},
            ('g', 'h'): {'style': ex((1, 0.5), (0, 0.5))},
            ('g', 'x'): {'style': ex((0.5, 1), (0.5, 0))}}
    manual(d, lay['db'], pos, algo_style, (), tune)
    d.save('12 Flowchart - SyncSceneDurations.drawio')


def component():
    lay = layout('r4-component', read('r4-component.mmd'))
    d = Doc('Component diagram')
    cst = 'swimlane;startSize=50;html=1;whiteSpace=wrap;rounded=0;fillColor=#eef3f9;swimlaneFillColor=#fbfcfe;strokeColor=#6c8ebf;fontStyle=1;' + FONT.replace('14', '17')
    pos = {'user': (55, 30, 200, 56), 'ui': (20, 290, 240, 210), 'api': (490, 290, 260, 340), 'rw': (1010, 290, 260, 340), 'ai': (1010, 800, 260, 90),
           'st': (1370, 412, 190, 130), 'tts': (1370, 314, 190, 54), 'llm': (1370, 818, 190, 54), 'db': (440, 762, 160, 90), 'yt': (630, 780, 170, 54), 'gid': (240, 780, 170, 54)}
    titles = {sg['id']: sg['title'] for sg in lay['db']['subgraphs']}
    conts = []
    for sid, v in [('Web', 'ui'), ('API', 'api'), ('RW', 'rw'), ('AIS', 'ai')]:
        x, y, w, h = pos[v]
        lay['db']['vertices'][v]['text'] = '«component»<br/>' + lay['db']['vertices'][v]['text']
        conts.append((wrapt(titles[sid], 18 if sid == 'Web' else 28), x - 20, y - 60, w + 40, h + 80, cst + 'align=left;spacingLeft=8;', [v]))
    tune = {('user', 'ui'): {'style': ex((0.7, 1), (0.729, 0))},
            ('ui', 'api'): {'style': ex((1, 0.5), (0, 0.309))},
            ('api', 'rw'): [{'style': ex((1, y), (0, y))} for y in (0.1, 0.64, 0.9)],
            ('rw', 'api'): {'style': ex((0, 0.37), (1, 0.37))},
            ('ui', 'rw'): {'style': ex((0.9, 0), (0.92, 0)), 'pts': [(236, 160), (1249, 160)]},
            ('api', 'db'): {'style': ex((0.115, 1), (0.5, 0))},
            ('api', 'yt'): {'style': ex((0.865, 1), (0.5, 0))},
            ('api', 'gid'): {'style': ex((0, 0.94), (0.5, 0)), 'pts': [(325, 609.6)]},
            ('api', 'ai'): {'style': ex((1, 0.985), (0, 0.5)), 'pts': [(900, 625), (900, 845)]},
            ('rw', 'ai'): {'style': ex((0.92, 1), (0.92, 0)), 'offset': (0, -20)},
            ('rw', 'st'): {'style': ex((1, 0.55), (0, 0.5))},
            ('rw', 'tts'): {'style': ex((1, 0.15), (0, 0.5))},
            ('ai', 'llm'): {'style': ex((1, 0.5), (0, 0.5))}}
    manual(d, lay['db'], pos, comp_style, conts, tune, edge_font=16, wrap_at=22, font=17)
    d.save('06 Component diagram.drawio')


def deployment():
    lay = layout('r4-deployment', read('r4-deployment.mmd'))
    d = Doc('Deployment diagram')
    nst = ('shape=cube;size=12;flipH=1;container=1;collapsible=0;verticalAlign=top;align=left;spacingLeft=12;spacingTop=8;'
           'html=1;whiteSpace=wrap;fillColor=#f5f5f5;strokeColor=#666666;fontStyle=1;' + FONT.replace('14', '17'))
    pos = {'br': (675, 0, 170, 56),
           'fe': (60, 190, 300, 66), 'be': (520, 190, 320, 66), 'pg': (550, 420, 180, 80),
           'tsf': (1080, 180, 260, 66), 'rc': (950, 325, 260, 76), 'ac': (1290, 325, 230, 76), 'mc': (950, 465, 260, 90),
           'ext': (1060, 670, 400, 70)}
    titles = {sg['id']: sg['title'] for sg in lay['db']['subgraphs']}
    conts = [('«node» ' + titles['V'], 30, 130, 360, 150, nst, ['fe']),
             ('«node» ' + titles['R'], 490, 130, 380, 150, nst, ['be']),
             ('«node» ' + titles['SB'], 490, 360, 300, 170, nst, ['pg']),
             ('«node» ' + titles['L'], 930, 120, 620, 460, nst, ['tsf', 'rc', 'ac', 'mc'])]
    tune = {('br', 'fe'): {'style': ex((0, 0.5), (0.5, 0))},
            ('br', 'tsf'): {'style': ex((1, 0.5), (1, 0.5)), 'pts': [(1450, 28), (1450, 213)]},
            ('br', 'be'): {'style': ex((0.7824, 1), (0.9, 0))},
            ('be', 'pg'): {'style': ex((0.72, 1), (1, 0.5)), 'pts': [(750.4, 460)], 'offset': (0, -44)},
            ('be', 'tsf'): {'style': ex((1, 0.3), (0, 0.5))},
            ('tsf', 'rc'): {'style': ex((0.3, 1), (0.5, 0))},
            ('tsf', 'ac'): {'style': ex((0.7, 1), (0.5, 0))},
            ('rc', 'be'): {'style': ex((0, 0.5), (1, 0.8))},
            ('rc', 'mc'): {'style': ex((0.5, 1), (0.5, 0))},
            ('rc', 'ac'): {'style': ex((1, 0.5), (0, 0.5))},
            ('be', 'ext'): {'style': ex((0.95, 1), (0, 0.5)), 'pts': [(824, 705)]},
            ('ac', 'ext'): {'style': ex((0.5, 1), (0.8625, 0))},
            ('rc', 'ext'): {'style': ex((1, 0.85), (0.45, 0)), 'pts': [(1240, 389.6)]}}
    k = 1.2  # room for the larger letters
    pos = {v: (x, y * k, w, h * k) for v, (x, y, w, h) in pos.items()}
    conts = [(t, x, y * k, w, h * k, st, m) for t, x, y, w, h, st, m in conts]
    for t in tune.values():
        if 'pts' in t:
            t['pts'] = [(x, y * k) for x, y in t['pts']]
    manual(d, lay['db'], pos, dep_style, conts, tune, edge_font=16, wrap_at=20, font=17)
    d.save('07 Deployment diagram.drawio')


# ------------------------------------------------------------------ 09 logical ERD, drawn from schema/schema.json
# Every table stands on exactly one page: page title -> columns of tables, top to bottom. A line is a FOREIGN KEY constraint
# between two tables of the page; a key to a table of another page names that table in its row.
ERD = [('Accounts and sign-in', [['users', 'account_security_audit', 'google_auth_challenges'], ['google_identities', 'google_login_whitelist'], ['notification_outbox', 'notification_audit']]),
       ('Workspaces and applications', [['workspaces', 'workspace_members', 'workspace_pending_members'], ['workspace_applications', 'workspace_application_members'],
                                        ['youtube_channel_connections', 'app_notifications', 'ai_provider_settings']]),
       ('Projects and scripts', [['clip_projects', 'status_histories'], ['script_versions', 'scenes'], ['ai_requests', 'remotion_templates']]),
       ('Production, review and publishing', [['compositions', 'render_jobs'], ['clips', 'publications'], ['feedback_comments', 'publish_records']]),
       ('STEM catalogue and brief', [['stem_catalog', 'stem_settings'], ['stem_briefs', 'stem_evidence'], ['stem_validation_runs', 'stem_validation_limits']]),
       ('STEM decisions and learning cards', [['stem_assessments', 'stem_receipts'], ['stem_p5_snapshots'], ['stem_p5_compatibility', 'stem_audit']]),
       ('Project collaboration', [['project_proposals'], ['project_members', 'project_join_requests'], ['edit_leases', 'contribution_events']])]
# id columns without a constraint whose target is unambiguous: V27, V28 and V33 to V39 create their tables without foreign keys on purpose
LOGICAL = {'project_id': 'clip_projects', 'workspace_id': 'workspaces', 'script_version_id': 'script_versions', 'clip_id': 'clips'} | \
          {k: 'users' for k in ('user_id', 'actor_id', 'holder_id', 'proposer_id', 'decided_by', 'revoked_by', 'released_by', 'connected_by',
                                'created_by', 'updated_by', 'recipient_id', 'reviewed_by', 'invited_by', 'withdrawn_by', 'status_changed_by')}


def erd():
    T = json.load(open(os.path.join(DG, '..', 'schema', 'schema.json'), encoding='utf-8'))['tables']
    placed = [t for _, cols in ERD for c in cols for t in c]
    assert sorted(placed) == sorted(T), sorted(set(placed) ^ set(T))
    save_pages('09 Logical ERD (database).drawio', [erd_page(T, title, cols) for title, cols in ERD])


def erd_page(T, title, cols):
    d, W, GAP, HEAD, ROW, F = Doc(title), 356, 64, 32, 23, 16
    at, cell, row = {}, {}, {}
    for c, names in enumerate(cols):
        y = 0
        for name in names:
            t = T[name]
            fk = {k.strip(): r for f in t['fk'] for k, r in [f.split(' -> ')]}
            shown = [k for k in t['columns'] if k not in ('created_at', 'updated_at')]
            x, h = c * (W + GAP), HEAD + ROW * len(shown)
            cell[name] = d.v(f'<b>{name}</b>', f'swimlane;fontStyle=0;horizontal=1;startSize={HEAD};collapsible=0;marginBottom=0;whiteSpace=wrap;html=1;'
                             'fillColor=#dae8fc;strokeColor=#6c8ebf;swimlaneFillColor=#ffffff;' + FONT + f'fontSize={F + 1};', x, y, W, h)
            for k, col in enumerate(shown):
                keys = ','.join(q for q, on in (('PK', col in t['pk']), ('FK', col in fk), ('UK', col in t['unique'])) if on)
                kind = t['types'][col].lower().replace('timestamp(6)', 'timestamp').replace('timestamp with time zone', 'timestamptz').replace('double precision', 'double')
                ref = fk.get(col) or (LOGICAL.get(col) if LOGICAL.get(col) != name else None)
                text = (f'<b>{keys}</b> ' if keys else '') + col + (f' <font color="#555555">→ {ref}{"" if col in fk else ", no FK"}</font>' if ref else f' <font color="#555555">{kind}</font>')
                row[name, col] = d.v(text, 'text;strokeColor=none;fillColor=none;align=left;verticalAlign=middle;spacingLeft=6;overflow=hidden;rotatable=0;whiteSpace=nowrap;html=1;'
                                     + FONT + f'fontSize={F if len(re.sub("<[^>]+>", "", text)) < 44 else F - 2};', 0, HEAD + k * ROW, W, ROW, parent=cell[name])
            at[name] = (c, x, y, shown)
            y += h + 40
    used = {}
    for name, (c, x, y, shown) in at.items():
        t = T[name]
        for f in t['fk']:
            col, ref = f.split(' -> ')
            if ref not in at or ref == name:
                continue
            c2, x2, y2, shown2 = at[ref]
            assert abs(c - c2) <= 1, (name, ref)
            side = 0 if c2 <= c else 1                      # leave to the left unless the target stands to the right
            entry = side if c == c2 else 1 - side
            gutter = c if side == 0 else c + 1              # gutter 0 is left of the first column
            k = used[gutter] = used.get(gutter, 0) + 1
            gx = gutter * (W + GAP) - GAP / 2 + (k - 2) * 12
            fy = y + HEAD + (shown.index(col) + 0.5) * ROW
            ty = y2 + HEAD + (shown2.index(T[ref]['pk'][0]) + 0.5) * ROW
            st = (f'edgeStyle=orthogonalEdgeStyle;rounded=1;html=1;startArrow={"ERzeroToOne" if col in t["unique"] else "ERzeroToMany"};'
                  f'endArrow={"ERmandOne" if col in t["notnull"] else "ERzeroToOne"};startFill=0;endFill=0;startSize=10;endSize=10;strokeColor=#44546a;' + ex((side, 0.5), (entry, 0.5)))
            d.e('', st, row[name, col], row[ref, T[ref]['pk'][0]], pts=[(gx, fy), (gx, ty)])
    print(title, len(at), 'tables')
    return d


# ------------------------------------------------------------------ 10 class diagram
# Two pages from one source: the entities with their relations, then the services with what each of them guards.
# {class: (column, row)} and {relation: route}; a route is "out in" with an optional height on the side (R0.3) and the gutter of a column.
ENTITY_AT = {'User': (0, 0), 'WorkspaceMember': (1, 0), 'Scene': (3, 0), 'Workspace': (0, 1), 'WorkspacePendingMember': (1, 1), 'ScriptVersion': (2, 0),
             'Composition': (3, 1), 'ClipProject': (1, 2), 'RenderJob': (2, 2), 'Clip': (3, 2), 'FeedbackComment': (1, 3), 'Publication': (3, 3)}
ENTITY_ROUTE = {'User WorkspaceMember': 'R0.5 L0.5', 'Workspace WorkspaceMember': 'R0.2 L0.85 x1', 'Workspace WorkspacePendingMember': 'R0.6 L0.6', 'Workspace ClipProject': 'B0.5 L0.4',
                'ClipProject ScriptVersion': 'R0.2 L0.7 x2', 'ScriptVersion Scene': 'R0.4 L0.4', 'ScriptVersion Composition': 'R0.8 L0.4 x3', 'ClipProject RenderJob': 'R0.55 L0.55',
                'RenderJob Clip': 'R0.5 L0.5', 'Clip Publication': 'B0.5 T0.5', 'ClipProject FeedbackComment': 'B0.5 T0.5'}
SERVICE_AT = {'WorkspaceMember': (0, 0), 'WorkspaceAccess': (1, 0), 'WorkspaceMembershipService': (0, 1), 'WorkspacePendingMember': (1, 1), 'RenderJob': (2, 0), 'RenderService': (2, 1),
              'ScriptService': (0, 2), 'ClipProject': (1, 2), 'FeedbackService': (2, 2), 'WorkspaceGuard': (0, 3), 'ReviewIndependenceGuard': (1, 3), 'ClipQaService': (2, 3),
              'PublicationWithdrawalService': (0, 4), 'Publication': (1, 4), 'PublishService': (2, 4), 'PublicationWithdrawalEffects': (1, 5)}
SERVICE_ROUTE = {'WorkspaceAccess WorkspaceMember': 'L0.5 R0.5', 'WorkspaceMembershipService WorkspaceMember': 'T0.5 B0.5', 'WorkspaceMembershipService WorkspacePendingMember': 'R0.5 L0.5',
                 'RenderService RenderJob': 'T0.5 B0.5', 'ScriptService ClipProject': 'R0.5 L0.5', 'FeedbackService ClipProject': 'L0.5 R0.5', 'ScriptService WorkspaceGuard': 'B0.5 T0.5',
                 'ScriptService ReviewIndependenceGuard': 'R0.88 L0.5 x1', 'FeedbackService ReviewIndependenceGuard': 'L0.88 R0.5 x2', 'FeedbackService ClipQaService': 'B0.5 T0.5',
                 'PublishService ClipQaService': 'T0.5 B0.5', 'PublishService Publication': 'L0.5 R0.5', 'PublicationWithdrawalService Publication': 'R0.5 L0.5',
                 'PublicationWithdrawalEffects Publication': 'T0.5 B0.5'}
SIDES = {'T': lambda f: (f, 0), 'B': lambda f: (f, 1), 'L': lambda f: (0, f), 'R': lambda f: (1, f)}


def is_service(cid):
    return cid.endswith(('Service', 'Access', 'Guard', 'Effects'))


def class_page(title, C, R, place, route, CW, W, gap, bodies):
    d, F, LINE = Doc(title), 16, 21
    box = {}
    for cid in place:
        c = C[cid]
        attrs = [m['id'] if isinstance(m, dict) else m for m in c['members']] if bodies(cid) else []
        meths = [wrapt(f"{m.get('visibility', '')}{m['id']}({m.get('parameters', '')})" + (f": {m['returnType']}" if m.get('returnType') else ''), int(W / (0.5 * F)) - 2)
                 for m in c['methods']] if bodies(cid) else []
        head = 50 if is_service(cid) else 32
        body = attrs or meths
        n = sum(1 + t.count('<br>') for t in body)
        box[cid] = (head, body, n, head + (LINE * n + 14 if body else 0))
    rows = max(r for _, r in place.values()) + 1
    high = [max((box[c][3] for c in place if place[c][1] == r), default=0) for r in range(rows)]
    top = [sum(high[:r]) + gap * r for r in range(rows)]
    cell, at = {}, {}
    for cid, (col, row) in place.items():
        head, body, n, h = box[cid]
        x, y = col * CW + (CW - W) / 2, top[row] + (high[row] - h) / 2
        at[cid] = (x, y, h)
        t = d.v(('<i>«service»</i><br>' if is_service(cid) else '') + f'<b>{cid}</b>',
                f'swimlane;fontStyle=0;align=center;verticalAlign=middle;startSize={head};horizontal=1;collapsible=0;marginBottom=0;whiteSpace=wrap;html=1;' +
                ('fillColor=#fff2cc;strokeColor=#b38600;' if is_service(cid) else 'fillColor=#dae8fc;strokeColor=#6c8ebf;') +
                'swimlaneFillColor=#ffffff;' + FONT + f'fontSize={F};', x, y, W, h)
        if body:
            d.v('<br>'.join('<br>&nbsp;&nbsp;'.join(html.escape(q) for q in m.split('<br>')) for m in body),
                'text;strokeColor=none;fillColor=none;align=left;verticalAlign=top;spacingLeft=8;spacingTop=2;overflow=hidden;rotatable=0;whiteSpace=wrap;html=1;' + FONT +
                f'fontSize={F};', 0, head, W, h - head, parent=t)
        cell[cid] = t
    left = dict(route)
    for r in R:
        a, b = r['id1'], r['id2']
        if a not in place or b not in place or (bodies(a) is False):  # the relations between entities are on their own page
            continue
        out, into, *via = left.pop(f'{a} {b}').split()
        (ax, ay), (bx, by) = SIDES[out[0]](float(out[1:])), SIDES[into[0]](float(into[1:]))
        py, qy = at[a][1] + ay * at[a][2], at[b][1] + by * at[b][2]
        pts = []
        if via:
            gx = int(via[0][1:]) * CW
            pts = [(gx, py), (gx, qy)]
        elif out[0] == 'B' and into[0] == 'L':
            pts = [(at[a][0] + ax * W, qy)]
        st = f'edgeStyle=orthogonalEdgeStyle;rounded=1;html=1;labelBackgroundColor=#ffffff;endArrow=open;endFill=0;endSize=12;{ex((ax, ay), (bx, by))}' + FONT + 'fontSize=15;' + \
             ('dashed=1;' if r['relation']['lineType'] == 1 else '')
        e = d.e(wrapt(r.get('title', ''), 14 if out[0] in 'LR' else 30), st, cell[a], cell[b], pts=pts)
        for key, end, side in (('relationTitle1', -1, out[0]), ('relationTitle2', 1, into[0])):
            if r.get(key) and r[key] != 'none':
                away = {'R': (18, -13), 'L': (-24, -13), 'B': (14, 14), 'T': (14, -16)}[side]
                d.end_label(e, r[key], end, dx=away[0], dy=away[1])
    assert not left, f'no such relation: {left}'
    return d


def classes():
    db = layout('class', read('r4-class-core.mmd'))['db']
    C, R = db['classes'], db['relations']
    assert set(ENTITY_AT) | set(SERVICE_AT) == set(C), set(C) ^ (set(ENTITY_AT) | set(SERVICE_AT))
    save_pages('10 Class diagram.drawio', [
        class_page('Domain entities', C, R, ENTITY_AT, ENTITY_ROUTE, 404, 250, 74, lambda c: True),
        class_page('Services and the rules they enforce', C, R, SERVICE_AT, SERVICE_ROUTE, 500, 372, 50, is_service)])


# ------------------------------------------------------------------ 11 sequence diagrams, one page each
SEQ = [('r4-seq-apply.mmd', 'Apply for a workspace'), ('r4-seq-application-approve.mmd', 'Approve an application'),
       ('r4-seq-member-add.mmd', 'Add a member'), ('r4-seq-google-sign-in.mmd', 'Sign in with Google'),
       ('r4-seq-ai.mmd', 'Request AI assistance'), ('r4-seq-submit.mmd', 'Submit a script'), ('r4-seq-review.mmd', 'Review a script'),
       ('r4-seq-render.mmd', 'Render and callback'), ('r4-seq-approve.mmd', 'Approve the video'),
       ('r4-seq-publish.mmd', 'Publish the clip'), ('r4-seq-notify.mmd', 'Deliver a notification')]
MSG = re.compile(r'^\s*([\w ]+?)\s*(-->>|->>|-->|->|--x|-x|--\)|-\))\s*([+-]?)\s*([\w ]+?)\s*:\s*(.*)$')


def sequence():
    save_pages('11 Sequence diagram.drawio', [seq_doc([(f, 'sd ' + t)], t) for f, t in SEQ])


def seq_doc(phases, name):
    parts, actors, kinds = [], [], {}
    for f, title in phases:
        alias, ev = {}, []
        for ln in read(f).splitlines():
            s = ln.strip()
            m = re.match(r'^(actor|participant)\s+(\w+)(?:\s+as\s+(.+))?$', s)
            if m:
                nm = m.group(3) or m.group(2)
                alias[m.group(2)] = nm
                if nm not in kinds:
                    kinds[nm] = m.group(1)
                    actors.append(nm)
                continue
            m = MSG.match(s)
            if m:
                a, arrow, _, b, t = m.groups()
                ev.append(('msg', alias.get(a.strip(), a.strip()), alias.get(b.strip(), b.strip()), arrow, t))
                continue
            m = re.match(r'^(alt|opt|loop|par|critical|break|else|and|end|rect)\b\s*(.*)$', s)
            if m:
                ev.append((m.group(1), m.group(2)))
                continue
            m = re.match(r'^[Nn]ote\s+(over|right of|left of)\s+([\w ,]+?)\s*:\s*(.*)$', s)
            if m:
                ev.append(('note', m.group(1), [alias.get(x.strip(), x.strip()) for x in m.group(2).split(',')], m.group(3)))
        parts.append((title, ev))
    humans = [a for a in actors if kinds[a] == 'actor']
    order = humans + [a for a in actors if kinds[a] != 'actor']
    idx = {a: i for i, a in enumerate(order)}
    # the lifelines stand close together and long messages wrap between them, so that the page can be read on A4
    F, STEP, LH = 19, 205, 22
    X = [100.0 + STEP * i for i in range(len(order))]
    tw = lambda s: 0.56 * F * len(s) + 24

    def lines(e):
        i, j = sorted((idx[e[1]], idx[e[2]]))
        room = 1.35 * STEP if i == j else (j - i) * STEP - 26
        n = int(room / (0.52 * F))
        text = ' '.join(re.sub(r'(?<=\w|\})/', ' \x01/', w) if len(w) > n else w for w in e[4].split(' '))  # a long path breaks at a slash
        return wrapt(text, n).replace(' \x01', '').replace('\x01', '').split('<br>')
    d = Doc(name)
    TOP, HEAD = 40, 60
    y = TOP + HEAD + 40
    msgs, frames, notes, phases = [], [], [], []
    for title, ev in parts:
        py0 = y
        y += 82
        stack = []
        for e in ev:
            k = e[0]
            if k == 'msg':
                n = len(lines(e))
                if e[1] == e[2]:
                    msgs.append((e, y))
                    y += max(34, LH * n + 4) + 34
                else:
                    y += LH * (n - 1)  # the text stands on the arrow
                    msgs.append((e, y))
                    y += 46
                for fr in stack:
                    fr['cols'].update({idx[e[1]], idx[e[2]]})
                    if e[1] == e[2]:  # the text of a call to itself stands to the right of the lifeline
                        fr['right'] = max(fr.get('right', 0), X[idx[e[1]]] + 44 + max(tw(t) for t in lines(e)))
            elif k in ('alt', 'opt', 'loop', 'par', 'critical', 'break', 'rect'):
                stack.append({'kind': k, 'text': e[1], 'y0': y, 'cols': set(), 'seps': [], 'depth': len(stack)})
                y += 66
            elif k in ('else', 'and'):
                stack[-1]['seps'].append((y, e[1]))
                y += 66
            elif k == 'end':
                fr = stack.pop()
                fr['y1'] = y
                frames.append(fr)
                for up in stack:
                    up['cols'] |= fr['cols']
                    up['right'] = max(up.get('right', 0), fr.get('right', 0))
                y += 44
            elif k == 'note':
                xs = [idx[w] for w in e[2]]
                wide = max(200, (max(xs) - min(xs)) * STEP + 120) if e[1] == 'over' else 200
                notes.append((e, y - 14))
                y += 44 + 19 * math.ceil(len(e[3]) * 8 / (wide - 20))
        phases.append((title, py0, y))
        y += 30
    bottom = y + 20
    life = {}
    for a in order:
        x = X[idx[a]]
        st = ('shape=umlLifeline;participant=umlActor;' if kinds[a] == 'actor' else 'shape=umlLifeline;') + \
             'perimeter=lifelinePerimeter;whiteSpace=wrap;html=1;container=0;dropTarget=0;collapsible=0;recursiveResize=0;outlineConnect=0;' \
             'portConstraint=eastwest;size=' + str(HEAD) + ';' + ('verticalAlign=top;spacingTop=60;' if kinds[a] == 'actor' else
                                                                  'fillColor=#dae8fc;strokeColor=#6c8ebf;fontStyle=1;') + FONT + f'fontSize={15 if len(a) < 40 else 13};'
        w = 40 if kinds[a] == 'actor' else STEP - 22
        words = re.findall(r'[A-Z][a-z]+|[^A-Z]+|[A-Z]+(?![a-z])', a) if len(a) > 19 else [a]
        cut = min(range(1, len(words) + 1), key=lambda k: abs(len(''.join(words[:k])) - len(a) / 2)) if len(words) > 1 else 1
        life[a] = (d.v(''.join(words[:cut]) + ('<br>' + ''.join(words[cut:]) if words[cut:] else ''), st, x - w / 2, TOP, w, bottom - TOP), x)
    left, right = X[0] - 90, max([X[-1] + 100] + [max(fr.get('right', 0), X[min(fr['cols'], default=0)] + 6 + tw(fr['text'])) + 20 for fr in frames])
    for title, y0, y1 in phases:  # one frame per phase, behind everything else
        d.v(f'<b>{title}</b>', 'shape=umlFrame;whiteSpace=wrap;html=1;pointerEvents=0;width=360;height=30;fillColor=#f3f6fa;'
            'swimlaneFillColor=none;strokeColor=#8fa6c1;align=left;spacingLeft=8;' + FONT + 'fontSize=16;', left - 20, y0 + 6, right - left + 40, y1 - y0 + 10)
    for fr in frames:
        cols = sorted(fr['cols']) or [0]
        x0, x1 = X[cols[0]] - 70 + fr['depth'] * 8, max(X[cols[-1]] + 70, fr.get('right', 0)) - fr['depth'] * 8
        x1 = max(x1, x0 + 76 + tw(fr['text']))
        f = d.v(fr['kind'], 'shape=umlFrame;whiteSpace=wrap;html=1;pointerEvents=0;width=54;height=26;fillColor=none;' + FONT + 'fontSize=16;fontStyle=1;',
                x0, fr['y0'], x1 - x0, fr['y1'] - fr['y0'])
        d.v(f'[{fr["text"]}]', 'text;html=1;align=left;verticalAlign=middle;whiteSpace=nowrap;labelBackgroundColor=#ffffff;' + FONT + f'fontSize={F};fontStyle=2;',
            x0 + 62, fr['y0'] + 2, max(200, tw(fr['text'])), 24)
        for sy, st in fr['seps']:
            d.e('', 'endArrow=none;dashed=1;html=1;strokeColor=#666666;', sp=(x0, sy + 4), tp=(x1, sy + 4))
            d.v(f'[{st}]', 'text;html=1;align=left;verticalAlign=middle;whiteSpace=nowrap;labelBackgroundColor=#ffffff;' + FONT + f'fontSize={F};fontStyle=2;',
                x0 + 8, sy + 8, max(200, tw(st)), 24)
    for e, my in msgs:
        _, a, b, arrow, t = e
        (ca, xa), (cb, xb) = life[a], life[b]
        ret = arrow.startswith('--')
        st = ('endArrow=open;endSize=10;dashed=1;' if ret else 'endArrow=block;endFill=1;endSize=8;') + \
             'html=1;verticalAlign=bottom;labelBackgroundColor=none;' + FONT + f'fontSize={F};'
        n = len(lines(e))
        t = '<br>'.join(lines(e))
        fy = (my - TOP) / (bottom - TOP)
        if a == b:
            fall = max(34, LH * n + 4)
            fy2 = (my + fall - TOP) / (bottom - TOP)
            d.e(t, st + f'align=left;verticalAlign=middle;spacingLeft=4;exitX=0.5;exitY={fy:.4f};exitDx=0;exitDy=0;exitPerimeter=0;entryX=0.5;entryY={fy2:.4f};entryDx=0;entryDy=0;entryPerimeter=0;rounded=0;',
                ca, cb, pts=[(xa + 30, my), (xa + 30, my + fall)])
        else:
            d.e(t, st + f'exitX=0.5;exitY={fy:.4f};exitDx=0;exitDy=0;exitPerimeter=0;entryX=0.5;entryY={fy:.4f};entryDx=0;entryDy=0;entryPerimeter=0;',
                ca, cb)
    for e, ny in notes:
        _, where, who, t = e
        xs = [X[idx[w]] for w in who]
        x0 = min(xs) - 60 if where == 'over' else (max(xs) + 20 if where == 'right of' else min(xs) - 220)
        w = max(200, (max(xs) - min(xs)) + 120) if where == 'over' else 200
        d.v(t, 'shape=note;whiteSpace=wrap;html=1;size=12;fillColor=#fff9c4;strokeColor=#b38600;' + FONT + 'fontSize=15;', x0, ny, w, 24 + 19 * math.ceil(len(t) * 8 / (w - 20)))
    return d


if __name__ == '__main__':
    only = sys.argv[3:]
    jobs = {
        'activity': activity, 'state': state,
        'screen': screenflow,
        'component': component, 'deployment': deployment,
        'erd': erd, 'class': classes, 'sequence': sequence,
        'algo': algo,
    }
    for k, f in jobs.items():
        if not only or k in only:
            r = f()
            if r:
                print(k, r)
