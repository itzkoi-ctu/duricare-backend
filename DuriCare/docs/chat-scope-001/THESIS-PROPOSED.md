# Proposed shared thesis delta — CHAT-SCOPE-001

Date: 5 December 2026 (Asia/Bangkok). This is a review proposal in the backend task branch, not an edit or publication of the shared docs checkout.

## Feature log: F-CHAT-SCOPE-001

Requirement: prevent DuriCare from answering unrelated general knowledge before adding a scope disclaimer, as demonstrated by a human-provided celebrity-biography screenshot. Initial source at main cb2b9838e6d5c0d82a3276c42847923c01b13d0c only discouraged unrelated tool use; citation and publication guards did not classify the question's domain. The human approved a backend scope check before implementation.

Design/implementation: ask-only, tool-free classification with a closed label set; backend-written Vietnamese/English refusal, clarification, mixed-request and greeting responses. Only IN_SCOPE reaches answer generation. Names are not a blacklist. Original user/assistant turns support follow-up reference resolution, without forwarding the viewing-context inventory to classification. Existing provider routing, authorization and current-source admission remain; classification and quota fallback consume the same eight-dispatch budget. Relevant requests normally add one model call and have less budget left for tool continuations. Scheduler does not classify.

Modules: AgentChatService, AgentSystemPrompt, ChatQuestionScope, ChatScopeIsolationAdvisor. API/DTO/schema/env/dependencies/MQTT/ingestion unchanged. Internal finite-label parsing and callback suppression do not establish semantic classifier correctness.

Testing: final case names, totals, selected suites and dated results are in the paired REPORT.md and EVD-CHAT-SCOPE-001-20261205 packet. Scripted model and actual SDK serialization tests are offline enforcement evidence, not measured real DeepSeek classification accuracy or agronomic accuracy. Old routing/grounding fixtures explicitly stub the new classifier; the new scope integration and Spring-constructor tests exercise the real gate. Earlier failed assertions and final corrections remain in evidence.

State: Implemented; selected offline tests recorded separately. Live provider/API/history, classification false accepts/rejects, cost and latency remain Unresolved. No commit/PR/merge/deploy reference exists for this candidate. A human merge/deploy and a separately authorized live protocol are required before a scoped runtime acceptance conclusion.

## Evidence catalogue: EVD-CHAT-SCOPE-001-20261205

Packet under chat-scope-001-20261205: BASELINE.json pins approved docs revision 8a3115ee23976b13f48b54662ed18940917a8d4f, main base and protected bytes; named tests in related-final.json; SDK wire checks in ChatScopeWireTest; candidate.patch, CHANGED-FILES.json, source snapshots, VERIFICATION.json and FINAL-SEAL.json bind the exact candidate and preservation checks. A proposed LIVE-CASES.json fixture identifies expected policy cases but is NOT RUN against a real model.

Do not add overlapping focused/regression runs as independent samples. Do not report the real screenshot's failure as a fresh automated production reproduction or claim that a prompt/finite parser proves perfect scope detection.
