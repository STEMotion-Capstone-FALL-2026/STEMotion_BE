"""Build one editable draw.io file per diagram type for the whole STEMotion project.
Usage: gen_drawio.py out_dir cache_dir
Layouts come from mermaid (tools/mmd_layout.py) for the graph diagrams; the sequence diagram is laid out here;
the use case diagram and the conceptual ERD start from the team's draw.io files in STEMotion_BE/docs/diagrams/source."""
import html, json, math, os, re, subprocess, sys, xml.etree.ElementTree as ET
from xml.sax.saxutils import quoteattr

HERE = os.path.dirname(os.path.abspath(__file__))
SEP = os.path.dirname(HERE)
DG = os.path.join(SEP, 'diagrams')
BE_SRC = os.path.join(os.path.dirname(SEP), 'STEMotion_BE', 'docs', 'diagrams', 'source')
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


def manual(doc, db, pos, style_of, containers=(), tune=None, edge_font=13, wrap_at=0):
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
            st += FONT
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
        st += t.get('style', '')
        text = t.get('label', lab(e.get('text', '')))
        if wrap_at:
            text = wrapt(text, wrap_at)
        doc.e(text, st, ids[e['start']], ids[e['end']], pts=t.get('pts', ()), offset=t.get('offset'))
    return ids


def read(name):
    return open(os.path.join(DG, name), encoding='utf-8').read()


# ------------------------------------------------------------------ 01 context
def context():
    src = read('context_svg.py')
    ns = {'math': math}
    exec(src[:src.index('pos = {')], ns)
    people, systems, flows = ns['people'], ns['systems'], ns['flows']
    CX, CY, BW, BH, EW, EH = ns['CX'], ns['CY'], ns['BW'], ns['BH'], 260, 82
    d = Doc('Context diagram')
    sid = d.v('<b><font style="font-size:28px">STEMotion</font></b><br><font color="#cfd8e3">STEM clip production platform</font>',
              'rounded=1;arcSize=15;whiteSpace=wrap;html=1;fillColor=#14233a;strokeColor=#14233a;fontColor=#ffffff;' + FONT,
              CX - BW / 2, CY - BH / 2, BW, BH)
    cell = {}
    for nm, (x, y) in people.items():
        t = nm.split('\n')
        v = f'<b><font style="font-size:20px">{t[0]}</font></b>' + (f'<br>{t[1]}' if len(t) > 1 else '')
        cell[nm] = d.v(v, 'rounded=1;arcSize=20;whiteSpace=wrap;html=1;fillColor=#e8f1fb;strokeColor=#1f4e79;strokeWidth=2;' + FONT,
                       x - EW / 2, y - EH / 2, EW, EH)
    for nm, (x, y) in systems.items():
        t = nm.split('\n')
        v = (f'<font style="font-size:11px" color="#555555">«external system»</font><br><b><font style="font-size:19px">{t[0]}</font></b>'
             + (f'<br>{t[1]}' if len(t) > 1 else ''))
        cell[nm] = d.v(v, 'rounded=0;whiteSpace=wrap;html=1;fillColor=#f2f2f2;strokeColor=#555555;strokeWidth=2;dashed=1;' + FONT,
                       x - EW / 2, y - EH / 2, EW, EH)
    pos = {**people, **systems}

    def rel(px, py, x0, y0, w, h):  # absolute point -> relative constraint on a box
        return min(1, max(0, (px - (x0 - w / 2)) / w)), min(1, max(0, (py - (y0 - h / 2)) / h))

    for nm, inn, outt in flows:
        ex, ey = pos[nm]
        ang = math.atan2(CY - ey, CX - ex)
        nx, ny = -math.sin(ang), math.cos(ang)
        for k, (txt, col) in enumerate([(inn, '#1f4e79'), (outt, '#7a3b00')]):
            off = 13 if k == 0 else -13
            ax, ay = ns['edge_point'](ex, ey, EW, EH, CX, CY)
            bx, by = ns['edge_point'](CX, CY, BW, BH, ex, ey)
            ax, ay, bx, by = ax + nx * off, ay + ny * off, bx + nx * off, by + ny * off
            ea, eb = rel(ax, ay, ex, ey, EW, EH), rel(bx, by, CX, CY, BW, BH)
            if k == 0:
                s, t, sx, tx, p0, p1 = cell[nm], sid, ea, eb, (ax, ay), (bx, by)
            else:
                s, t, sx, tx, p0, p1 = sid, cell[nm], eb, ea, (bx, by), (ax, ay)
            mx, my = (ax + bx) / 2, (ay + by) / 2
            side = 1 if k == 0 else -1
            if nm == 'Admin':
                my -= 95
            if abs(math.cos(ang)) < 0.35:
                lx, ly, wr = mx + side * 150, my, 30
            else:
                lx, ly, wr = mx + nx * 30 * side, my + ny * 30 * side, 34
            st = (f'endArrow=block;endFill=1;html=1;strokeWidth=2;strokeColor={col};fontColor={col};labelBackgroundColor=#ffffff;'
                  f'exitX={sx[0]:.3f};exitY={sx[1]:.3f};exitDx=0;exitDy=0;exitPerimeter=0;'
                  f'entryX={tx[0]:.3f};entryY={tx[1]:.3f};entryDx=0;entryDy=0;entryPerimeter=0;' + FONT + 'fontSize=15;')
            d.e(ns['wrap'](txt, wr).replace('\n', '<br>'), st, s, t, offset=(lx - (p0[0] + p1[0]) / 2, ly - (p0[1] + p1[1]) / 2))
    d.v('Blue arrows: data into STEMotion. Brown arrows: data out of STEMotion. Rounded boxes: user roles. Dashed boxes: external systems.',
        'text;html=1;align=left;verticalAlign=middle;fontColor=#555555;' + FONT + 'fontSize=13;', 24, ns['H'] - 40, 900, 30)
    d.save('01 Context diagram.drawio')


