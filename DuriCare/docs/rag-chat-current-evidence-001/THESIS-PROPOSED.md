# Thesis delta — RAG-CHAT-CURRENT-EVIDENCE-001

Date 2026-12-04. Stable IDs: EVD-RAG-CHAT-REFUSAL-20261204 and EVD-RAG-CHAT-CURRENT-EVIDENCE-001. Branch `codex/rag-chat-current-evidence-001`, base `c3244728bb18d7d9a3ade0cf28986bf6cfcd96db`. Candidate commit/PR unavailable. Approved shared input `8a3115ee23976b13f48b54662ed18940917a8d4f`; shared checkout is not edited by this task.

## Proposed FEATURE_LOG entry

Motivation: two real fertilizer questions received a generic source-verification refusal. Source inspection and safe runtime metadata identified explicit unverified attribution without current tool retrieval. A preceding request returned 3 hits, not proof that the later question used any particular publication. Copying from history is plausible but not established without raw answer inspection.

Design: retain fresh per-request evidence and fail-closed gates. Permit one bounded model recovery only for an explicit citation without lookup. Preserve identity, original question/history/context, registered tool flow and shared eight-dispatch budget across provider fallback. Do not forward the rejected draft. Require retrieval after recovery; retain empty-result, name/tier and governed publication-admission checks. No API/schema/env/FE/role/MQTT change; scheduler remains separate.

Changed modules: CitationEvidence, AgentChatService, one new integration test class. Challenge: avoiding both an accidental budget reset and an escape where the recovery simply removes the citation without looking up evidence.

State: Implemented in candidate; Tested with 194 selected offline cases including 18 new recovery cases, 0 FAIL/ERROR/SKIP. Earlier 17-case run is not added to this total. Actual ChatClient/advisor/tool machinery uses programmed models, not DeepSeek service or expert semantic labels. JAR packaging and final diff/preservation checks are separate technical evidence. Verified pre-fix: runtime reason and omitted lookup at screenshot times. Unresolved: real-provider compliance after deployment, live persistence/toolsUsed retest, relevance/claim support and representative agronomic quality.

Limitation: trigger detects explicit citation omissions, not all possible uncited care claims. The model can still omit retrieval a second time; refusal remains expected. Additional work stays inside existing round bounds but cost/latency is not measured. HUMAN approves academic interpretation; no accuracy or effectiveness score is inferred.

## Proposed evidence catalogue entry

EVD-RAG-CHAT-CURRENT-EVIDENCE-001 links sanitized LOG-READBACK records, FIX-BASELINE.json, candidate.patch, source hashes, related-final.json with every named case, PACKAGE-RESULT.json, VERIFICATION.json and FINAL-SEAL.json. Keep pre-fix runtime observations distinct from post-fix offline fixtures. Record helper preparation failures separately. Copy only reviewed sanitized summaries into shared docs in a later approved follow-up, preserving prior dirty documentation work.
