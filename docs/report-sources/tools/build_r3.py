"""Build Report 3 (SRS) on the SEP490 template v2. Usage: build_r3.py template.docx diagrams_dir out.docx"""
import copy, json, os, re, sys
from docbuild import Doc

TPL, DG, OUT = sys.argv[1:4]
HERE = os.path.dirname(os.path.abspath(__file__))
FRS = json.load(open(os.path.join(HERE, 'r3_frs.json'), encoding='utf-8'))
D = Doc(TPL)
D.cover()
D.drop_guidance()
D.fill_record([
    ['16/10/2026', 'A', 'Nguyễn Việt Hoàng', 'First version of Report 3: overall description, actors, use cases, functional requirements, screens, non-functional requirements and business rules.'],
    ['09/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Aligned with Review 2: STEM curriculum framework (UC-43 to UC-67, FR-62 to FR-73, BR-ST01 to BR-ST15); auth v2 with the Google whitelist.'],
    ['22/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Collaboration requirements UC-29 to UC-34 (FR-17, FR-31, FR-44 to FR-47, BR-30 to BR-32); team design decisions of 22/11/2026.'],
    ['28/11/2026', 'M', 'Nguyễn Việt Hoàng', 'Rewritten on the SEP490 template v2 (ISO/IEC 29110, 29148): glossary, actors with goals, business rules with type and enforcement, business flows with swimlane activity diagrams, use case specifications, FR table with Given/When/Then and role matrix, entity lifecycles, non-screen and AI requirements, UI-01 to UI-20, external interfaces, NFR-01 to NFR-08 aligned with the Review 2 Commitment, constraints and traceability. FR-38 corrected: publishing requires a passing QA report, as the code does.'],
])


def img(name):
    return os.path.join(DG, name)


# 1. Introduction --------------------------------------------------------------
h = D.heading('1. Introduction')
t = D.next_table(h)
D.paras_after(h, [
    'This document specifies the requirements of STEMotion release 1.0: the four core workflows WF-01 Set up a workspace team, WF-02 Write and approve a STEM script, WF-03 Produce and render a clip and WF-04 Review and publish a clip, and the features around them. The scope is Report 1 section 5; the problems and objectives it answers are PB-01 to PB-04 and OBJ-01 to OBJ-05 in Report 1. The system context, with its users and external systems, is the context diagram in Report 1 section 3 (Figure 1). Requirements are traced to tests in Report 5 and to the design in Report 4.',
    'The glossary below contains business terms only.',
])
D.caption_before(t, 'Table 1. Glossary')
D.set_widths(t, [3.6, 12.3])
D.fill_table(t, [
    ['Workspace', 'A subject team (for example the Natural Sciences team) with members holding the roles Writer, Reviewer and Producer; one member may also be its Leader.'],
    ['Clip project', 'The work of producing one STEM clip, from the first script draft to publication.'],
    ['Script version', 'A numbered version of the script of a project. A submitted version is frozen; a change request opens a new draft version.'],
    ['Scene', 'One part of a clip with its template type, title, narration, duration and template properties.'],
    ['Composition', 'The Remotion description of the clip built from the approved script: ordered scenes, theme, blocks and timing; each save creates a new revision.'],
    ['Render job', 'One request to turn a frozen composition revision into an MP4 file.'],
    ['Clip', 'The MP4 file produced by a render job, reviewed by a Reviewer before it can be published.'],
    ['Publication', 'The release of an approved clip to one target: internal library, LMS embed code or YouTube.'],
    ['STEM policy', 'The rules of one school level (primary, lower secondary, upper secondary) taken from the Ministry guidance: source documents, curriculum outcomes, profile and rubric.'],
    ['Curriculum outcome', 'A required learning outcome of the 2018 general education programme for one subject and grade, quoted from its source document.'],
    ['STEM brief', 'The STEM description of a script version: grade, subjects, outcomes, usage context, objectives, tasks and S-T-E-M evidence per scene.'],
    ['STRICT mode', 'Workspace setting in which a script that fails the STEM checks cannot be submitted.'],
    ['Learning card', 'A frozen copy of the approved STEM brief stored with each publication and shown in the media library.'],
    ['Fingerprint', 'A hash of the scientific content of a script or composition; a review decision is valid only for the fingerprint it approved.'],
    ['Edit lease', 'A short exclusive right of one member to write a script draft or composition.'],
])

# 2. Actors ---------------------------------------------------------------------
h = D.heading('2. Actors & User Classes')
t = D.next_table(h)
D.caption_before(t, 'Table 2. Actors')
D.set_widths(t, [2.6, 2.2, 5.0, 4.0, 2.1])
D.fill_table(t, [
    ['Guest', 'User', 'Anyone not signed in; accounts are created by an Admin', 'Sign in', 'Each session'],
    ['Writer', 'User', 'Teacher or content author in a workspace; knows the subject, not video editing', 'Draft a correct STEM script quickly and get it approved', 'Daily during production'],
    ['Reviewer', 'User', 'Subject expert of the workspace who signs off content', 'Approve or return scripts and clips with clear reasons; check STEM quality with the rubric', 'Several times a week'],
    ['Producer', 'User', 'Motion or video producer of the workspace', 'Turn an approved script into a correct clip and publish it', 'Daily during production'],
    ['Leader', 'User (flag on a member)', 'A workspace member with the leader flag, in addition to their production role', 'Assign roles, approve proposals and join requests, follow progress', 'Weekly'],
    ['Admin', 'User', 'System administrator of the platform', 'Provision accounts and teams, manage templates and STEM policies, watch render queue and AI cost', 'Weekly'],
    ['Library user', 'User', 'Any signed-in user browsing published clips (teacher or team member)', 'Find a clip by level, grade, outcome and context; get its embed code', 'On demand'],
    ['Google Identity', 'External system', 'Google OAuth 2.0 sign-in', 'Confirm the Gmail identity of a whitelisted user', 'Each Google sign-in'],
    ['LLM provider', 'External system', 'Language model API (OpenAI by default) called by the AI service', 'Return draft scenes and suggestions', 'On each AI request'],
    ['TTS provider', 'External system', 'FPT.AI, Google Cloud TTS or Vbee', 'Return Vietnamese narration audio', 'On each narration and render'],
    ['YouTube Data API', 'External system', 'Video upload API of the connected workspace channel', 'Receive the MP4 and its metadata; return the video ID', 'On each YouTube publication'],
    ['Clock', 'Time actor', 'Elapsed time checked by the system', 'Expire edit leases 90 s after the last renewal; end sessions after 24 h', 'Continuous'],
])
D.para_after(t._tbl, 'Stakeholders who are not actors: the supervisor and the course committee (assess the product), the learners who watch the clips in class (they never sign in), and the Ministry of Education and Training, whose programme and official letters define the curriculum outcomes and the STEM policies.')

