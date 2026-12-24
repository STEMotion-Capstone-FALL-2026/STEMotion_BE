"""Build the logical schema (tables, primary keys, foreign keys, unique constraints, indexes) by replaying the Flyway
migrations of STEMotion_BE in version order. Output: JSON for Report 4 and a readable schema summary.
Usage: schema_from_migrations.py 'dir1;dir2' out.json out.md ['extra1.sql;extra2.sql' applied after the migrations]"""
import json, os, re, sys

mig_dirs, out_json, out_md = sys.argv[1].split(';'), sys.argv[2], sys.argv[3]


def version(f):
    return [int(x) for x in re.match(r'V([\d_]+)__', f).group(1).split('_')]


paths = {f: os.path.join(dd, f) for dd in mig_dirs for f in os.listdir(dd) if re.match(r'V[\d_]+__.*\.sql$', f)}
files = sorted(paths, key=version)
for extra in (sys.argv[4].split(';') if len(sys.argv) > 4 else []):
    paths[os.path.basename(extra)] = extra
    files.append(os.path.basename(extra))
tables, indexes = {}, []


def strip_comments(sql):
    sql = re.sub(r'--[^\n]*', '', sql)
    return re.sub(r'/\*.*?\*/', '', sql, flags=re.S)


def split_top(body):
    parts, depth, cur, quoted = [], 0, '', False
    for ch in body:
        if ch == "'":
            quoted = not quoted
        elif not quoted and ch in '([':
            depth += 1
        elif not quoted and ch in ')]':
            depth -= 1
        if ch == ',' and depth == 0 and not quoted:
            parts.append(cur.strip())
            cur = ''
        else:
            cur += ch
    if cur.strip():
        parts.append(cur.strip())
    return parts


def coltype(rest):
    m = re.match(r'\s*([A-Za-z_]+(?:\s+(?:PRECISION|VARYING|WITH(?:OUT)?\s+TIME\s+ZONE))*)\s*(\([\d,\s]*\))?', rest, flags=re.I)
    return (m.group(1).upper() + (m.group(2) or '').replace(' ', '')) if m else ''


def tname(n):
    return n.strip().strip('"').split('.')[-1].lower()