# ------------------------------------------------------------------ 02 use case: team file + the 6 use cases it did not draw
def usecase():
    src = os.path.join(BE_SRC, 'STEMotion_UseCase.drawio')
    tree = ET.parse(src)
    root = tree.getroot()
    rootcell = root.find('.//root')
    P = '46pydyJpIM_JBGM6iVEp-'
    sysb = next(o for o in root.iter() if o.tag in ('object', 'UserObject') and o.get('id') == P + '2').find('mxCell/mxGeometry')
    SX, SY = float(sysb.get('x')), float(sysb.get('y'))
    sysb.set('height', str(float(sysb.get('height')) + 240))
    actor = {'Writer': P + '98', 'Producer': P + '107', 'Authorized User': P + '133'}
    ell = 'ellipse;html=1;fillColor=#F8FAFC;strokeColor=#0F172A;whiteSpace=wrap;fontColor=#000000;fontSize=14;'
    assoc = 'endArrow=none;html=1;rounded=0;defaultLabelBackgroundColor=page;'
    n = [0]

    def add(tag_xml):
        rootcell.append(ET.fromstring(tag_xml))

    def nid():
        n[0] += 1
        return f'uc-add-{n[0]}'

    def uc(text, x, y, w=220, h=70):
        i = nid()
        add(f'<mxCell id="{i}" value={quoteattr(f"<font style=\"font-size: 18px;\">{text}</font>")} style={quoteattr(ell)} vertex="1" '
            f'parent="{P}2"><mxGeometry x="{x}" y="{y}" width="{w}" height="{h}" as="geometry"/></mxCell>')
        return i, (SX + x + w / 2, SY + y + h / 2, SY + y, SY + y + h)

    def edge(s, t, pts=(), style=assoc, value=''):
        g = ''.join(f'<mxPoint x="{x}" y="{y}"/>' for x, y in pts)
        add(f'<mxCell id="{nid()}" value={quoteattr(value)} style={quoteattr(style)} edge="1" parent="{P}1" source="{s}" target="{t}">'
            f'<mxGeometry relative="1" as="geometry">' + (f'<Array as="points">{g}</Array>' if g else '') + '</mxGeometry></mxCell>')

    # UC-39 next to the Producer's scene editing (UC-15 "Edit Scene Properties & Theme", id -22)
    u39, _ = uc('Preview Scene &amp; Video', 440, 1290, 190, 60)
    edge(actor['Producer'], u39)
    edge(u39, P + '22', style='endArrow=open;endSize=12;dashed=1;html=1;rounded=0;defaultLabelBackgroundColor=page;',
         value='<font style="font-size: 18px;">&lt;&lt;extend&gt;&gt;</font>')
    # collaboration use cases UC-29 to UC-33: one row at the bottom of the system boundary,
    # with second Writer and Producer symbols (UML allows an actor to be shown twice) and a Leader actor under the boundary
    def actor_fig(name, x, y):
        a = nid()
        add(f'<mxCell id="{a}" value="" style="shape=umlActor;html=1;fillColor=#F1F1F1;strokeColor=#181818;fontColor=#000000;fontSize=14;" '
            f'vertex="1" parent="{P}1"><mxGeometry x="{x}" y="{y}" width="92.5" height="130" as="geometry"/></mxCell>')
        add(f'<mxCell id="{nid()}" value="&lt;font style=&quot;font-size: 18px;&quot;&gt;{name}&lt;/font&gt;" style="text;html=1;align=center;'
            f'verticalAlign=top;fontColor=#000000;fontSize=14;" vertex="1" parent="{P}1"><mxGeometry x="{x - 20}" y="{y + 130}" '
            f'width="132.5" height="30" as="geometry"/></mxCell>')
        return a
    # the team file routes the Admin and Reviewer generalisations under the boundary; move them below the new row
    for gid, ys in ((P + '145', 3330), (P + '146', 3370)):
        e = next(c for c in root.iter('mxCell') if c.get('id') == gid)
        for pt in e.find('mxGeometry/Array'):
            if float(pt.get('y')) > 2800:
                pt.set('y', str(ys))
    wr = actor_fig('Writer', 150, SY + 2570)
    pr = actor_fig('Producer', 150, SY + 2770)
    le = actor_fig('Leader', 1454, SY + 2820)
    u = {}
    for j, text in enumerate(['Propose a Project', 'Acquire / Renew / Release Edit Lease', 'Request to Join a Project',
                              'View Project Contributions', 'Use the Leader Dashboard']):
        u[text] = uc(text, 100 + j * 300, 2620, 240, 70)
    cx = {k: v[1][0] for k, v in u.items()}
    L = 'Acquire / Renew / Release Edit Lease'
    edge(wr, u['Propose a Project'][0])
    edge(wr, u[L][0], pts=[(cx[L], SY + 2595)])
    edge(pr, u[L][0], pts=[(cx[L], SY + 2835)])
    for t in ('Request to Join a Project', 'View Project Contributions'):
        edge(actor['Authorized User'], u[t][0], pts=[(540, SY + 2560), (cx[t], SY + 2560)])
    for t in ('Propose a Project', L, 'Request to Join a Project', 'Use the Leader Dashboard'):
        edge(le, u[t][0])
    xml = ET.tostring(root, encoding='unicode')
    open(os.path.join(OUT, '02 Use case diagram.drawio'), 'w', encoding='utf-8').write(xml)
    print('wrote 02 Use case diagram.drawio (team file + UC-29 to UC-33, UC-39, Leader)')


# ------------------------------------------------------------------ 03 activity
ACT = [('r3-act-overall.mmd', 'Overall business flow'), ('r3-act-wf01.mmd', 'WF-01 Set up a workspace team'),
       ('r3-act-wf02.mmd', 'WF-02 Write and approve a STEM script'), ('r3-act-wf03.mmd', 'WF-03 Produce and render a clip'),
       ('r3-act-wf04.mmd', 'WF-04 Review and publish a clip')]


