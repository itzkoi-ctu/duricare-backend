# ARCH-CLEANUP-001 C0 C1 ready for human review

Date: 5 December 2026, Asia/Bangkok. Branch `codex/arch-cleanup-001-entity-identity`; base main `0436e1bb9d951bebacb726966c72f46e99330613`, verified through GitHub MCP. Same clean, already authorized diagnostic worktree reused, no provisioning. HUMAN approved the audit-led cleanup roadmap. This candidate delivers the first convention/module packet and a focused entity-method repair; it does not claim the entire backend is now clean or reorganized.

## Result and scope

The reproduced cyclic Farm/Zone object-method failure is repaired. Both entities keep their fields, field mapping/relationship annotations, constructors and builders, but replace Lombok Data with Getter/Setter and share AbstractJpaEntity. The new superclass is a plain Java method-policy class, with no persistent fields, Entity or MappedSuperclass annotation. No new entity hierarchy/table, migration, dependency or API is introduced.

Conventions and module ownership are documented in JAVA-CONVENTIONS.md and MODULE-BOUNDARIES.md. Existing instructions remain unchanged, including legacy service I-prefix. Root package lowercase is a target for the separate migration, not an unannounced mass rename. The module map records unresolved ownership/coupling and requires an exact changed-class map for each later delivery; it does not claim all462 source files have final destinations. Fertilizer/schedule/irrigation-simulation proposals remain deferred.

## Intentional object-method behavior change

- Equality uses concrete persistent entity type and non-null Long ID. Distinct transient objects remain unequal; the same instance remains equal to itself. Different types with the same numeric ID remain unequal. Mutable names, coordinates and relations are not value equality inputs.
- Hash code uses persistent type and stays stable when persistence assigns an ID or business fields change. Same-type collisions are an explicit tradeoff, not a performance improvement or a suitable basis for a huge entity hash index.
- toString is identity-only, such as Farm[id=41], and does not traverse relations or expose names/content. This diagnostic text intentionally differs from Lombok's previous full-field output.
- For proxies, getPersistentClass/getInternalIdentifier read identity without initializing the entity; final methods prevent interception into a session-dependent implementation. These methods are not a substitute for row existence, eligibility or authorization checks.

Farm and Zone have generated IDs and no stable immutable natural key contract suitable for the fix; generated-ID equality therefore includes explicit transient/proxy/hash tests. The policy is scoped to these two Long-ID entities. Five other legacy Data entities and broader architecture debt remain for later deliveries.

## Exact changed files

Production3: device/entity/AbstractJpaEntity.java, Farm.java, Zone.java.

Tests2: device/entity/FarmZoneIdentityTest.java, FarmZoneJpaIdentityTest.java.

Documentation4: docs/arch-cleanup-001/JAVA-CONVENTIONS.md, MODULE-BOUNDARIES.md, REPORT.md and THESIS-PROPOSED.md. Complete absolute source hashes/byte snapshots and full diff are in CHANGED-FILES.json/candidate.patch in EVD-ARCH-CLEANUP-001-C0-C1-20261205.

Only Farm and Zone are modified among the462 original production Java files; AbstractJpaEntity is the one new production file. There is no controller/service/query/SQL/DTO/role/env/MQTT/provider/CI/CD change. Public getters/setters, JavaBean properties and normal construction remain compatible. Runtime equality/hash/diagnostic text changes are intentional as described, not advertised as a behavior-free rename.

## Verification after the last Java edit

| Run | Actual result | Scope |
|---|---|---|
| related-offline-final |384 PASS,0 FAIL/ERROR/SKIP, 44 suites | Guarded offline regression, including chat scope/grounding/current retrieval/budgets/provider routing, conversation, authorization, overview and Farm setup rules/startup. |
| entity-integration-final |109 PASS,0 FAIL/ERROR/SKIP,4 suites |18 pure unit identity cases,8 new real PostgreSQL/Hibernate identity cases,78 FarmSetupIntegrationTest cases,5 SourceQueryJpaTest cases. |
| Task convention checks |PASS on5 changed Java files | No tabs/trailing whitespace/wildcard imports and at most120 columns; not global Checkstyle or SOLID certification. |
| Packaging |PASS | JAR contains both entity links and the shared identity policy; no application started. |

