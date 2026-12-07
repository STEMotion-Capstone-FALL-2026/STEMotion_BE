"""Render .drawio files to PNG with the draw.io viewer in headless Edge: drawio_png.py file.drawio [...] [--scale 1.5]
Pass 1 reads the graph bounds, pass 2 screenshots the page at that size. The PNG is written next to the .drawio."""
import html, json, os, re, subprocess, sys, tempfile

EDGE = next(p for p in [r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
                        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe"] if os.path.exists(p))
args = sys.argv[1:]
scale = '1.5'
if '--scale' in args:
    i = args.index('--scale')
    scale = args[i + 1]
    del args[i:i + 2]
PAGE = """<!doctype html><html><head><meta charset="utf-8"><style>html,body{margin:0;background:#fff}</style></head><body>
<div id="g"></div><pre id="out" style="display:none"></pre>
<script id="src" type="application/json">__SRC__</script>
<script src="https://viewer.diagrams.net/js/viewer-static.min.js"></script>
<script>
const xml = JSON.parse(document.getElementById('src').textContent);
const el = document.getElementById('g');
el.className = 'mxgraph';
el.setAttribute('data-mxgraph', JSON.stringify({xml: xml, page: __PAGE__, highlight: 'none', nav: false, resize: true, toolbar: null, border: 20, lightbox: false}));
GraphViewer.createViewerForElement(el, v => {
  const b = v.graph.getGraphBounds();
  document.getElementById('out').textContent = JSON.stringify({w: Math.ceil(b.width + 40), h: Math.ceil(b.height + 40)});
});
</script></body></html>"""


def run(*a, **k):
    return subprocess.run([EDGE, '--headless=new', '--disable-gpu', '--hide-scrollbars', '--virtual-time-budget=20000', *a],
                          capture_output=True, text=True, encoding='utf-8', timeout=180, **k)


for f in args:
    xml = open(f, encoding='utf-8').read()
    names = [html.unescape(n) for n in re.findall(r'<diagram name="([^"]*)"', xml)]
    for page, pname in enumerate(names or ['']):
        tmp = tempfile.mkdtemp()
        hp = os.path.join(tmp, 'v.html')
        open(hp, 'w', encoding='utf-8').write(PAGE.replace('__SRC__', json.dumps(xml).replace('</', '<\\/')).replace('__PAGE__', str(page)))
        url = 'file:///' + hp.replace('\\', '/')
        dom = run('--window-size=6000,6000', '--dump-dom', url).stdout
        m = re.search(r'<pre id="out"[^>]*>(.*?)</pre>', dom, flags=re.S)
        if not m or not m.group(1).strip():
            print('FAILED (no bounds)', f, page)
            continue
        b = json.loads(html.unescape(m.group(1)))
        base = os.path.splitext(f)[0]
        png = os.path.abspath(base + '.png' if len(names) <= 1 else f'{base} - {page + 1} {pname}.png')
        if os.path.exists(png):
            os.remove(png)
        run(f'--force-device-scale-factor={scale}', f'--window-size={b["w"]},{b["h"]}', f'--screenshot={png}', url)
        print('ok' if os.path.exists(png) else 'FAILED', png, b['w'], 'x', b['h'])
