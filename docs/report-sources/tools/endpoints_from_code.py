"""List the REST endpoints of the Spring controllers with their authorization expression.
Usage: endpoints_from_code.py src/main/java out.md"""
import os, re, sys

root, out = sys.argv[1:3]
rows = []
for dp, _, fs in os.walk(root):
    for f in fs:
        if not f.endswith('Controller.java'):
            continue
        src = open(os.path.join(dp, f), encoding='utf-8').read()
        base = ''
        m = re.search(r'@RequestMapping\(\s*(?:value\s*=\s*|path\s*=\s*)?"([^"]*)"\s*\)\s*(?:@\w+[^\n]*\n\s*)*public\s+class', src)
        if m:
            base = m.group(1)
        for mm in re.finditer(r'@(Get|Post|Put|Patch|Delete)Mapping(?:\(\s*(?:value\s*=\s*|path\s*=\s*)?"([^"]*)"[^)]*\))?(.*?)public\s+[\w<>?, .\[\]]+\s+(\w+)\s*\(', src, flags=re.S):
            verb, path, between, method = mm.groups()
            pre = re.search(r'@PreAuthorize\("([^"]+)"\)', between)
            summ = re.search(r'summary\s*=\s*"([^"]+)"', between)
            full = (base + (path or '')).replace('//', '/')
            if not full.startswith('/api'):
                full = '/api/v1' + full if not full.startswith('/') else '/api/v1' + full
            rows.append((full, verb.upper(), method, f[:-5], pre.group(1) if pre else 'authenticated', summ.group(1) if summ else ''))
rows.sort()
with open(out, 'w', encoding='utf-8') as o:
    o.write(f'# STEMotion core API endpoints generated from the controllers ({len(rows)} endpoints)\n\n| Method | Path | Handler | Authorization | Summary |\n|---|---|---|---|---|\n')
    for p, v, m, c, a, s in rows:
        o.write(f'| {v} | {p} | {c}.{m} | {a} | {s} |\n')
print(len(rows), 'endpoints')