# 3. Business rules -------------------------------------------------------------
h = D.heading('3. Business Rules')
t = D.next_table(h)
D.caption_before(t, 'Table 3. Business rules')
D.set_widths(t, [1.8, 5.6, 2.1, 2.6, 2.2, 2.4])
TD = 'Team decision 22/11/2026'
BR = [
    ['BR-01', 'A workspace has at least 3 different active members covering WRITER, REVIEWER and PRODUCER; each member holds exactly one production role in it; the leader flag is an extra responsibility.', 'Constraint', 'Mentor requirement 26/10/2026', 'Hard', 'None'],
    ['BR-02', 'Only an Admin adds or removes workspace members, changes a member status or appoints a leader; a Leader only assigns roles in their own workspace.', 'Constraint', 'Mentor requirement 26/10/2026', 'Hard', 'None'],
    ['BR-03', 'No change may leave a covered production role without an active member, or remove the last active leader.', 'Constraint', 'Mentor requirement 26/10/2026', 'Hard', 'A workspace created before BR-01 may be changed so that it can be completed'],
    ['BR-04', 'A user belongs to a workspace at most once.', 'Fact', TD, 'Hard', 'None'],
    ['BR-05', 'Only a Writer creates projects and edits drafts; only DRAFT or CHANGE_REQUESTED drafts are editable.', 'Constraint', 'Registration form 3.2 c', 'Hard', 'An Admin may act on any project'],
    ['BR-06', 'A submitted script version is immutable; a change request creates a new draft version.', 'Constraint', 'Registration form 3.2 c', 'Hard', 'None'],
    ['BR-07', 'Returning a script or a video requires a written reason.', 'Constraint', TD, 'Hard', 'None'],
    ['BR-08', 'A script needs at least one scene before review; a clip must be 20 to 180 seconds long to pass QA.', 'Constraint', 'Registration form 3.2 c, QA bounds', 'Hard', 'None'],
    ['BR-09', 'Only one render job per project runs at a time; a published clip is not re-rendered.', 'Constraint', TD, 'Hard', 'None'],
    ['BR-10', 'A draft or composition save names the revision it is based on; a stale revision is refused with 409 and nothing is written.', 'Constraint', TD, 'Hard', 'None'],
    ['BR-11', 'Measured narration durations are applied only if the draft or composition is still at the measured revision.', 'Constraint', TD, 'Hard', 'None'],
    ['BR-12', 'AI suggestions and QA findings are advisory: they never change content, approve or publish without a person.', 'Constraint', 'Registration form 3.2 b (human-in-the-loop)', 'Hard', 'None'],
    ['BR-13', 'A video is approved only when no open note of the current clip remains; the approved composition revision is the one rendered and published.', 'Action enabler', TD, 'Hard', 'None'],
    ['BR-14', 'Each publish target is used once per project; YouTube needs a connected workspace channel.', 'Constraint', 'RF-08, YouTube Data API', 'Hard', 'A failed YouTube upload can be sent again'],
    ['BR-15', 'Only the author of a note, or an Admin, deletes it; replies are resolved with their root note.', 'Constraint', TD, 'Hard', 'None'],
    ['BR-16', 'Archiving keeps clips and publications; an archived project is read-only and hidden from lists.', 'Fact', TD, 'Hard', 'None'],
    ['BR-20', 'Authorization is checked on the server for every endpoint; the user interface never decides permissions.', 'Constraint', 'Review 2 Commitment NFR-05', 'Hard', 'None'],
    ['BR-30', 'A project starts from an approved proposal; nobody approves their own script or video.', 'Constraint', 'Mentor requirement 26/10/2026; D-ADM', 'Hard', 'A Writer who is a Leader approves their own proposal'],
    ['BR-31', 'Writing a draft or composition requires a valid edit lease (expires 90 s after the last renewal); comments do not.', 'Constraint', 'Mentor requirement 26/10/2026 (M17)', 'Hard', 'A Leader or an Admin can force-release a lease'],
    ['BR-32', 'A participant\'s project role is fixed when approved; revoked participants keep their history but cannot write.', 'Fact', TD, 'Hard', 'None'],
    ['BR-ST01', 'The grade (1 to 12) matches the level and a policy allowed in the workspace.', 'Constraint', 'MoET 2018 programme', 'Hard (submit)', 'None'],
    ['BR-ST02', 'One main subject valid for the grade; coordinating subjects come from the catalogue.', 'Constraint', 'Official Letters 909, 3089', 'Hard (submit)', 'The two-subject threshold is a team decision'],
    ['BR-ST03', 'At least one verified curriculum outcome of the right subject, grade and programme version.', 'Constraint', 'MoET 2018 programme', 'Hard (submit)', 'None'],
    ['BR-ST04', 'Objectives are specific and linked to an outcome and to a scene or task.', 'Constraint', 'Official Letter 3089', 'Hard (submit)', 'None'],
    ['BR-ST05', 'A usage context with every field it requires and a real-life problem.', 'Constraint', 'Official Letters 909, 3089', 'Hard (submit)', 'None'],
    ['BR-ST06', 'An application activity and its expected product or criteria.', 'Constraint', 'Official Letter 3089', 'Hard (submit)', 'None'],
    ['BR-ST07', 'S, T, E and M are declared with their contribution and where they appear.', 'Constraint', 'Review 2 feedback 03/11/2026', 'Hard (submit)', 'None'],
    ['BR-ST08', 'A risk assessment is present; NOT_APPLICABLE needs a reason.', 'Constraint', 'Official Letters 909, 3089', 'Soft (Reviewer)', 'None'],
    ['BR-ST09', 'The first scene states the problem or objective; the last returns to the question, the conclusion and the next task.', 'Constraint', 'Review 2 feedback 03/11/2026', 'Hard (submit) and Reviewer', 'None'],
    ['BR-ST10', 'Figures and formulas have a source; illustrative numbers are marked as illustrative.', 'Constraint', TD, 'Soft (Reviewer)', 'None'],
    ['BR-ST11', 'AI only suggests; accepted output passes the same validation as manual input.', 'Constraint', 'LI-05', 'Hard', 'None'],
    ['BR-ST12', 'A review decision is valid only for the content fingerprint it approved.', 'Inference', TD, 'Hard', 'None'],
    ['BR-ST13', 'Changing scientific content in the composition requires a new STEM review; presentation changes do not.', 'Inference', TD, 'Hard', 'None'],
    ['BR-ST14', 'Publishing needs a passing QA report and a STEM decision for the same clip; an Admin cannot bypass it.', 'Action enabler', 'Review 2 Commitment F-16', 'Hard', 'None'],
    ['BR-ST15', 'The grade of an old project is never inferred; a legacy project completes its STEM brief before a new publication.', 'Constraint', TD, 'Hard', 'None'],
]
D.fill_table(t, BR)

