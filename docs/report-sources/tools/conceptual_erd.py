"""Conceptual ERD of STEMotion in Chen notation: entities (rectangles), relationships (diamonds), 1 and N at the entity ends.
Three pages share the entities ClipProject, Workspace, ScriptVersion, Scene and Publication. Every entity names its table, and the
script stops when a table is not in the schema. Usage: conceptual_erd.py schema/schema.json out.drawio"""
import html, json, sys

TABLES = json.load(open(sys.argv[1], encoding='utf-8'))['tables']
# page: (title, {entity: (column, row, table or explanation, group)}, [(entity, how many, relationship, how many, entity)])
PAGES = [
 ('1 Team and projects', {
   'Applicant': (0, 0, 'workspace_application_members', 'team'), 'WorkspaceApplication': (1, 0, 'workspace_applications', 'team'),
   'WaitingMember': (0, 1, 'workspace_pending_members', 'team'), 'Workspace': (1, 1, 'workspaces', 'team'), 'WorkspaceMember': (2, 1, 'workspace_members', 'team'), 'User': (3, 1, 'users', 'team'),
   'CurriculumOutcome': (0, 2, '(2018 programme, file in the code)', 'stem'), 'ClipProject': (1, 2, 'clip_projects', 'content'), 'ProjectProposal': (2, 2, 'project_proposals', 'content')},
  [('WorkspaceApplication', '1', 'lists', 'N', 'Applicant'), ('WorkspaceApplication', '1', 'opens', '1', 'Workspace'), ('Workspace', '1', 'keeps a seat for', 'N', 'WaitingMember'),
   ('Workspace', '1', 'owns', 'N', 'ClipProject'), ('Workspace', '1', 'has', 'N', 'WorkspaceMember'), ('User', '1', 'joins as', 'N', 'WorkspaceMember'),
   ('CurriculumOutcome', '1', 'is taught by', 'N', 'ClipProject'), ('ProjectProposal', '1', 'becomes', '1', 'ClipProject'), ('WorkspaceMember', '1', 'proposes', 'N', 'ProjectProposal')]),
 ('2 Script, clip and publication', {
   'Template': (0, 0, 'remotion_templates', 'content'), 'ClipProject': (1, 0, 'clip_projects', 'content'), 'AiRequest': (2, 0, 'ai_requests', 'content'),
   'Scene': (0, 1, 'scenes', 'content'), 'ScriptVersion': (1, 1, 'script_versions', 'content'), 'FeedbackComment': (2, 1, 'feedback_comments', 'content'),
   'Composition': (1, 2, 'compositions', 'content'), 'RenderJob': (2, 2, 'render_jobs', 'content'), 'Clip': (3, 2, 'clips', 'content'), 'Publication': (3, 3, 'publications', 'content')},
  [('ClipProject', '1', 'asks', 'N', 'AiRequest'), ('ClipProject', '1', 'has', 'N', 'ScriptVersion'), ('ScriptVersion', '1', 'contains', 'N', 'Scene'),
   ('Template', '1', 'shapes', 'N', 'Scene'), ('ScriptVersion', '1', 'is produced as', '1', 'Composition'), ('Composition', '1', 'is rendered by', 'N', 'RenderJob'),
   ('RenderJob', '1', 'produces', '1', 'Clip'), ('Clip', '1', 'receives', 'N', 'FeedbackComment'),
   ('ScriptVersion', '1', 'receives', 'N', 'FeedbackComment'), ('Clip', '1', 'is released as', 'N', 'Publication')]),
 ('3 STEM framework', {
   'Workspace': (0, 0, 'workspaces', 'team'), 'StemSettings': (1, 0, 'stem_settings', 'stem'), 'StemPolicy': (2, 0, 'stem_catalog', 'stem'),
   'StemAssessment': (0, 1, 'stem_assessments', 'stem'), 'ScriptVersion': (1, 1, 'script_versions', 'content'), 'StemBrief': (2, 1, 'stem_briefs', 'stem'), 'StemValidationRun': (3, 1, 'stem_validation_runs', 'stem'),
   'LearningCard': (0, 2, 'stem_p5_snapshots', 'stem'), 'Scene': (1, 2, 'scenes', 'content'), 'StemEvidence': (2, 2, 'stem_evidence', 'stem'),
   'Publication': (0, 3, 'publications', 'content')},
  [('Workspace', '1', 'is configured by', '1', 'StemSettings'), ('StemSettings', 'N', 'allows', 'N', 'StemPolicy'), ('StemPolicy', '1', 'guides', 'N', 'StemBrief'),
   ('ScriptVersion', '1', 'is described by', '1', 'StemBrief'), ('StemBrief', '1', 'is checked by', 'N', 'StemValidationRun'), ('StemBrief', '1', 'is proved by', 'N', 'StemEvidence'),
   ('Scene', '1', 'shows', 'N', 'StemEvidence'), ('ScriptVersion', '1', 'contains', 'N', 'Scene'), ('ScriptVersion', '1', 'is scored by', 'N', 'StemAssessment'),
   ('Publication', '1', 'freezes', '1', 'LearningCard')]),
]
LOOK = {'team': ('#e1d5e7', '#9673a6'), 'content': ('#d5e8d4', '#5b9a4a'), 'stem': ('#ffe6cc', '#d79b00')}
W, H, DX, DY = 210, 62, 440, 230
missing = [f'{e}: {t}' for _, entities, _ in PAGES for e, (_, _, t, _) in entities.items() if not t.startswith('(') and t not in TABLES]
if missing:
    sys.exit('No such table: ' + ', '.join(missing))