def activity_page(mmd, name):
    lay = layout(os.path.splitext(mmd)[0], read(mmd))
    d = Doc(name)
    db = lay['db']
    V, E, SG = db['vertices'], db['edges'], db['subgraphs']
    order = [sg['id'] for sg in SG]
    lane = {v: sg['id'] for sg in SG for v in sg['nodes']}
    starts = [v for v, vv in V.items() if vv['text'].strip() == 'Start']

    def style(vid, v):
        if vid in starts:
            return 'ellipse;html=1;shape=startState;fillColor=#000000;strokeColor=#000000;'
        if v['type'] == 'stadium':
            return 'rounded=1;arcSize=50;whiteSpace=wrap;html=1;strokeWidth=3;fillColor=#e6f4ea;strokeColor=#1e7b34;'
        if v['type'] == 'diamond':
            return 'rhombus;whiteSpace=wrap;html=1;fillColor=#fff8e1;strokeColor=#b38600;'
        return 'rounded=1;arcSize=20;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#1f4e79;'

    # rank = longest path from the start over forward edges (back edges found by DFS)
    succ, indeg = {}, {v: 0 for v in V}
    for e in E:
        succ.setdefault(e['start'], []).append(e['end'])
        indeg[e['end']] += 1
    back, mark, fin = set(), {}, []

    def dfs(n):
        mark[n] = 1
        for m in succ.get(n, []):
            if mark.get(m) == 1:
                back.add((n, m))
            elif m not in mark:
                dfs(m)
        mark[n] = 2
        fin.append(n)
    for r in starts + [v for v in V if indeg[v] == 0] + list(V):
        if r not in mark:
            dfs(r)
    rank = {v: 0 for v in V}
    for n in reversed(fin):
        for m in succ.get(n, []):
            if (n, m) not in back:
                rank[m] = max(rank[m], rank[n] + 1)
    # one row per rank; nodes of one rank in the same lane sit side by side (the lane gets wider)
    LW = 280
    size = {}
    for v, vv in V.items():
        t = re.sub('<[^>]+>', ' ', vv['text'])
        if v in starts:
            size[v] = (30, 30)
        elif vv['type'] == 'diamond':
            size[v] = (230, max(96, 30 + 14 * math.ceil(len(t) / 24)))
        else:
            size[v] = (230, max(52, 16 + 18 * math.ceil(len(t) / 30)))
    sub, nsub = {}, {l: 1 for l in order}
    for r in sorted(set(rank.values())):
        per = {}
        for v in [v for v in V if rank[v] == r]:
            sub[v] = per.get(lane[v], 0)
            per[lane[v]] = sub[v] + 1
            nsub[lane[v]] = max(nsub[lane[v]], per[lane[v]])
    lx, x = {}, 0
    for l in order:
        lx[l] = x
        x += LW * nsub[l]
    rh = {}
    for v in V:
        rh[rank[v]] = max(rh.get(rank[v], 0), size[v][1] + 48)
    ys, y = {}, 50
    for r in range(max(rank.values()) + 1):
        ys[r] = y
        y += rh.get(r, 60)
    pos = {}
    for v in V:
        w, h = size[v]
        pos[v] = (lx[lane[v]] + sub[v] * LW + (LW - w) / 2, ys[rank[v]] + (rh[rank[v]] - h) / 2, w, h)
    H = y + 20
    titles = {sg['id']: sg['title'] for sg in SG}
    lst = 'swimlane;startSize=34;html=1;whiteSpace=wrap;fillColor=#eef3f9;swimlaneFillColor=#fbfcfe;strokeColor=#6c8ebf;fontStyle=1;' + FONT + 'fontSize=16;'
    conts = [(titles[l], lx[l], 0, LW * nsub[l], H, lst, [v for v in V if lane[v] == l]) for l in order]
    for v in starts:
        V[v]['text'] = ''
    cx = {v: pos[v][0] + pos[v][2] / 2 for v in V}
    cy = {v: pos[v][1] + pos[v][3] / 2 for v in V}
    tune, used = {}, {}
    for e in E:
        a, b = e['start'], e['end']
        if (a, b) in back:  # loops run up a gutter on a lane border instead of through the nodes
            la, lb = order.index(lane[a]), order.index(lane[b])
            if la > lb:
                g0, ex_a = pos[b][0] + pos[b][2], (0, 0.5)
            else:
                g0, ex_a = max(pos[a][0] + pos[a][2], pos[b][0] + pos[b][2]), (1, 0.5)
            g0 = round((g0 + 25) / LW) * LW
            k = used.get(g0, 0)
            used[g0] = k + 1
            xg = g0 - 8 + 10 * k
            tune[(a, b)] = {'style': ex(ex_a, (1, 0.5)), 'pts': [(xg, cy[a]), (xg, cy[b])]}
        elif V[a]['type'] == 'diamond' and abs(cx[b] - cx[a]) > 10 and any(
                rank[o] == rank[a] and o != a and min(cx[a], cx[b]) < cx[o] < max(cx[a], cx[b]) + pos[b][2] / 2 for o in V):
            tune[(a, b)] = {'style': ex((0.5, 1), (0.5, 0))}  # a box on the decision's row is in the way: leave from the bottom
        elif V[a]['type'] == 'diamond' and cx[b] > cx[a] + 10:  # a branch leaves the decision sideways
            tune[(a, b)] = {'style': ex((1, 0.5), (0.5, 0))}
        elif V[a]['type'] == 'diamond' and cx[b] < cx[a] - 10:
            tune[(a, b)] = {'style': ex((0, 0.5), (0.5, 0))}
        else:  # other steps leave from the bottom, so the edge never crosses a node of the same row
            tune[(a, b)] = {'style': ex((0.5, 1), (0.5, 0))}
    manual(d, db, pos, style, conts, tune)
    return d


