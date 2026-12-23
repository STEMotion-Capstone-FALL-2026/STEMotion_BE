"""Use cases of STEMotion: the only table the use case diagrams and the use case list are drawn from.
Every use case names the controller methods (or the web file) that carry it out; the script stops when one does not exist.
Usage: use_cases.py ../../src/main/java ../../../STEMotion_FE diagrams"""
import html, os, sys

from endpoints_from_code import endpoints

# id: (name, actors, what it does, carried out by); a name with a slash is a file of the web application
UC = {
 1: ('Sign in with an account', 'Guest', 'Sign in with the username and password an Admin gave', 'Auth.login'),
 2: ('Sign out', 'Authorized User', 'End the session', 'src/services/authService.ts'),
 3: ('Change password', 'Authorized User', 'Change the password; forced after the first password sign-in', 'Auth.changePassword'),
 4: ('Create clip project', 'Writer', 'Name the project and choose one outcome of the 2018 curriculum; subject and grade follow from it', 'Script.create'),
 5: ('Edit clip project', 'Writer', 'Change the title; subject and grade stay those of the curriculum outcome', 'Script.update'),
 6: ('Write script scene by scene', 'Writer', 'Edit scenes with autosave', 'Script.update'),
 7: ('View script history', 'Writer, Reviewer', 'See the scenes changed since the last submission and the request of the Reviewer', 'Script.versions Script.diff'),
 8: ('Request AI draft or analysis', 'Writer', 'Ask the AI for a draft, a segmentation, hard sentences, concepts or terms', 'Ai.generate Ai.approaches Ai.action'),
 9: ('Accept or ignore AI suggestions', 'Writer', 'Decide on each suggestion; the AI never writes to the script', 'Ai.decision'),
 10: ('Submit script for review', 'Writer', 'Lock the version and send it to the Reviewer', 'Script.submitForReview'),
 11: ('View project dashboard', 'Authorized User', 'See the projects of the workspace by stage', 'Script.findByWorkspace'),
 12: ('Answer and resolve notes', 'Writer, Producer', 'Reply to review notes and mark them fixed', 'Feedback.reply Feedback.resolve Feedback.reopen'),
 13: ('Review script', 'Reviewer', 'Read a submitted version against its curriculum outcome and STEM brief', 'Script.findById'),
 14: ('Open draft composition', 'Producer', 'Open the composition of an approved script', 'Composition.get'),
 15: ('Edit scene layout and theme', 'Producer', 'Edit scene blocks, layout and theme', 'Composition.update'),
 16: ('Sync narration and captions', 'Producer', 'Set scene durations from the measured narration', 'NarrationTools.syncDurations NarrationTools.ttsPreview'),
 17: ('Submit clip for video review', 'Producer', 'Send the composition to the Reviewer before an MP4 exists', 'Feedback.submitVideoReview'),
 18: ('Review clip', 'Reviewer', 'Watch the clip or its composition with the notes and the QA report', 'Feedback.findByProject'),
 19: ('View QA report', 'Reviewer', 'Read the automatic checks of the clip', 'Feedback.qaReport'),
 20: ('Render clip', 'Producer', 'Render the MP4 at 1080p and 30 fps, retry or cancel a job', 'Render.start Render.retry Render.cancel'),
 21: ('Compare two renders', 'Reviewer', 'Play two finished renders side by side', 'Render.history src/components/modals/ClipCompareModal.tsx'),
 22: ('Publish clip', 'Producer', 'Publish an approved clip to the library, with an LMS embed code, and to YouTube', 'Publish.publish Publish.history'),
 23: ('Browse media library', 'Authorized User', 'Find and play published clips', 'Library.findClips Library.findClip'),
 24: ('Manage accounts', 'Admin', 'Create accounts, change the system role, lock or delete an account', 'User.findAll User.create User.update User.delete'),
 25: ('Create or rename workspace', 'Admin', 'Create a workspace with its Leader and team from existing accounts', 'Workspace.create Workspace.update Workspace.findAll'),
 26: ('Manage scene templates', 'Admin', 'Register and edit the scene templates', 'Template.findAll Template.create Template.update Template.delete'),
 27: ('Monitor renders', 'Admin', 'Watch the render queue and its failures', 'Admin.metrics Admin.renderJobs Admin.overview'),
 28: ('Archive project', 'Writer, Leader, Admin', 'Hide a project without deleting its clips', 'Script.delete'),
 29: ('Propose a project', 'Writer, Leader', 'Propose a project with its curriculum outcome; the Leader approves or rejects it', 'Collab.propose Collab.approve Collab.reject'),
 30: ('Join a project', 'Authorized User, Leader', 'Ask for the project role of your workspace role; the Leader approves, and joins without asking', 'Collab.requestJoin Collab.approveJoin Collab.rejectJoin Collab.revoke Collab.team'),
 31: ('Hold the editing turn', 'Writer, Producer', 'Be the only one who edits a draft or a composition', 'Collab.acquire Collab.lease Collab.release'),
 32: ('View project contributions', 'Authorized User', 'See who did what in a project', 'Collab.contributions'),
 33: ('Use the Leader dashboard', 'Leader', 'Decide proposals and join requests, follow the progress of the projects', 'Collab.dashboard Collab.proposals'),
 34: ('Set AI budget and voices', 'Admin', 'Set the allowed models, voices and the monthly and per-clip budget', 'Collab.aiSettings Collab.saveAiSettings'),
 35: ('View clip project', 'Authorized User', 'Open a project read-only', 'Script.findById'),
 36: ('View script', 'Authorized User', 'Read a script version', 'Script.findById Script.versions'),
 37: ('Select workspace', 'Authorized User', 'Choose the workspace to work in', 'Workspace.findMine'),
 38: ('View review decisions', 'Writer, Producer', 'See the script and video decisions with their reasons', 'Feedback.reviewHistory'),
 39: ('Preview clip', 'Producer', 'Play the composition in the browser', 'src/components/views/ProducerStudio/ProducerStudio.tsx'),
 40: ('View render history', 'Producer', 'See the render jobs of a project and their progress', 'Render.history Render.status'),
 41: ('Export video or embed code', 'Authorized User', 'Save the MP4 or copy the LMS embed code', 'Library.findClip'),
 42: ('View review queue', 'Reviewer', 'See the scripts and clips that wait for review', 'Script.reviewQueue'),
 43: ('Write STEM brief', 'Writer', 'Write the objectives, student tasks, STEM fields and lesson steps', 'Stem.create Stem.get Stem.save'),
 44: ('Request AI help from the brief', 'Writer', 'AI suggestions that use the brief and its sources', 'StemGroundedAi.grounded'),
 45: ('Add a brief to an old project', 'Writer', 'Add a STEM brief to a project made before the STEM framework', 'Stem.create'),
 46: ('Choose curriculum outcome', 'Writer', 'Search the 2018 curriculum by the knowledge to teach; AI may name the knowledge behind a product', 'Curriculum.search Ai.knowledge'),
 47: ('Link S, T, E, M to scenes', 'Writer', 'Show in which scene or task S, T, E and M appear', 'Stem.save'),
 48: ('Check STEM brief', 'Writer', 'Run the STEM rule checks', 'Stem.validate'),
 49: ('Check that content is unchanged', 'Producer', 'Compare the content with the approved one', 'StemArtifact.status'),
 50: ('Choose scene assets', 'Producer', 'Choose the pictures and icons of a scene', 'Composition.update'),
 51: ('Publish STEM learning card', 'Producer', 'Freeze the learning card with the publication', 'Publish.publish'),
 52: ('Score STEM rubric', 'Reviewer', 'Score the rubric with evidence', 'Script.approve Feedback.approveVideo'),
 53: ('Comment on a scene', 'Reviewer', 'Pin a note to a scene', 'Feedback.create'),
 54: ('Approve script', 'Reviewer', 'Approve the version', 'Script.approve'),
 55: ('Request script changes', 'Reviewer', 'Return the script with a reason', 'Script.requestChanges'),
 56: ('Check clip against outcome', 'Reviewer', 'Check the clip against the curriculum outcome and the approved brief', 'Stem.get StemArtifact.status'),
 57: ('Pin a note to a time', 'Reviewer', 'Pin a note to a time of the clip', 'Feedback.create'),
 58: ('Approve clip', 'Reviewer', 'Approve the clip', 'Feedback.approveVideo'),
 59: ('Return clip to production', 'Reviewer', 'Send the clip back with a reason', 'Feedback.sendBack'),
 60: ('Manage Google whitelist', 'Admin', 'Add, revoke and restore the Gmail addresses that may sign in', 'GoogleWhitelist.list GoogleWhitelist.add GoogleWhitelist.update GoogleWhitelist.resend'),
 61: ('Manage members', 'Leader', 'Add a person by Gmail or account name, pause or remove a member, hand over the lead; an Admin only appoints a Leader when none can act', 'Workspace.members Workspace.addMember Workspace.pendingMembers Workspace.cancelPendingMember Workspace.updateMember Workspace.removeMember'),
 62: ('Set STEM mode', 'Leader, Admin', 'Choose whether the STEM checks advise or block', 'Stem.settings'),
 63: ('Manage STEM catalogue', 'Admin', 'Import versions of policies, rubrics and frameworks', 'Stem.importCatalog Stem.catalog Stem.frameworks'),
 64: ('Monitor AI cost', 'Admin', 'Watch AI requests, failures and cost against the budget', 'AiUsage.usage AiUsage.summary'),
 65: ('View or update profile', 'Authorized User', 'Read the profile and change the display name', 'Profile.get Profile.rename'),
 66: ('Link Google account', 'Authorized User', 'Link a whitelisted Google account to a local account', 'Profile.link Profile.challenge'),
 67: ('Filter library', 'Authorized User', 'Filter published clips by subject, level, grade, outcome and context', 'Library.filters Library.findClips'),
 68: ('Change workspace status', 'Admin', 'Pause, archive or reactivate a workspace with a reason', 'Workspace.changeStatus'),
 69: ('Withdraw publication', 'Reviewer, Leader, Admin', 'Withdraw a published clip with a reason', 'Publish.withdraw Publish.applyWithdrawalEffects'),
 70: ('View notifications', 'Authorized User', 'See the newest notifications and open the project of one', 'Notification.inbox Notification.markRead Notification.markAllRead'),
 71: ('View clip information', 'Reviewer', 'See the length, size, resolution and format of the file and the STEM data of the clip', 'VideoMetadata.videoMetadata'),
 72: ('Apply for a workspace', 'Guest', 'Send the school, the team and 3 to 15 people with their Gmail addresses and roles', 'PublicWorkspaceApplication.submit'),
 73: ('Decide a workspace application', 'Admin', 'Approve an application, which opens its workspace, or refuse it with a reason', 'WorkspaceApplicationAdmin.list WorkspaceApplicationAdmin.detail WorkspaceApplicationAdmin.approve WorkspaceApplicationAdmin.reject'),
 75: ('Sign in with Google', 'Guest', 'Sign in with a whitelisted Gmail; the first sign-in takes the seats kept for this Gmail', 'Auth.googleEnabled Auth.challenge Auth.google'),
 76: ('Fill script and brief in Excel', 'Writer', 'Download the template, fill in the scenes and the STEM brief, look at the changes, then apply them', 'ScriptWorkbook.template ScriptWorkbook.preview ScriptWorkbook.apply'),
 77: ('Attach a file to a note', 'Reviewer, Writer, Producer', 'Attach a .docx, .pdf, .png or .jpg file to a note or a reply', 'Feedback.createWithFile Feedback.replyWithFile Feedback.attachment'),
 78: ('Connect YouTube channel', 'Producer, Admin', 'Connect the YouTube channel of the workspace', 'YoutubeOAuth.connect YoutubeOAuth.callback YoutubeOAuth.status YoutubeOAuth.disconnect'),
}
# UC-74 (create a workspace from an application) became part of UC-73 on 23/12/2026; the number is not used again.

