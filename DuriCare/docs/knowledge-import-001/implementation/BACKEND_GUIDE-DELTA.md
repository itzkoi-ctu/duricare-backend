# Backend guide delta
Task-only successor/delta proposal for HUMAN review; canonical dirty docs unchanged.
KNOWLEDGE-IMPORT-001, backend working tree on `be/KNOWLEDGE-IMPORT-001-multiformat-draft`, base `bacbff3d09136f4a0ee600a8ac23d0989ff9601b`.
Approved C0-v2 D01–D10: `f7f91ddbedd2dcf24dc31de3712c6ef951fa5442b3a71bbb25973ec075a3f6a8`. The normative packet is unchanged.
Import OFF. No real migration/provider/commit/push/PR/merge/deployment.

New module: `ctu.project.DuriCare.knowledge.importing`; a narrow governance facade
and optional draft hook preserve existing manual DTOs and transactional validation.
Four explicitly pinned Apache-2.0 artifacts: PDFBox core/io/fontbox 3.0.8 and
commons-logging 1.4.0. DOCX uses JDK ZIP/StAX; no POI/Tika/OCR libraries.
New schema is JDBC-only, never Hibernate DDL. Existing catalog SQL files are unchanged.
The only changed existing runtime files are pom.xml, application.yml and KnowledgeDraftService.java.
See OPERATIONS-AND-ENV.md for every new setting, readiness/expansion and retention rollback.
No new environment setting is required for OFF deployments.
