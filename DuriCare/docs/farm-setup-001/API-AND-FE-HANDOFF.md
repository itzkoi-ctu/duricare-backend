# FARM-SETUP-001 backend candidate handoff

Approved C0-v2 packet: `1e4244c79fc8f69dbb7c34f48deb8d8bf41fd61cea8706491c5b64a387c51aa2`. Backend base `a426ad1c6a1ecd5953ae98a5d01f4b08d4ba3e4d`; shared docs reference `8a3115ee23976b13f48b54662ed18940917a8d4f`. Backend only; frontend changes, screenshots, mobile and real browser/CORS acceptance have not been implemented by Codex. Use the approved FE-HANDOFF.md S01–S16 design inventory and obtain its missing desktop/mobile visual references before FE implementation.

## Existing APIs, compatible DTOs

ADMIN POST `/api/farms`: same five fields name/location/area/latitude/longitude; shared validation also applies to full-replacement PUT `/api/farms/{id}`. Only name required, stripped/nonblank/max255 UTF-16 units; optional location stripped/null/max255; area nullable or finite>0 with unit still unknown; coordinates bothnull or bothfinite within [-90,90]/[-180,180]. Blank inputs must become null, never NaN/zero or strings. No automatic area conversion/default coordinates. Valid explicit(0,0) remains valid. PUT is not PATCH; omitted optional fields clear them. Reject NUL/unpaired Unicode before stripping/hashing/SQL, with field400 FS_VALIDATION; strict malformedUTF8/JSON gets request-level error if the field cannot be reliably determined. No broader control ban.

FarmResponse: id,name,location,area,zoneIds,latitude,longitude. An empty Farm has zoneIds[], no implicit Zone/tree/sensor/reading/OWNER/layout/WX enrollment. No new OWNER read permission on `/api/farms`; OWNER overview/layout still uses authenticated own-Farm scope. Missing coordinates give legacy overview weather null, never another Farm's weather/default location. Existing weather-history location validation and opt-in collection are unchanged.

ADMIN POST `/api/admin/owners`: same email/initialPassword/farmId request and existing OwnerResponse. Existing positive Farm required, but no Zone required; multiple OWNERs may share one Farm. Email/password/CREATE audit/JWT epoch/disable/refresh behavior preserved. No Farm reassignment, reset, re-enable or delete compensation.

## Keyed create and recovery

Send a single canonical lower-case UUIDv4 in `Idempotency-Key` on each new onboarding create. Persist that operation ID and nonsecret draft before dispatch, using separate Farm and OWNER IDs. New callers must not submit keyless after keyed uncertainty. Header absence preserves legacy201 creation without dedupe guarantees; invalid/multiple/comma-joined key returns400 FS_INVALID_OPERATION_ID. The same actor/key spans both operation kinds and binds the normalized nonsecret payload. Same key/different payload or kind409 FS_OPERATION_REUSED, including after a successful response was lost.

Fresh success201, replay200: original public resource DTO. `Location`, `X-Setup-Operation-Id`, `Idempotency-Replayed`, `Cache-Control:no-store` are supplied, but FE relies on status/body/localkey rather than reading unexposed headers. CORS origins/credentials/exposedheaders are unchanged. Different ADMINs have independent namespaces; another ADMIN cannot inspect the first actor's receipt.

GET `/api/admin/setup-operations/{operationId}` returns200:

```json
{
  "contractVersion":"FARM-SETUP-001-v1",
  "operationId":"11111111-1111-4111-8111-111111111111",
  "kind":"FARM_CREATE",
  "status":"APPLIED_SNAPSHOT",
  "resourceId":101,
  "farmId":101,
  "appliedAt":"2026-11-24T00:00:00Z",
  "resource":{"id":101,"name":"TEST Farm","location":null,"area":null,"zoneIds":[],"latitude":null,"longitude":null},
  "resourcePath":"/api/farms/101"
}
```

OWNER_CREATE has original OwnerResponse, owner resource ID and Farm ID. GET404 FS_OPERATION_NOT_FOUND means no committed receipt currently visible, possibly an in-flight transaction. Keep the same key/body; explicit retry uses them. No automatic new key or inferred success from duplicate name/email. Successful snapshots are durable/historical, not current state; fetch current resource before navigating. A deleted target remains historically created and is not recreated on replay.

OWNER fingerprint excludes password and any password digest. POST replay compares the supplied original password to the current stored BCrypt hash; mismatch409 FS_REPLAY_CREDENTIALS_MISMATCH, no reset. GET receipt requires no password. Clear password on close/logout/success; never store it in browser storage, URL, receipt, logs, transcript or evidence. If password is lost and no receipt is visible, show honest uncertainty/re-entry/reconciliation, not an invented password-reset path.

Two HTTP steps are independent transactions. After Farm success use its returned ID for OWNER; OWNER validation/conflict/network failure keeps Farm and resumes only OWNER. No DELETE rollback. Success destinations use server IDs: Farm settings `?farmId={id}`, existing Owner modal preselected returned Farm, Owner detail by owner ID. Exact FE flow/nav/empty/scope-race behavior remains assigned frontend work; do not infer it from backend PASS.

## Safe errors and release gate

400 validation/key,401 existing authentication,403 role/domain scope,404 missing Farm/actor-private receipt,409 business/idempotency conflict,503 readiness/busy/store are distinct. New protocol error envelope is `{error:"farm_setup_error",code,message,fieldErrors:[{field,code,message}]}`. Existing keyless OWNER validation/conflict error envelopes remain compatible. FS_SCHEMA_NOT_READY before business mutation means expansion/correct role/catalog required; FS_OPERATION_BUSY is bounded lock wait; FS_STORE_UNAVAILABLE may include uncertain commit and requires same-key recovery. Do not log causes/SQL/user input as UI messages.

No new env flag. Explicit migration is required before keyed operation; startup does not install it. No new FE submission against an old backend writer that ignores Idempotency-Key. Rollback retains resources/audits/receipts and first stops new submissions. See MIGRATION-AND-RECOVERY.md and the implementation report for actual results and outstanding runtime/PgBouncer/browser gates.
