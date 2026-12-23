"""Generate the logical ERDs of Report 4 (Mermaid erDiagram) from schema/schema.json, one diagram per table group.
Solid lines are FOREIGN KEY constraints; dashed lines are id columns that reference a table without a constraint
(the tables since V27 were created without foreign keys on purpose). Tables of another group appear as stubs (key only).
Usage: erd_logical.py schema.json out_dir"""
import json, os, re, sys

SCHEMA, OUT = sys.argv[1:3]
T = json.load(open(SCHEMA, encoding='utf-8'))['tables']

GROUPS = [
    ('r4-erd-logical-1-accounts', 'Accounts, workspaces, sign-in, notifications and settings',
     ['users', 'workspaces', 'workspace_members', 'google_login_whitelist', 'google_identities', 'google_auth_challenges',
      'account_security_audit', 'notification_outbox', 'notification_audit', 'ai_provider_settings', 'youtube_channel_connections']),
    ('r4-erd-logical-2-content', 'Projects, scripts, production, review and publishing',
     ['clip_projects', 'script_versions', 'scenes', 'compositions', 'remotion_templates', 'render_jobs', 'clips',
      'feedback_comments', 'status_histories', 'ai_requests', 'publish_records', 'publications']),
    ('r4-erd-logical-3-stem', 'STEM framework',
     ['stem_catalog', 'stem_settings', 'stem_briefs', 'stem_evidence', 'stem_validation_runs', 'stem_validation_limits',
      'stem_assessments', 'stem_receipts', 'stem_audit', 'stem_p5_snapshots', 'stem_p5_compatibility']),
    ('r4-erd-logical-4-collab', 'Project collaboration (V28)',
     ['project_proposals', 'project_members', 'project_join_requests', 'edit_leases', 'contribution_events']),
    ('r4-erd-logical-5-notices-applications', 'In-app notifications, workspace applications and waiting members (V33 to V35, V39)',
     ['app_notifications', 'workspace_applications', 'workspace_application_members', 'workspace_pending_members']),
]
assert sorted(sum((g[2] for g in GROUPS), [])) == sorted(T), 'every table must be in exactly one group'

# id columns without a constraint whose target is unambiguous
LOGICAL = {'project_id': 'clip_projects', 'workspace_id': 'workspaces', 'script_version_id': 'script_versions',
           'clip_id': 'clips', 'user_id': 'users', 'actor_id': 'users', 'holder_id': 'users', 'proposer_id': 'users',
           'decided_by': 'users', 'revoked_by': 'users', 'released_by': 'users', 'connected_by': 'users',
           'created_by': 'users', 'updated_by': 'users', 'recipient_id': 'users', 'reviewed_by': 'users', 'invited_by': 'users'}


def mtype(t):
    t = t.lower().replace('timestamp with time zone', 'timestamptz').replace('timestamp without time zone', 'timestamp')
    t = t.replace('double precision', 'double').replace('character varying', 'varchar')
    t = re.sub(r'\(\d+,\s*\d+\)', '', t)   # numeric(12,6) -> numeric: Mermaid types cannot hold commas
    return re.sub(r'\s+', '_', t) or 'text'


def refs(name):
    t = T[name]
    out = []
    for f in t['fk']:
        cols, target = f.split(' -> ')
        cols = [c.strip() for c in cols.split(',')]
        out.append((cols, target, True))
    fkcols = {c for cols, _, _ in out for c in cols}
    for c in t['columns']:
        if c in LOGICAL and c not in fkcols and LOGICAL[c] != name:
            out.append(([c], LOGICAL[c], False))
    return out


def entity(name, full):
    t = T[name]
    lines = [f'  {name.upper()} {{']
    fk = {c for cols, _, real in refs(name) if real for c in cols}
    lg = {c for cols, _, real in refs(name) if not real for c in cols}
    uq = {u for u in t['unique'] if ',' not in u}
    cols = t['columns'] if full else t['pk']
    for c in cols:
        keys = [k for k, ok in (('PK', c in t['pk']), ('FK', c in fk), ('UK', c in uq and c not in t['pk'])) if ok]
        line = f'    {mtype(t["types"].get(c, "text"))} {c}'
        if keys:
            line += ' ' + ', '.join(keys)
        if c in lg:
            line += ' "ref, no FK"'
        lines.append(line)
    lines.append('  }')
    return lines


for fname, title, tables in GROUPS:
    rels, stubs = [], []
    for n in tables:
        for cols, target, real in refs(n):
            t = T[n]
            one_to_one = len(cols) == 1 and cols[0] in t['unique']
            mandatory = all(c in t['notnull'] for c in cols)
            parent = '||' if mandatory else '|o'
            child = 'o|' if one_to_one else 'o{'
            line = '--' if real else '..'
            rels.append(f'  {target.upper()} {parent}{line}{child} {n.upper()} : "{", ".join(cols)}"')
            if target not in tables and target not in stubs:
                stubs.append(target)
    body = ['erDiagram']
    for n in tables:
        body += entity(n, True)
    for n in stubs:
        body += entity(n, False)
    body += sorted(set(rels))
    path = os.path.join(OUT, fname + '.mmd')
    open(path, 'w', encoding='utf-8').write('\n'.join(body) + '\n')
    print(path, len(tables), 'tables,', len(stubs), 'stubs,', len(set(rels)), 'relationships')
