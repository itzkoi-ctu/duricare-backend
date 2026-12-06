# Proposed shared thesis entry — NOT applied to shared checkout

Evidence ID: NZ-001-20261206. Branch `codex/notification-zone-001`, base `39758abb8b0bf30dffba104bbf6f3061f8c8117b`; no commit/PR invented. Approved shared documentation revision `8a3115ee23976b13f48b54662ed18940917a8d4f`; immutable source reads were bound in the C0 evidence. Shared dirty docs checkout remains untouched.

Motivation: legacy Telegram sender routed all Zone alerts to one shared destination, so channel subscribers could not select their own Zones. Chosen design uses private user binding, two-step challenge confirmation and independent HARD/AGENTIC preferences scoped to current Farm permissions. Email plus Zone code was rejected as insufficient identity proof.

Implemented modules: notification controller/service/repository/client/worker/config/DTO, typed HARD and AGENTIC producer seams, exact secret-authenticated webhook path. Proposed additive database impact: five explicit tables for binding, challenge, subscription, inbox dedup and outbox; no automatic migration. OFF compatibility is retained. No MQTT acquisition, agronomic threshold, LLM, in-app Alert list or CI/CD redesign.

Verification method: offline JUnit/Spring security; real isolated PostgreSQL17.6 with synthetic actors/Zones/Alerts; JPA+JDBC same-transaction rollback/commit; real loopback HTTP/Tomcat with fake Telegram, including one-connection-pool release,503 and socket timeout. These prove technical behavior on the tested fixtures. Exact final case inventory/results and prior failed helper/test attempts are in the final review evidence, not inferred from historical reports.

Limits: no real webhook/provider traffic, no production migration/role/pooler proof, no portal FE/mobile acceptance, no exactly-once delivery or semantic AI quality claim. UNKNOWN outcomes intentionally avoid automatic resend. Permission revocation cannot retract an already reserved in-flight message. Inbox/history have no automatic retention and need operational capacity review. Final test counts must be copied from the accompanying final review report, not guessed here.

Requested shared updates after separate review: append this concise entry to `thesis/FEATURE_LOG.md`; add evidence link NZ-001-20261206 to `thesis/evidence/README.md`. Status should distinguish Implemented/Tested-local from Verified-production and list unresolved activation gates. Future commit/PR references require a separately reviewed follow-up.
