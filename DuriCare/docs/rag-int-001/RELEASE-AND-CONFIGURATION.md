# RAG-INT-001 configuration and release boundaries

Review candidate only. Authority: approved nine-file packet SHA-256
`d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`.
Baseline: `b1902f1cd7fbd6691434d204f0fc3af347233d52`.
No live migration, flag change, provider call or deployment was performed.

Readiness-context remediation (2026-11-04) is a new uncommitted review candidate
on top of `960188eb21c5ffb3b81811db951cbe7e5c562564`, whose complete source tree
matches merged main `a4c62331661ea8fa90f1f170204d1c11db058801`. See
[readiness fix report](READINESS-CONTEXT-FIX.md). The HUMAN reported both evidence
columns present as nullable JSONB/no default. An already expanded database needs
no additional schema migration for this Java fix. This is reported target
evidence, not an independent live database verification.

## Defaults and actual bindings

`application.yml` retains `spring.jpa.hibernate.ddl-auto: validate`, publication
API default false, worker false, activation false, governed retrieval false,
and ingest-on-startup false. Qdrant initialize-schema defaults **true** in YAML;
explicitly configure `QDRANT_INITIALIZE_SCHEMA=false` for the controlled release.
New entity mappings
exist regardless of reader flag: **this candidate needs the explicit evidence
expansion before it can start against an otherwise valid baseline database**.
Disabling retrieval does not remove that deployment prerequisite. Never use
Hibernate update/create to satisfy validation.

| Setting | Default / binding | Meaning |
| --- | --- | --- |
| `KNOWLEDGE_PUBLICATION_API_ENABLED` | false, existing YAML placeholder | PG-only ADMIN publication API |
| `KNOWLEDGE_PUBLICATION_EMBEDDING_MODEL_ID` | empty | Declared immutable model identity, not provider readiness |
| `KNOWLEDGE_PUBLICATION_EMBEDDING_MODEL_REVISION` | empty | Declared immutable model revision |
| `KNOWLEDGE_PUBLICATION_DIMENSION` | 0 (invalid for enabled publication API) | Declared dense vector size |
| `KNOWLEDGE_PUBLICATION_COLLECTION` | duricare_governed_knowledge_v1 | Isolated governed collection |
| `knowledge.publication.worker-enabled` | literal false in YAML | Existing worker gate, not a newly invented `.env` alias |
| `knowledge.publication.activation-enabled` | literal false in YAML | Requires verified reader capability |
| `knowledge.governed-retrieval.enabled` | literal false in YAML | Consumer integration gate |
| `knowledge.governed-retrieval.max-model-rounds` | 8 via `@Value`, valid 1..8 | Model/tool-loop bound when reader enabled |
| `KNOWLEDGE_RANK_CANDIDATES` | 8; reader requires 1..8 | Shared legacy/governed C budget |

`.env.example` documents the existing API placeholders only. There is no real
`.env` in the task worktree. No additional value needs to be added to an existing
environment merely to keep the reader disabled. Metadata strings alone do not
register adapters, prove matching embeddings or accept a provider.

`QdrantGovernedQuery` is a concrete read adapter with 30s RPC/future limits,
exact stage/null/topic filters and per-call collection metadata validation. It is
**not a Spring component**. Production has no automatic `GovernedQueryPort`
binding. An explicit reviewed binding must establish the same immutable embedding
fingerprint for both legacy and governed collections; nominal dimension equality
is insufficient. Worker embedding/vector ports also require explicit bindings.
The governed readiness checks do no embedding, vector provisioning or automatic
repair. The separate legacy vectorstore initializer must be disabled explicitly
with `QDRANT_INITIALIZE_SCHEMA=false`.

Reader enablement rejects missing API, missing/ambiguous port, bad C/round limits,
fingerprint mismatch, legacy/governed collection collision, unauthenticated or
drifted A/B schema/receipt prerequisites and missing/private evidence columns.
Activation requires this capability, rather than a boolean alone. Successful
synthetic binding in tests is not real provider acceptance.

## Explicit expansion: procedure for a separately approved release

1. Pin and review the complete candidate and deployment image separately. Inventory
   actual schema, role privileges, pinned corrected B verifier/receipts, runtime
   versions and existing writers. Verify a backup and operational restore plan.
2. Keep worker, activation and governed reader disabled. Inspect actual effective
   schema-generation configuration, not just YAML. Baseline
   `ConversationDatabasePrivacy` and `IotLabDatabaseSafety` still issue ALTER RLS
   and REVOKE at startup; this task does not remove them or prove startup under a
   DDL-incapable role. Inventory those existing privileges separately. The new
   evidence expansion/readiness does not run DDL at startup.
