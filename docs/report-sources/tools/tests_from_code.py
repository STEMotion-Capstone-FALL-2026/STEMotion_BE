"""List the JUnit test methods of STEMotion_BE (class, path, method, display name). Usage: tests_from_code.py be_root out.json"""
import json, os, re, sys

root, out_path = sys.argv[1:3]
out = {}
for dp, _, fs in os.walk(os.path.join(root, 'src', 'test', 'java')):
    for f in fs:
        if not f.endswith('.java'):
            continue
        p = os.path.join(dp, f)
        src = open(p, encoding='utf-8').read()
        meths = []
        for m in re.finditer(r'@Test\b(.*?)\bvoid\s+(\w+)\s*\(', src, flags=re.S):
            dn = re.search(r'@DisplayName\("([^"]+)"\)', m.group(1))
            meths.append({'m': m.group(2), 'dn': dn.group(1) if dn else ''})
        if meths:
            rel = os.path.relpath(p, root).replace(os.sep, '/')
            out[f[:-5]] = {'path': rel, 'tests': meths}
json.dump(out, open(out_path, 'w', encoding='utf-8'), indent=0)
print(len(out), 'classes', sum(len(v['tests']) for v in out.values()), 'methods')