# 4.1 Business flows ------------------------------------------------------------
h = D.heading('4.1 Business Flows')
flows = [
    ('r3-act-overall.png', 'Overall flow. ', 'An Admin sets up the workspace team (WF-01). A Writer writes the script and its STEM brief and submits it; the Reviewer approves it or returns it with a reason (WF-02). The Producer builds the composition and narration and renders the clip, which goes to video review (WF-03). After the Reviewer approves the clip, the Producer publishes it; publishing is refused unless the clip passed QA and has a STEM decision (WF-04).', 'Figure 1. Overall business flow across the four core workflows (swimlanes Admin, Writer, Reviewer, Producer, STEMotion). Source: 1_SEP490/diagrams/r3-act-overall.mmd.'),
    ('r3-act-wf01.png', 'WF-01 Set up a workspace team. ', 'Trigger: an Admin provisions accounts. The Admin creates the workspace with a leader and members; the system refuses a team without the three roles (BR-01) and writes nothing. Each member signs in and changes the temporary password before anything else. Afterwards the Leader can change roles, but no change may leave a role uncovered (BR-02, BR-03). Result: a workspace with a valid team.', 'Figure 2. WF-01 activity diagram (swimlanes Admin, STEMotion, Member, Leader). Source: 1_SEP490/diagrams/r3-act-wf01.mmd.'),
    ('r3-act-wf02.png', 'WF-02 Write and approve a STEM script. ', 'Trigger: a Writer creates a clip project. The Writer writes scenes and the STEM brief with autosave (a stale save is refused, BR-10) and may use AI suggestions, which change nothing until accepted (BR-12). On submit the system checks for at least one scene and, in STRICT mode, the STEM rules; then it freezes the version. The Reviewer approves it or requests changes with a reason, which opens a new draft. Result: an approved script version and composition revision 1.', 'Figure 3. WF-02 activity diagram (swimlanes Writer, STEMotion, Reviewer). Source: 1_SEP490/diagrams/r3-act-wf02.mmd.'),
    ('r3-act-wf03.png', 'WF-03 Produce and render a clip. ', 'Trigger: the script is approved. The Producer edits the composition under an edit lease, generates narration and syncs scene durations from the measured audio (BR-11). Starting a render is refused while another render runs or when the content no longer matches the approved STEM decision (BR-09, BR-ST12). The render worker produces the MP4 and reports by callback; a failed job returns the video to NOT_RENDERED. Result: a rendered clip waiting for video review.', 'Figure 4. WF-03 activity diagram (swimlanes Producer, STEMotion, Render worker). Source: 1_SEP490/diagrams/r3-act-wf03.mmd.'),
    ('r3-act-wf04.png', 'WF-04 Review and publish a clip. ', 'Trigger: a clip is waiting for review. The Reviewer watches it with the QA report, adds timestamp notes and verifies it against the learning objectives. The video can be approved only when no note is open (BR-13); otherwise it is sent back with a reason. The Producer then publishes to the library, LMS embed code and YouTube; the system refuses a target used before or a clip without a passing QA report and STEM decision (BR-14, BR-ST14). Result: a published clip with its learning card.', 'Figure 5. WF-04 activity diagram (swimlanes Reviewer, STEMotion, Producer, Library user). Source: 1_SEP490/diagrams/r3-act-wf04.mmd.'),
]
last = h
for fname, bold, text, cap in flows:
    p = D.para_after(last, text, bold_prefix=bold)
    pic, capp = D.figure_after(p, img(fname), 15.6 if 'overall' not in fname else 13.5, cap)
    last = capp

# 4.2 Use cases -------------------------------------------------------------------
h = D.heading('4.2 Use Cases')
t_list = D.next_table(h)
t_spec = D.next_table(type('X', (), {'_element': t_list._tbl})())
pic, capp = D.figure_after(h, img('r3-usecase.png'), 15.8, 'Figure 6. Use case diagram: actors Guest, Authorized User, Writer, Reviewer, Producer and Admin and their 61 use cases. UC-29 to UC-34 (collaboration) are specified in Table 4 and drawn in Report 4. Source: Report 3 version of 09/11/2026.')
D.para_after(capp, 'All use cases are listed in Table 4. Use cases of the four core workflows that carry decisions are specified in Tables 5 to 10; view and maintenance use cases follow the same pattern (open, read, save with the revision checks of BR-10) and are not specified again.')
WF = {}
for u in [1, 3, 24, 25, 37, 60, 61, 65, 66]: WF[u] = 'WF-01'
for u in [4, 5, 6, 7, 8, 9, 10, 13, 35, 36, 42, 43, 44, 46, 47, 48, 52, 53, 54, 55]: WF[u] = 'WF-02'
for u in [12, 14, 15, 16, 17, 20, 39, 40, 49, 50]: WF[u] = 'WF-03'
for u in [18, 19, 21, 22, 23, 38, 41, 51, 56, 57, 58, 59, 67]: WF[u] = 'WF-04'
UCS = [
    (1, 'Sign in', 'Guest', 'Sign in with username and password, or with a whitelisted Google account'),
    (2, 'Sign out', 'Authorized User', 'End the session'),
    (3, 'Change password', 'Authorized User', 'Change the password; forced after the first password sign-in'),
    (4, 'Create clip project', 'Writer', 'Create a project with title, subject, grade and curriculum outcomes (includes UC-46)'),
    (5, 'Edit clip project', 'Writer', 'Change the title, subject or grade of a project'),
    (6, 'Write script scene by scene', 'Writer', 'Edit scenes with autosave; includes authoring the STEM brief (UC-43)'),
    (7, 'View script history', 'Writer', 'See stored versions and their differences'),
    (8, 'Request AI segmentation and analysis', 'Writer', 'Ask the AI for drafts, segmentation, readability and terminology checks (extends UC-06)'),
    (9, 'Accept or ignore AI suggestions', 'Writer', 'Decide on each suggestion (extends UC-08 and UC-44)'),
    (10, 'Submit script for review', 'Writer', 'Freeze the version and send it to review; includes the STEM checks (UC-48)'),
    (11, 'View pipeline board', 'Authorized User', 'See the projects of the workspace by stage'),
    (12, 'Read and resolve feedback', 'Writer, Producer', 'Reply to notes and resolve them'),
    (13, 'Review script', 'Reviewer', 'Review a submitted version (includes UC-52; extended by UC-53 to UC-55)'),
    (14, 'Open and edit draft composition', 'Producer', 'Open the composition of an approved script (includes UC-49)'),
    (15, 'Edit scene properties and theme', 'Producer', 'Edit scenes, theme and blocks with live preview'),
    (16, 'Generate and sync narration and captions', 'Producer', 'Produce narration and set scene durations from it (extends UC-15)'),
    (17, 'Submit clip for video review', 'Producer', 'Freeze the composition revision for review (includes UC-49)'),
    (18, 'Review video composition or clip', 'Reviewer', 'Review the clip (includes UC-19 and UC-56; extended by UC-57 to UC-59)'),
    (19, 'View pre-publish QA', 'Reviewer', 'Read the automated QA report (included by UC-18)'),
    (20, 'Render composition to video', 'Producer', 'Render, follow progress, retry a failed job (includes UC-49)'),
    (21, 'Compare versions', 'Reviewer', 'Compare two script versions or two renders'),
    (22, 'Publish clip', 'Producer, Admin', 'Publish to library, LMS embed code and YouTube (includes UC-49 and UC-51)'),
    (23, 'Browse and search media library', 'Authorized User', 'Find and play published clips (extended by UC-41 and UC-67)'),
    (24, 'Manage users and system roles', 'Admin', 'Create accounts, change system role and status'),
    (25, 'Manage workspace', 'Admin', 'Create a workspace with its team (extended by UC-61 and UC-62)'),
    (26, 'Manage Remotion templates', 'Admin', 'Register and edit scene templates'),
    (27, 'Monitor render queue and storage', 'Admin', 'Watch the render queue, success rate and storage'),
    (28, 'Archive project', 'Writer (owner), Leader, Admin', 'Hide a project without deleting its clips'),
    (29, 'Propose a project', 'Writer, Leader', 'Propose a project; a Leader approves or rejects it'),
    (30, 'Request to join a project', 'Workspace member, Leader', 'Ask for a project role; a Leader approves, rejects or revokes'),
    (31, 'Acquire, renew and release an edit lease', 'Writer, Producer, Leader', 'Get exclusive write access to a draft or composition'),
    (32, 'View project contributions', 'Authorized User', 'See who contributed what to a project'),
    (33, 'Use the Leader dashboard', 'Leader', 'Inbox of proposals and join requests; progress board'),
    (34, 'Configure AI and TTS budget and limits', 'Admin', 'Set providers, models, voices and budgets'),
    (35, 'View clip project', 'Authorized User', 'Open a project read-only'),
    (36, 'View script', 'Authorized User', 'Read a script version'),
    (37, 'View or select workspace', 'Authorized User', 'Choose the active workspace'),
    (38, 'View review history', 'Writer, Producer', 'See script and video decisions with reasons'),
    (39, 'Preview scene and video', 'Producer', 'Play the composition in the browser (part of UC-15)'),
    (40, 'View render history and progress', 'Producer', 'See every render job of a project'),
    (41, 'Export video or get LMS embed code', 'Authorized User', 'Copy the MP4 link or the embed code (extends UC-23)'),
    (42, 'View review queue', 'Reviewer', 'See scripts and clips waiting for review'),
    (43, 'Author STEM brief and learner context', 'Writer', 'Write the STEM brief of a version (includes UC-46 and UC-47)'),
    (44, 'Request grounded AI assistance', 'Writer', 'AI suggestions grounded in the brief and its sources (extends UC-06)'),
    (45, 'Complete legacy STEM mapping', 'Writer', 'Add a STEM brief to a project made before STEM (includes UC-48)'),
    (46, 'Select grade, subjects and curriculum outcomes', 'Writer', 'Choose them from the catalogue (included by UC-04 and UC-43)'),
    (47, 'Link S-T-E-M evidence to scenes and tasks', 'Writer', 'Show where S, T, E and M appear (included by UC-43)'),
    (48, 'Validate STEM structure and invariants', 'Writer (server check)', 'Run the STEM rule checks (included by UC-10 and UC-45)'),
    (49, 'Check semantic freshness and invariants', 'Producer (server check)', 'Compare the content fingerprint with the approved one'),
    (50, 'Select or replace media assets', 'Producer', 'Choose the assets of a scene (extends UC-15)'),
    (51, 'Publish STEM learning card snapshot', 'Producer, Admin', 'Freeze the learning card with the publication (included by UC-22)'),
    (52, 'Review STEM script against rubric and evidence', 'Reviewer', 'Score the STEM rubric (included by UC-13)'),
    (53, 'Add inline comments', 'Reviewer', 'Pin comments to scenes (extends UC-13)'),
    (54, 'Approve script', 'Reviewer', 'Approve the version (extends UC-13)'),
    (55, 'Request script changes', 'Reviewer', 'Return the script with a reason (extends UC-13)'),
    (56, 'Verify clip against learning objectives', 'Reviewer', 'Check the clip against the approved brief (included by UC-18)'),
    (57, 'Add timestamp annotations', 'Reviewer', 'Pin notes to a time in the clip (extends UC-18)'),
    (58, 'Approve clip', 'Reviewer', 'Approve the video (extends UC-18)'),
    (59, 'Return to production', 'Reviewer', 'Send the video back with a reason (extends UC-18)'),
    (60, 'Manage Google whitelist and email notifications', 'Admin', 'Add, revoke and restore whitelisted Gmail addresses'),
    (61, 'Manage workspace members and roles', 'Admin, Leader', 'Add or remove members, change roles (extends UC-25)'),
    (62, 'Assign STEM policy to workspace', 'Admin', 'Set the STEM mode and allowed policies (extends UC-25)'),
    (63, 'Manage STEM policy versions', 'Admin', 'Import and review STEM policy versions'),
    (64, 'Monitor AI cost and usage', 'Admin', 'Watch AI requests, tokens and cost against the budget'),
    (65, 'View or update profile', 'Authorized User', 'Read the profile and change the full name'),
    (66, 'Link whitelisted Google identity', 'Authorized User', 'Link a Google account to a local account (extends UC-65)'),
    (67, 'Filter library by level, grade, outcome and context', 'Authorized User', 'Filter published clips by STEM data (extends UC-23)'),
]
D.caption_before(t_list, 'Table 4. Use cases')
D.set_widths(t_list, [1.5, 4.4, 2.9, 5.0, 2.1])
D.fill_table(t_list, [[f'UC-{n:02d}', name, actor, desc, WF.get(n, '–')] for n, name, actor, desc in UCS])