The18 unit identity cases overlap the two final runs. There are475 unique named cases across those runs, not493 independent cases. Earlier18-unit and26-focused passes are subsets and are not added again. Every named case/result is in the two final JSON files. No whole-project broad test or live production smoke was run by this task.

New unit methods cover transient identity, persisted symmetry/transitivity, different/missing IDs, hash membership through ID assignment, null/unrelated objects, bounded identity-only diagnostics, different entity types, cyclic graphs, nontraversed collections, constructors/builders and compatible bean properties.

The8 JPA methods cover actual generated IDs/hashed collections; detached Farm and Zone proxies; cross-persistence-context identity; different detached IDs; different proxy types with equal numeric identifiers; merge; and unchanged ORM/physical columns. Hibernate statistics record zero prepared statements for object-method comparisons and diagnostics after setup. Proxies remain uninitialized even after closing the session, with JPA proxy compliance enabled. Fixture model still has the same7 entity types; Farm/Zone attributes and physical columns match the baseline expectations and the abstract helper is not an entity.

Onboarding HTTP/security integration and source JPA regressions use the existing tests and real local PostgreSQL. Authorization is still checked through existing user/farm/zone contracts; no permission is inferred from entity equality. The DB is a task-owned disposable Postgres17.12 container on a loopback-only ephemeral port, with a unique volume and test credentials kept out of the evidence packet. It was stopped after tests; its volume was retained. No real provider, live application startup, production datasource, migration, restart or deploy.

JAR SHA-256 `c740a143067e2e79c247b473982b5ad0df1d201db01414da624d9dc6e9699a54`. Installed runtime APIs checked: Hibernate7.4.1, Spring Boot4.1.0, Java17 source target. No dependency or image was installed/pulled. [Hibernate proxy API](https://docs.hibernate.org/orm/7.4/javadocs/org/hibernate/proxy/LazyInitializer.html) and [entity-method guidance](https://docs.hibernate.org/orm/7.4/introduction/html_single/) inform the policy; exact behavior evidence is from the locally installed7.4.1 implementation and the fixture tests, not a claim based only on current web docs.

## Evidence and limits

The previous audit's sealed failing plain-object probe remains immutable. Fresh unit/JPA evidence now exercises the repaired source, including API-shape/mapping compatibility within the specified scope. Full diff, source snapshots and reconstruction/apply/reverse checks are supplied for review; see VERIFICATION.json for actual final status and FINAL-SEAL.json for binding. Shared docs are unchanged; the proposed thesis entry is task-local.

Initial Docker engine unavailability was resolved after HUMAN opened Docker Desktop; an access-denied read was retried with the appropriate tool permission. A guessed FarmSetupFixture.java path did not exist; actual existing HistoricalJpaFixture/SourceQueryJpaTest/FarmSetupIntegrationTest were read. First convention check found two121-column lines in the new test; assertions were wrapped, and final convention/DB/offline checks ran after the final Java edit. No application-test failure was suppressed or baseline behavior guard weakened.

Remaining architecture work includes assistant decomposition, neutral knowledge result contracts, controller/worker boundaries, package movement and global convention enforcement. The C0 map is not proof those changes have happened. JPA inheritance beyond these current concrete types, UUID/composite IDs, other entity-method policies, production load/latency and very large hashed collections are not certified by this delivery.

## Review and rollout

STOP before staging/commit/push. Candidate needs full HUMAN review and separate publication authorization. HUMAN creates/merges PR; existing CI/CD is unchanged. No database or env change is required for this method-only implementation. After a reviewed deployment, normal Farm/Zone/overview smoke may be checked under a separately authorized runtime scope. Rolling back the preceding image restores prior method behavior and the recursion risk; it does not require data/schema rollback.