for f in files:
    sql = strip_comments(open(paths[f], encoding='utf-8').read())
    dyn = [x.replace("''", "'").replace('%s', 'uuid') for x in re.findall(r"EXECUTE\s+format\(\s*'((?:[^']|'')*)'", sql, flags=re.S | re.I)]
    for stmt in dyn + sql.split(';'):
        s = stmt.strip()
        if not s:
            continue
        m = re.match(r'CREATE\s+TABLE\s+(IF\s+NOT\s+EXISTS\s+)?([\w."]+)\s*\((.*)\)[^)]*$', s, flags=re.S | re.I)
        if m:
            name = tname(m.group(2))
            t = tables.setdefault(name, {'columns': [], 'types': {}, 'notnull': [], 'pk': [], 'fk': [], 'unique': [], 'checks': 0, 'since': f.split('__')[0]})
            for part in split_top(m.group(3)):
                p = part.strip()
                up = p.upper()
                if up.startswith('PRIMARY KEY'):
                    t['pk'] = [c.strip().strip('"') for c in re.search(r'\((.*?)\)', p).group(1).split(',')]
                elif up.startswith('FOREIGN KEY') or (up.startswith('CONSTRAINT') and 'FOREIGN KEY' in up):
                    mm = re.search(r'FOREIGN KEY\s*\((.*?)\)\s*REFERENCES\s+([\w."]+)', p, flags=re.I)
                    if mm:
                        t['fk'].append(f'{mm.group(1).strip()} -> {tname(mm.group(2))}')
                elif up.startswith('UNIQUE') or (up.startswith('CONSTRAINT') and 'UNIQUE' in up):
                    mm = re.search(r'UNIQUE\s*\((.*?)\)', p, flags=re.I)
                    if mm:
                        t['unique'].append(mm.group(1).strip())
                elif up.startswith('CHECK') or (up.startswith('CONSTRAINT') and 'CHECK' in up):
                    t['checks'] += 1
                elif up.startswith('CONSTRAINT') and 'PRIMARY KEY' in up:
                    t['pk'] = [c.strip() for c in re.search(r'\((.*?)\)', p).group(1).split(',')]
                else:
                    col = p.split()[0].strip('"')
                    t['columns'].append(col)
                    t['types'][col] = coltype(p.split(None, 1)[1] if len(p.split()) > 1 else '')
                    if 'NOT NULL' in up or 'PRIMARY KEY' in up:
                        t['notnull'].append(col)
                    if 'PRIMARY KEY' in up:
                        t['pk'] = [col]
                    mm = re.search(r'REFERENCES\s+([\w."]+)', p, flags=re.I)
                    if mm:
                        t['fk'].append(f'{col} -> {tname(mm.group(1))}')
                    if re.search(r'\bUNIQUE\b', up):
                        t['unique'].append(col)
                    if 'CHECK' in up:
                        t['checks'] += 1
            continue
        m = re.match(r'ALTER\s+TABLE\s+(IF\s+EXISTS\s+)?(ONLY\s+)?([\w."]+)\s+(.*)$', s, flags=re.S | re.I)
        if m and tname(m.group(3)) in tables:
            t = tables[tname(m.group(3))]
            rest = m.group(4)
            for part in split_top(rest):
                up = part.upper()
                mm = re.match(r'ADD\s+COLUMN\s+(IF\s+NOT\s+EXISTS\s+)?"?(\w+)"?(.*)', part, flags=re.I | re.S)
                if mm:
                    col = mm.group(2)
                    if col not in t['columns']:
                        t['columns'].append(col)
                    t.setdefault('types', {})[col] = coltype(mm.group(3))
                    if 'NOT NULL' in mm.group(3).upper():
                        t['notnull'].append(col)
                    r = re.search(r'REFERENCES\s+([\w."]+)', mm.group(3), flags=re.I)
                    if r:
                        t['fk'].append(f'{col} -> {tname(r.group(1))}')
                    continue
                mm = re.match(r'ALTER\s+COLUMN\s+"?(\w+)"?\s+SET\s+NOT\s+NULL', part, flags=re.I)
                if mm:
                    t['notnull'].append(mm.group(1))
                    continue
                mm = re.match(r'ALTER\s+COLUMN\s+"?(\w+)"?\s+DROP\s+NOT\s+NULL', part, flags=re.I)
                if mm:
                    t['notnull'] = [c for c in t['notnull'] if c != mm.group(1)]
                    continue
                mm = re.match(r'ALTER\s+COLUMN\s+"?(\w+)"?\s+(SET\s+DATA\s+)?TYPE\s+(.*)', part, flags=re.I | re.S)
                if mm:
                    t.setdefault('types', {})[mm.group(1)] = coltype(mm.group(3))
                    continue
                mm = re.match(r'DROP\s+COLUMN\s+(IF\s+EXISTS\s+)?"?(\w+)"?', part, flags=re.I)
                if mm and mm.group(2) in t['columns']:
                    t['columns'].remove(mm.group(2))
                    continue
                if 'FOREIGN KEY' in up:
                    r = re.search(r'FOREIGN KEY\s*\((.*?)\)\s*REFERENCES\s+([\w."]+)', part, flags=re.I)
                    if r and '%' not in r.group(1):  # skip format('... %I ...') inside a DO block
                        t['fk'].append(f'{r.group(1).strip()} -> {tname(r.group(2))}')
                elif re.search(r'ADD\s+CONSTRAINT\s+\w+\s+UNIQUE', part, flags=re.I):
                    r = re.search(r'UNIQUE\s*\((.*?)\)', part, flags=re.I)
                    if r:
                        t['unique'].append(r.group(1).strip())
                elif re.search(r'ADD\s+CONSTRAINT\s+\w+\s+CHECK', part, flags=re.I):
                    t['checks'] += 1
            continue
        m = re.match(r'DROP\s+TABLE\s+(IF\s+EXISTS\s+)?([\w."]+)', s, flags=re.I)
        if m:
            tables.pop(tname(m.group(2)), None)
            continue
        m = re.match(r'CREATE\s+(UNIQUE\s+)?INDEX\s+(CONCURRENTLY\s+)?(IF\s+NOT\s+EXISTS\s+)?(\w+)\s+ON\s+([\w."]+)\s*(USING\s+\w+\s*)?\((.*?)\)(.*)$', s, flags=re.S | re.I)
        if m:
            indexes.append({'name': m.group(4), 'table': tname(m.group(5)), 'unique': bool(m.group(1)),
                            'columns': ' '.join(m.group(7).split()), 'where': ' '.join(m.group(8).split())[:120], 'since': f.split('__')[0]})
            # a partial unique index (WHERE ...) is not a key of the table: it shows only in the index list
            if m.group(1) and not m.group(8).strip().upper().startswith('WHERE') and tname(m.group(5)) in tables:
                tables[tname(m.group(5))]['unique'].append(' '.join(m.group(7).split()))

for t in tables.values():
    t['notnull'] = [c for c in dict.fromkeys(t['notnull']) if c in t['columns']]
    t['fk'] = sorted(set(t['fk']))
    t['unique'] = sorted(set(t['unique']))
# The migrations read the type of the existing key before they add a column that points to it (varchar(36) in a new database,
# uuid in the production database, which is older than V1), so a foreign key always has the type of the key it points to.
for _ in range(2):  # twice: a key may itself be a foreign key
    for t in tables.values():
        for f in t['fk']:
            col, ref = f.split(' -> ')
            if ref in tables and tables[ref]['pk'] and col in t['types']:
                t['types'][col] = tables[ref]['types'][tables[ref]['pk'][0]]
json.dump({'migrations': files, 'tables': tables, 'indexes': indexes}, open(out_json, 'w', encoding='utf-8'), indent=1)
with open(out_md, 'w', encoding='utf-8') as o:
    o.write(f'# STEMotion schema replayed from {len(files)} Flyway migrations ({files[0]} to {files[-1]})\n\n')
    for n in sorted(tables):
        t = tables[n]
        o.write(f'## {n} (since {t["since"]})\n- columns: {", ".join(t["columns"])}\n- primary key: {", ".join(t["pk"]) or "-"}\n')
        o.write(f'- foreign keys: {"; ".join(t["fk"]) or "-"}\n- unique: {"; ".join(t["unique"]) or "-"}\n- check constraints: {t["checks"]}\n\n')
    o.write('## Indexes\n')
    for i in indexes:
        o.write(f'- {i["name"]} on {i["table"]}({i["columns"]}){" UNIQUE" if i["unique"] else ""} {i["where"]}\n')
print(len(files), 'migrations,', len(tables), 'tables,', len(indexes), 'indexes')