pages = []
for title, entities, relations in PAGES:
    cells = []
    def vertex(value, style, x, y, w, h):
        cells.append(f'<mxCell id="c{len(cells) + 2}" value="{html.escape(value)}" style="{style}" vertex="1" parent="1"><mxGeometry x="{x:.0f}" y="{y:.0f}" width="{w}" height="{h}" as="geometry"/></mxCell>')
    def line(x1, y1, x2, y2):
        cells.append(f'<mxCell id="c{len(cells) + 2}" style="endArrow=none;html=1;strokeColor=#444444;strokeWidth=1.5;" edge="1" parent="1"><mxGeometry relative="1" as="geometry">'
                     f'<mxPoint x="{x1:.0f}" y="{y1:.0f}" as="sourcePoint"/><mxPoint x="{x2:.0f}" y="{y2:.0f}" as="targetPoint"/></mxGeometry></mxCell>')
    centre = {e: (c * DX + W / 2, r * DY + H / 2) for e, (c, r, _, _) in entities.items()}
    marks = []
    for a, na, name, nb, b in relations:
        (xa, ya), (xb, yb) = centre[a], centre[b]
        if xa != xb and ya != yb or abs(xa - xb) > DX or abs(ya - yb) > DY:   # bend once, along the row of b
            xc, yc = xa, yb
            assert (xc, yc) not in centre.values() and ya != yb or ya == yb, f'{a} to {b} runs over an entity'
            if ya == yb:
                xc, yc = xb, ya
        else:
            xc, yc = xb, yb
        line(xa, ya, xc, yc)
        if (xc, yc) != (xb, yb):
            line(xc, yc, xb, yb)
        for x, y, n, tx, ty in ((xa, ya, na, xc, yc), (xb, yb, nb, *((xc, yc) if (xc, yc) != (xb, yb) else (xa, ya)))):
            sx, sy = (tx > x) - (tx < x), (ty > y) - (ty < y)
            marks.append((n, x + sx * (W / 2 + 14) - 12 + (14 if sy else 0), y + sy * (H / 2 + 14) - 12 - (14 if sx else 0)))
        px, py = (xc, yc) if (xc, yc) != (xb, yb) else ((xa + xb) / 2, (ya + yb) / 2)
        marks.append((name, px - 78, py - 31))
    for text, x, y in marks:
        if len(text) == 1:
            vertex(f'<b>{text}</b>', 'text;html=1;align=center;verticalAlign=middle;fontSize=17;', x, y, 24, 24)
        else:
            vertex(text, 'rhombus;whiteSpace=wrap;html=1;fillColor=#dae8fc;strokeColor=#6c8ebf;fontSize=13;spacing=6;', x, y, 156, 62)
    for e, (_, _, table, group) in entities.items():
        fill, stroke = LOOK[group]
        x, y = centre[e]
        vertex(f'<b style="font-size:16px">{e}</b><br><span style="font-size:11px">{table}</span>', f'rounded=0;whiteSpace=wrap;html=1;fillColor={fill};strokeColor={stroke};strokeWidth=1.5;', x - W / 2, y - H / 2, W, H)
    rows = max(r for _, r, _, _ in entities.values())
    vertex('Rectangle: entity with its table. Diamond: relationship. 1 and N: how many at that end. Purple: people and team. Green: content. Orange: STEM framework.',
           'text;html=1;align=left;fontSize=13;fontColor=#555555;', 0, rows * DY + H + 26, 1000, 24)
    pages.append(f'<diagram name="{title}" id="e{len(pages) + 1}"><mxGraphModel grid="0" page="0"><root><mxCell id="0"/><mxCell id="1" parent="0"/>{"".join(cells)}</root></mxGraphModel></diagram>')
open(sys.argv[2], 'w', encoding='utf-8', newline='\n').write(f'<mxfile host="app.diagrams.net">{"".join(pages)}</mxfile>\n')
print(len(pages), 'pages,', len({e for _, entities, _ in PAGES for e in entities}), 'entities')