# page: (title, left column, middle column, right column, left actors, right actors, relations). None keeps a row empty.
# The middle column sits half a row lower, so a line to it runs through the gap between two use cases of a side column.
PAGES = [
 ('1 Accounts and workspace', [1, 75, 72, 37, 3, 65, 66, 70, 2], [], [None, 61, 62, 73, 25, 68, 60, 24],
  [('Guest', [1, 75, 72]), ('Authorized User', [37, 3, 65, 66, 70, 2])], [('Leader', [61, 62]), ('Admin', [73, 25, 68, 60, 24, 62])],
  [(66, 65, 'extend')]),
 ('2 Write and approve a script', [4, 5, 6, None, 43, 45, 10], [46, 76, 8, 9, 44, 47, 48, 7], [42, 13, 53, 77, 52, 54, 55],
  [('Writer', [4, 5, 6, 43, 45, 10, 7])], [('Reviewer', [42, 13, 53, 77, 52, 54, 55, 7])],
  [(4, 46, 'include'), (76, 6, 'extend'), (8, 6, 'extend'), (9, 8, 'extend'), (44, 43, 'extend'), (43, 47, 'include'), (10, 48, 'include'), (77, 53, 'extend')]),
 ('3 Produce a clip', [14, 15, 16, 20, 17, 40], [50, 39, 49, 38, 12, 77], [],
  [('Producer', [14, 15, 16, 20, 17, 40, 38, 12])], [('Writer', [38, 12])],
  [(50, 15, 'extend'), (39, 15, 'extend'), (20, 49, 'include'), (17, 49, 'include'), (77, 12, 'extend')]),
 ('4 Review, publish and find a clip', [18, 71, 21, 57, 58, 59], [19, 56, 51, None, None, 69], [23, 67, 41, 22, 78],
  [('Reviewer', [18, 71, 21, 57, 58, 59, 69])], [('Authorized User', [23, 67, 41]), ('Producer', [22, 78]), ('Admin', [78, 69]), ('Leader', [69])],
  [(18, 19, 'include'), (18, 56, 'include'), (22, 51, 'include'), (67, 23, 'extend')]),
 ('5 Team work and administration', [11, 35, 36, 32, None, 31], [30, None, None, 29, 28], [None, 33, None, 64, 34, 27, 26, 63],
  [('Authorized User', [11, 35, 36, 32, 30]), ('Writer', [31, 29, 28]), ('Producer', [31])],
  [('Leader', [33, 30, 29, 28]), ('Admin', [64, 34, 27, 26, 63, 28])], []),
]

