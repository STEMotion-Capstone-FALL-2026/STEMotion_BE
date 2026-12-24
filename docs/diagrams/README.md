# SDD diagrams (Mermaid)

> Superseded. These are the drawings from before December 2026 and they no longer match the code. The current set is in
> `../report-sources/diagrams/`; `../DOI_CHIEU_SO_DO_2026-12-24.md` compares it with the code.

Source of every diagram in Report 3 (SRS) and Report 4 (SDD). Render with Mermaid 11 (GitHub renders them in a ```mermaid block; or mermaid-cli: `mmdc -i 01-architecture.mmd -o 01-architecture.png`).

| File | Diagram |
|---|---|
| `01-architecture.mmd` | architecture |
| `02-pkg-core-api.mmd` | pkg core api |
| `03-pkg-web.mmd` | pkg web |
| `04-pkg-worker-ai.mmd` | pkg worker ai |
| `05-erd.mmd` | erd |
| `06-state-script.mmd` | state script |
| `07-state-video.mmd` | state video |
| `08-state-renderjob.mmd` | state renderjob |
| `09-state-feedback.mmd` | state feedback |
| `10-state-member.mmd` | state member |
| `11-activity-wf01.mmd` | activity wf01 |
| `12-activity-wf02.mmd` | activity wf02 |
| `13-activity-wf03.mmd` | activity wf03 |
| `14-activity-wf04.mmd` | activity wf04 |
| `15-screen-flow.mmd` | screen flow |
| `20-cls-auth.mmd` | cls auth |
| `21-cls-workspace.mmd` | cls workspace |
| `22-cls-script.mmd` | cls script |
| `23-cls-ai.mmd` | cls ai |
| `24-cls-production.mmd` | cls production |
| `25-cls-render.mmd` | cls render |
| `26-cls-review.mmd` | cls review |
| `27-cls-stem.mmd` | cls stem domain |
| `30-seq-provision.mmd` | seq provision |
| `31-seq-login.mmd` | seq login |
| `32-seq-workspace.mmd` | seq workspace |
| `33-seq-member-role.mmd` | seq member role |
| `34-seq-autosave.mmd` | seq autosave |
| `35-seq-review-script.mmd` | seq review script |
| `36-seq-ai.mmd` | seq ai |
| `37-seq-sync.mmd` | seq sync |
| `38-seq-render.mmd` | seq render |
| `39-seq-publish.mmd` | seq publish |
| `40-seq-stem-review.mmd` | seq stem review & gate |
| `41-state-stem.mmd` | state stem brief & review |

## Other sources

- `source/`: draw.io files of the use case diagram (61 use cases) and the STEM conceptual ERD (Report 1, Report 3). The team edits them on Google Drive; export the "Bản sao" pages here after each change.
- `figures/`: exported PNG figures: `fig_usecase.png` (use case), `fig_conceptual_erd.png` (conceptual ERD, Chen notation), `fig_erd.png` (logical ERD from `05-erd.mmd`), `fig_process.png`.
