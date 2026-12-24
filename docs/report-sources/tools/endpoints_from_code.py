"""List the REST endpoints of the Spring controllers with their authorization rule.
The rule is the @PreAuthorize of the method, else the one of the class, else SecurityConfig (public, refused or signed in).
Usage: endpoints_from_code.py src/main/java out.md"""
import os, re, sys

MAPPING = re.compile(r'@(Get|Post|Put|Patch|Delete)Mapping(?:\(([^)]*)\))?(.*?)public\s+[\w<>?, .\[\]]+?\s+(\w+)\s*\(', re.S)
PRE = re.compile(r'@PreAuthorize\(\s*"([^"]+)"\s*\)')


def path_of(args):
    m = re.search(r'(?:^|value\s*=\s*|path\s*=\s*)"([^"]*)"', (args or '').strip())
    return m.group(1) if m else ''


def security_rules(root):
    src = open(os.path.join(root, 'com/stemotion/core/config/SecurityConfig.java'), encoding='utf-8').read()
    rules = {}
    for args, rule in re.findall(r'\.requestMatchers\(([^)]*)\)\.(\w+)\(\)', src):
        for p in re.findall(r'"([^"]+)"', args):
            rules[p] = {'permitAll': 'public', 'denyAll': 'refused', 'authenticated': 'signed in'}[rule]
    return rules


def endpoints(root):
    rules, rows = security_rules(root), []
    for folder, _, files in os.walk(root):
        for name in sorted(files):
            if not name.endswith('Controller.java'):
                continue
            src = open(os.path.join(folder, name), encoding='utf-8').read()
            head = re.search(r'((?:@[^\n]*\n\s*)+)public\s+class\s', src)
            head = head.group(1) if head else ''
            base = path_of((re.search(r'@RequestMapping\(([^)]*)\)', head) or [None, ''])[1])
            of_class = PRE.search(head)
            for verb, args, between, method in MAPPING.findall(src):
                rule = PRE.search(between) or of_class
                full = (base + path_of(args)).replace('//', '/')
                full = full if full.startswith('/api') else '/api/v1/' + full.lstrip('/')
                summary = re.search(r'summary\s*=\s*"([^"]+)"', between)
                rows.append((full, verb.upper(), f'{name[:-5]}.{method}', rule.group(1) if rule else rules.get(full, 'signed in'),
                             summary.group(1) if summary else ''))
    return sorted(rows)


if __name__ == '__main__':
    rows = endpoints(sys.argv[1])
    distinct = len({(verb, path) for path, verb, *_ in rows})
    with open(sys.argv[2], 'w', encoding='utf-8', newline='\n') as out:
        out.write(f'# STEMotion core API endpoints generated from the controllers ({distinct} endpoints, {len(rows)} handler methods)\n\n'
                  'Two endpoints have two methods each: one takes JSON, the other a form with a file.\n\n'
                  '"signed in" means that any signed-in account may call it; the service then checks the workspace or project.\n\n'
                  '| Method | Path | Handler | Authorization | Summary |\n|---|---|---|---|---|\n')
        for path, verb, handler, rule, summary in rows:
            out.write(f'| {verb} | {path} | {handler} | {rule} | {summary} |\n')
    print(distinct, 'endpoints,', len(rows), 'handler methods')
