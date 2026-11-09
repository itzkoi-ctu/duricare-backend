# RAG-EVAL-001 protocol1 — PROPOSED / NOT_GRANTED

Date2026-11-09 Asia/Bangkok. This task approves implementing/running technical
offline fixtures; HUMAN/EXPERT alone approve corpus labels and academic conclusions.
Normative nine-file contract aggregate
`d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`
is unchanged. JWT401/domain403, F1 short scheduler display/full evidence, IoT
shared semantics, Hard Alerts and farm authorization remain unchanged.

The implemented version1 packet intentionally runs only SYNTHETIC_FUNCTIONAL.
Its artificial tiers/states are branch coverage controls, not reviewed research.
The validator refuses curated/provider vectors or approved gold. Reusing this
runner for quality evaluation needs a separately reviewed successor accepting the
actual corpus/gold/protocol authority and vector provenance; no flag silently
turns synthetic labels into gold. Metrics formula APIs already accept supplied
graded qrels, with hand-verified tests. No quality run is pending approval today.

| Gate | Concrete review proposal | Current state |
| --- | --- | --- |
| Corpus | HUMAN selects source texts with stable source/revision/chunk/locator/content hash, license/use permission, disclosure/privacy review, synthetic/curated class, topic/stage/tier and independently verified model/vector provenance. Exact text and vector bytes must exist. | No curated corpus supplied; technical fixture frozen |
| Questions | Freeze exact question, ID, family, intended farm/zone/user scope, source/revision groups, answerability and conflict category before scoring. Avoid paraphrase leakage across partitions. |12 synthetic UNLABELED questions |
| Split | Group all versions of one source, shared revision and question family into one TRAINING/CALIBRATION/HELD_OUT connected component. Authoritative dedup across documents before freeze. Search partition-specific corpus; no held-out tuning. |3 synthetic components; no learning/tuning |
| Gold | At least two independent HUMAN/EXPERT relevance reviews0..3; separate faithfulness, applicability and entailment judgments with exact evidence span/locator and reviewer/protocol revision. Disagreements retained, adjudicator independent, no AI-generated approval. |UNLABELED; review schema is a proposal |
| Protocol | HUMAN freezes corpus/question/split/vector/config/review SHA256, evaluation K1..3, closed-qrels completeness, adjudication policy and aggregate inclusion/exclusion rules before held-out. |PROPOSED; approvalReference null |
| Threshold | Select any acceptance thresholds from calibration only, freeze before held-out. No numeric quality threshold is invented here. Retain all negative/no-answer/conflict cases and undefined-denominator counts. |NOT_GRANTED |
| Retrieval comparison | Existing SIMILARITY_ONLY versus WEIGHTED on one frozen vector/query, shared pool, same filter/C8/R3/4-call/64-point budget, unchanged.7/.3 and existing tier weights. |Implemented for synthetic fixtures |
| Quality | Recall@K, reciprocal rank and nDCG per question only with complete valid relevance labels; macro means over a predeclared labeled/answerable set, separate exclusion counts; MRR is mean of reciprocal ranks. No-answer and leakage counts separate. |Formula tests only; corpus scores NOT RUN |
| Entailment | HUMAN labels each claim against exact cited text/version and applicability; unresolved conflict stays unresolved. Citation/hash identity is technical provenance, not entailment. |NOT ASSESSED |
| Timing | Separate optional approved benchmark: boundary, hardware/OS/JDK/config, warmup, sample count/concurrency/repeats and raw measured samples before percentiles. Offline algorithm time differs from provider/end-user latency. |NOT MEASURED; no benchmark run |
| Provider/extraction | If actual frozen vectors are needed, prepare a fresh bounded target/input/hash/call/cost record and obtain separate permission. Old05C grant is closed and cannot authorize extraction/re-embedding. |NOT RUN; no provider record executed |

Gold review shape is proposed in gold-review.schema.json; this task supplies no
reviewer names, signatures, labels, approved thresholds or scientific findings.
The checked-in gold.json deliberately remains UNLABELED/reviews[]/approval null.
Synthetic fixture return ordering can be asserted without calling it relevance.

Error analysis must show per-question raw IDs/scores, exact provenance matches,
no-answer count, rejected state/malformed/outage reasons and any admitted stale/
revoked candidates. Do not average these with expert semantic labels or pooled
rerun counts. When labels are absent, report UNLABELED/NOT ASSESSED and retain the
technical result; do not infer failure or success of agricultural usefulness.

Current implementation does not implement source priority, a new ranker, hidden
filters, model changes, production evaluation jobs or LLM self-judging. A new
dataset revision requires a new packet directory and freeze; code refuses changed
bytes during execution or existing result directories. A source change requires
new source binding and tests; previous reports are never resealed in place.