def activity():
    save_pages('03 Activity diagram.drawio', [activity_page(f, n) for f, n in ACT])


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


def state():
    ts = sm_to_flow(read('r3-sm-script.mmd'), 's_')
    tv = sm_to_flow(read('r3-sm-video.mmd'), 'v_')
    code = ['flowchart TB']
    for title, sid, tr in [('ClipProject.scriptStatus', 'SCR', ts), ('ClipProject.videoStatus', 'VID', tv)]:
        code.append(f'  subgraph {sid}["{title}"]')
        code.append('    direction TB')
        names = {x for a, b, _ in tr for x in (a, b)}
        for nm in sorted(names):
            if nm.endswith('start') or nm.endswith('end'):
                code.append(f'    {nm}(( ))')
            else:
                code.append(f'    {nm}("{nm[2:]}")')
        for a, b, t in tr:
            code.append(f'    {a} -->|"{t.replace(chr(34), "")}"| {b}' if t else f'    {a} --> {b}')
        code.append('  end')
    lay = layout('state', '\n'.join(code) + '\n')
    d = Doc('State machine diagram')

    def style(vid, v):
        if vid.endswith('start'):
            return 'ellipse;html=1;shape=startState;fillColor=#000000;strokeColor=#000000;'
        if vid.endswith('end'):
            return 'ellipse;html=1;shape=endState;fillColor=#000000;strokeColor=#000000;'
        return 'rounded=1;arcSize=30;whiteSpace=wrap;html=1;fillColor=#eef5ff;strokeColor=#1f4e79;fontStyle=1;'

    db = lay['db']
    for v, vv in db['vertices'].items():
        if v.endswith('start') or v.endswith('end'):
            vv['text'] = ''
    W, H = 210, 52
    col = {'s_': 200, 'v_': 1100}
    rows = {'s_start': 50, 's_DRAFT': 140, 's_IN_REVIEW': 320, 's_CHANGE_REQUESTED': 320, 's_APPROVED': 640, 's_end': 780,
            'v_start': 50, 'v_NOT_RENDERED': 140, 'v_RENDERING': 320, 'v_IN_QA': 500, 'v_APPROVED': 680, 'v_PUBLISHED': 860, 'v_end': 1000}
    pos = {}
    for v, y in rows.items():
        cxx = col[v[:2]] + (380 if v == 's_CHANGE_REQUESTED' else 0)
        if v.endswith('start') or v.endswith('end'):
            pos[v] = (cxx - 15, y, 30, 30)
        else:
            pos[v] = (cxx - W / 2, y, W, H)
    cst = 'swimlane;startSize=34;html=1;whiteSpace=wrap;rounded=1;arcSize=2;fillColor=#f2f2f2;swimlaneFillColor=#fcfcfc;strokeColor=#666666;fontStyle=1;' + FONT + 'fontSize=16;'
    conts = [('ClipProject.scriptStatus', 0, 0, 740, 840, cst, [v for v in rows if v.startswith('s_')]),
             ('ClipProject.videoStatus', 800, 0, 660, 1060, cst, [v for v in rows if v.startswith('v_')])]
    tune = {('s_IN_REVIEW', 's_CHANGE_REQUESTED'): {'style': 'exitX=1;exitY=0.25;exitDx=0;exitDy=0;entryX=0;entryY=0.25;entryDx=0;entryDy=0;',
                                                   'offset': (0, -28)},
            ('s_CHANGE_REQUESTED', 's_IN_REVIEW'): {'style': 'exitX=0;exitY=0.75;exitDx=0;exitDy=0;entryX=1;entryY=0.75;entryDx=0;entryDy=0;',
                                                   'offset': (0, 30)},
            ('v_RENDERING', 'v_NOT_RENDERED'): {'style': 'exitX=0;exitY=0.5;exitDx=0;exitDy=0;entryX=0;entryY=0.5;entryDx=0;entryDy=0;',
                                              'pts': [(900, 346), (900, 166)]},
            ('v_IN_QA', 'v_NOT_RENDERED'): {'style': 'exitX=1;exitY=0.5;exitDx=0;exitDy=0;entryX=1;entryY=0.5;entryDx=0;entryDy=0;',
                                          'pts': [(1300, 526), (1300, 166)]}}
    manual(d, db, pos, style, conts, tune, wrap_at=22)
    d.save('04 State machine diagram.drawio')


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
    return 'shape=component;align=left;spacingLeft=36;whiteSpace=wrap;html=1;fillColor=#ffffff;strokeColor=#1f4e79;'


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
    col3 = ['UI06', 'UI08', 'UI10', 'UI12', 'UI13', 'UI05', 'UI18', 'UI19', 'UI20', 'UI15', 'UI17']
    col4 = {'UI07': 0, 'UI09': 1, 'UI11': 2, 'UI14': 4, 'UI16': 5}
    R, W, H = 80, 220, 52
    pos = {'UI01': (0, 400, 130, H), 'UI02': (220, 250, 200, H), 'UI03': (440, 400, 200, H), 'UI04': (780, 395, 220, 62)}
    for i, v in enumerate(col3):
        pos[v] = (1080, i * R, W, H)
    for v, r in col4.items():
        pos[v] = (1420, r * R, 200, H)
    tune = {('UI01', 'UI02'): {'style': ex((0.5, 0), (0, 0.5))},
            ('UI01', 'UI03'): {'style': ex((1, 0.5), (0, 0.5))},
            ('UI02', 'UI03'): {'style': ex((1, 0.5), (0.5, 0))},
            ('UI03', 'UI04'): {'style': ex((1, 0.5), (0, 0.5))},
            ('UI01', 'UI04'): {'style': ex((0.5, 1), (0.5, 1)), 'pts': [(65, 500), (870, 500)]},
            ('UI11', 'UI12'): {'style': ex((0.5, 1), (1, 0.5))},
            ('UI13', 'UI14'): {'style': ex((1, 0.3), (0, 0.5))},
            ('UI13', 'UI16'): {'style': ex((1, 0.7), (0, 0.5))},
            ('UI13', 'UI15'): {'style': ex((1, 0.95), (1, 0.5)), 'pts': [(1340, 369), (1340, 746)]}}
    for v in col3:
        tune[('UI04', v)] = {'style': ex((1, 0.5), (0, 0.5))}
    for a, b in (('UI06', 'UI07'), ('UI08', 'UI09'), ('UI10', 'UI11')):
        tune[(a, b)] = {'style': ex((1, 0.5), (0, 0.5))}
    manual(d, lay['db'], pos, screen_style, (), tune, wrap_at=22)
    d.save('05 Screen flow diagram.drawio')


