# KNOWLEDGE-IMPORT-002 — local module acceptance

HUMAN selected local import acceptance on 2026-11-11 while the frontend owner
remediates FE-KNOWLEDGE-IMPORT-001. This task changes test companions and this
documentation only. It does not change the seven APIs, production source, SQL,
dependencies, Dockerfile, Compose, CI or default flags.

Backend base: `a90d1b0ef6c6abd1a84b7696e458ccee48bc96b4` (merged import).
Contract: HUMAN-approved C0-v2, aggregate
`f7f91ddbedd2dcf24dc31de3712c6ef951fa5442b3a71bbb25973ec075a3f6a8`.
Task branch: `be/KNOWLEDGE-IMPORT-002-local-acceptance`, reusing the completed
`knowledge-import-001` worktree; no additional worktree was provisioned.

## What runs

`tools/verify_import_local.py` builds the unchanged Dockerfile from the locally
packaged JAR. A PostgreSQL container uses `--network none`; the rootless Java
containers share only its isolated network namespace, with no published ports.
All inputs and identities are synthetic. Two replicas have separate private roots.
Production JWT/security, repositories, transaction services, import readiness and
the credential-free child parser execute from the JAR. No Mockito replacement is
used in this module acceptance path. Spring AI auto-configurations are excluded;
MQTT, notifications, ingestion and agent components are never registered.

The companions are under `src/test/java/duricare/acceptance/ki002`, outside the
production component-scan package, and are excluded from the production JAR.
`ImportAcceptanceApplication` is deliberately a module launcher. Its success
does **not** establish full `DuriCareApplication` startup: that application has
an unconditional MQTT connection and is not launched against a real broker here.
`FixtureModel` explicitly constructs a synthetic historical schema in a fresh,
guarded disposable database. Its `create` operation is a fixture operation;
application startup retains Hibernate `validate` and SQL initialization `never`.

## Reproduce on an authorized local workstation

1. Review the pinned task record and exact candidate. Ensure the project has no
   `.env` file and never supply production credentials to this procedure.
2. Build offline with Maven `package test-compile` and skipped test execution.
   The cached PostgreSQL 17 and Temurin 17 JRE images must already exist.
3. Run `python -B tools/verify_import_local.py --evidence <new-absolute-directory>`.
   An existing evidence directory is refused. The script creates fresh names,
   checks its own labels, records JAR/image/class hashes, and stops its containers
   on success or failure. It never deletes volumes or reuses previous fixtures.
4. Review the named HTTP receipts, expansion hashes, startup refusals and final
   container state. Keep failed attempts; do not replace them with later results.
5. Historical regression and archived pre-import image rollback use separately
   recorded commands and owned fixtures in the execution evidence directory.
   Do not point these procedures at a shared or deployed database.

Generated identities and fixture credentials remain private. Never publish a
container's complete environment or `identities-private.json`. Public receipts
contain status checks, hashes and non-secret inventory only.

## Evidence and interpretation

Final execution evidence:
`E:/CTU/LuanVan/verification/knowledge-import-002-local-acceptance-2026-11-11/`.
Use its `KNOWLEDGE-IMPORT-002-REPORT.md`, exact manifest and candidate patch for
the final results. Earlier failed harness attempts remain in that directory.

The sequence covers OFF before expansion, ON refusal before expansion, explicit
expansion with historical row/function preservation, two ON replicas, all four
formats, JWT/domain authorization, creator-only previews, cancellation, confirm
replay/concurrency, cross-replica upload admission/disconnect, provenance,
restart, OFF manual saving and stale-snapshot detection after re-enabling.
The archived baseline `bacbff3d09136f4a0ee600a8ac23d0989ff9601b` is also built
offline and run through the legacy module launcher on the retained fixture DB.
This proves that archived module compatibility; it does not identify or certify
an actual deployed rollback image.

No runtime fixture result authorizes production expansion or enabling import.
Production direct-route/pooling proof, TLS, capacity, filesystem ownership,
backup/restore, deployment image identity and FE-to-BE integrated acceptance
remain separate release gates. OCR, URL fetching, provider calls, publication,
activation and retrieval are outside this task. Import remains OFF by default.
