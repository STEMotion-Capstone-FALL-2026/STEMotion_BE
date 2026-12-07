# Report sources (FA26SE054)

Sources of the diagrams and generated tables in Reports 1 to 7 and the defense slides. The reports cite these paths
as `STEMotion_BE/docs/report-sources/...`. The Word, Excel and PowerPoint files themselves are in the team document
folder, not in this repository.

| Folder | Content |
|---|---|
| `diagrams/` | Mermaid sources (`*.mmd`) of the activity, state, screen-flow, component, deployment, class, sequence, algorithm and logical ERD diagrams; `context_svg.py` and `context.svg` (context diagram, Report 1); `gantt.svg` (Report 2) |
| `diagrams/drawio/` | draw.io versions of the context, use case and activity diagrams |
| `tools/` | Scripts that generate the diagrams, tables and documents (see below) |
| `schema/` | Generated data: `schema.json` and `schema.md` (schema replayed from the migrations), `api_endpoints.md` (endpoints with their authorization rule), `be_tests.json` (JUnit test methods, from `tools/tests_from_code.py`) |

Main scripts:

- `tools/schema_from_migrations.py`: replays the Flyway migrations (`src/main/resources/db/migration` and `db/bridge-prod`, plus the two auth scripts applied by hand) into `schema/schema.json` and `schema/schema.md`. Report 4 Table 10 comes from this file.
- `tools/erd_logical.py`: writes the four logical ERDs (`diagrams/r4-erd-logical-*.mmd`, Report 4 Figures 4a to 4d) from `schema/schema.json`.
- `tools/endpoints_from_code.py`: lists the controller endpoints into `schema/api_endpoints.md`.
- `tools/gantt_svg.py`: draws `diagrams/gantt.svg` from the schedule.
- `tools/mmd2png.py`: renders a Mermaid file to SVG and PNG with headless Edge. PNG renders are not kept here.
- `tools/build_r*.py`, `tools/build_slides.py`, `tools/build_r7.ps1`: rebuild the reports and slides from the SEP490 templates. They need the templates and screenshots of the team document folder.

The scripts were run from the team document folder, with `tools/`, `diagrams/` and `schema/` side by side as here and the
three repositories next to that folder. `tools/nfr_hosted.sql` is a read-only query run by hand in the Supabase SQL editor
for NFR-01 and NFR-02. No secret is stored in these files.

Copied from the document folder on 07/12/2026. The logical ERDs were checked on 07/12/2026: running `erd_logical.py` on
`schema/schema.json` (migrations V1 to V31) gives the same four `.mmd` files.