def algo():
    lay = layout('r4-algo-sync', read('r4-algo-sync.mmd'))
    d = Doc('Flowchart - SyncSceneDurations')
    pos = {'a': (300, 0, 200, 44), 'b': (310, 80, 180, 90), 'z': (0, 102, 240, 46),
           'c': (300, 220, 200, 100), 'd': (270, 370, 260, 50), 'e': (290, 460, 220, 110),
           'f': (0, 600, 260, 50), 'g': (40, 700, 180, 96), 'x': (0, 850, 260, 46),
           'h': (260, 820, 280, 50), 'i': (260, 910, 280, 50), 'j': (260, 1000, 280, 50)}
    tune = {('b', 'z'): {'style': ex((0, 0.5), (1, 0.5))},
            ('c', 'b'): {'style': ex((1, 0.5), (0.85, 0.65)), 'pts': [(580, 270), (580, 138.5)]},
            ('j', 'b'): {'style': ex((1, 0.5), (1, 0.5)), 'pts': [(640, 1025), (640, 125)]},
            ('e', 'f'): {'style': ex((0, 0.5), (0.5, 0))},
            ('e', 'h'): {'style': ex((0.5, 1), (0.5, 0))},
            ('g', 'h'): {'style': ex((1, 0.5), (0, 0.5))},
            ('g', 'x'): {'style': ex((0.5, 1), (0.5, 0))}}
    manual(d, lay['db'], pos, algo_style, (), tune)
    d.save('12 Flowchart - SyncSceneDurations.drawio')


def component():
    lay = layout('r4-component', read('r4-component.mmd'))
    d = Doc('Component diagram')
    cst = 'swimlane;startSize=30;html=1;whiteSpace=wrap;rounded=0;fillColor=#eef3f9;swimlaneFillColor=#fbfcfe;strokeColor=#6c8ebf;fontStyle=1;' + FONT
    pos = {'user': (0, 335, 160, 56),
           'ui': (240, 330, 280, 66), 'api': (720, 330, 300, 66),
           'rw': (1240, 110, 300, 66), 'ai': (1240, 600, 300, 66),
           'st': (560, 40, 240, 90), 'db': (790, 700, 180, 90),
           'tts': (1720, 118, 180, 50), 'llm': (1720, 608, 180, 50),
           'gid': (500, 760, 200, 50), 'yt': (930, 780, 220, 50)}
    titles = {sg['id']: sg['title'] for sg in lay['db']['subgraphs']}
    conts = []
    for sid, v in [('Web', 'ui'), ('API', 'api'), ('RW', 'rw'), ('AIS', 'ai')]:
        x, y, w, h = pos[v]
        conts.append((titles[sid], x - 20, y - 50, w + 40, h + 70, cst, [v]))
    tune = {('ui', 'api'): {'style': ex((1, 0.5), (0, 0.5))},
            ('api', 'db'): {'style': ex((0.53, 1), (0.5, 0))},
            ('api', 'rw'): {'style': ex((0.9, 0), (0, 0.65))},
            ('rw', 'api'): {'style': ex((0, 0.9), (1, 0.25)), 'pts': [(1180, 169), (1180, 346)]},
            ('api', 'ai'): {'style': ex((1, 0.75), (0, 0.5)), 'pts': [(1100, 380), (1100, 633)]},
            ('rw', 'ai'): {'style': ex((0.5, 1), (0.5, 0))},
            ('rw', 'st'): {'style': ex((0, 0.2), (1, 0.5))},
            ('ui', 'st'): {'style': ex((0.5, 0), (0, 0.5))},
            ('ai', 'llm'): {'style': ex((1, 0.5), (0, 0.5))},
            ('rw', 'tts'): {'style': ex((1, 0.5), (0, 0.5))},
            ('api', 'yt'): {'style': ex((0.85, 1), (0.5, 0))},
            ('api', 'gid'): {'style': ex((0.1, 1), (1, 0.5))},
            ('user', 'ui'): {'style': ex((1, 0.5), (0, 0.5))}}
    manual(d, lay['db'], pos, comp_style, conts, tune, wrap_at=26)
    d.save('06 Component diagram.drawio')


