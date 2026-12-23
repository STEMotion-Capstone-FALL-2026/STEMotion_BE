"""Check that what the diagrams name exists in the code: classes, methods, attributes, statuses, endpoints and error codes.
It finds a renamed or deleted name; it does not prove that the order of the steps is right (a person reads that).
Usage: check_diagrams.py ../../src/main/java diagrams [render_repo]"""
import os, re, sys

from endpoints_from_code import endpoints

SRC, DIAGRAMS = sys.argv[1:3]
BACKEND = os.path.abspath(os.path.join(SRC, '..', '..', '..'))
RENDER = sys.argv[3] if len(sys.argv) > 3 else os.path.join(BACKEND, '..', 'STEMotion_RENDER')
OUTSIDE = {'PostgreSQL', 'MinIO', 'AI service', 'LLM provider', 'Render worker', 'YouTube Data API'}
# Words in capitals that are SQL, HTTP or programme names, not codes of this system.
NOT_A_CODE = {'AFTER_COMMIT'}

text = lambda path: open(path, encoding='utf-8').read()
sources = {}
for root, ext in ((SRC, '.java'), (os.path.join(BACKEND, 'services', 'ai', 'app'), '.py'), (os.path.join(RENDER, 'src'), '.ts')):
    for folder, _, files in os.walk(root):
        for name in files:
            if name.endswith(ext):
                sources[os.path.join(folder, name)] = text(os.path.join(folder, name))
java = {p: s for p, s in sources.items() if p.endswith('.java')}
everything = '\n'.join(sources.values())
classes, enums = {}, {}
for source in java.values():
    source = re.sub(r'/\*.*?\*/|//[^\n]*', '', source, flags=re.S)
    for m in re.finditer(r'\b(class|record|interface|enum)\s+([A-Z]\w*)', source):
        if m.group(1) == 'enum':
            body = source[source.index('{', m.end()) + 1:]
            enums.setdefault(m.group(2), set()).update(re.findall(r'\b[A-Z][A-Z0-9_]*\b', re.split(r'[;}]', body)[0]))
        classes.setdefault(m.group(2), source)

normal = lambda path: re.sub(r'\{[^}]*\}|:\w+', '{}', path)
api = {(verb, normal(path.replace('/api/v1', '', 1))) for path, verb, *_ in endpoints(SRC)}
worker = {(v.upper(), normal(p)) for v, p in re.findall(r"app\.(get|post|put|delete)\('([^']+)'", everything)}
ai = {(v.upper(), p) for v, p in re.findall(r'@app\.(get|post)\("([^"]+)"', everything)}
routes = api | worker | ai
problems, checked = [], {'classes': 0, 'methods': 0, 'attributes': 0, 'statuses': 0, 'endpoints': 0, 'codes': 0}


def need(ok, kind, file, what):
    checked[kind] += 1
    if not ok:
        problems.append(f'{file}: {kind[:-1]} not found in the code: {what}')


def method_in(owner, method):
    source = classes.get(owner, '')
    return re.search(rf'[\w>\]]\s+{method}\s*\(', source) or f'on{method}' in source


for file in sorted(os.listdir(DIAGRAMS)):
    if not file.endswith('.mmd'):
        continue
    source = text(os.path.join(DIAGRAMS, file))
    if 'erd-logical' in file:      # generated from the migrations
        continue
    lines = source.splitlines()
    for verb, path in re.findall(r'\b(GET|POST|PUT|PATCH|DELETE) (/[\w{}/.-]+)', source):
        need((verb, normal(path)) in routes, 'endpoints', file, f'{verb} {path}')
    for code in set(re.findall(r'\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\b', source)) - NOT_A_CODE:
        need(re.search(rf'\b{code}\b', everything), 'codes', file, code)
    if source.startswith('sequenceDiagram'):
        people = dict(re.findall(r'participant (\w+) as (.+)', source))
        for name in people.values():
            if name not in OUTSIDE:
                need(name in classes, 'classes', file, name)
        for line in lines:
            m = re.match(r'\s*(\w+)-?->>(\w+): (.*)', line)
            if not m:
                continue
            for method in re.findall(r'\b([a-z][a-zA-Z]+)\(', m.group(3)):
                owners = [people[k] for k in m.groups()[:2] if k in people and people[k] in classes]
                need(any(method_in(o, method) for o in owners), 'methods', file, f'{method}() on {" or ".join(owners)}')
    elif source.startswith('classDiagram'):
        for name, body in re.findall(r'class (\w+) \{(.*?)\n  \}', source, re.S):
            need(name in classes, 'classes', file, name)
            for method in re.findall(r'[+-](\w+)\(', body):
                need(method_in(name, method), 'methods', file, f'{name}.{method}()')
            for kind, field in re.findall(r'^\s+([A-Za-z]+) (\w+)$', body, re.M):
                if (field, kind) != ('id', 'UUID'):   # the id comes from the shared base class
                    need(re.search(rf'\b{field}\b\s*(=|;)', classes.get(name, '')), 'attributes', file, f'{name}.{field}')
    elif source.startswith('stateDiagram'):
        enum = {'r3-sm-script': 'ScriptStatus', 'r3-sm-video': 'VideoStatus', 'r3-sm-workspace': 'WorkspaceStatus'}[file[:-4]]
        for state in set(re.findall(r'^\s+(?:\[\*\]|\w+) --> (\w+)', source, re.M)) | set(re.findall(r'^\s+(\w+) -->', source, re.M)):
            need(state in enums.get(enum, ()), 'statuses', file, f'{enum}.{state}')

print('Checked:', ', '.join(f'{n} {k}' for k, n in checked.items()))
print('\n'.join(problems) or 'Every name exists in the code.')
sys.exit(1 if problems else 0)