SPECS = [
    ['UC-25 Manage workspace (create a workspace with its team)', 'Admin', 'The Admin opens Create Workspace in the Admin portal', 'The Admin is signed in; the accounts to add are ACTIVE', 'A workspace exists whose active members cover WRITER, REVIEWER and PRODUCER, with a leader', '1. The Admin enters name and department. 2. The Admin selects a leader and members and gives each one a role. 3. The system checks the team rules. 4. The system stores the workspace and members as ACTIVE and shows the workspace.', '2a. The Admin adds Gmail addresses to the whitelist first (UC-60), then selects those users.', 'E1. Fewer than 3 members or a missing role: 400 naming the missing role; nothing is written. E2. An inactive user: 400; nothing is written.', 'BR-01, BR-02, BR-04'],
    ['UC-10 Submit script for review', 'Writer', 'The Writer presses Submit in the Writer Studio', 'The project is DRAFT or CHANGE_REQUESTED; the Writer holds the edit lease', 'The version is frozen and the project is IN_REVIEW; the Reviewer sees it in the queue', '1. The Writer presses Submit. 2. The system checks that the draft has at least one scene. 3. In STRICT mode the system runs the STEM checks (UC-48). 4. The system freezes the version and sets IN_REVIEW.', '3a. The workspace is not in STRICT mode: STEM findings are shown as warnings and the submit continues.', 'E1. No scene: 400. E2. A STRICT check fails: 400 with the findings; nothing is submitted. E3. The draft changed since it was loaded: 409 STALE_REVISION.', 'BR-05, BR-06, BR-08, BR-10, BR-ST01 to BR-ST07, BR-ST09'],
    ['UC-13 Review script (with UC-53 to UC-55)', 'Reviewer', 'The Reviewer opens a script from the review queue', 'The project is IN_REVIEW; the Reviewer is an active Reviewer of the project and not its author', 'The project is APPROVED with composition revision 1, or CHANGE_REQUESTED with a new draft version', '1. The Reviewer reads the scenes and the STEM brief. 2. The Reviewer pins comments to scenes and scores the rubric. 3. The Reviewer approves. 4. The system records the decision with the reviewer and sets APPROVED.', '3a. The Reviewer requests changes with a reason; the system sets CHANGE_REQUESTED and opens a new draft version.', 'E1. Request changes without a reason: 400 REVIEW_REASON_REQUIRED. E2. The reviewer is the author, or an Admin who is not a Reviewer member: 403.', 'BR-06, BR-07, BR-30, BR-ST08, BR-ST10'],
    ['UC-20 Render composition to video', 'Producer', 'The Producer presses Render in the Producer Studio', 'The script is APPROVED; no render runs for the project', 'A clip of the frozen composition revision exists and the video is IN_QA, or the video is NOT_RENDERED after a failure', '1. The Producer chooses the resolution and starts the render. 2. The system checks the fingerprint and freezes the revision. 3. The system queues the job and sets RENDERING. 4. The render worker reports progress and completion by callback. 5. The system records the clip and sets IN_QA.', '4a. The job fails: the system retries up to 3 times. 4b. The Producer cancels the job.', 'E1. A render already runs: 409. E2. The content changed since the STEM decision: 409; a new review is needed. E3. All retries fail: NOT_RENDERED with the error.', 'BR-09, BR-ST12, BR-ST13'],
    ['UC-18 Review video composition or clip (with UC-57 to UC-59)', 'Reviewer', 'The Reviewer opens a clip from the review queue', 'The video is IN_QA; the Reviewer is an active Reviewer of the project', 'The video is APPROVED, or NOT_RENDERED with a reason', '1. The Reviewer watches the clip and reads the QA report. 2. The Reviewer adds timestamp notes and verifies the clip against the learning objectives. 3. The Reviewer approves. 4. The system sets APPROVED.', '3a. The Reviewer sends the clip back with a reason; the system sets NOT_RENDERED.', 'E1. Open notes on the current clip: 400 naming the number of notes. E2. Send back without a reason: 400.', 'BR-07, BR-13, BR-30, BR-ST13'],
    ['UC-22 Publish clip', 'Producer (Admin for the library)', 'The Producer presses Publish', 'The video is APPROVED', 'One publication per chosen target; the video is PUBLISHED with its learning card', '1. The Producer chooses targets, title and description. 2. The system checks the QA report and the STEM decision of the clip. 3. The system creates the library entry and the LMS embed code and stores the learning card. 4. For YouTube the system uploads the MP4 as private and shows the upload status.', '4a. A YouTube upload fails: the Producer sends it again.', 'E1. QA not passed or no STEM decision for this clip: 409. E2. Target already used: 409. E3. YouTube not configured: 503 PUBLISH_TARGET_UNAVAILABLE; the library entry is kept.', 'BR-14, BR-ST12, BR-ST14'],
]
prev = t_spec
for i, spec in enumerate(SPECS):
    tb = t_spec if i == 0 else None
    if i > 0:
        new = copy.deepcopy(t_spec._tbl)
        prev._tbl.addnext(new)
        from docx.table import Table
        tb = Table(new, D.d)
    D.caption_before(tb, f'Table {5 + i}. Use case specification: {spec[0].split(" (")[0]}')
    D.set_widths(tb, [3.4, 12.5])
    for r, v in enumerate(spec):
        D.set_cell(tb.rows[r + 1].cells[1], v)
    prev = tb