if __name__ == '__main__':
    src, web, out = sys.argv[1:4]
    rows = endpoints(src)
    routes = {}
    for path, verb, handler, *_ in rows:
        routes.setdefault(handler, []).append(f'{verb} {path.replace("/api/v1", "")}')
    missing, used = [], set()
    for number, (name, _, _, by) in UC.items():
        for one in by.split():
            if '/' in one:
                if not os.path.exists(os.path.join(web, one)):
                    missing.append(f'UC-{number:02d}: {one}')
                continue
            handler = one.replace('.', 'Controller.', 1)
            used.add(handler)
            if handler not in routes:
                missing.append(f'UC-{number:02d}: {handler}')
    drawn = {n for page in PAGES for column in page[1:4] for n in column}
    missing += [f'UC-{n:02d} is on no page' for n in UC if n not in drawn]
    if missing:
        sys.exit('Not in the code:\n' + '\n'.join(missing))

    with open(os.path.join(out, 'use-cases.md'), 'w', encoding='utf-8', newline='\n') as md:
        md.write(f'# Use cases ({len(UC)}) and the code that carries them out\n\nGenerated by `tools/use_cases.py`. UC-74 became part of UC-73; its number is not used again.\n\n'
                 '| ID | Use case | Actor | What it does | Endpoint or web file |\n|---|---|---|---|---|\n')
        for number, (name, actors, what, by) in UC.items():
            where = [r for one in by.split() for r in (routes.get(one.replace('.', 'Controller.', 1), []) if '/' not in one else [one])]
            md.write(f'| UC-{number:02d} | {name} | {actors} | {what} | {"; ".join(dict.fromkeys(where))} |\n')
        rest = sorted(h for h in routes if h not in used)
        md.write('\nEndpoints without a use case of their own (session, health, worker callback, lists used inside a screen): '
                 + ', '.join(f'`{h}`' for h in rest) + '.\n')

    W, H, ROW, TOP = 250, 62, 90, 80
    LANE = 130   # between two columns: room for the «include» and «extend» lines
    ACTOR = 'shape=umlActor;verticalLabelPosition=bottom;verticalAlign=top;html=1;outlineConnect=0;fontSize=16;fontStyle=1;strokeWidth=2;'
    pages = []
    for title, left, middle, right, left_actors, right_actors, relations in PAGES:
        cells, spot = [], {}
        def vertex(value, style, x, y, w, h):
            count = len(cells) + 10
            cells.append(f'<mxCell id="c{count}" value="{html.escape(value)}" style="{style}" vertex="1" parent="1"><mxGeometry x="{x:.0f}" y="{y:.0f}" width="{w}" height="{h}" as="geometry"/></mxCell>')
            return f'c{count}'
        def edge(a, b, style, label='', points=()):
            via = f'<Array as="points">{"".join(f"""<mxPoint x="{x:.0f}" y="{y:.0f}"/>""" for x, y in points)}</Array>' if points else ''
            cells.append(f'<mxCell id="c{len(cells) + 10}" value="{html.escape(label)}" style="{style}" edge="1" parent="1" source="{a}" target="{b}"><mxGeometry relative="1" as="geometry">{via}</mxGeometry></mxCell>')
        shown = [c for c in (left, middle, right) if c]
        starts = {id(c): 240 + i * (W + LANE) for i, c in enumerate(shown)}
        inner_left, inner_right = 200, 240 + len(shown) * (W + LANE) - LANE + 40
        rows = max(len(c) + (0.5 if c is middle else 0) for c in shown)
        height = TOP + rows * ROW + 45
        vertex(f'STEMotion: {title[2:]}', 'rounded=0;fillColor=#fbfcfe;strokeColor=#1f2d3d;strokeWidth=2;verticalAlign=top;fontStyle=1;fontSize=18;spacingTop=8;html=1;', inner_left, 0, inner_right - inner_left, height)
        vertex('Writer, Reviewer, Producer, Leader and Admin are also Authorized Users.', 'text;html=1;align=left;fontSize=13;fontColor=#555555;', inner_left + 12, height - 30, 520, 22)
        for column in shown:
            for i, number in enumerate(column):
                if number:
                    y = TOP + (i + (0.5 if column is middle else 0)) * ROW
                    spot[number] = (vertex(f'<b>UC-{number:02d}</b><br>{UC[number][0]}', 'ellipse;whiteSpace=wrap;html=1;fillColor=#e8f1fb;strokeColor=#1f4e79;fontSize=14;', starts[id(column)], y, W, H), y + H / 2, column)
        for group, x, side, near in ((left_actors, -20, 0, left), (right_actors, inner_right + 180, 1, right)):
            free = 20
            for name, numbers in group:
                own = [spot[u][1] for u in numbers if spot[u][2] is near] or [spot[u][1] for u in numbers]
                y = max(free, sum(own) / len(own) - 40)
                free = y + 130
                figure = vertex(name, ACTOR, x, y, 40, 80)
                for u in numbers:
                    cell, cy, column = spot[u]
                    through = [((inner_left + 25) if side == 0 else (inner_right - 25), cy)] if column is middle and near else []
                    edge(figure, cell, f'endArrow=none;html=1;strokeColor=#333333;exitX={1 - side};exitY=0.33;exitDx=0;exitDy=0;entryX={side};entryY=0.5;entryDx=0;entryDy=0;', points=through)
        for a, b, kind in relations:
            xa, xb = starts[id(spot[a][2])], starts[id(spot[b][2])]
            sides = '' if xa == xb else 'exitX=1;exitY=0.5;entryX=0;entryY=0.5;' if xa < xb else 'exitX=0;exitY=0.5;entryX=1;entryY=0.5;'
            edge(spot[a][0], spot[b][0], f'endArrow=open;dashed=1;html=1;strokeColor=#7a3b00;fontColor=#7a3b00;fontSize=12;labelBackgroundColor=#ffffff;{sides}', f'«{kind}»')
        pages.append(f'<diagram name="{html.escape(title)}" id="uc{len(pages) + 1}"><mxGraphModel grid="0" page="0"><root><mxCell id="0"/><mxCell id="1" parent="0"/>{"".join(cells)}</root></mxGraphModel></diagram>')
    path = os.path.join(out, 'drawio', '02 Use case diagram.drawio')
    open(path, 'w', encoding='utf-8', newline='\n').write(f'<mxfile host="app.diagrams.net">{"".join(pages)}</mxfile>\n')
    print(len(UC), 'use cases,', len(pages), 'pages; handlers without a use case:', len(rest))
