# KNOWLEDGE-RUNTIME-CONFIG-001 — durable TEST configuration candidate

Base: backend `a552a5665af39a61bb273f598660dd238356a7a3`, 13 November 2026.
HUMAN requested durable configuration after the PDF end-to-end TEST acceptance.
No API/schema/application behavior changes. This packet is for review, not a live
enablement receipt or production authorization.

## Problem and resulting behavior

The existing deployment used base + release image + import Compose files, dropping
the fourth binding/reader override. The candidate preserves a reviewed stable file
at `/opt/duricare/runtime-config/compose.knowledge.yml` and snapshots it as
`/opt/duricare/releases/<run>/compose.knowledge.yml`. Both new-image deployment and
image rollback use that same snapshot, after the import file. Missing configuration
refuses deployment. No fallback to the three-file path.

The Python helper is transferred from the same Git revision as the CI artifact and
checksum-checked, rather than relying on a possibly stale VPS Git checkout. CI
triggers, permissions, source-branch checks and existing readiness probes are retained.
The helper captures resolved Compose output, validates safety properties and never
prints environment/credentials. Default invocation only renders/preflights; recreation
requires `--execute`. It never runs migrations, builds, pulls or starts dependencies.

## Profiles and limits

The example retains the already accepted TEST bindings, manifest hash, regenerated
legacy successor, reader ON, Hibernate validate, SQL init never, schema initialization
OFF and startup ingestion OFF. It is specific to this accepted TEST target, not a
portable production configuration. Import CA/topology/private storage/network settings
still come from the existing import file; these are neither generated nor replaced.

Worker and activation resolve from `.env.production`, defaulting to false:

| Profile | Worker | Activation | Reader/bindings |
| --- | --- | --- | --- |
| Existing accepted reader | false | false | true |
| Proposed automatic TEST processing | true | true | true |

Do not turn on the automatic profile solely because Compose renders successfully.
Before that separate operator action: inspect the entire eligible queue, approve the
corpus/disclosures, confirm provider project/billing and limits, verify current image,
schema and actual binding readiness. Keeping worker ON processes future eligible jobs;
prior bounded smoke approvals do not authorize unrestricted future provider traffic.
No backend-wide HTTP/cost hard cap is added. Activation OFF does not revoke ACTIVE data.

Temporary IoTLab OFF and Agentic 24h initial delay are retained deliberately from the
accepted TEST guard. They still require a separate normal-background-profile decision;
this task neither restores nor permanently disables those services. Repeated deploys
reset that initial delay. Do not mistake it for an enduring scheduler OFF switch.

## Operator installation after exact review — NOT EXECUTED

1. Retain the current image ID, original Compose list, safe filtered gate values,
   accepted binding manifest hash and queue inventory. Back up the existing runtime
   configuration privately; do not copy `.env.production` into Git or logs.
2. Review the supplied example against the accepted current target. Install it at the
   stable path with root ownership and restrictive permissions, preserving the existing
   accepted manifest and import files. Do this before merging the workflow change;
   otherwise the next deploy will intentionally refuse the missing fourth file.
3. Keep worker/activation false for the first current-image recreation. Run the reviewed
   helper with current app/release directory, stable runtime file and current image tag,
   without `--execute`; expect `PREFLIGHT_PASS_NO_MUTATION`.
4. Only after operator authorization, use the same command with `--execute`. Confirm
   actual image/boot/readiness, gate values, read-only mounted manifest/hash, CA/topology,
   private storage permissions and network/TLS route; ensure pending jobs were not claimed.
   A successful Compose exit is not acceptance of effective Spring configuration or TLS.
5. Review/merge the candidate workflow, then rehearse a subsequent image rollout on the
   TEST target. Verify the per-release fourth-file snapshot and helper identity; inspect
   actual runtime after both success and controlled rollback. These live tests are NOT RUN.
6. Only then approve the proposed automatic profile/queue window. A new PDF publication
   should reach ACTIVE without manual per-document env changes. Record receipts, provider
   observations and citations. This acceptance remains NOT RUN in this configuration task.

Example preflight command (operator replaces release with actual current release):

```bash
python3 /opt/duricare/releases/RELEASE/knowledge_compose.py \
  --app-dir /opt/duricare/duricare-backend/DuriCare \
  --release-dir /opt/duricare/releases/RELEASE \
  --runtime-file /opt/duricare/runtime-config/compose.knowledge.yml \
  --image duricare-backend:release-RELEASE
```

Do not paste the placeholder command unchanged. Existing releases do not already contain
this new helper; its reviewed installation/transfer is required. No SSH/VPS mutation is
performed by the local tests.

## Rollback boundary

Candidate CI uses the same per-release runtime snapshot for new/rollback images. This
protects the fourth override from omission; it does not snapshot `.env.production`,
the imported file, mount contents, database, vectors or all base configuration. It is
not a universal zero-loss or old-image compatibility guarantee. No DDL rollback occurs.
Keep external inputs stable during a deployment window; review their hashes separately.

Before merging, install the stable fourth file while keeping the currently accepted
OFF/OFF gate profile; on failure retain original configuration/evidence. Emergency
all-OFF rollback requires a separately reviewed override and operator procedure; this
reader-profile validator intentionally refuses a silently absent binding/reader.

## Evidence and thesis handoff

17 named Python unit tests PASS; four real Docker Compose render/validation checks PASS
using synthetic fixtures, no Docker daemon/container/application/provider calls. They
cover reader/automatic profiles, incompatible gate combination, mount merging, lost
binding/import configuration, DDL controls, unsafe overrides and withheld failure output.
No application regression rerun: Java/SQL/business logic unchanged. Initial test harness
issues (Windows path comparison and synthetic mount type) were corrected, not live failures.

Thesis implication: one accepted PDF path is distinct from repeatable operational release
readiness. This change addresses configuration preservation; automatic processing and a
real deploy/rollback remain pending acceptance. Shared docs/thesis are not silently edited;
publish these results only after review and update live status when real receipts exist.
