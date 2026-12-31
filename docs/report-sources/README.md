# Report sources (FA26SE054)

Sources of the diagrams and generated tables in Reports 1 to 7 and the defense slides. The reports cite these paths
as `STEMotion_BE/docs/report-sources/...`. The Word, Excel and PowerPoint files themselves are in the team document
folder, not in this repository.

| Folder | Content |
|---|---|
| `diagrams/` | Earlier diagram sources, kept for history and no longer used by the figures: Mermaid sources (`*.mmd`), `context_svg.py` and `context.svg`, `gantt.svg` |
| `diagrams/use-cases.md` | Generated: the 77 use cases with actors, description and the controller method or web file behind each |
| `diagrams/drawio/` | draw.io files 01 to 14, one per diagram type, drawn in draw.io without automatic layout (redrawn by the team on 30/12/2026 and in black and white on 31/12/2026; 14 is the Gantt chart of Report 2). The figures of the reports and slides are exported from these |
| `tools/` | Scripts that generate the tables and documents, and the scripts that wrote the earlier versions of the diagrams (see below) |
| `schema/` | Generated data: `schema.json` and `schema.md` (schema replayed from the migrations), `api_endpoints.md` (endpoints with their authorization rule), `be_tests.json` (JUnit test methods, from `tools/tests_from_code.py`) |

Main scripts. Since 30 and 31/12/2026 the draw.io files are edited by hand: do not regenerate them with `gen_drawio.py`, `conceptual_erd.py`,
`use_cases.py` (its draw.io output), `gantt_svg.py` or `mmd2png.py`, which wrote the earlier versions.

- `tools/schema_from_migrations.py`: replays the Flyway migrations (`src/main/resources/db/migration` and `db/bridge-prod`, plus the two auth scripts applied by hand) into `schema/schema.json` and `schema/schema.md`. Report 4 Table 10 comes from this file.
- `tools/gen_drawio.py ... erd`: draws the seven logical ERDs from `schema/schema.json`; it stops when a table is missing or is drawn twice.
- `tools/conceptual_erd.py`: writes draw.io file 08; every entity must name a table of `schema/schema.json`.
- `tools/use_cases.py`: writes `diagrams/use-cases.md` and draw.io file 02; every use case must name a controller method or web file that exists.
- `tools/gen_drawio.py`: writes the other draw.io files from the Mermaid sources. The positions of the activity, state, screen-flow, component and deployment diagrams are set in this file.
- `tools/check_diagrams.py`: fails when a class, method, attribute, status, endpoint or error code named in a diagram does not exist in the code.
- `tools/endpoints_from_code.py`: lists the controller endpoints into `schema/api_endpoints.md`.
- `tools/gantt_svg.py`: draws `diagrams/gantt.svg` from the schedule.
- `tools/mmd2png.py`: renders a Mermaid file to SVG and PNG with headless Edge. PNG renders are not kept here.
- `tools/build_r*.py`, `tools/build_slides.py`, `tools/build_r7.ps1`: rebuild the reports and slides from the SEP490 templates. They need the templates and screenshots of the team document folder.

To see which code each diagram is compared with, read `../DOI_CHIEU_SO_DO_2026-12-24.md` (in Vietnamese).

The `build_*` scripts were run from the team document folder, with `tools/`, `diagrams/` and `schema/` side by side as here and the
three repositories next to that folder. `tools/nfr_hosted.sql` is a read-only query run by hand in the Supabase SQL editor
for NFR-01 and NFR-02. No secret is stored in these files.

Everything was generated again on 24/12/2026 from migrations V1 to V39 and the code of defence round 2; the diagrams were then
redrawn by hand in draw.io on 30 and 31/12/2026.