def deployment():
    lay = layout('r4-deployment', read('r4-deployment.mmd'))
    d = Doc('Deployment diagram')
    nst = ('shape=cube;size=12;flipH=1;container=1;collapsible=0;verticalAlign=top;align=left;spacingLeft=12;spacingTop=8;'
           'html=1;whiteSpace=wrap;fillColor=#f5f5f5;strokeColor=#666666;fontStyle=1;' + FONT)
    pos = {'br': (600, 0, 170, 56),
           'fe': (60, 190, 300, 66), 'be': (520, 190, 320, 66), 'pg': (550, 420, 180, 80),
           'tsf': (1080, 180, 260, 66), 'rc': (960, 340, 240, 56), 'ac': (1250, 340, 260, 56), 'mc': (960, 470, 200, 56),
           'ext': (1060, 650, 400, 70)}
    titles = {sg['id']: sg['title'] for sg in lay['db']['subgraphs']}
    conts = [('«node» ' + titles['V'], 30, 130, 360, 150, nst, ['fe']),
             ('«node» ' + titles['R'], 490, 130, 380, 150, nst, ['be']),
             ('«node» ' + titles['SB'], 490, 360, 300, 170, nst, ['pg']),
             ('«node» ' + titles['L'], 930, 120, 610, 440, nst, ['tsf', 'rc', 'ac', 'mc'])]
    tune = {('br', 'fe'): {'style': ex((0, 0.5), (0.5, 0))},
            ('br', 'be'): {'style': ex((0.5, 1), (0.5, 0))},
            ('be', 'pg'): {'style': ex((0.5, 1), (0.5, 0))},
            ('be', 'tsf'): {'style': ex((1, 0.3), (0, 0.5))},
            ('tsf', 'rc'): {'style': ex((0.3, 1), (0.5, 0))},
            ('tsf', 'ac'): {'style': ex((0.7, 1), (0.5, 0))},
            ('rc', 'be'): {'style': ex((0, 0.5), (1, 0.8))},
            ('rc', 'mc'): {'style': ex((0.5, 1), (0.5, 0))},
            ('rc', 'ac'): {'style': ex((1, 0.5), (0, 0.5))},
            ('be', 'ext'): {'style': ex((0.95, 1), (0, 0.5)), 'pts': [(824, 685)]},
            ('ac', 'ext'): {'style': ex((0.5, 1), (0.8, 0))},
            ('rc', 'ext'): {'style': ex((1, 0.85), (0.3, 0)), 'pts': [(1195, 388), (1195, 600), (1180, 600)]}}
    manual(d, lay['db'], pos, dep_style, conts, tune, wrap_at=24)
    d.save('07 Deployment diagram.drawio')


# ------------------------------------------------------------------ 08 conceptual ERD: the team file as it is
def conceptual():
    xml = open(os.path.join(BE_SRC, 'STEMotion_Conceptual_ERD.drawio'), encoding='utf-8').read()
    open(os.path.join(OUT, '08 Conceptual ERD.drawio'), 'w', encoding='utf-8').write(xml)
    print('wrote 08 Conceptual ERD.drawio (team file)')


# ------------------------------------------------------------------ 09 logical ERD, all tables in one diagram
CARD = {'ONLY_ONE': 'ERmandOne', 'ZERO_OR_ONE': 'ERzeroToOne', 'ZERO_OR_MORE': 'ERzeroToMany', 'ONE_OR_MORE': 'ERoneToMany'}


def erd():
    ents, rels, order = {}, [], []
    for f in sorted(x for x in os.listdir(DG) if x.startswith('r4-erd-logical-') and x.endswith('.mmd')):
        s = read(f)
        for m in re.finditer(r'^\s*(\w+)\s*\{(.*?)^\s*\}', s, flags=re.S | re.M):
            name, body = m.group(1), [l.strip() for l in m.group(2).splitlines() if l.strip()]
            if name not in ents:
                order.append(name)
            if len(body) > len(ents.get(name, [])):
                ents[name] = body
        for l in s.splitlines():
            if re.match(r'^\s*\w+\s+[|}o][|o]?\.\.|^\s*\w+\s+[|}o][|o]?--', l) and l.strip() not in rels:
                rels.append(l.strip())
    code = 'erDiagram\n' + ''.join(f'  {n} {{\n' + ''.join(f'    {a}\n' for a in ents[n]) + '  }\n' for n in order) + \
           ''.join(f'  {r}\n' for r in rels)
    lay = layout('erd', code)
    d = Doc('Logical ERD (database)')
    E, R = lay['db']['entities'], lay['db']['relationships']
    cell = {}
    for name in order:
        b = next(n for n in lay['nodes'] if re.match('^entity-' + re.escape(name.replace('_', '')) + '-', n['id']))
        attrs = E[name]['attributes']
        head = 30
        rh = max(20, (b['h'] - head) / max(1, len(attrs)))
        t = d.v(f'<b>{name.lower()}</b>', 'swimlane;fontStyle=0;childLayout=stackLayout;horizontal=1;startSize=30;horizontalStack=0;'
                'resizeParent=1;resizeParentMax=0;resizeLast=0;collapsible=1;marginBottom=0;whiteSpace=wrap;html=1;'
                'fillColor=#dae8fc;strokeColor=#6c8ebf;swimlaneFillColor=#ffffff;' + FONT, b['x'], b['y'], b['w'] + 20, head + rh * len(attrs))
        for k, a in enumerate(attrs):
            keys = ','.join(a.get('attributeKeyTypeList') or [])
            com = a.get('attributeComment', '')
            v = (f'<b>{keys}</b> ' if keys else '') + f'{a["attributeName"]}: <font color="#555555">{a["attributeType"]}</font>' + \
                (f' <i><font color="#888888">({com})</font></i>' if com else '')
            d.v(v, 'text;strokeColor=none;fillColor=none;align=left;verticalAlign=middle;spacingLeft=6;spacingRight=4;overflow=hidden;'
                'rotatable=0;points=[[0,0.5],[1,0.5]];portConstraint=eastwest;whiteSpace=wrap;html=1;' + FONT + 'fontSize=12;',
                0, head + k * rh, b['w'] + 20, rh, parent=t)
        cell[name] = t
    paths = [p for p in lay['paths'] if 'relationshipLine' in (p['cls'] or '')]
    for k, r in enumerate(R):
        sp = r['relSpec']
        pts = [tuple(q) for q in paths[k]['samp'][2:-2:2]] if len(paths) == len(R) else []
        st = (f'curved=1;html=1;startArrow={CARD[sp["cardB"]]};endArrow={CARD[sp["cardA"]]};'
              'startFill=0;endFill=0;startSize=12;endSize=12;labelBackgroundColor=#ffffff;fontColor=#555555;' + FONT + 'fontSize=11;')
        if sp['relType'] == 'NON_IDENTIFYING':
            st += 'dashed=1;'
        d.e(r.get('roleA', ''), st, cell[r['entityA']], cell[r['entityB']], pts=pts)
    d.save('09 Logical ERD (database).drawio')
    return len(order), len(R)


