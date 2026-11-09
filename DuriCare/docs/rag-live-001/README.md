# RAG-LIVE-001 — controlled reader/activation acceptance

This opt-in companion harness does not change application code, SQL, production public APIs,
deployment files or environment defaults. It loads the accepted application JAR
and actual publication worker, native adapters, retrieval service and Gate A/B.
The existing 05B launcher remains unchanged and continues forcing gates OFF.

`tools/rag_live_build.py` compiles the companion with cached dependencies and
builds new local images with `--network=none`. Exact accepted and previous JAR
hashes are required. Helpers/fake server sources are separate; the fake server
is never packaged into the runtime companion.

`tools/rag_live_rehearsal.py --build <new-build> --output <new-output>
--part matrix|activation` provisions fresh, named, labelled, network-none
PostgreSQL/Qdrant namespaces. `tools/rag_live_readiness.py` tests startup before
and after explicit disposable evidence expansion, absent/misbound query adapters
and native vector outage. Each run requires new targets/output; nothing adopts
retained 05B fixtures. All owned containers stop in `finally`; volumes remain.

The V1 parser and `rag_live.py` continue to accept DISPOSABLE only. The separately
versioned V2 operator below supports bounded REAL_TEST after exact HUMAN approval;
no execution approval is supplied by this implementation. Do not relabel a record DISPOSABLE to
access an existing target or real provider. All external credentials are synthetic
in this rehearsal, and the provider origin is loopback only.

Reader identity requires the exact synthetic engine, model/revision/dimension,
collection pair, schema and pinned creation-receipt bytes. Receipt provenance is
limited to collections created by this fixture. It does not attest the existing
legacy collection, immutable Gemini served revision, long input handling or
semantic quality. Real common legacy identity remains UNKNOWN.

Each stage ledger and shared aggregate reserve before transport I/O, force the
write to disk, retain attempts on error and reject expiry/cap/record drift.
Aggregate reservation precedes stage reservation: a denied stage attempt may
consume aggregate allowance. This conservative overcharge is never refunded.
Restarts use the same ledgers and absolute deadline; `CREATE_NEW` prevents reset.
DOC/QUERY embeddings, HTTP including countTokens/follow-ups, input texts/tokens,
native attempts, REST/API, LLM and fallback have explicit counters. LLM/fallback
caps are zero. Test harness output is diagnostic evidence, not a billing audit.

The runtime installs highest-precedence `ddl-auto=validate`, SQL-init `never`,
Qdrant initialization `false`, ingest `false` and exact flags from the record.
The baseline full application still defaults `QDRANT_INITIALIZE_SCHEMA` to true;
operator review must explicitly verify false before any approved real stage.
Missing additive evidence columns fail startup even when gates are OFF. Expansion
is an explicit fixture helper operation, never automatic startup DDL.

The synthetic fixture follows normal HTTP create/submit/assign/approve/publish.
WAITING_GATE activation uses the real reconcile/poll cadence, cancels the old run,
claims a new run and rebuilds/readbacks before accepting it. No SQL status, receipt,
decision or pointer repairs are present in the new harness. Reader queries share
one QUERY embedding across legacy/governed collections and use the original
ranking, budgets, PG validation and admission gates. Simulated approval is not
professional acceptance.

The helper contains explicit MISSING/MISMATCH query-binding startup probes. They
fail before retrieval; valid rehearsals use the original native adapter. Baseline
MQTT/IoTLab/notification/AI schedulers are structurally excluded; fake trap counters
provide additional evidence. Actual production consumers are tested separately
by the existing PostgreSQL/JUnit fixtures with fake external integration ports.

Review packet: `E:/CTU/LuanVan/verification/rag-live-001-acceptance-2026-11-06/`.
Consult its report, named matrix, source/artifact hashes, full candidate diff,
failure history and protected-workspace verification. No production rollback,
backup/restore, scientific-quality metric or real runtime acceptance is claimed.

## Continuation — V2 operator, pending HUMAN review