# 4.3 FR ---------------------------------------------------------------------------
h = D.heading('4.3 Functional Requirements')
t_fr = D.next_table(h)
t_rm = D.next_table(type('X', (), {'_element': t_fr._tbl})())
UCMAP = {'FR-01': 'UC-01', 'FR-02': 'UC-01', 'FR-03': 'UC-24', 'FR-04': 'UC-03', 'FR-05': 'UC-24', 'FR-56': 'UC-60', 'FR-57': 'UC-65', 'FR-58': 'UC-66', 'FR-59': 'UC-03', 'FR-60': 'UC-01, UC-66', 'FR-61': 'UC-60',
         'FR-06': 'UC-25', 'FR-07': 'UC-61', 'FR-08': 'UC-61', 'FR-09': 'UC-61', 'FR-10': 'UC-61', 'FR-48': 'UC-37',
         'FR-11': 'UC-04', 'FR-12': 'UC-06', 'FR-13': 'UC-06', 'FR-14': 'UC-10', 'FR-15': 'UC-07, UC-21', 'FR-16': 'UC-28', 'FR-17': 'UC-29', 'FR-49': 'UC-11',
         'FR-18': 'UC-08', 'FR-19': 'UC-08', 'FR-20': 'UC-08', 'FR-21': 'UC-09', 'FR-22': 'UC-08',
         'FR-23': 'UC-53', 'FR-24': 'UC-54, UC-55', 'FR-25': 'UC-12', 'FR-50': 'UC-42', 'FR-51': 'UC-38',
         'FR-26': 'UC-14', 'FR-27': 'UC-15', 'FR-28': 'UC-14', 'FR-29': 'UC-16', 'FR-30': 'UC-17', 'FR-31': 'UC-31', 'FR-52': 'UC-50', 'FR-53': 'UC-16',
         'FR-32': 'UC-20', 'FR-33': 'UC-20', 'FR-34': 'UC-20', 'FR-54': 'UC-40',
         'FR-35': 'UC-18, UC-57', 'FR-36': 'UC-58', 'FR-37': 'UC-59', 'FR-38': 'UC-19', 'FR-55': 'UC-21',
         'FR-39': 'UC-22', 'FR-40': 'UC-22', 'FR-41': 'UC-23, UC-41', 'FR-42': 'UC-26', 'FR-43': 'UC-27, UC-64', 'FR-44': 'UC-34',
         'FR-45': 'UC-30', 'FR-46': 'UC-32', 'FR-47': 'UC-33',
         'FR-62': 'UC-63', 'FR-63': 'UC-46', 'FR-64': 'UC-43', 'FR-65': 'UC-47', 'FR-66': 'UC-44', 'FR-67': 'UC-48', 'FR-68': 'UC-52', 'FR-69': 'UC-49', 'FR-70': 'UC-56', 'FR-71': 'UC-51', 'FR-72': 'UC-67', 'FR-73': 'UC-45'}
BRMAP = {'FR-02': 'BR-20', 'FR-05': 'BR-20', 'FR-06': 'BR-01, BR-04', 'FR-07': 'BR-02, BR-04', 'FR-08': 'BR-02', 'FR-09': 'BR-03', 'FR-11': 'BR-05', 'FR-12': 'BR-05', 'FR-13': 'BR-10', 'FR-14': 'BR-06, BR-08',
         'FR-16': 'BR-16', 'FR-17': 'BR-30', 'FR-21': 'BR-12', 'FR-24': 'BR-07, BR-30', 'FR-25': 'BR-15', 'FR-28': 'BR-10', 'FR-29': 'BR-11', 'FR-31': 'BR-31', 'FR-32': 'BR-09', 'FR-33': 'BR-09',
         'FR-36': 'BR-13', 'FR-37': 'BR-07', 'FR-38': 'BR-12, BR-08, BR-ST14', 'FR-39': 'BR-14, BR-ST14', 'FR-40': 'BR-14', 'FR-45': 'BR-32', 'FR-63': 'BR-ST01, BR-ST02, BR-ST03', 'FR-64': 'BR-ST04, BR-ST05, BR-ST06, BR-ST08, BR-ST09, BR-ST10',
         'FR-65': 'BR-ST07', 'FR-66': 'BR-ST11', 'FR-67': 'BR-ST01 to BR-ST07, BR-ST09', 'FR-68': 'BR-30, BR-ST08, BR-ST10', 'FR-69': 'BR-ST12, BR-ST13', 'FR-70': 'BR-ST13', 'FR-71': 'BR-ST12, BR-ST14', 'FR-73': 'BR-ST15'}
ACTOR = {'3.1': 'Admin, all users', '3.2': 'Admin, Leader', '3.3': 'Writer', '3.4': 'Writer', '3.5': 'Reviewer, Writer', '3.6': 'Producer', '3.7': 'Producer', '3.8': 'Reviewer',
         '3.9': 'Producer, Admin', '3.10': 'Admin', '3.11': 'Writer, Leader', '3.12': 'Writer, Reviewer, Producer'}
ACT_OVR = {'FR-01': 'Guest', 'FR-02': 'Guest, Admin', 'FR-03': 'Admin', 'FR-04': 'Authorized user', 'FR-05': 'Admin', 'FR-56': 'Admin', 'FR-57': 'Authorized user', 'FR-58': 'Authorized user', 'FR-59': 'Authorized user', 'FR-60': 'Guest', 'FR-61': 'Admin',
           'FR-08': 'Leader', 'FR-10': 'Authorized user', 'FR-48': 'Authorized user', 'FR-15': 'Authorized user', 'FR-16': 'Writer, Leader, Admin', 'FR-49': 'Authorized user', 'FR-23': 'Reviewer', 'FR-24': 'Reviewer', 'FR-25': 'Writer, Producer',
           'FR-50': 'Reviewer', 'FR-51': 'Writer, Producer', 'FR-29': 'Writer, Producer', 'FR-31': 'Writer, Producer', 'FR-41': 'Authorized user', 'FR-45': 'Workspace member, Leader', 'FR-46': 'Authorized user', 'FR-47': 'Leader',
           'FR-62': 'Admin', 'FR-63': 'Writer', 'FR-64': 'Writer', 'FR-65': 'Writer', 'FR-66': 'Writer', 'FR-67': 'Writer', 'FR-68': 'Reviewer', 'FR-69': 'Producer', 'FR-70': 'Reviewer', 'FR-71': 'Producer, Admin', 'FR-72': 'Authorized user', 'FR-73': 'Writer'}
