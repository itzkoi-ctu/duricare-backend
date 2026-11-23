# Source trace and gaps

Backend baseline a2d43f2c31a767f9be8bb11f9023a401fa0da71f. Paths below are relative to DuriCare/src/main/java/ctu/project/DuriCare. Frontend baseline 2499b250151b14203d3a686baa66527b3ddf146e. Immutable source hashes are in BASELINE-INPUTS.json and FE-INPUTS.json outside the normative packet.

| Step and actual symbol | Already present | Missing or proposed change |
| --- | --- | --- |
| knowledge/governance/GovernanceDtos.Metadata | authors, publisher, sourceType, year, edition, URL, evidenceReference, provenanceNotes | Original-origin class and separate public name permission |
| knowledge/governance/SourceType | Official/research/manual/interview/document categories | Category cannot determine original author |
| knowledge/governance/KnowledgeSourceRevision.metadata | Revision-scoped JSONB metadata | Origin companion bound to revision and save sequence |
| knowledge/governance/KnowledgeDraftService.create/save/newRevision | Account refresh, enabled role/profile checks, source ownership, DRAFT/version locks, metadata copy into next revision | Persist/copy/validate sibling origin atomically |
| knowledge/governance/GovernanceValidation.submission | Requires authors or publisher, source evidence and valid chunks | Accept known class with unknown author through explicit origin rule |
| knowledge/importing/ImportDtos.ConfirmRequest and ImportService.confirm | Normal metadata/chunks, review confirmation, request receipt, creates normal draft | origin input, idempotency digest inclusion, no parser/role inference |
| knowledge/importing/ImportProvenance | File/extraction identity, spans and edited locator lineage | File authorship metadata is not authorship evidence |
| knowledge/governance/KnowledgeReviewService.decide | Assigned expert, account checks, owner conflict exclusion, source/faithfulness/applicability checks, immutable decision | checkedOrigin and reviewed hash companion, original-author exclusion when known |
| knowledge/governance/PublicationService.publish | ADMIN, disclosureConfirmed, approved latest revision/version, valid independent decision, immutable canonical manifest | Public origin snapshot companion in the same transaction |
| knowledge/governance/PublicationWorkerVerification.PAYLOAD_KEYS and payload | Exact vector allowlist, manifest/content/chunk hashes and receipt readback | No change required to carry UI origin |
| knowledge/governance/GovernedKnowledgeRepository.validate/hit | Authoritative PG manifest text, ACTIVE accepted run/head/receipt, payload equivalence | Join origin by exact publication and validate public snapshot hash |
| agent/knowledge/GovernedEvidence.accept/bundle | Bounded 64 references, trusted context, v1 references with source/revision/publication/run/chunk/locator/hashes | Version-2 public origin/title snapshot alongside references |
| knowledge/governance/GovernedGateService.acceptSelected/admit/admitAnswer | Gate A/B, share locks on source/head, revalidate before atomic persistence, server-rendered citation footer | Bind origin at A and recheck at B; build public DTO from B-admitted snapshot |
| agent/knowledge/CitationEvidence.hasUnsupportedCitations | Explicit source/tier lexical checking | No author/class/claim entailment verification. No new verified UI data from model prose |
| agent/conversation/AgentConversationService.askGoverned/messages | USER+ASSISTANT persistence, private knowledgeEvidence, personal conversation ownership, read DTO | Add messageId and citations from stored evidence to both fresh and history DTO |
| agent/dto/AgentAskResponse and agent/conversation/MessageResponse | Answer/content, modelUsed, toolsUsed, history timestamps | No structured knowledge citation field today |
| agent/knowledge/KnowledgeProvenance | Frozen source/revision/publication/run/chunk/locator/hash identity | No author or original class |
| FE src/components/ChatPanel.tsx | extractCitations(message.content), CitationChips, CitationDetailModal | Structured verified binding instead of parsed text |
| FE src/utils/citationParser.ts | Parses textual server-shaped footer, UUID syntax and URL sanitization | Parsing cannot authenticate origin of model text |
| FE src/hooks/useAgentChat.ts and src/types/agent.ts | Fresh/history content and tool handling | Preserve structured citation objects on both paths |
| FE src/components/chat/CitationDetailModal.tsx | Group metadata, locator list, external source link, role-gated governance link | Author/class, exact message-scoped content loading, legacy/unavailable states |

The worker projects chunk content into the vector with an exact payload. Publication SQL kp_canonical/kp_snapshot_valid checks a fixed manifest shape. Extending that manifest would change its hash contract, validators and possibly indexing obligations. PG companions allow enrichment after normal vector validation without changing embedding input, collection, payload allowlist or ranking. Additional companion readiness and privacy checks are still required.

Legacy source code permits free-text authors/publisher in revision metadata. Its presence is a declaration, not proof of origin or publication permission. The legacy vector knowledge-base loader has source names/tiers but no reliable origin label. No runtime legacy population was inspected in C0. Evidence of TEST from earlier reports is historical and cannot inventory current production data.

The uncommitted CHAT-QUALITY-002 candidate is separate from this C0. Source inventory is pinned to HEAD/main, with its pending two modified application files recorded and preserved. RAG-ORIGIN introduces no dependency on its unmerged implementation.
