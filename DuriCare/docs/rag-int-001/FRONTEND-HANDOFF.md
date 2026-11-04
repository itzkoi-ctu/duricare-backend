# RAG-INT-001 frontend handoff

Backend candidate against the approved RAG-PUB-001 packet; no frontend change or
new public endpoint is proposed. AgentAskResponse, MessageResponse, toolsUsed
invocation shape and authorization remain unchanged. Do not assume this candidate
has been committed, integrated or deployed.

`KnowledgeHit.provenance` is optional and omitted for legacy hits. Governed hits
have ID `G:<sourceUUID>:<chunkUUID>` and the frozen eleven-key provenance object:
kind, publicationId, indexRunId, sourceId, revisionId, revisionNumber, chunkId,
locator, manifestHash, contentHash, tierPolicyVersion. No private review/audit
fields, raw vector payload, source credentials or sensor acquisition evidence are
added. `knowledge_evidence` is internal JSONB and absent from existing REST.

Server constructs citations from the admitted PG projection, including reviewed
tier/revision/locator and authoritative IDs. URL is only a stored HTTP(S) value;
absent URL/year is not invented. Render answer/citations as untrusted text using
existing escaping. The model cannot override server attribution. A UI wanting
structured public citation endpoints/DTO changes needs separate contract review.

Gate B rejection returns exactly:
`Nguồn tri thức đã thay đổi hoặc chưa thể xác minh. Vui lòng hỏi lại.`
No automatic model retry occurs. Scheduler skips the rejected alert and its
notification. Do not reinterpret this refusal as an empty global collection.

No UI implementation, FE-003 change, real-provider verification or end-to-end
acceptance occurred in this task. Antigravity/HUMAN must explicitly load the same
approved packet and task-baseline record before dependent work.

2026-11-03: HUMAN separately approved the bounded scheduler display in
`remediation/F1-HUMAN-APPROVAL.json`. Reader-enabled alert.message/notification
shows an explicitly abbreviated title/revision/tier footer within the existing
bound; complete reference identities remain private server-side evidence. Chat
keeps full citations. Existing public REST shapes and flag-OFF rendering remain
unchanged. Do not interpret the shortened footer as all admitted references or
invent a link to a private source detail.
