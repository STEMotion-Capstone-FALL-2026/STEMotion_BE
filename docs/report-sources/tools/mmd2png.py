"""Render a Mermaid file to SVG and PNG with headless Edge: mmd2png.py diagram.mmd [scale]
Step 1 dumps the DOM of a page that runs mermaid; step 2 screenshots the extracted SVG at its own size."""
import html, os, re, subprocess, sys, tempfile

EDGE = next(p for p in [r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
                        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe"] if os.path.exists(p))
src = sys.argv[1]
scale = sys.argv[2] if len(sys.argv) > 2 else '1.6'
base = os.path.splitext(src)[0]
code = open(src, encoding='utf-8').read()
page = f"""<!doctype html><html><head><meta charset="utf-8">
<script src="https://cdn.jsdelivr.net/npm/mermaid@10.9.1/dist/mermaid.min.js"></script></head>
<body style="margin:0;background:#fff"><pre class="mermaid">{html.escape(code)}</pre>
<script>mermaid.initialize({{startOnLoad:true, theme:'neutral', securityLevel:'loose', flowchart:{{htmlLabels:false, curve:'basis'}},
 themeVariables:{{fontFamily:'Segoe UI, Arial, sans-serif', fontSize:'15px'}}}});</script></body></html>"""
tmp = tempfile.mkdtemp()
hp = os.path.join(tmp, 'm.html')
open(hp, 'w', encoding='utf-8').write(page)
dom = subprocess.run([EDGE, '--headless=new', '--disable-gpu', '--virtual-time-budget=15000', '--dump-dom',
                      'file:///' + hp.replace('\\', '/')], capture_output=True, text=True, encoding='utf-8', timeout=120).stdout
m = re.search(r'<svg[^>]*id="mermaid[^"]*".*?</svg>', dom, flags=re.S)
if not m:
    sys.exit('mermaid render failed: ' + dom[-400:])
svg = m.group(0)
if 'Syntax error' in svg:
    sys.exit('MERMAID SYNTAX ERROR in ' + src)
vb = re.search(r'viewBox="([-\d.]+) ([-\d.]+) ([\d.]+) ([\d.]+)"', svg)
w, h = float(vb.group(3)), float(vb.group(4))
root_end = svg.index('>')
root = svg[:root_end]
root = re.sub(r'\s(width|height)="[^"]*"', '', root)
root = re.sub(r'\sstyle="[^"]*"', '', root)
svg = root + f' width="{w:.0f}" height="{h:.0f}" style="background:#fff"' + svg[root_end:]
if 'xmlns="http://www.w3.org/2000/svg"' not in svg[:300]:
    svg = svg.replace('<svg', '<svg xmlns="http://www.w3.org/2000/svg"', 1)
svg = svg.replace('<br>', '<br/>')
open(base + '.svg', 'w', encoding='utf-8').write('<?xml version="1.0" encoding="UTF-8"?>\n' + svg)
png = base + '.png'
if os.path.exists(png):
    os.remove(png)
subprocess.run([EDGE, '--headless=new', '--disable-gpu', '--hide-scrollbars', f'--force-device-scale-factor={scale}',
                f'--window-size={int(w) + 2},{int(h) + 2}', f'--screenshot={png}',
                'file:///' + (base + '.svg').replace('\\', '/')], capture_output=True, timeout=120)
print('ok' if os.path.exists(png) else 'FAILED', png, f'{w:.0f}x{h:.0f}')
