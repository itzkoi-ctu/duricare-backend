
## WEATHER-001 implementation candidate — 2026-11-14

Owner CODEX_BE; branch be/WEATHER-001-history-persistence; base 24ded99ad8418e057db190bee45b931d0bda2ef2. HUMAN
approved D01-D08 C0-v2 5c9f680599d66c050e4eeda69c7ee92c662710b5d19bc7b743894b322856c0e5. A-F implemented and tested locally; 1329
PASS/2SKIP broad split, 79 new weather tests including
45 PostgreSQL; eight supplemental PG probes separate. Default history/
collector/backfill/AI flags OFF. Ten JDBC weather tables and Farm revision guard,
immutable capture/receipt identity, late-commit-stable pagination, UTC interval
coverage, bounded worker and existing-registry typed AI evidence. Legacy calendar
weather fields unchanged; no station measurement or forecast accuracy claim.
Evidence EVD-WEATHER-001-IMPL-01: E:/CTU/LuanVan/verification/weather-001-implementation-2026-11-14/.
Status: Implemented/Tested local candidate; human review pending; no commit/PR/
production migration/provider call/deploy/enablement. Rollback scope is named JPA
artifacts on disposable PG17, not universal recovery. Canonical workspace drift
is separately disclosed; original41 staged diff exact.

The accompanying shared-docs.patch is a ten-file review proposal against the inherited approved general context revision; no canonical edit or docs-main synchronization claim. HUMAN reviews academic conclusions.
