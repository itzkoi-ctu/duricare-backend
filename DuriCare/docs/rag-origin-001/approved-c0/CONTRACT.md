# RAG ORIGIN 001 C0 contract proposal

Status PROPOSED FOR HUMAN REVIEW. Date 22 November 2026, Asia/Bangkok.
HUMAN approved the business requirements in the attached prompt. D01–D08 below request approval of the concrete technical choices. Application implementation starts after approval of this exact packet.

## Meaning and lifecycle

`originClass` is `EXPERT_AUTHORED`, `EXTERNAL_REFERENCE` or `UNDETERMINED`. The third value represents legacy or an incomplete draft. It creates no additional business source class. `authorState` is `NAMED`, `UNKNOWN` or `WITHHELD`. Only `NAMED` exposes an approved `publicAuthorName`. `UNKNOWN` renders “Chưa xác định tác giả”. `WITHHELD` renders “Tên tác giả chưa được công bố”. An organization can be the responsible author. Publisher remains a separate bibliographic field.

`EXPERT_AUTHORED` means a specialist is responsible for the original guidance. `EXTERNAL_REFERENCE` means DuriCare adopted externally authored material. Uploader role, PDF properties, reviewer, Tier, collection and ACTIVE status provide no automatic classification. Both known classes use the same eligibility and retrieval route, with existing ranking. Operational sensor, weather and care-log provenance continues on its existing route.

Manual create and import confirm carry a sibling `origin` object. Existing `metadata.authors`, `metadata.publisher`, `sourceType`, `sourceUrl`, `evidenceReference` and `provenanceNotes` retain their existing governance purposes. `origin` is the explicit public attribution proposal. Governance views show both values when they differ so a reviewer can check the declaration. No public name is copied automatically from metadata, an account profile or file properties.

An enabled ADMIN or currently verified EXPERT can create a draft under existing rules. Editing remains limited to the source owner in DRAFT, with the existing revision version. ADMIN has no new override for another contributor's source. ADMIN entering material on an expert's behalf must own that draft and provide private evidence of the original authorship and public-name permission. A source owner can edit `origin` only together with a normal versioned draft save. Every such save advances the revision version and draft-save sequence. On a new revision, origin is copied as a proposal requiring renewed declaration confirmation and review.

Submission of newly processed revisions requires a known class, explicit declaration confirmation, private authorship evidence and display authorization when a name is published. A known external document may have UNKNOWN author. This requires a narrow change to GovernanceValidation.submission, which currently insists on authors or publisher. Existing author/publisher values remain accepted bibliographic data. The new rule does not manufacture either value to bypass validation. UNDETERMINED stays permissible in drafts and grandfathered published material. A legacy source can be completed through a new DRAFT and the normal review/publication lifecycle.

The assigned EXPERT verifies declared origin and permission as part of the normal source check, and confirms the exact origin hash with an additional `checkedOrigin` field at decision. Approval does not change origin class or create authorship. Existing exclusion of source owner and reviewer is retained. If the original expert is mapped to a private verified account, that account is also excluded as reviewer. Otherwise the reviewer must declare conflict of interest using the existing workflow. An ADMIN can assign/reassign or publish under current permissions, and cannot issue the expert review decision. Rejection or requested changes follows existing terminal/revision rules, with corrections in a new DRAFT where required.

## Snapshot and provenance

Store origin as a revision companion record, outside the existing strict Metadata and publication manifest. Pin revision UUID, draft-save sequence and revision metadata hash. A save, submit and decision lock the same source/revision rows in the existing order. A stale companion fails closed at submit. The decision companion pins the reviewed origin hash. A publication companion copies only public origin plus the revision/decision identity and existing manifest hash in the same transaction that creates PENDING. The existing manifest, projection version, fingerprint, payload allowlist and vector point identities remain unchanged.

Public origin is bound by an independently versioned canonical hash described in SCHEMA-PROPOSAL.md. A query-side authoritative PG lookup joins the exact publication companion after the existing candidate validation. Gate A retains that snapshot in trusted request context. Gate B rechecks eligibility and binding, then atomically persists the assistant message and version-2 knowledge evidence with public citation snapshots. Names and labels originate from that snapshot. A later revision never updates an old snapshot.