SHOULD = {'FR-17', 'FR-31', 'FR-44', 'FR-45', 'FR-46', 'FR-47'}
FIX_TEXT = {'FR-38': 'The system shall show the automated QA findings to the Reviewer and the Producer as decision support; findings never change the video status, and publishing requires that the QA report of the approved clip passes (BR-ST14).'}
FIX_AC = {'FR-38': 'Given QA findings on a clip, then the video status does not change because of them; given an APPROVED clip whose QA report has a FAIL finding, when the Producer publishes, then 409 with the number of failed checks and no publication is created.'}
rows = []
for f in sorted(FRS, key=lambda x: int(x['id'][3:])):
    fid = f['id']
    grp = f['group'].split(' ')[0]
    text = FIX_TEXT.get(fid, f['text'])
    rows.append([fid, text, ACT_OVR.get(fid, ACTOR.get(grp, '')), UCMAP.get(fid, '–'), BRMAP.get(fid, '–'), 'Should' if fid in SHOULD else 'Must', FIX_AC.get(fid, f['ac'])])
D.caption_before(t_fr, 'Table 11. Functional requirements (acceptance criteria in Given/When/Then form)')
D.set_widths(t_fr, [1.3, 4.0, 1.9, 1.5, 2.0, 1.6, 3.9])
D.fill_table(t_fr, rows)
D.para_after(h, 'Each functional requirement is one verifiable statement. Priorities follow MoSCoW: Must covers the mandatory features F-01 to F-17 of the Review 2 Commitment; Should covers the collaboration extension (UC-29 to UC-34). Every requirement has acceptance criteria; Table 12 gives the permissions per role, which the server checks on every request (BR-20).')
D.add_column(t_rm)
D.caption_before(t_rm, 'Table 12. Role and function matrix (Y: allowed; –: refused with 403)')
D.set_header(t_rm, ['Function', 'Writer', 'Reviewer', 'Producer', 'Leader', 'Admin'])
D.set_widths(t_rm, [6.4, 1.9, 1.9, 1.9, 1.9, 1.9])
D.fill_table(t_rm, [
    ['Create project, edit draft, submit script', 'Y', '–', '–', 'by role', 'Y'],
    ['Approve script or request changes', '–', 'Y (not own)', '–', 'by role', 'Only as a Reviewer member'],
    ['Edit composition, narration, render', '–', '–', 'Y', 'by role', 'Y'],
    ['Approve video or send it back', '–', 'Y', '–', 'by role', 'Only as a Reviewer member'],
    ['Publish to library and YouTube; connect the YouTube channel', '–', '–', 'Y', 'by role', 'Y'],
    ['Comment and reply on notes', 'Y', 'Y', 'Y', 'Y', 'Y'],
    ['Approve proposals and join requests; force-release a lease', '–', '–', '–', 'Y', 'Y'],
    ['Change a member\'s role in the workspace', '–', '–', '–', 'Y', 'Y'],
    ['Add or remove members, change status, appoint a leader', '–', '–', '–', '–', 'Y'],
    ['Manage users, whitelist, templates, STEM policies, AI budgets', '–', '–', '–', '–', 'Y'],
    ['Browse the media library and copy embed codes', 'Y', 'Y', 'Y', 'Y', 'Y'],
])
D.para_after(t_rm._tbl, '"by role": the Leader flag adds no production rights; a Leader acts with the production role they hold in the workspace.')

# 4.4 Lifecycle ----------------------------------------------------------------------
h = D.heading('4.4 Entity Lifecycle')
t = D.next_table(h)
p = D.para_after(h, 'The clip project has two business lifecycles: the script status and the video status. Every valid transition and every forbidden transition below is tested in Report 5.')
pic, cap1 = D.figure_after(p, img('r3-sm-script.png'), 11.0, 'Figure 7. State machine of ClipProject.scriptStatus with the guards. Source: 1_SEP490/diagrams/r3-sm-script.mmd.')
pic, cap2 = D.figure_after(cap1, img('r3-sm-video.png'), 13.0, 'Figure 8. State machine of ClipProject.videoStatus with the guards. Source: 1_SEP490/diagrams/r3-sm-video.mmd.')
D.caption_before(t, 'Table 13. Valid transitions')
D.set_widths(t, [3.1, 3.9, 3.6, 3.6, 1.7])
D.fill_table(t, [
    ['(new)', 'Writer creates the project', 'BR-05, BR-ST01 to BR-ST03', 'Script DRAFT', 'Writer'],
    ['Script DRAFT', 'Writer submits', 'BR-08; STRICT: BR-ST01 to BR-ST07, BR-ST09', 'Script IN_REVIEW', 'Writer'],
    ['Script IN_REVIEW', 'Reviewer approves', 'BR-30, BR-ST08, BR-ST10', 'Script APPROVED; video NOT_RENDERED', 'Reviewer'],
    ['Script IN_REVIEW', 'Reviewer requests changes', 'BR-07', 'Script CHANGE_REQUESTED', 'Reviewer'],
    ['Script CHANGE_REQUESTED', 'Writer resubmits the new draft', 'BR-08', 'Script IN_REVIEW', 'Writer'],
    ['Video NOT_RENDERED', 'Producer starts a render', 'BR-09, BR-ST12', 'Video RENDERING', 'Producer'],
    ['Video RENDERING', 'Render completed (callback)', '–', 'Video IN_QA', 'Render worker'],
    ['Video RENDERING', 'Render failed after 3 retries', '–', 'Video NOT_RENDERED', 'Render worker'],
    ['Video IN_QA', 'Reviewer approves the video', 'BR-13, BR-30', 'Video APPROVED', 'Reviewer'],
    ['Video IN_QA', 'Reviewer sends the video back', 'BR-07', 'Video NOT_RENDERED', 'Reviewer'],
    ['Video APPROVED', 'Producer publishes', 'BR-14, BR-ST14', 'Video PUBLISHED', 'Producer'],
])
D.paras_after(t._tbl, [
    ('Forbidden transitions. ', 'Editing a script in IN_REVIEW or APPROVED (BR-05, BR-06); approving one\'s own script or video (BR-30); approving a video with an open note (BR-13); starting a second render while one runs, or re-rendering a PUBLISHED clip (BR-09); publishing a video that is not APPROVED, has no passing QA report or no STEM decision (BR-ST14); publishing the same target twice (BR-14). Each is refused and changes nothing.'),
])

# 4.5 Non-screen ---------------------------------------------------------------------
h = D.heading('4.5 Non-Screen Functions')
t = D.next_table(h)
D.caption_before(t, 'Table 14. Non-screen functions')
D.set_widths(t, [1.4, 3.0, 3.0, 3.2, 3.6, 1.7])
D.fill_table(t, [
    ['NS-01', 'Scene autosave queue', 'Scene edit, then 600 ms without typing', 'Edited scenes and the draft revision', 'One ordered save per script; 409 on a stale revision', 'BR-10'],
    ['NS-02', 'Render orchestration', 'Producer starts a render', 'Frozen composition revision, resolution', 'Queued job; up to 3 retries; clip record', 'BR-09, BR-ST12'],
    ['NS-03', 'Render callback', 'Render worker status change', 'Status, progress, video URL, service key', 'Job and video status updated', 'BR-09'],
    ['NS-04', 'Pre-publish QA engine', 'Clip review or publish', 'Composition as rendered, narration timings', 'QA report with PASS, WARN and FAIL findings', 'BR-08, BR-12, BR-ST14'],
    ['NS-05', 'AI gateway and usage log', 'Any AI request', 'Prompt data, model, budget', 'Validated suggestion; logged model, tokens, cost and decision', 'BR-12, BR-ST11'],
    ['NS-06', 'Narration and duration sync', 'TTS preview or sync request', 'Narration text, voice, revision', 'Audio; scene durations from measured speech', 'BR-11'],
    ['NS-07', 'Edit lease expiry', 'Clock: 90 s after the last renewal', 'Lease of a draft or composition', 'Lease released; another member can write', 'BR-31'],
    ['NS-08', 'Request metrics', 'Every API request', 'Method, path, status, duration, query count', 'Metrics log used for NFR-01 and NFR-03', '–'],
])