Current continuation evidence is separate from the immutable original packet:
`E:/CTU/LuanVan/verification/rag-live-001-continuation-2026-11-06/`.
Use its report, source-bound test results, full candidate/delta patches and exact
execution packet. Earlier counts above are historical, not final continuation counts.

`tools/rag_live_packet.py setup` creates an exact provider-zero SETUP record from
the pinned image/JAR/helper manifest. It uses fresh local names and a new schema,
role and collection pair. No pre-existing source/job UUID is required. It writes
`APPROVAL.json` as NOT_GRANTED. `Invoke-RagLive.ps1 -Command check` performs file
validation only. It never opens an execution window or grants authority.

The private HUMAN operator runs the reviewed SETUP after granting exact record
hash/commands. `-ReadPrivateReferences` securely prompts for missing local
`RAG_LIVE_DB_PASSWORD`, `RAG_LIVE_ADMIN_PASSWORD`, `RAG_LIVE_JWT_SECRET` and
`RAG_LIVE_PG_PASSWORD`; SETUP does not need GEMINI_API_KEY. Approval is checked
before prompts. Values stay in the private process and the prior environment is
restored on exit. Never send credentials into chat. Database passwords cannot
contain newlines. The optional restore helper verifies exact container ID/image/
owner before projecting requested references; it was tested with fake values only.

`rag_live_real.py` performs credential/target preflight before opening one fixed
window. It checks the local Docker endpoint, immutable images, names/IDs/labels,
queue/writer inventory and restricted runtime role. Runtime uses validate,
SQL-init never, vector initialization false and ingest false. Provisioning
credentials are not passed to the app. No old window, ledger or one-shot action
is reset/refunded. New fixture Qdrant containers explicitly disable telemetry.
Status and bounded ledger inspection need no private refs;
stop/cancel use saved exact owned IDs even after expiry or journal failure.

SETUP uses normal APIs for submit/assignment/decision/publication and prepares a
second approved revision for replacement. The runtime role is NOCREATEROLE before
app startup. Actual receipts and UUIDs are recorded. After SETUP and a new HUMAN
project/Free Tier/billing-disabled attestation, `rag_live_packet.py successors`
generates exact S1–S5 records including S5A/S5B, still NOT_GRANTED. It rejects disposable receipts;
it does not invent identities or renew stale proof. No provider discovery/probe
is implemented. Later record/window checks pin the proof bytes.

The proposed identity policy applies only to two newly created matched-test
collections and exact short synthetic inputs. Existing legacy identity stays
UNKNOWN. Metadata001/3072 does not establish an immutable served revision,
long-input behavior or semantic/scientific quality. S1 prepares evidence; reader
and activation require that evidence and the separately approved producer hashes.
Known derived cleanup jobs remain queued/unclaimed; this packet grants no deletion.

Shutdown uses immutable startup profiles: after stopping the completed S4 app,
S5A keeps API/worker/reader ON with activation OFF and zero provider caps; S5B
keeps API ON with worker/reader/activation OFF; S5 starts the pinned old image
all-OFF. Runtime configuration is immutable, so no in-place flag mutation or
business-service replacement is used. Each profile has a separate ledger and
requires the preceding completion receipt, within the same fixed window.

The companion-only ADMIN query endpoint calls the existing retrieval service and
Gate B with deterministic output. It emits full citations, stores a durable
one-shot receipt and does not call a model. Production agent/chat/scheduler paths
are covered separately by the offline regression suite. No real LLM/chat outcome
is claimed. Local HTTP timeout is 15 seconds (90 for the explicit query action),
clamped to the existing deadline; request/cost caps remain authoritative.
Ledger acquisition waits at most five seconds, then refuses before I/O. This
bound addresses a reproduced four-process lock timeout; counters and deadlines
are revalidated under the acquired OS lock and are never reset or refunded.

Offline V2 tests mount a separate test JAR, route Google-named TLS to loopback and
use fresh network-none targets. The production entry rejects OFFLINE_REHEARSAL;
there is no public flag enabling test trust. Test classes are absent from the
companion/image. Simulated reviewer approval is not professional acceptance.
