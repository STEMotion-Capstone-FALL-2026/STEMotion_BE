"""Overview logical ERD on one page: the 43 tables of schema/schema.json and every FOREIGN KEY constraint between two tables.
A table shows its name and primary key (its columns are on the seven detailed pages of Report 4). Several keys between the
same two tables share one line, labelled with their columns. Crow's foot: many at the table that holds the key, one at
the table it points to. Usage: erd_logical_overview.py <report-sources> out.drawio [seed] [iterations]"""
import html, json, math, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from sa_layout import Layout

RS, OUT = sys.argv[1], sys.argv[2]
SEED = int(sys.argv[3]) if len(sys.argv) > 3 else 1
ITERS = int(sys.argv[4]) if len(sys.argv) > 4 else 200000
T = json.load(open(os.path.join(RS, 'schema', 'schema.json'), encoding='utf-8'))['tables']
# same groups and colours as the seven detailed pages
GROUPS = [('Accounts and sign-in', ['users', 'account_security_audit', 'google_auth_challenges', 'google_identities', 'google_login_whitelist', 'notification_outbox', 'notification_audit'], '#e1d5e7', '#9673a6'),
          ('Workspaces and applications', ['workspaces', 'workspace_members', 'workspace_pending_members', 'workspace_applications', 'workspace_application_members', 'youtube_channel_connections', 'app_notifications', 'ai_provider_settings'], '#e1d5e7', '#9673a6'),
          ('Projects and scripts', ['clip_projects', 'status_histories', 'script_versions', 'scenes', 'ai_requests', 'remotion_templates'], '#d5e8d4', '#5b9a4a'),
          ('Production, review and publishing', ['compositions', 'render_jobs', 'clips', 'publications', 'feedback_comments', 'publish_records'], '#d5e8d4', '#5b9a4a'),
          ('STEM catalogue and brief', ['stem_catalog', 'stem_settings', 'stem_briefs', 'stem_evidence', 'stem_validation_runs', 'stem_validation_limits'], '#ffe6cc', '#d79b00'),
          ('STEM decisions and learning cards', ['stem_assessments', 'stem_receipts', 'stem_p5_snapshots', 'stem_p5_compatibility', 'stem_audit'], '#ffe6cc', '#d79b00'),
          ('Project collaboration', ['project_proposals', 'project_members', 'project_join_requests', 'edit_leases', 'contribution_events'], '#dae8fc', '#6c8ebf')]
look = {t: (f, s) for _, ts, f, s in GROUPS for t in ts}
assert sorted(look) == sorted(T), set(look) ^ set(T)

pairs = {}
for name, t in T.items():
    for f in t['fk']:
        col, ref = [x.strip() for x in f.split('->')]
        if ref != name:
            pairs.setdefault((name, ref), []).append(col)
HUB = 'users'  # 17 tables point to users; those keys are written in the table boxes instead of drawn as lines
to_hub = {a: cols for (a, b), cols in pairs.items() if b == HUB}
pairs = {k: v for k, v in pairs.items() if k[1] != HUB}
edges = list(pairs)
print(len(T), 'tables,', sum(len(v) for v in pairs.values()), 'foreign keys on', len(edges), 'lines')

W, H = 270, 66
MW, MH = 150, 26
DX, DY, NC, NR = 360, 170, 10, 8
slots = [(c * DX + W / 2, r * DY + H / 2) for r in range(NR) for c in range(NC)]
L = Layout({t: (W, H) for t in T}, slots, edges, mid=(MW, MH), margin=10, seed=SEED, length_weight=0.02)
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


for t in T:
    x, y = L.pos[t]
    fill, stroke = look[t]
    pk = ', '.join(T[t]['pk'])
    extra = f'<br><span style="font-size:11px">FK {", ".join(to_hub[t])} → users</span>' if t in to_hub else ''
    vertex(t, f'<b>{t}</b><br><span style="font-size:11px">PK {pk}</span>{extra}',
           f'rounded=0;whiteSpace=wrap;html=1;fontSize=14;fillColor={fill};strokeColor={stroke};', x - W / 2, y - H / 2, W, H)
for (a, b), cols in pairs.items():
    t = T[a]
    unique = any(c in t['unique'] for c in cols)
    mandatory = all(c in t['notnull'] for c in cols)
    style = (f'html=1;endArrow={"ERmandOne" if mandatory else "ERzeroToOne"};startArrow={"ERzeroToOne" if unique else "ERzeroToMany"};'
             'startFill=0;endFill=0;startSize=12;endSize=12;strokeColor=#44546a;fontSize=11;labelBackgroundColor=#ffffff;fontColor=#333333;')
    cells.append(f'<mxCell id="c{len(cells) + 2}" value="{html.escape(", ".join(cols))}" style="{style}" edge="1" parent="1" '
                 f'source="{ids[a]}" target="{ids[b]}"><mxGeometry relative="1" as="geometry"/></mxCell>')
maxy = max(y for _, y in L.pos.values())
legend = ' '.join(f'<font color="{s}"><b>■</b></font> {g}' for g, _, f, s in GROUPS[::2]) if False else ''
vertex(None, 'Line: FOREIGN KEY constraint, labelled with its column. Crow\'s foot at the table that holds the key, bar at the table it '
       'points to (circle: the key may be empty). A key to users is written inside the table that holds it (FK … → users) and not drawn. Purple: accounts and workspaces. Green: projects, production and publishing. '
       'Orange: STEM. Blue: project collaboration. Columns of every table: Report 4, logical ERD pages 1 to 7.',
       'text;html=1;align=left;fontSize=13;fontColor=#555555;whiteSpace=wrap;', 0, maxy + H / 2 + 40, 1700, 40)
open(OUT, 'w', encoding='utf-8', newline='\n').write(
    '<mxfile host="app.diagrams.net"><diagram name="Logical ERD overview" id="dball"><mxGraphModel grid="0" page="0"><root>'
    f'<mxCell id="0"/><mxCell id="1" parent="0"/>{"".join(cells)}</root></mxGraphModel></diagram></mxfile>\n')
