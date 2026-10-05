# Knowledge retrieval and source provenance

The loaded resource is `knowledge/knowledge-base.json`. The old
`soil-moisture-thresholds.json` is a backup and is never loaded. Each entry has a
unique stable slug, topic, nullable growth stage, content, and nullable source.
Missing sources remain `UNKNOWN`: the migrated seven entries do not acquire
invented authors, institutions, URLs, years, or A–E ratings. An UNKNOWN citation
is displayed as `Căn cứ: chưa xác định nguồn (tầng UNKNOWN)`; this is an explicit
absence of attribution, not the name of an authoritative source.

Duplicate slugs, invalid stages/topics/tiers, or an attributed source without a
name/tier A–E fail ingestion before any collection mutation. Each load emits one
warning listing all unsourced IDs. Additional verified source entries may be added
later without requiring one entry per stage.

## Ingestion

ADMIN only:

```bash
curl -X POST "$BASE/api/agent/knowledge/ingest" \
  -H "Authorization: Bearer $ACCESS_TOKEN"

# Deliberately deletes all existing points in the configured collection first.
curl -X POST "$BASE/api/agent/knowledge/ingest?mode=replace" \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

Default mode is `upsert`. Point ID is Java
`UUID.nameUUIDFromBytes(entry.id().getBytes(UTF_8))`. The response contains
`ingestedCount` and the Qdrant `pointCount`. Stable IDs prevent repeated entries;
upsert does not remove entries deleted from the file. Use replace for removal or
the one-time migration of legacy IDs. Replace is destructive and not atomic with
embedding: if embedding fails after clearing, re-run ingestion to repopulate it.
Take a snapshot before replacing production knowledge. The in-process ingestion
lock does not coordinate multiple backend replicas.

Only metadata `id`, `topic`, `stage`, `tier`, `sourceName`, `sourceUrl`, `year` is
written; no numeric tier weight is stored. Stage/topic keyword indexes are created
idempotently for Qdrant Cloud strict-mode filtering. Schema initialization remains
the existing Spring AI Qdrant configuration. Embeddings still use Gemini.

## Version-specific API decisions

Verified against the project's Spring AI **2.0.1** and its Qdrant Java client
**1.18.0** artifacts, not an assumed API from another release:

- `QdrantVectorStore.toDocument` exposes native Qdrant similarity as
  `Document.score`; it separately stores distance as `1 - score`. The existing
  Spring AI collection uses cosine distance. Similarity is clamped to `[0,1]`;
  it is not a probability of correctness.
- Spring AI's filter enum contains ISNULL, but its Qdrant filter converter does
  not support it. The candidate adapter uses native `ConditionFactory.isNull`
  and `matchKeyword`, in a nested OR, before top-K retrieval. A supplied stage
  matches exactly that stage or an explicit JSON-null stage. A supplied topic is
  an AND condition. Omitted stage/topic adds no corresponding restriction.
- `Document.metadata` rejects null values. The existing VectorStore embeds and
  upserts documents with non-null metadata; native `setPayloadAsync` then writes
  the complete metadata, including actual JSON nulls. This also clears old source
  fields when an edited entry becomes unsourced. Candidate conversion excludes
  nulls from Spring AI Documents while `KnowledgeHit` exposes nullable sources.

## Ranking and experiment

```yaml
knowledge:
  min-final-score: 0 # disabled until calibrated
  rank:
    mode: WEIGHTED # or SIMILARITY_ONLY
    candidates: 8
    return: 3
    similarity-weight: 0.7
    tier-weight: 0.3
    tier-weights: {A: 1.0, B: 0.9, C: 0.85, D: 0.5, E: 0.6, UNKNOWN: 0.5}
```

WEIGHTED uses `finalScore = similarityWeight * similarity + tierWeight *
tierWeightForSource`. SIMILARITY_ONLY uses `finalScore = similarity`. The optional
minimum applies to that mode's final score. Ties break by stable slug. Ranking is
over the similarity-selected candidate pool, not an exhaustive collection scan.
Configuration validates finite values in `[0,1]`, coefficients summing to one,
all tier weights, and `1 <= return <= candidates`.

```bash
curl "$BASE/api/admin/knowledge/search?q=soil%20moisture&stage=RA_HOA&topic=IRRIGATION" \
  -H "Authorization: Bearer $ACCESS_TOKEN"
```

This ADMIN endpoint embeds/searches **once**, then returns `similarityOnly` and
`weighted` rankings of the identical candidates, including content, source,
similarity, tier weight, and final score. Invalid enum filters return 400. To run
the 0.6/0.4 experiment, set `KNOWLEDGE_SIMILARITY_WEIGHT=0.6` and
`KNOWLEDGE_TIER_WEIGHT=0.4`, then recreate/restart the backend. No re-ingestion is
needed. With the current seven UNKNOWN entries, tier weights are equal, so source
weighting alone cannot improve relative order. An A-vs-D demonstration in unit
tests uses explicitly synthetic fixtures, not fabricated real-world citations.

## Shared tools and guardrails

Both providers and entry points share six callbacks: getSensorData, getWeather,
getCareHistory, getAlerts, getZoneProfile, searchKnowledge. The new profile tool
uses the same ThresholdPolicy and lowest-ID representative tree as overview.
Like the other zone tools, it uses trusted ToolContext identity propagated by
AuthorizedToolCallback and fails closed with the same safe refusal. Knowledge
search itself is not farm-specific.

Interactive questions with an unknown stage call getZoneProfile first. Knowledge
search accepts a verified stage/topic and returns structured KnowledgeHits. The
scheduler calls KnowledgeSearchService with the database stage and includes hits
and their sources in preloaded evidence. Both use the same system prompt. It
requires returned-source citations, higher-tier preference on numerical conflicts,
and an explicit admission when guidance is unavailable. Profile target ranges are
application configuration; they are not a substitute for a sourced agronomic
threshold when retrieved content has no numeric threshold.

A per-request, thread-safe CitationEvidence travels through ToolContext, recording
sources actually returned. An undeclared citation logs
`reason=citation_not_in_tool_output` and does **not** block the response. This is
a best-effort name check, not proof that every numerical claim is entailed by a
source. Live testing showed that prompts alone could still generate advice after
empty retrieval. Therefore an additional deterministic empty-retrieval guard
returns `chưa có căn cứ trong cơ sở tri thức` without agronomic numbers or advice.
For an unattended assessment with no eligible knowledge hits, it returns
`needsAlert=false`. Raw-reading questions which do not search knowledge are not
affected. Existing HARD alert evaluation remains independent.

DeepSeek fallback remains chat-only and Gemini-429-only. Both clients share these
tools/prompts. `spring.ai.deepseek.chat.options.thinking.type=disabled` remains
enforced, with reasoning effort unset. Tests cover citation propagation through
the forced fallback; live verification also requires a funded DeepSeek account.

Live evidence for this change is recorded separately in
`knowledge-verification-2026-10-05.md` and adjacent JSON/log files.