Version-1 evidence remains readable. Its existing immutable identities and manifest can supply title, version and locator as historical identity evidence. It receives UNDETERMINED/UNKNOWN origin and `LEGACY_REFERENCE`, even if mutable metadata now contains a name. Null evidence or an ungoverned legacy vector hit supplies no verified citation. Missing companion on a publication in the explicit pre-expansion grandfather inventory means legacy. Missing companion on a newly created publication is an invariant error and fails admission.

Citation groups use `(sourceId, revisionId, publicationId)`. Different chunks of the same exact publication/revision form one group with distinct chunk IDs and locators. Different revisions or publication generations stay distinguishable. Preserve source/revision/publication/indexRun/chunk IDs, locator, contentHash, manifestHash and tierPolicyVersion internally. Existing KnowledgeProvenance shape stays readable. Version-2 bundles add public snapshot data alongside existing references.

## Opening supporting passages

The chat owner can open each server-generated citation link through the new message-scoped read endpoint in API-DELTA.md. It reads the exact content projection from the cited immutable publication manifest, validates its content hash and the saved reference, and labels it “Đoạn kiến thức đã duyệt”. Imported original files are temporary and are not reconstructed or promised as downloads. Locator identifies the declared page/section. It does not prove a physical page image or verbatim PDF excerpt. A sourceUrl is an optional HTTP(S) external link and may change outside DuriCare.

Opening details never grants access to the governance source profile, owner identities, private evidence or reviewer data. A foreign conversation remains 404, including for another ADMIN. Recheck current operational-user/farm access before returning the excerpt. A revoked, superseded or no-longer-eligible publication retains historical public metadata in the message, while a fresh excerpt request returns 410. Provider or database failure returns 503. No replacement by a newer revision is permitted.

## Claim support and provider disclosure

The first delivery exposes the selected, admitted sources supplied to the model. Label this list “Nguồn tham khảo đã cung cấp cho AI”. It does not certify every source was used in the final answer or every sentence is supported. `supportLevel` is `RETRIEVED_CONTEXT`; `claimLinks` is always empty. A future claim-to-passage binding requires a separate contract and semantic evaluation. The server must never infer it from top-k membership or a model-supplied citation ID.

For an expert commentary based on VietGAP, ingest and review the commentary and the external reference as two sources with their own locators. Editorial text may name the reference, but this packet adds no structured source-to-source relationship or dependency guarantee. If both are retrieved, the UI distinguishes both. The model can describe differing advice using the existing title/revision/locator data. This packet evaluates identity integrity separately from semantic support.

UI public-name authorization is distinct from provider disclosure. New origin names, classes, private author-account mappings, private evidence and permission notes are excluded from vector metadata, embeddings, model tool output and conversation-memory projection. Existing title, source URL, locator and chunk content continue under current publication disclosure. If a name appears inside approved content, publishing that content already discloses it through the existing content path. The publication confirmation must make this explicit. No additional name field is sent to Gemini or DeepSeek. Future provider-name expansion requires separate HUMAN approval. The frontend may append structured names after the backend completes the answer. Model-authored prose remains plain prose and never controls the verified origin badge.

## Approval choices

| Decision | Proposal awaiting HUMAN |
| --- | --- |
| D01 | Three origin enum values, with UNDETERMINED reserved for legacy/incomplete drafts, and independent NAMED/UNKNOWN/WITHHELD author state |
| D02 | Source-owner DRAFT editing, private evidence and display authorization, assigned expert checkedOrigin, original-author conflict exclusion where mapped |
| D03 | Known-class unknown-author submission, revising the current authors-or-publisher requirement without inferred bibliographic values |
| D04 | Three PG companion tables plus explicit grandfather inventory, public snapshot outside existing manifest, evidence v2 and no vector reindex |
| D05 | Additive structured ask/history citations and owner/message-scoped exact-passage endpoint with current eligibility check and 410 |
| D06 | Public names UI-only, existing content disclosure preserved, no new metadata sent to providers |
| D07 | Retrieved-context list only, no inferred claim links or structured source-to-source relationship in this delivery |
| D08 | Local implementation/test scope and FE fixture contract after approval, followed by separate Stitch, migration/runtime and Git approvals |
