# Verification — 2026-10-05

Implementation is local; production was not redeployed. Live verification used
the real database, Gemini API and Qdrant Cloud, with the isolated collection
`duricare_knowledge_verify_20261005`. No production knowledge points were deleted.
The verification backend disabled scheduled assessments and subscribed to a
non-production MQTT topic. Raw tokens, API keys and credentials are excluded from
the artifacts below.

## 1. Two replace ingestions

Both real POST requests returned HTTP 200:

```json
{"ingestedCount": 7, "pointCount": 7}
{"ingestedCount": 7, "pointCount": 7}
```

`pointCount` comes from the Qdrant gRPC count operation, not a local list length.
Full responses: [ingest.json](verification/knowledge-2026-10-05/ingest.json).

## 2. Same-query ranking comparison

GET `/api/admin/knowledge/search?q=Ngưỡng độ ẩm đất sầu riêng giai đoạn ra hoa&stage=RA_HOA&topic=IRRIGATION`
returned HTTP 200. For `irrigation-ra-hoa`:

| Mode | Similarity | Tier | Tier weight | Final score |
|---|---:|---|---:|---:|
| SIMILARITY_ONLY | 0.7725234031677246 | UNKNOWN | 0.5 | 0.7725234031677246 |
| WEIGHTED | 0.7725234031677246 | UNKNOWN | 0.5 | 0.6907663822174072 |

`0.7 * 0.7725234031677246 + 0.3 * 0.5 = 0.6907663822174072`.
Source name/URL remain null. The full content and both rankings are in
[debug.json](verification/knowledge-2026-10-05/debug.json). All seven real entries
are UNKNOWN; this comparison does not claim a quality improvement from source
tiers that have not yet been attributed.

## 3. Ask without supplying stage

POST `/api/agent/ask`:

```json
{"question":"Khu zoneA có cần tưới không?"}
```

HTTP 200, `modelUsed=gemini/gemini-3.1-flash-lite`. The current database stage is
**PHAT_TRIEN_TRAI**, rather than assuming an earlier RA_HOA state. The trace shows
`getZoneProfile(zoneCode=zoneA)` before
`searchKnowledge(...stage=PHAT_TRIEN_TRAI, topic=IRRIGATION)`. Knowledge search
returned `irrigation-phat-trien-trai`, source UNKNOWN. The answer ends with:

```text
Căn cứ: chưa xác định nguồn (tầng UNKNOWN)
```

Full answer: [ask.json](verification/knowledge-2026-10-05/ask.json).
Actual callback names, invocation order and provider logs:
[tool-trace.log](verification/knowledge-2026-10-05/tool-trace.log).

Limitation visible in the saved answer: Gemini still mentioned the application's
configured 80% maximum even though this retrieved stage's content does not state
a numeric moisture threshold. The name-only citation check is not numerical
entailment validation. Do not present this response as proof that all numerical
claims are supported by the cited knowledge. The requested best-effort warning
does not block such an answer when a knowledge hit exists.

## 4. Missing-stage coverage and native null-stage filter

Since the resource covers all seven GrowthStage values, missing coverage was
tested by temporarily removing only `irrigation-phat-trien-trai` from the isolated
collection. Both debug rankings returned empty arrays. The same real zoneA
question returned HTTP 200 with:

```text
Hiện chưa có căn cứ trong cơ sở tri thức phù hợp để đánh giá câu hỏi này. Tôi chưa
thể đưa ra ngưỡng hoặc khuyến nghị canh tác. Cần bổ sung tài liệu phù hợp với giai
đoạn và chủ đề trước khi đánh giá.
```

The trace records zero knowledge hits and `reason=no_knowledge_hits`. The original
point was restored in a finally block and an independent exact REST count was
7. Full responses: [nohit.json](verification/knowledge-2026-10-05/nohit.json).

An additional native-filter check temporarily inserted a clearly marked technical
fixture with `stage=null`, reusing a vector only to test filtering. The RA_HOA
query returned exactly `irrigation-ra-hoa` and that null-stage fixture, excluding
all other stages. It was deleted before asking the LLM and exact count returned
to 7. Full output: [filter.json](verification/knowledge-2026-10-05/filter.json).
This fixture is not real agronomic knowledge and is not loaded by the application.

## 5. Tests/build

`mvnw.cmd -q verify` succeeded with the real-service configuration for the existing
contextLoads smoke test. Windows execution also set
`-Djdk.net.unixdomain.tmpdir=.../target` to avoid a JDK 17 Unix-socket temporary-path
failure. Results: **121 tests, 0 failures, 0 errors, 2 skipped**. The skipped tests
are pre-existing opt-in live diagnostics (`DURICARE_LIVE_DIAGNOSTIC` and
`DURICARE_LIVE_DB_TEST`), not the ranking/loader/filter tests.

[tests.json](verification/knowledge-2026-10-05/tests.json). Tests cover A-vs-D
ranking reversal, configured coefficients/weights/return count, schema validation,
native filter structure, unsourced payload handling, profile threshold reuse,
farm refusal, ADMIN access to the debug endpoint, citation tracing, forced
fallback citation propagation and deterministic empty-retrieval handling.

## 6. DeepSeek live verification — passed

The first forced Gemini-429 attempt returned HTTP 402 because the account had no
balance. After its balance became available, the same question was run again on
the final verification build. It returned **HTTP 200** with
`modelUsed=deepseek/deepseek-flash` and ended with:

```text
Căn cứ: chưa xác định nguồn (tầng UNKNOWN)
```

The real trace shows:

```text
19:52:29 Agent Gemini chat HTTP 429; retrying same request once via DeepSeek
19:52:32 AI tool invoked: getZoneProfile(zoneCode=zoneA)
19:52:42 AI tool invoked: searchKnowledge(...stage=PHAT_TRIEN_TRAI, topic=IRRIGATION)
19:52:44 searchKnowledge returned 1 results ids=[irrigation-phat-trien-trai] sources=[UNKNOWN]
19:52:48 Agent response completed modelUsed=deepseek/deepseek-flash
```

Full response: [fallback-ask.json](verification/knowledge-2026-10-05/fallback-ask.json).
Actual provider/tool trace:
[fallback-tool-trace.log](verification/knowledge-2026-10-05/fallback-tool-trace.log).
The answer explicitly distinguishes the HARD alert's configured 80% threshold
from the retrieved stage guidance, which contains no numeric soil-moisture range.
The verification instance used `AGENT_FORCE_GEMINI_429=true`; real Gemini quota
was not exhausted. `spring.ai.deepseek.chat.options.thinking.type=disabled`
remains enforced and reasoning effort is unset. All six required verification
items now have evidence. The isolated collection was restored to seven points;
the two temporary verification backend processes were subsequently stopped.
