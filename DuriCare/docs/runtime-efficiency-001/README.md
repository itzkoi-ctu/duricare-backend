# RUNTIME-EFFICIENCY-001

Candidate based on `f538b69121bddd963e20d934298ba6d5986d2375`, branch `codex/runtime-efficiency-001`. Human review is required before commit/push or production operations.

## Problem and behavior

Publication readiness transferred full SQL function bodies for every check. Historical source statistics showed a catalog query executed 174,905 times. A current source payload sample was about 55–61 KB. Those counters are not a billing reconciliation: the statistics window and the user's Supabase usage window differ.

The application now projects only each normalized function body's SHA-256 in its existing catalog SELECT. Expected bodies from the immutable application resources are projected identically in Java. Function names, arguments, return types, security attributes, table/index/constraint/trigger definitions, privacy/ACL checks and origin checks retain their existing comparisons. PostgreSQL built-ins are explicitly qualified with `pg_catalog`. No verifier function is executed.

There is no readiness cache, TTL, successful-proof reuse, skipped guard, extra database function or migration. The number of SQL statements is unchanged: one scoped GUC statement and one combined metadata query. A subsequent body, privilege or trigger change must still fail immediately. This reduces transport/serialization; it does not establish that repeated catalog work or the previously observed slow COMMIT has been eliminated.

The source SQL migration/resources and finite PostgreSQL representation aliases are unchanged. An older JAR can still use the same database. A regression fixture was corrected to normalize its input before constructing CRLF, preventing a Windows checkout's CRLF from becoming CRCRLF. The same failure was independently reproduced on the pinned unmodified baseline.

Function-body comparison now relies on SHA-256 collision resistance instead of transferring and comparing the full text. The query retains its existing CRLF-to-LF normalization and does not normalize Unicode, SQL literals, whitespace or casts further. This is an internal transport change, not a new API or database contract.

## Bounded logs

The backend Compose base and runtime template specify `json-file`, `max-size: "10m"`, `max-file: "3"`. The companion PostgreSQL fragment specifies the same limits. These are Docker rotation limits, not an absolute disk quota including all services, the journal, release files, database data, or oversized individual records.

The current CD transfers the JAR and `knowledge_compose.py`; it does not synchronize the host's base Compose file. Merging the repository's Compose change alone therefore does not enable these limits on the VPS.

`tools/runtime_logging.py` defaults to read-only preflight. After exact review it can prepare logging in the current canonical runtime JSON and existing PostgreSQL Compose file with `--apply-config-only` and both reviewed source hashes. It stores private originals and a receipt, verifies the source bytes, preserves all non-logging configuration, and never invokes `up`, restart, stop, prune or any database statement. YAML PostgreSQL input is rendered through Compose and emitted as JSON/YAML 1.2 after checking resolved equivalence. Both files are written root-only because resolved configuration may include credentials. A partial two-file operation is recorded; it is not a cross-file atomic transaction or automatic rollback.

Example preflight on the VPS after separately arranging the reviewed helper:

```sh
sudo -n python3 /path/to/reviewed/runtime_logging.py
```

Configuration-only preparation, not yet authorized/executed in this candidate:

```sh
sudo -n python3 /path/to/reviewed/runtime_logging.py \
  --apply-config-only \
  --expected-runtime-sha256 REVIEWED_RUNTIME_HASH \
  --expected-postgres-sha256 REVIEWED_POSTGRES_COMPOSE_HASH
```

Existing containers keep their existing log driver until recreation. Backend logging can take effect during a later reviewed deployment using the canonical runtime snapshot. PostgreSQL recreation requires a separate maintenance plan and acceptance; do not combine it casually with a JAR rollout. Preserve the exact production volume, hostname/CA, network, image, database and roles. No env gate is enabled by this task.

## Cleanup inventory

The read-only inventory keeps the current release, the two next most recent releases, every release referenced by a container, every image referenced by any container, protected rollback/release tags and nonstandard tags such as `latest`. Only explicitly listed older backend release paths and image references are candidates for further review. Roughly 12 GB of older release files were identified; shared Docker layers make image-size totals non-additive. No cleanup or pruning was executed. Production PostgreSQL's historical `rehearsal` name is not permission to delete it, and no volume is a cleanup candidate.

## Validation and release boundary

The external evidence packet records named tests, payload measurement, source baseline reproduction, actual two-server logical dump/restore, Linux file-operation tests and four-file Compose equivalence. The application JAR was not run against production. The entire broad suite, live AI smoke and production logging activation are separate acceptance steps; report their actual status rather than inferring them from these tests.

After human review: publish the branch only when authorized; the human creates/merges the PR. No changes to GitHub Actions are included. Record later live observations in a separately reviewed evidence update.
