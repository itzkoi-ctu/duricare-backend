# Thesis record proposal — EVD-MQTT-SOIL-LINEAGE-DTO-001-20261207

Status: Implemented and locally Tested; live Verified remains pending. This task-local proposal is included in the review diff. Dirty shared documentation was not changed.

Requirement/motivation: FE MQTT-SOIL F2/F3 could label simulated data but Overview lost stored stream/assignment identity, and AlertResponse dropped the historical stored trigger evidence. Avoid showing the current assignment as the source of an older reading or labelling test data as physical field measurements.

Initial source: BE main `b6319490ace731ce74050e2ad89d236bbf24c40f` (human merge PR #66); branch `codex/mqtt-soil-lineage-dto-001`. Shared packet `8a3115ee23976b13f48b54662ed18940917a8d4f`, DOCS_ROOT supplied by human. FE source proposal SHA-256 `3c96d70633ee67b47d7c3b28942b55dda195a8d2ede830d1ffc32fd7249a3081`. This candidate is uncommitted; no PR/commit/deploy reference is invented.

Design/decisions: additive records with compatibility constructors; internal batch read repository using exact selected reading IDs and consistent Sensor/Zone/Farm/type joins; public generated stream labels and current public provider spelling; closed assignment history retained. Alert parser is pure, bounded and fail-closed to unknown, allowlisting the existing SourceEvidenceJson.Trigger format. No source remapping, acquisition, thresholds or schema changes.

Changed modules: overview read orchestration, telemetry soil projection/service and source read adapter, alerting DTO/query projection. API delta and six synthetic handoff fixtures are adjacent. Java naming/import/format rules and feature-first layers retained; DTOs do not depend on repositories/controllers. No application dependency is installed.

Evidence/method: affected-final.json contains the exact final cohort and named JUnit cases; real isolated PostgreSQL query tests execute Spring Data JPQL/Hibernate against a loopback test DB with per-class schema and rollback; local HTTP uses real Tomcat/Spring MVC with fake repository/identity and no full application scan. Authorization tests use CurrentUserContext plus dedicated security regression tests. Static architecture/fixture/hash/patch checks are artifact evidence, not concurrency or live correctness proof. See the external completion report and seal for final numbers/hashes and full patch.

Challenges: first full checkout exhausted C while materializing a historical Qdrant backup; Git automatically removed the partial checkout, then user freed disk and authorized worktree was populated with only /.codex-tmp excluded. A test compile run failed after replacing wildcard imports (missing never import), then passed after correction. A formatter guard falsely treated an apostrophe in a comment as a literal; failure was retained and the scanner corrected. All are recorded, not counted as passing tests. No protected workspace was cleaned/reset/stashed.

Limits: not a production auth/pooler/deploy, no real MQTT/IoTLab/model call, no sensor accuracy/AI semantic score; full application startup/image rollback and all-repository broad suite were not rerun. Public label text is not historical immutable metadata. Legacy JSON-number IDs above JS safe integer remain outside this task. Local unit/HTTP/DB results establish their stated test boundaries only. FE live F2/F3 must be rechecked after deployment.
