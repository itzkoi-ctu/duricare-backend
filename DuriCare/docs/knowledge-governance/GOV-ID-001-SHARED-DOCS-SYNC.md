# GOV-ID-001 shared documentation synchronization candidate

Date: 2026-10-28, Asia/Bangkok. Task-owned review text only; the dirty shared
checkout was not edited. Intended docs base: 3903e3a3adc3e5a7dd74583012bdda32c618b995.
Human review/publication of a new shared revision remains separate.

## API_CONTRACT.md — authentication row/addendum

GET /api/auth/me returns UserSummary(id,email,role,farmId), with no-store.
POST /api/auth/login retains LoginResponse(accessToken,user), whose user has the
same additive id. id is a positive persisted app_user.id JSON number, supplied
by the server-authenticated account; it is not ExpertProfile.id/farmId or a
request-supplied actor. Existing errors, permissions, JWT, cookies and CSRF remain.
POST /api/auth/refresh remains AccessTokenResponse(accessToken) only; restoration
resolves /me. No new endpoint, alias or source capability is introduced.

## API_SCHEMAS.md — replace UserSummary declaration only

```java
public record UserSummary(Long id, String email, Role role, Long farmId);
```

LoginResponse(String accessToken,UserSummary user) and
AccessTokenResponse(String accessToken) remain unchanged. Preserve null farmId
and existing Long numeric wire convention; frontend uses safe positive integers
and must fail safely if identity cannot be represented or resolved.

## CURRENT_STATUS.md / thesis sync text

GOV-ID-001 is implemented/tested in the uncommitted be/GOV-002-review-workflow
candidate at fixed backend base d986b69a47c79c460a1739649223eaaed94f0c79.
Fresh offline run identity-offline-04: 739 selected,
732 PASS, 0 FAIL, 0 ERROR, 7 SKIP;
292 PostgreSQL-backed PASS. Focused auth/Governance: 99 PASS.
Compilation/package and exact candidate checks are recorded in the local report.
The id mapping was already present at entry; this task completed verification,
test expectations and review evidence. FE integration/K39–K44 and deployment are
NOT RUN. Governance expansion still needs separate authorized/verified
migration-before-deploy or a human-verified hold. No SQL is needed for id itself.
Use the local thesis record and EVD-GOV-ID-001-01/02/03/04 below; do not claim
merge, production release, scientific validation or published docs from this text.