# 4.6 AI -----------------------------------------------------------------------------
h = D.heading('4.6 AI Feature Requirements')
t = D.next_table(h)
AI = [
    ['AI-01 Script drafting and analysis (FR-18 to FR-22)', 'Input: topic, subject, grade and the current scenes. Output: draft scenes, segmentation, readability grade, extracted concepts and terminology flags, shown as suggestions the Writer can accept or ignore.', 'p95 response time ≤ 15 s (NFR-01); 100 % of accepted output validates against the scene schema; a non-STEM topic is refused with a message.', 'Malformed or refused model output is not shown and is logged; a timeout or provider error shows a message and changes nothing; a call over the monthly or per-clip budget gets 429 without calling the provider.', 'The Writer accepts or ignores each suggestion; the Reviewer approves the script.', 'Topic, scene text and grade are sent to the LLM provider (OpenAI by default). No account data is sent.'],
    ['AI-02 Grounded STEM suggestions (FR-66)', 'Input: the STEM brief, its selected outcomes and their source quotations. Output: suggestions for objectives, tasks and S-T-E-M evidence, marked UNVERIFIED.', '100 % of suggestions cite only outcomes and sources of the brief; accepted output passes the same STEM checks as manual input (BR-ST11).', 'As AI-01; a suggestion that cites an outcome outside the brief is discarded.', 'The Writer accepts and edits; the Reviewer scores the STEM rubric.', 'The brief and source quotations are sent to the LLM provider.'],
    ['AI-03 Caption alignment (FR-53)', 'Input: narration audio and text of each scene. Output: word timings for the captions.', 'Captions aligned for every scene with audio; the QA check CAPTION_SYNC reports any scene that is not aligned.', 'If alignment is unavailable the clip is rendered without word-timed captions and QA reports a warning.', 'The Reviewer sees the QA warning and decides.', 'None: the Whisper model runs inside the AI service.'],
    ['AI-04 Vietnamese narration (FR-29)', 'Input: scene narration text and voice. Output: audio whose measured length sets the scene duration.', 'Audio produced for every scene with narration; durations applied only to the measured revision (BR-11).', 'A provider error or quota limit (429) stops the render with a message; the Producer can retry or change the voice.', 'The Producer listens to the preview and chooses the voice.', 'Narration text is sent to the configured TTS provider.'],
]
prev = t
for i, rowvals in enumerate(AI):
    tb = t
    if i > 0:
        new = copy.deepcopy(t._tbl)
        prev._tbl.addnext(new)
        from docx.table import Table
        tb = Table(new, D.d)
    D.caption_before(tb, f'Table {15 + i}. {rowvals[0].split(" (")[0]}')
    D.set_widths(tb, [3.6, 12.3])
    for r, v in enumerate(rowvals):
        D.set_cell(tb.rows[r + 1].cells[1], v)
    prev = tb

# 5. UI -------------------------------------------------------------------------------
h = D.heading('5. User Interface Requirements')
t = D.next_table(h)
p = D.para_after(h, 'Figure 9 shows the screen flow of the web application with the screen codes. Every screen opens from the project dashboard; what each role can do on a screen follows Table 12. The running application (https://stemotion.vercel.app) serves as the prototype.')
pic, cap = D.figure_after(p, img('r3-screenflow.png'), 15.8, 'Figure 9. Screen flow with UI codes. Dotted arrows open a modal or form. Source: 1_SEP490/diagrams/r3-screenflow.mmd.')
D.para_after(cap, 'General UI requirements: every action shows a pending state and blocks double submission; unsaved input is kept on error; a 409 conflict never retries on its own and offers reload and compare; texts are in Vietnamese; dates are shown in Vietnam time.')
D.caption_before(t, 'Table 19. Screens')
D.set_widths(t, [1.6, 5.2, 3.2, 5.9])
D.fill_table(t, [
    ['UI-01', 'Login', 'Guest', 'FR-01, FR-02, FR-60'],
    ['UI-02', 'Change Password (modal)', 'Authorized user', 'FR-04, FR-59'],
    ['UI-03', 'Workspace Picker (modal)', 'Authorized user', 'FR-48'],
    ['UI-04', 'Project Dashboard (pipeline board)', 'All roles', 'FR-10, FR-16, FR-49'],
    ['UI-05', 'Create Project (modal)', 'Writer', 'FR-11, FR-18, FR-63'],
    ['UI-06', 'Writer Studio', 'Writer', 'FR-12, FR-13, FR-14, FR-19 to FR-21, FR-25, FR-29, FR-31, FR-64 to FR-67, FR-73'],
    ['UI-07', 'Version Diff (modal)', 'Writer, Reviewer', 'FR-15'],
    ['UI-08', 'Reviewer Studio', 'Reviewer', 'FR-23, FR-24, FR-35 to FR-38, FR-50, FR-51, FR-68, FR-70'],
    ['UI-09', 'Clip Compare (modal)', 'Reviewer', 'FR-55'],
    ['UI-10', 'Producer Studio', 'Producer', 'FR-26 to FR-34, FR-52 to FR-54, FR-69'],
    ['UI-11', 'Publish (modal)', 'Producer, Admin', 'FR-39, FR-40, FR-71'],
    ['UI-12', 'Media Library', 'All roles', 'FR-41, FR-72'],
    ['UI-13', 'Admin Portal', 'Admin', 'FR-03, FR-05, FR-42 to FR-44, FR-56, FR-61, FR-62'],
    ['UI-14', 'Create Workspace (form)', 'Admin', 'FR-06, FR-09'],
    ['UI-15', 'Manage Members (modal)', 'Admin, Leader, members (read only)', 'FR-07 to FR-10'],
    ['UI-16', 'Template Catalog (modal)', 'Admin, Producer', 'FR-42, FR-52'],
    ['UI-17', 'Profile and Settings', 'Authorized user', 'FR-57 to FR-59'],
    ['UI-18', 'Propose Project (modal)', 'Writer', 'FR-17'],
    ['UI-19', 'Project Team (modal)', 'Workspace member, Leader', 'FR-45, FR-46'],
    ['UI-20', 'Leader Dashboard (modal)', 'Leader', 'FR-17, FR-47'],
])

