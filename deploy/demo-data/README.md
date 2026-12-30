# Demo data

Two steps fill an empty installation with the data used to demo WF-01 to WF-04.

| Step | File | What it does |
|---|---|---|
| 1 | `01_first_admin.sql` | Creates the first Admin, `demo.admin`. STEMotion has no self-registration, so this one account is written to the database; the Admin provisions every other account. |
| 2 | `seed_demo.py` | Signs in as `demo.admin` and creates the rest through the core API: four team accounts, the workspace, the STEM demo catalogue and three projects. |

## Run

1. Start the core API once on the empty database, so the migrations V1 to V39 are applied (Report 6, section 2.2).
2. Create the Admin:

   ```
   psql "<connection string>" -v admin_password='<at least 8 characters>' -f 01_first_admin.sql
   ```

   On Supabase, pgcrypto is already installed in the `extensions` schema and `crypt()` resolves through the default search path.
3. Create the demo data (Python 3, standard library only):

   ```
   set STEMOTION_API=http://localhost:8080/api/v1
   set DEMO_ADMIN_PASSWORD=<password of step 2>
   set DEMO_PASSWORD=<password of the four team accounts, at least 8 characters>
   python seed_demo.py
   ```

Passwords come from the command line or the environment and are not stored in these files. Both steps can run again: they reuse what exists and create only what is missing.

## Result

| Account | Workspace role | Starts the demo at |
|---|---|---|
| `demo.admin` | Admin (system) | WF-01: accounts, workspaces, applications, STEM catalogue |
| `demo.leader` | Writer, Leader | Leader tasks: members, proposals, join requests, STEM check level |
| `demo.writer` | Writer | WF-02: the draft script |
| `demo.reviewer` | Reviewer | WF-02 decision: the script in review |
| `demo.producer` | Producer | WF-03: the approved script, ready to render |

Workspace `Team Demo KHTN 8` (department Khoa học tự nhiên), STEM check level as for a new workspace (RECOMMENDED):

| Project | GDPT 2018 outcome | Script status |
|---|---|---|
| Đo cường độ dòng điện bằng ampe kế | KHTN8.49.1 | DRAFT (author demo.writer) |
| Dòng điện là gì? | KHTN8.48.8 | IN_REVIEW (author demo.leader) |
| Đo hiệu điện thế của pin | KHTN8.49.2 | APPROVED by demo.reviewer |

Rendering, publishing and YouTube need the render worker, the TTS provider and a connected channel, so the demo creates them live.

## Checked

On 30/12/2026 against the E2E core API (`E2eServer`, embedded PostgreSQL, Flyway V1 to V39, STEM on): the INSERT of step 1 ran with the psql lines removed and a test password, the Admin signed in, and step 2 ran twice (second run: everything "exists"). The psql guards (`\if`, `\gset`) were not run there.
