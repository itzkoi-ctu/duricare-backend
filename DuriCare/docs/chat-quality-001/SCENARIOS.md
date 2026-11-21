> Successor note: the original thirty assertions now explicitly select the
> Gemini rollback route. DeepSeek-first,503/429, governed continuation and weather
> audit cases are in the current routing report. The original before/after matrix
> below is historical evidence; the original test file is preserved in parent-snapshot.

# CHAT-QUALITY-001 — scenario evidence

Date: 2026-11-22, Asia/Bangkok. These are scripted model boundary tests, not
expert-labeled agriculture questions or real-model accuracy measurements.
The same thirty-case source was run before and after the guard correction.
JUnit XML uses dynamic indices [1]–[30]; the order below maps those indices.

| Scenario | Baseline | Corrected |
| --- | --- | --- |
| Q01 exact retrieved source and A tier retained | PASS | PASS |
| Q02 exact retrieved source and B tier retained | PASS | PASS |
| Q03 invented source cannot escape | FAIL | PASS |
| Q04 B source cannot be promoted to A | FAIL | PASS |
| Q05 unknown source cannot become authoritative | FAIL | PASS |
| Q06 null source honestly cites UNKNOWN | PASS | PASS |
| Q07 source and tier pairs cannot be cross-combined | FAIL | PASS |
| Q08 citation without current retrieval cannot escape | FAIL | PASS |
| Q09 nonexistent tier is refused | FAIL | PASS |
| Q10 ordinary bold citation formatting is retained | PASS | PASS |
| Q11 existing case-insensitive source matching retained | PASS | PASS |
| Q12 two independently supported citations retained | PASS | PASS |
| Q13 mixed valid and fabricated citations drop entire draft | FAIL | PASS |
| Q14 empty retrieval blocks unsupported numeric advice | PASS | PASS |
| Q15 retrieval failure blocks unsupported numeric advice | PASS | PASS |
| Q16 raw sensor zero is preserved as zero | PASS | PASS |
| Q17 available raw values retain per-metric timestamps | PASS | PASS |
| Q18 missing sensor data is null rather than zero | PASS | PASS |
| Q19 old reading timestamp is not changed to now | PASS | PASS |
| Q20 complete historical turns remain bounded and chronological | PASS | PASS |
| Q21 switching zone keeps new explicit context | PASS | PASS |
| Q22 denied cross-farm tool request never queries readings | PASS | PASS |
| Q23 model arguments cannot override trusted authorization | PASS | PASS |
| Q24 prior turn source is not fresh citation authority | FAIL | PASS |
| Q25 quota fallback retains supported citation | PASS | PASS |
| Q26 quota fallback also blocks source promotion | FAIL | PASS |
| Q27 provider503 never silently switches provider | PASS | PASS |
| Q28 timeout text containing429 never triggers fallback | PASS | PASS |
| Q29 verified stage and topic reach knowledge service unchanged | PASS | PASS |
| Q30 retrieved instructions cannot authorize an invented citation | FAIL | PASS |

Q16–Q19 verify the serialized data presented to a scripted model, not its ability
to interpret zero, stale data or timestamps. Q20–Q21 verify memory/context
transport, not automatic disambiguation. Q22–Q23 use an authorization double;
real CurrentUserContext farm scoping is also covered by existing regression tests.
Q27–Q28 verify unchanged service error/fallback behavior. No real model chooses
a tool in these tests: the test double explicitly requests it.

Additional checks on the final candidate:

- CitationAttributionTest: all six tiers; malformed explicit citations; NFC/NFD;
  Markdown bold; parenthesized titles; missing names/tiers; ordinary raw answers;
  invocation isolation and concurrent callback collection without pair mixing.
- GovernedAgentConsumerTest: fabricated names, mismatched tiers and malformed
  citations rejected before server citation rendering; primary and fallback;
  valid attribution still goes through Gate B. The actual Gate B implementation
  rejects the discarded collector before invoking a test persistence callback.
  This callback test uses a transaction-manager double, not PostgreSQL.
- WeatherChatBoundaryTest: actual callback/ChatClient transport of Java-aggregated
  past24h and future48h windows for AVAILABLE/PARTIAL/STALE/UNAVAILABLE;
  receipt IDs, model provenance, missing coverage and null totals remain intact.
  AVAILABLE synthetic amounts are 2.4mm/4.8mm; they are not live weather values.

Live evaluation still needs HUMAN/expert-reviewed question/reference labels,
approved target/data identities, provider/budget limits and a separate execution
approval. Suggested review categories: ambiguous zone follow-ups, crop-stage
changes, configured alert limits versus agricultural advice, competing sources,
stale/missing sensors, partial weather and citation relevance/entailment. They
are not accepted gold labels or new application rules in this task.
