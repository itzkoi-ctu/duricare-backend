# C0 source inspection — actual main, not historical docs

Pinned backend bacbff3d09136f4a0ee600a8ac23d0989ff9601b. SOURCE-INSPECTION.json
binds raw source bytes; verification/task-baseline.json records remote/local facts.
All runtime code/pom/resources/instruction files remain unchanged at C0.

| Existing source under DuriCare/ | Finding / proposed reuse after approval |
| --- | --- |
|src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeDraftService.java:57 |actor(write) enabled/current global ADMIN or EXPERT; verified profile for expertwrite; locked recheck. Keep disabledJWT401/domain403. |
|same file:79,85 |source visibility; create transactional existing service. Confirm joins its REQUIRED transaction through proxy, no internal HTTP/reimplementation. |
|same file:135,244 |save and nextRevision preserve owner/version/state/locking, shared normalization and logicalchunkIDs. Narrow provenance hook only when featureON/schema ready. |
|src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceValidation.java:36 |title300, chunks20, content8000, excerpt12000, locator500; optional fields strip/null, content/excerpt/locator null=>empty. Import adds nonempty content; manual behavior preserved. |
|src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceDtos.java |Actual Long userIDs, UUIDsource/revision/chunks, integer positions, nullable stage, currentMetadata enum fields; old DTOs unchanged. |
|src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceHttpAdvice.java |2MiB read bound scoped to current draft/review controllers; new multipart/confirm errors need narrow import boundary, not global advice. |
|src/main/java/ctu/project/DuriCare/auth/SecurityConfig.java |JWT/filter/method role and existing CORS, no Idempotency-Key header. New idempotency key belongs to confirm JSON. No auth/refresh/CSRF relaxation. |
|src/main/resources/db/knowledge-phase1b1.sql |Existing exact body/catalog guards, immutable audit, same-source revisionFK, draftSaveSequence and restricted unique-index inventories. Do not alter catalog bodies to accommodate import. |
|src/main/resources/db/knowledge-gov002.sql |Eight permitted auditactions; keep SOURCE_CREATED/DRAFT_SAVED/REVISION_CREATED with safe import reference metadata. No new enum literal. |
|src/main/resources/application.yml:187,197 |Hibernate validate, SQL init never. SKILL/DATABASE historical update descriptions do not override inspected source. JDBC-only import tables allow OFF before expansion. |
|pom.xml |Java17, Boot4.1.0; no current PDFBox/POI/Tika/Markdown renderer. New exact dependency inventory is a C0 proposal only. |

No existing file-import/multipart parser/storage/preview endpoint was found by
targeted source searches. This is an additive import boundary, not a redesign of
review/publication/retrieval. Existing filenames/full extraction do not become
provider input by adding private provenance. Main already has later governance
and publication implementation; the approved docs3903 historical statements about
unimplemented workflow/ddl-auto=update remain historical, not implementation rules.

Shared docs are loaded from approved packet3903e3a3adc3e5a7dd74583012bdda32c618b995;
18 exact file hashes verified, normative publication9-file aggregated8d3… unchanged.
The task-only docs proposal inherits23 pending P6/05C documentation files solely
for cumulative review, not main/contract approval or code inheritance. No 05C/P6
application/harness changes are imported into this branch. Canonical docs and FE
are untouched. Runtime deployment/schema/FreeTier/provider identities not inspected.

Dependency selection sources checked2026-11-09: [PDFBox release](https://pdfbox.apache.org/download.cgi),
[pinned core POM](https://raw.githubusercontent.com/apache/pdfbox/3.0.8/pdfbox/pom.xml),
[pinned parent POM](https://raw.githubusercontent.com/apache/pdfbox/3.0.8/parent/pom.xml),
[Commons Logging upstream](https://github.com/apache/commons-logging).
PDFBox3.0.8 uses IO/fontbox3.0.8 and commons-logging1.4.0. Selected artifacts are
Apache-2.0; optional crypto/image/tools/example modules excluded. Maven binary
acquisition, effective dependency tree/logging bridge and JAR NOTICE/hash checks
are NOT RUN and must be recorded after C0. No security/robustness guarantee is
inferred from a current library version. Upstream [security guidance](https://pdfbox.apache.org/security.html)
requires application resource controls; our bounded child design is a proposal
whose platform kill/privacy/no-fetch acceptance remains unexecuted.