3. Review generated `src/main/resources/db/governed-evidence-expand-apply.sql`
   against its generator, original `governed-evidence-expand.sql` payload and
   authenticated corrected B foundation. SQL Editor distribution uses the apply
   resource: it normalizes CRLF before parsing and fixes transaction-local
   `search_path=pg_catalog`. For an A-only database the corresponding separately
   approved prerequisite is `knowledge-publication-worker-apply.sql`; an already
   valid B database does not require bridge reinstallation. Substitute only
   the verified identifier for `__SCHEMA__`; never execute an unreviewed search
   path or schema value. SQL uses a transaction, lock timeout 5s, statement timeout
   60s and owner/privacy/catalog preflight. A failure requires diagnosis, not
   weakening grants, guards or the verifier.
   A browser/parent privilege rejection requires inspecting the exact ACL source;
   do not grant access to make this private-table check pass. The HUMAN-reported
   target had direct `alert` ALL grants to anon/authenticated; the separately
   supplied targeted repair removed those without changing backend/service-role
   grants. This is not permission to revoke unrelated roles/default privileges.
4. Under separate HUMAN migration authorization, apply the reviewed SQL using the
   approved migration role. This adds only nullable JSONB `knowledge_evidence` on
   `agent_message` and `alert`; no defaults, backfill, indexes, trigger or function
   replacement. It rejects incompatible columns/privacy/catalog drift atomically.
5. Check old row IDs/values/counts and historical nulls, catalog/privileges and
   read-only readiness. Deploy only with validate, SQL initialization/migration
   engines disabled and provider/reader gates unchanged. Missing expansion must
   cause startup failure rather than automatic DDL.
6. Separately accept provider bindings, common fingerprint, isolated collection,
   API mutations/receipts/retry/revoke, indexing/recovery and consumer races before
   any real activation/reader rollout. This task authorizes none of those actions.

## Rollback and evidence limits

Prefer rollback of application code with the additive nullable columns retained.
The old b1902f1 source-built mappings/API writer are probed against expanded
disposable PostgreSQL; old writers omit the nullable fields and preserve existing
JSONB on unrelated writes. This is not a test of the actual deployed image,
production privileges, backups, restoration, deployment orchestration or zero data
loss. Those remain named release gates. Do not drop columns to roll back code;
dropping admitted provenance loses evidence and requires separate retention and
schema review. Disable new work through an approved release configuration change;
do not edit ACTIVE/publication history to simulate rollback.

Gate A accepts selected PG evidence under ordered SHARE locks, commits, then sends
to the model. Gate B rechecks the same identities and commits admission plus
message/alert persistence before returning/notifying. No PG source locks cross
vector/model/Telegram calls. Revocation before A removes/refills; between A and B
discards the whole answer without another model call; after B cannot retract an
admitted delivery/history. Existing conversation history remains historical
context, not a fresh eligibility certificate. New retrieval evidence must pass
the current gates. Rejected chat can leave an empty prepared conversation, but
does not persist the generated answer or a half user/assistant pair.

Two-stage preparation permits concurrent model work on the same conversation;
final append uses the owned conversation lock. No cross-instance request ordering
guarantee or conversation serialization through model calls is claimed.

## F1/F2 remediation — 2026-11-03

Separate HUMAN approval in `remediation/F1-HUMAN-APPROVAL.json` binds the exact
scheduler-only display proposal, without editing the frozen normative packet.
Original model severity/explanation validation is unchanged. The scheduler keeps
the model explanation separate from citations, reserves existing model/forecast
and notification zone prefixes, uses a footer at most300 UTF-16 units and fits
both message and notification within1000 units. Each displayed source title uses
at most80 units, with exact revision/tier and explicit ellipsis/omitted-reference
count. Truncation never splits a surrogate pair. Full identities/locator/hashes
stay in knowledge_evidence; chat retains the full citation renderer. No new public
DTO or private-detail link is added. Gate B still atomically checks/saves the
entire collector before notification. Impossibly oversized existing prefixes fail
closed rather than silently dropping Java-computed forecasts or provenance.

`GovernedQueryPort.governedPage` carries one slot per raw provider result,
independent of parsed candidates. Any adapter that filters IDs must override that
method; the compatibility default applies only to adapters returning every raw
slot. Native numeric/malformed UUIDs remain rejected and never reach PG authority,
but count toward refill/inspection diagnostics. Raw IDs are deduplicated across
rounds. Missing IDs conservatively consume one budget unit per occurrence and are
never given an invented acquisition/authoritative ID. The same four calls and64
inspection-unit cap remain; raw page length alone drives exhaustion. No new env,
schema migration, provider binding or default-flag change is introduced by F1/F2.
