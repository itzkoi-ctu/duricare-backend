# Thesis feature proposal — chat entry to care planning

Feature CHAT-CARE-ORCHESTRATION-001; evidence date 12/12/2026 UTC+7. Requirement: reduce navigation between conversational consultation and care planning while preserving explicit user decisions and existing agronomic validation.

Planned: shared inline care workflow in chat. Implemented: backend read-only preparation tool, additive action DTOs, typed entry marker, strict bounded decoding, curated invocation persistence and authorized history projection. Tested: 559 deduplicated affected local cases (59 new unit and 4 new HTTP/PostgreSQL cases), architecture self-test/guard. Verified scope: synthetic local backend behavior only. Unresolved: frontend, complete new chat-to-care UI chain and live provider acceptance; no semantic accuracy or field efficacy claim.

Architecture: existing feature-first layered modular monolith, thin authorized tool, immutable DTO and projection service, one tool registry. No schema/request/dependency/provider/transport change. Existing care services remain the only business mutation owners. The model prepares a form; it cannot directly create/approve/activate a schedule or actuate irrigation.

Initial source: main 3f4d290e8bc647fcfbddef86cb39e2a7dbeb327a (PR83). Candidate branch codex/chat-care-orchestration-001 is uncommitted and not deployed. Human-approved C0-v1 72d4a35f6d092e4fbfcf367f76d96b346d6367dd6ea5d8580252ba7fa7ec5efa; immutable shared docs revision 8a3115ee23976b13f48b54662ed18940917a8d4f. No new PR/commit references are invented.

Evidence IDs: EVD-CHAT-CARE-001-UNIT-20261212, EVD-CHAT-CARE-001-HTTP-PG-20261212, EVD-CHAT-CARE-001-REGRESSION-20261212, EVD-CHAT-CARE-001-ARCH-20261212. Test methods/counts and protocol limitations are in TEST-RESULTS.json, ACCEPTANCE-RESULTS.json and IMPLEMENTATION.md. Final academic conclusions and publishing this record require human review; shared dirty thesis files were not modified.
