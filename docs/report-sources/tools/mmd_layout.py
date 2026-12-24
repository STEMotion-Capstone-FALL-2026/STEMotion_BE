"""Lay out a Mermaid diagram with mermaid 10.9.1 in headless Edge and dump the node boxes and the parsed model as JSON.
Usage: mmd_layout.py diagram.mmd out.json
The JSON has nodes (svg id, class, x, y, w, h, text), clusters, and db (vertices/edges/subgraphs for flowcharts,
entities/relationships for ER diagrams, classes/relations for class diagrams)."""
import html, json, os, re, subprocess, sys, tempfile

EDGE = next(p for p in [r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
                        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe"] if os.path.exists(p))
src, out = sys.argv[1], sys.argv[2]
code = open(src, encoding='utf-8').read()
page = """<!doctype html><html><head><meta charset="utf-8">
<script src="https://cdn.jsdelivr.net/npm/mermaid@10.9.1/dist/mermaid.min.js"></script></head>
<body style="margin:0;background:#fff"><div id="d"></div><pre id="out"></pre>
<script type="module">
const code = JSON.parse(document.getElementById('src').textContent);
mermaid.initialize({startOnLoad:false, theme:'neutral', securityLevel:'loose',
  flowchart:{htmlLabels:false, curve:'linear', useMaxWidth:false, nodeSpacing:60, rankSpacing:70},
  er:{useMaxWidth:false}, class:{useMaxWidth:false}, state:{useMaxWidth:false},
  themeVariables:{fontFamily:'Segoe UI, Arial, sans-serif', fontSize:'15px'}});
const res = {nodes:[], clusters:[], db:{}};
try {
  const {svg} = await mermaid.render('m', code);
  document.getElementById('d').innerHTML = svg;
  const root = document.querySelector('#d svg').getBoundingClientRect();
  const box = el => { const r = el.getBoundingClientRect(); return {x:r.left-root.left, y:r.top-root.top, w:r.width, h:r.height}; };
  document.querySelectorAll('#d svg g.node, #d svg g[id^="entity-"], #d svg g.classGroup').forEach(g =>
    res.nodes.push(Object.assign({id:g.id, cls:g.getAttribute('class')||'', text:g.textContent.trim()}, box(g))));
  document.querySelectorAll('#d svg g.cluster').forEach(g => {
    const r = g.querySelector('rect') || g;
    res.clusters.push(Object.assign({id:g.id, text:g.textContent.trim()}, box(r)));
  });
  res.size = {w:root.width, h:root.height};
  res.paths = [];
  document.querySelectorAll('#d svg path.flowchart-link, #d svg path.relation, #d svg path.relationshipLine, #d svg path.transition').forEach(p => {
    const m = p.getScreenCTM(), nums = (p.getAttribute('d').match(/-?[\\d.]+(e-?\\d+)?/g) || []).map(Number), pts = [];
    for (let i = 0; i + 1 < nums.length; i += 2) {
      const q = document.querySelector('#d svg').createSVGPoint(); q.x = nums[i]; q.y = nums[i+1];
      const t = q.matrixTransform(m); pts.push([t.x - root.left, t.y - root.top]);
    }
    const L = p.getTotalLength(), samp = [];
    for (let k = 0; k <= 16; k++) {
      const q0 = p.getPointAtLength(L * k / 16), q = document.querySelector('#d svg').createSVGPoint(); q.x = q0.x; q.y = q0.y;
      const t = q.matrixTransform(m); samp.push([t.x - root.left, t.y - root.top]);
    }
    res.paths.push({id:p.id, cls:p.getAttribute('class'), pts, samp});
  });
  const d = await mermaid.mermaidAPI.getDiagramFromText(code);
  const db = d.db, plain = v => (v instanceof Map) ? Object.fromEntries(v) : v;
  if (db.getVertices) res.db = {vertices:plain(db.getVertices()), edges:db.getEdges(), subgraphs:db.getSubGraphs()};
  else if (db.getEntities) res.db = {entities:plain(db.getEntities()), relationships:db.getRelationships()};
  else if (db.getClasses) res.db = {classes:plain(db.getClasses()), relations:db.getRelations()};
} catch (e) { res.error = String(e); }
document.getElementById('out').textContent = JSON.stringify(res);
</script>
<script id="src" type="application/json">__SRC__</script></body></html>"""
page = page.replace('__SRC__', json.dumps(code).replace('</', '<\\/'))
tmp = tempfile.mkdtemp()
hp = os.path.join(tmp, 'm.html')
open(hp, 'w', encoding='utf-8').write(page)
# Edge can stay open long after it printed the page: read up to the end of the document, then close it
edge = subprocess.Popen([EDGE, '--headless=new', '--disable-gpu', '--virtual-time-budget=20000', '--window-size=8000,8000', '--dump-dom',
                         '--user-data-dir=' + os.path.join(tmp, 'p'), 'file:///' + hp.replace('\\', '/')], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
raw = b''
while b'</html>' not in raw[-4000:]:
    part = edge.stdout.read1(65536)
    if not part:
        break
    raw += part
subprocess.run(['taskkill', '/F', '/T', '/PID', str(edge.pid)], capture_output=True)
dom = raw.decode('utf-8', 'replace')
m = re.search(r'<pre id="out">(.*?)</pre>', dom, flags=re.S)
if not m or not m.group(1).strip():
    sys.exit('no layout: ' + dom[-300:])
data = json.loads(html.unescape(m.group(1)))
if data.get('error'):
    sys.exit('mermaid error: ' + data['error'])
json.dump(data, open(out, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
print('ok', out, len(data['nodes']), 'nodes', round(data['size']['w']), 'x', round(data['size']['h']))