# ------------------------------------------------------------------ 10 class diagram
REL = {0: ('diamond', 0), 1: ('block', 0), 2: ('diamond', 1), 3: ('open', 0), 4: ('oval', 0)}


def classes():
    lay = layout('class', read('r4-class-core.mmd'))
    d = Doc('Class diagram')
    C, R = lay['db']['classes'], lay['db']['relations']
    cell = {}
    for cid, c in C.items():
        b = next(n for n in lay['nodes'] if re.match('^classId-' + re.escape(cid) + r'-\d+$', n['id']))
        attrs = [m['id'] if isinstance(m, dict) else m for m in c['members']]
        meths = [m['id'] if isinstance(m, dict) else m for m in c['methods']]
        service = cid.endswith('Service') or cid == 'WorkspaceAccess'
        w = b['w'] + 30
        ra, rm = 20 * max(1, len(attrs)) + 8, 20 * max(1, len(meths)) + 8
        t = d.v(('<i>«service»</i><br>' if service else '') + f'<b>{cid}</b>',
                'swimlane;fontStyle=0;align=center;verticalAlign=top;childLayout=stackLayout;horizontal=1;startSize=' +
                ('44' if service else '28') + ';horizontalStack=0;resizeParent=1;resizeParentMax=0;resizeLast=0;collapsible=1;'
                'marginBottom=0;whiteSpace=wrap;html=1;' + ('fillColor=#fff2cc;strokeColor=#b38600;' if service else 'fillColor=#dae8fc;strokeColor=#6c8ebf;') +
                'swimlaneFillColor=#ffffff;' + FONT, b['x'], b['y'], w, (44 if service else 28) + ra + 8 + rm)
        rowst = 'text;strokeColor=none;fillColor=none;align=left;verticalAlign=top;spacingLeft=6;spacingRight=4;overflow=hidden;rotatable=0;' \
                'points=[[0,0.5],[1,0.5]];portConstraint=eastwest;whiteSpace=wrap;html=1;' + FONT + 'fontSize=13;'
        top = 44 if service else 28
        d.v('<br>'.join(html.escape(a) for a in attrs), rowst, 0, top, w, ra, parent=t)
        d.v('', 'line;strokeWidth=1;fillColor=none;align=left;verticalAlign=middle;spacingTop=-1;spacingLeft=3;spacingRight=3;rotatable=0;'
               'labelPosition=right;points=[];portConstraint=eastwest;', 0, top + ra, w, 8, parent=t)
        d.v('<br>'.join(html.escape(m) for m in meths), rowst, 0, top + ra + 8, w, rm, parent=t)
        cell[cid] = t
    paths = [p for p in lay['paths'] if 'relation' in (p['cls'] or '').split()]
    print('class paths', len(paths), 'relations', len(R))
    for k, r in enumerate(R):
        t1, t2, lt = r['relation']['type1'], r['relation']['type2'], r['relation']['lineType']
        pts = [tuple(q) for q in paths[k]['samp'][2:-2:2]] if len(paths) == len(R) else []
        st = ('curved=1;' if pts else 'edgeStyle=orthogonalEdgeStyle;rounded=1;') + 'html=1;labelBackgroundColor=#ffffff;' + FONT + 'fontSize=13;'
        if t2 in REL:
            st += f'endArrow={REL[t2][0]};endFill={REL[t2][1]};endSize=12;'
        else:
            st += 'endArrow=none;'
        if t1 in REL:
            st += f'startArrow={REL[t1][0]};startFill={REL[t1][1]};startSize=12;'
        if lt == 1:
            st += 'dashed=1;'
        e = d.e(r.get('title', ''), st, cell[r['id1']], cell[r['id2']], pts=pts)
        if r.get('relationTitle1') and r['relationTitle1'] != 'none':
            d.end_label(e, r['relationTitle1'], -1, dx=14, dy=-12)
        if r.get('relationTitle2') and r['relationTitle2'] != 'none':
            d.end_label(e, r['relationTitle2'], 1, dx=-14, dy=-12)
    d.save('10 Class diagram.drawio')


# ------------------------------------------------------------------ 11 sequence: the four sequences as one end-to-end flow
SEQ = [('r4-seq-review.mmd', 'Submit and review a script'), ('r4-seq-render.mmd', 'Render and callback'),
       ('r4-seq-publish.mmd', 'Approve the video and publish it'), ('r4-seq-ai.mmd', 'Request AI assistance')]
