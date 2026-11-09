# RAG-EVAL-001 offline evaluation harness

Backend base `bacbff3d09136f4a0ee600a8ac23d0989ff9601b`; implementation task
`be/RAG-EVAL-001-offline-evaluation`. Source is main, not the unmerged05C helper.
All executable Java support lives on the **test classpath**, outside the shipped
backend. No public endpoint, application dependency/configuration, migration,
MQTT/IoT/notification flow, production ranking or startup flag changes.

Run from DuriCare using existing cached Maven/JDK17+ and Byte Buddy1.18.10:

```powershell
python -X utf8 tools/rag_eval/run.py --packet docs/rag-eval-001/fixtures/synthetic-v1 --output E:/CTU/LuanVan/verification/rag-eval-001-2026-11-09/operator-offline-run
```

Output must be new. The command compiles/runs one test entry without Spring
application startup or datasource. It uses Maven `-o`, a minimal child environment
and a cached startup mock agent; it loads no `.env`, provider key or receipt from
retained runtime. A missing local dependency fails rather than downloading.
`execution.json` binds source before/after; `results/results.json` and `.csv`
contain frozen input hashes, exact pool/ranked IDs, raw and weighted scores,
provenance, diagnostics, no-answer and citation checks. Failure logs are retained.

Generate a new synthetic packet without overwriting any freeze:

```powershell
python -X utf8 tools/rag_eval/generate_fixture.py --output E:/CTU/LuanVan/verification/rag-eval-001-2026-11-09/new-synthetic-packet
```

The checked-in packet has30 artificial chunks,12 artificial questions,3 disjoint
source/revision/family partitions. Vectors are actual deterministic3D arrays,
with hashes; no hash is used to reconstruct a missing vector. They are **not**
cached Gemini vectors. Content is TEST-marked, CC0 synthetic, with disclosure.
Model fingerprint is TEST-synthetic/TEST-fixed-1/COSINE/3. Existing legacy identity
and Gemini served immutable revision remain unknown; no3072D model claim follows.

`EvaluationPacket` validates exact versioned fields, duplicates, bounds, UUIDs,
content/vector/model hashes, source/revision groups and freeze bytes. It rejects
unsupported farm/zone corpus scopes and rejects curated/provider corpora or
self-asserted approved gold in this package. Professional evaluation requires a
separately reviewed corpus/protocol; see PROTOCOL-PROPOSAL.md and gold-review.schema.json.

Both SIMILARITY_ONLY and WEIGHTED call the existing production
`GovernedRetrievalService.rank` on the same production-selected pool. C8/R3,
weights.7/.3, tier weights, threshold0,4 rounds/64 inspected points stay fixed.
Cosine search is an in-memory frozen-vector port, not a second ranking algorithm.
Each split searches only its own source partition; no hidden held-out tuning.
Runtime readiness, pooling/refill/dedup/diagnostics and Gates A/B execute original
services. Authoritative row eligibility/citation text and transaction boundaries
are **synthetic doubles**; real PostgreSQL validity, citation generation, races and
atomic persistence are covered separately by existing disposable integration tests.
The no-op transaction manager does not prove rollback/atomicity.

Recall@K/MRR/nDCG are implemented in EvaluationMetrics and checked using hand
calculations. Duplicate IDs are removed before K; ties use production ID order;
binary relevant means grade>0; nDCG uses gain2^grade−1 and log2(rank+1).
Missing retrieved judgments are nonrelevant only under a complete closed-qrels
protocol. No relevant gold yields undefined/null, not perfect1. UNLABELED yields
null, never zero. Formula unit tests are not corpus scores. Current results have
**quality metrics NOT RUN, entailment NOT ASSESSED, quality acceptance NOT_GRANTED**.
No macro-average, confidence interval, Recall/MRR/nDCG quality result or farming
effectiveness claim is made. p50/p95/throughput are NOT MEASURED; Maven duration
is not request latency.

Functional fixtures cover lifecycle exclusion, raw malformed refill, bounded
budget exhaustion, outages, null/topic/stage filters, deterministic ties,
cross-request isolation and Gate B revalidation. Farm/zone authorization remains
in existing consumer/tool services and tests; global KB ranking cannot authenticate
a farm merely from a manifest field. No simulation mode is added to the product.

Full task report, exact diff, fresh named results, failure history and protected
workspace proofs are at
`E:/CTU/LuanVan/verification/rag-eval-001-2026-11-09/`.
Prior05C39 local technical assertions are historical evidence, not rerun here or
expert labels. This task does not open any old execution window or read retained
databases/vectors. No real provider/LLM/OCR/embedding/Telegram call or deployment.
No production env additions. Git publication, protocol/gold/academic acceptance
remain HUMAN decisions; nothing staged/committed/pushed by this task.