# 6. External interfaces ---------------------------------------------------------------
h = D.heading('6. External Interfaces')
t = D.next_table(h)
D.caption_before(t, 'Table 20. External interfaces (one row per external system on the context diagram)')
D.set_widths(t, [2.8, 3.1, 4.5, 2.1, 3.4])
D.fill_table(t, [
    ['Google Identity', 'OAuth 2.0 / OpenID Connect over HTTPS', 'Sign-in request; verified Google ID token (Gmail address)', 'Out and in', 'Only whitelisted Gmail addresses are accepted'],
    ['LLM provider', 'HTTPS JSON API through the AI service', 'Prompts with script and STEM brief; draft scenes and suggestions', 'Out and in', 'OpenAI by default; output validated against schemas'],
    ['TTS provider', 'HTTPS API from the render worker', 'Narration text and voice; audio', 'Out and in', 'FPT.AI, Google Cloud TTS or Vbee, chosen by configuration'],
    ['YouTube Data API', 'OAuth 2.0 and resumable upload over HTTPS', 'MP4, title, description, privacy; video ID and status', 'Out and in', 'Uploads are private until Google verifies the OAuth app'],
])

# 7. NFR ---------------------------------------------------------------------------------
h = D.heading('7. Quality Requirements')
t = D.next_table(h)
D.para_after(h, 'NFR-01 to NFR-05 are the requirements committed at Review 2 (Review 2 Commitment section 4) with the same IDs; NFR-06 to NFR-08 complete security and compatibility. Results are reported in Report 5 section 5.')
D.caption_before(t, 'Table 21. Quality requirements')
D.set_widths(t, [1.5, 3.0, 3.5, 2.1, 3.1, 2.7])
D.fill_table(t, [
    ['NFR-01', 'Performance efficiency (time behaviour)', 'p95 response time of the AI analysis endpoints', '≤ 15 s', '20 calls on the hosted system with seeded scripts', 'Request metrics log'],
    ['NFR-02', 'Performance efficiency (time behaviour)', 'Render time of a 60 to 90 s clip at 1080p, QUEUED to COMPLETED', '≤ 5 min', '3 renders on the hosted render worker', 'Timestamps of the render jobs'],
    ['NFR-03', 'Performance efficiency (time behaviour)', 'p95 latency of dashboard and list endpoints; number of queries per request', '≤ 3 s; constant query count', '200 seeded projects', 'Seeded load script; request metrics log (ms and query count)'],
    ['NFR-04', 'Reliability (faultlessness)', 'Silent overwrites under concurrent edits', '0; every stale save answers 409', 'Concurrent saves of one draft and one composition', 'PostgresConcurrencyTest in CI on embedded PostgreSQL'],
    ['NFR-05', 'Security (authenticity, confidentiality)', 'Role-protected endpoints that reject a wrong role or no token', '100 % answer 401 or 403', 'Every protected endpoint', 'Negative authorization tests in CI'],
    ['NFR-06', 'Security (confidentiality)', 'Plaintext passwords stored or logged; acceptance of tokens older than 24 h', '0 and 0', 'Database, logs and authentication tests', 'Code review and authentication tests'],
    ['NFR-07', 'Security (integrity)', 'Requests accepted from an origin outside the configured web origins', '0 %', 'Production CORS configuration', 'Cross-origin request test'],
    ['NFR-08', 'Compatibility', 'Browsers on which WF-01 to WF-04 pass; output format', 'Chrome, Edge, Firefox 100+, Safari 15+; MP4 H.264 30 fps', 'Hosted system', 'Playwright on Chromium in CI; manual check on the other browsers'],
])

# 8. Constraints ----------------------------------------------------------------------------
h = D.heading('8. Constraints')
t = D.next_table(h)
D.caption_before(t, 'Table 22. Constraints')
D.set_widths(t, [1.5, 9.8, 4.6])
D.fill_table(t, [
    ['C-01', 'Curriculum outcomes and STEM policies follow the 2018 general education programme and the Ministry guidance for each level, quoted from the official documents.', 'MoET 2018 programme; Official Letters 909/BGDĐT-GDTH and 3089/BGDĐT-GDTrH'],
    ['C-02', 'Publishing to YouTube uses the YouTube Data API with OAuth; while the app is unverified, uploads are private.', 'Google API Services policy'],
    ['C-03', 'Accounts are created only by an Admin; there is no public registration, and learners do not have accounts.', 'Registration form 3.2 c (user and role management)'],
    ['C-04', 'Hosting uses free tiers and one team machine; no paid cloud render workers.', 'Team budget for the semester'],
    ['C-05', 'The product and its documents are delivered by 18/12/2026.', 'SEP490 schedule (Report 2)'],
    ['C-06', 'Output is MP4 (H.264, 1080p, 30 fps), playable in browsers and on YouTube.', 'Registration form 3.2 d (compatibility)'],
])

# 9. Traceability ----------------------------------------------------------------------------
h = D.heading('9. Requirements Traceability')
t = D.next_table(h)
FR_UI = {}
UIMAP = {'UI-01': 'FR-01, FR-02, FR-60', 'UI-02': 'FR-04, FR-59', 'UI-03': 'FR-48', 'UI-04': 'FR-10, FR-16, FR-49', 'UI-05': 'FR-11, FR-18, FR-63', 'UI-06': 'FR-12 FR-13 FR-14 FR-19 FR-20 FR-21 FR-25 FR-29 FR-31 FR-64 FR-65 FR-66 FR-67 FR-73',
         'UI-07': 'FR-15', 'UI-08': 'FR-23 FR-24 FR-35 FR-36 FR-37 FR-38 FR-50 FR-51 FR-68 FR-70', 'UI-09': 'FR-55', 'UI-10': 'FR-26 FR-27 FR-28 FR-29 FR-30 FR-31 FR-32 FR-33 FR-34 FR-52 FR-53 FR-54 FR-69',
         'UI-11': 'FR-39, FR-40, FR-71', 'UI-12': 'FR-41, FR-72', 'UI-13': 'FR-03 FR-05 FR-42 FR-43 FR-44 FR-56 FR-61 FR-62', 'UI-14': 'FR-06, FR-09', 'UI-15': 'FR-07 FR-08 FR-09 FR-10', 'UI-16': 'FR-42 FR-52',
         'UI-17': 'FR-57 FR-58 FR-59', 'UI-18': 'FR-17', 'UI-19': 'FR-45 FR-46', 'UI-20': 'FR-17 FR-47'}
for ui, frs in UIMAP.items():
    for fr in re.findall(r'FR-\d+', frs):
        FR_UI.setdefault(fr, []).append(ui)


def expand(s):
    out = set()
    for m in re.finditer(r'BR-(ST)?(\d+)( to BR-(ST)?(\d+))?', s):
        st, a, b = m.group(1) or '', int(m.group(2)), m.group(5)
        for k in range(a, int(b) + 1 if b else a + 1):
            out.add(f'BR-{st}{k:02d}')
    return out


trace = []
for br in [r[0] for r in BR]:
    frs = sorted({fid for fid, v in BRMAP.items() if br in expand(v)}, key=lambda x: int(x[3:]))
    ucs = sorted({u.strip() for f in frs for u in UCMAP.get(f, '').split(',') if u.strip()})
    uis = sorted({u for f in frs for u in FR_UI.get(f, [])})
    if br == 'BR-20':
        trace.append([br, 'All', 'All FR; FR-02, FR-05', 'All (server check)'])
    else:
        trace.append([br, ', '.join(ucs) or '–', ', '.join(frs) or '–', ', '.join(uis) or '– (server rule, no screen)'])
D.caption_before(t, 'Table 23. Traceability: business rule to use case, functional requirement and screen')
D.set_widths(t, [2.0, 4.6, 5.0, 4.3])
D.fill_table(t, trace)
D.para_after(t._tbl, 'Every business rule maps to at least one functional requirement; a dash in the UI column means the rule is enforced on the server without a dedicated screen. Every Must requirement has a use case (Table 11). Report 4 extends this matrix with classes and entities, and Report 5 with test cases.')

D.save(OUT)
print('saved', OUT, len(rows), 'FR')