PHASES = [('r4-seq-ai.mmd', '1. Write: request AI assistance'), ('r4-seq-review.mmd', '2. Submit and review the script'),
          ('r4-seq-render.mmd', '3. Produce: render and callback'), ('r4-seq-publish.mmd', '4. Approve the video and publish it')]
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
    # column positions: wide enough for every label between two lifelines
    tw = lambda s: 7.2 * len(s) + 30
    gap = [190.0] * (len(order) - 1)
    for _ in range(30):
        changed = False
        for _, ev in parts:
            for e in ev:
                if e[0] != 'msg' or e[1] == e[2]:
                    continue
                i, j = sorted((idx[e[1]], idx[e[2]]))
                need, have = tw(e[4]), sum(gap[i:j])
                if have < need:
                    for k in range(i, j):
                        gap[k] += (need - have) / (j - i)
                    changed = True
        if not changed:
            break
    X = [100.0]
    for g in gap:
        X.append(X[-1] + g)
    d = Doc(name)
    TOP, HEAD = 40, 60
    y = TOP + HEAD + 40
    msgs, frames, notes, phases = [], [], [], []
    for title, ev in parts:
        py0 = y
        y += 58
        stack = []
        for e in ev:
            k = e[0]
            if k == 'msg':
                if e[1] == e[2]:
                    msgs.append((e, y))
                    y += 60
                else:
                    msgs.append((e, y))
                    y += 42
                for fr in stack:
                    fr['cols'].update({idx[e[1]], idx[e[2]]})
            elif k in ('alt', 'opt', 'loop', 'par', 'critical', 'break', 'rect'):
                stack.append({'kind': k, 'text': e[1], 'y0': y, 'cols': set(), 'seps': [], 'depth': len(stack)})
                y += 46
            elif k in ('else', 'and'):
                stack[-1]['seps'].append((y, e[1]))
                y += 46
            elif k == 'end':
                fr = stack.pop()
                fr['y1'] = y
                frames.append(fr)
                for up in stack:
                    up['cols'] |= fr['cols']
                y += 22
            elif k == 'note':
                notes.append((e, y))
                y += 50
        phases.append((title, py0, y))
        y += 30
    bottom = y + 20
    life = {}
    for a in order:
        x = X[idx[a]]
        st = ('shape=umlLifeline;participant=umlActor;' if kinds[a] == 'actor' else 'shape=umlLifeline;') + \
             'perimeter=lifelinePerimeter;whiteSpace=wrap;html=1;container=0;dropTarget=0;collapsible=0;recursiveResize=0;outlineConnect=0;' \
             'portConstraint=eastwest;size=' + str(HEAD) + ';' + ('verticalAlign=top;spacingTop=58;' if kinds[a] == 'actor' else
                                                                  'fillColor=#dae8fc;strokeColor=#6c8ebf;fontStyle=1;') + FONT + 'fontSize=13;'
        w = 40 if kinds[a] == 'actor' else max(120, tw(a) - 10)
        life[a] = (d.v(a, st, x - w / 2, TOP, w, bottom - TOP), x)
    left, right = X[0] - 90, X[-1] + 250
    for title, y0, y1 in phases:  # one frame per phase, behind everything else
        d.v(f'<b>{title}</b>', 'shape=umlFrame;whiteSpace=wrap;html=1;pointerEvents=0;width=330;height=28;fillColor=#f3f6fa;'
            'swimlaneFillColor=none;strokeColor=#8fa6c1;align=left;spacingLeft=8;' + FONT, left - 20, y0 + 6, right - left + 40, y1 - y0 + 10)
    for fr in frames:
        cols = sorted(fr['cols']) or [0]
        x0, x1 = X[cols[0]] - 70 + fr['depth'] * 8, X[cols[-1]] + 70 - fr['depth'] * 8
        f = d.v(fr['kind'], 'shape=umlFrame;whiteSpace=wrap;html=1;pointerEvents=0;width=50;height=22;fillColor=none;' + FONT + 'fontSize=13;fontStyle=1;',
                x0, fr['y0'], x1 - x0, fr['y1'] - fr['y0'])
        d.v(f'[{fr["text"]}]', 'text;html=1;align=left;verticalAlign=middle;whiteSpace=nowrap;' + FONT + 'fontSize=12;fontStyle=2;',
            x0 + 56, fr['y0'] + 1, max(200, tw(fr['text'])), 22)
        for sy, st in fr['seps']:
            d.e('', 'endArrow=none;dashed=1;html=1;strokeColor=#666666;', sp=(x0, sy + 4), tp=(x1, sy + 4))
            d.v(f'[{st}]', 'text;html=1;align=left;verticalAlign=middle;whiteSpace=nowrap;' + FONT + 'fontSize=12;fontStyle=2;',
                x0 + 8, sy + 8, max(200, tw(st)), 22)
    for e, my in msgs:
        _, a, b, arrow, t = e
        (ca, xa), (cb, xb) = life[a], life[b]
        ret = arrow.startswith('--')
        st = ('endArrow=open;endSize=10;dashed=1;' if ret else 'endArrow=block;endFill=1;endSize=8;') + \
             'html=1;verticalAlign=bottom;labelBackgroundColor=none;' + FONT + 'fontSize=13;'
        fy = (my - TOP) / (bottom - TOP)
        if a == b:
            fy2 = (my + 30 - TOP) / (bottom - TOP)
            d.e(t, st + f'align=left;spacingLeft=4;exitX=0.5;exitY={fy:.4f};exitDx=0;exitDy=0;exitPerimeter=0;entryX=0.5;entryY={fy2:.4f};entryDx=0;entryDy=0;entryPerimeter=0;rounded=0;',
                ca, cb, pts=[(xa + 50, my), (xa + 50, my + 30)])
        else:
            d.e(t, st + f'exitX=0.5;exitY={fy:.4f};exitDx=0;exitDy=0;exitPerimeter=0;entryX=0.5;entryY={fy:.4f};entryDx=0;entryDy=0;entryPerimeter=0;',
                ca, cb)
    for e, ny in notes:
        _, where, who, t = e
        xs = [X[idx[w]] for w in who]
        x0 = min(xs) - 60 if where == 'over' else (max(xs) + 20 if where == 'right of' else min(xs) - 220)
        w = max(200, (max(xs) - min(xs)) + 120) if where == 'over' else 200
        d.v(t, 'shape=note;whiteSpace=wrap;html=1;size=12;fillColor=#fff9c4;strokeColor=#b38600;' + FONT + 'fontSize=12;', x0, ny, w, 40)
    return d


if __name__ == '__main__':
    only = sys.argv[3:]
    jobs = {
        'context': context, 'usecase': usecase, 'activity': activity, 'state': state,
        'screen': screenflow,
        'component': component, 'deployment': deployment,
        'conceptual': conceptual, 'erd': erd, 'class': classes, 'sequence': sequence,
        'algo': algo,
    }
    for k, f in jobs.items():
        if not only or k in only:
            r = f()
            if r:
                print(k, r)
