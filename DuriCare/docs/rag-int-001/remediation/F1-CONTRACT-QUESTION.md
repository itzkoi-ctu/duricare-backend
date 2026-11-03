# F1 — bounded scheduler citation decision

State: PROPOSED; awaiting HUMAN decision. This is separate from the frozen nine
normative files, which remain unchanged.

Frozen RAG-PUB-001-CONTRACT.md §10 requires title + revisionNumber + chunkId +
locator + reviewed tier, with stored HTTP(S) URL when present, while preserving
the alert.message limit. It defines no alert-specific abbreviated projection.
One allowed source title/locator/URL can exceed1000 characters; multiple complete
citations can also exceed the limit before any explanation is included. Merely
moving validation or truncating the combined string can lose required attribution.

Proposed narrow exception for the scheduler only:

- Validate the original model assessment before server citation rendering. Keep
  severity/needsAlert and existing grounding/threshold/dedup rules unchanged.
- Alert.message and the scheduler notification share a deterministic display
  projection within1000 UTF-16 units, including existing model/forecast prefixes.
  Reserve room for those Java-computed prefixes, then a display-only source footer
  up to300 units; the remaining room holds the model explanation. Never split a
  surrogate pair. Mark any shortened explanation/metadata or omitted source with
  an explicit ellipsis/omitted count. Do not fabricate titles or IDs.
- Source footer uses authoritative PG titles, revision numbers and reviewed tier
  in stable reference order, then an explicit omitted count when all entries do
  not fit. This is deliberately an abbreviated display citation: chunk UUID and
  full locator/URL need not fit in alert.message. Full admitted identities,
  locator/hashes remain in unchanged knowledge_evidence. No new public DTO,
  private-detail endpoint or bundle text field is added. Chat citations retain
  the full approved renderer. A later public detailed citation UI needs its own
  approved contract.
- Gate B still validates/persists the full request collector and evidence bundle
  atomically; notification follows successful commit. No automatic model retry.

Illustrative display (synthetic, not a tested runtime result):
`[modelUsed=TEST/model] TEST assessment… | Nguồn: TEST source (r1, tầng A); +2 nguồn rút gọn.`

This proposal changes the scheduler display interpretation of §10 and must not be
implemented as approved solely because the remediation request exists. Alternative:
defer only F1 until HUMAN supplies another bounded projection; F2 and independent
tests can proceed now. Telegram real delivery acceptance remains NOT RUN.
