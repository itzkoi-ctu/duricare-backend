# MQTT-SOIL-001 — narrow authentication interpretation

Approved C0 remains unchanged: packet SHA256 46c0cdbd3aed7454e21815ca92877d0f15aa21159c12df4cf973a6c137116751.

Contract D03 mentions rechecking current ADMIN “row/epoch/current scope”; MS33 mentions an ADMIN epoch bump.
Pinned backend d280db6445c2a87a91010b76608ebb98bdaeb9d8 has an OWNER epoch only:

- DuriCare/src/main/java/ctu/project/duricare/identity/security/JwtAuthenticationFilter.java validates ownerAuthVersion only when role==OWNER.
- DuriCare/src/main/java/ctu/project/duricare/identity/security/JwtService.java emits ownerAuthVersion only for OWNER JWTs.
- CurrentUserContext.Identity contains email,role,farmId,systemInvocation and no ADMIN epoch.

Proposed interpretation: preserve these exact existing JWT semantics. New ADMIN Sensor writes lock/revalidate the current enabled ADMIN row, global scope and Zone access in their transaction. Keep all OWNER epoch/session regressions. Do not introduce an ADMIN epoch field, JWT claim, auth schema or global session migration.

MS33 must distinguish the actual concurrent ADMIN disable/scope case from OWNER epoch regression; there is no claim of testing a nonexistent ADMIN epoch. This is a separate clarification/approval reference, never a silent edit of the normative packet. Other implementation and disposable tests can continue independently.

Status: WAITING_HUMAN_CONFIRMATION. No new authentication feature implemented.
