# WEATHER-001 — approved existing-role compatibility

HUMAN approved the optional existing `postgres` role path in this chat on
2026-11-15 (Asia/Bangkok), after reviewing the retained elevated-privilege risk.
This is a separate amendment to D01–D08 C0-v2 packet
`5c9f680599d66c050e4eeda69c7ee92c662710b5d19bc7b743894b322856c0e5`.
The original normative packet is unchanged. Evidence ID:
`EVD-WEATHER-001-POSTGRES-COMPAT-20261115`.

## Behavior and limits

`WEATHER_ALLOW_LEGACY_POSTGRES=false` is the default. The original restricted-role
readiness checks remain the default. When explicitly true, only effective
PostgreSQL `current_user = 'postgres'` may use the exception to the runtime-role
attribute/owner-membership check. A URL username such as `postgres.<projectRef>`
is not used as identity evidence. Another elevated role remains rejected.

The exception does not grant permissions or change users, role attributes,
ownership, RLS, schema, constraints, functions, indexes, slot counts or data.
Schema/catalog comparison is mandatory on both paths. On the legacy path its ACL
comparison still pins the grants of the existing `duricare_runtime` role, even
though the application connects as the owner. Missing or changed required grants
are not silently accepted. The catalog SQL/JSON and all migration SQL are unchanged.

The application retains the existing elevated privileges of `postgres`; this is
an explicit compatibility tradeoff, not least-privilege enforcement. A warning
is logged when compatibility is configured on enabled Weather startup. This
setting is server configuration and is not controllable through an API or AI tool.

## Operator enablement after candidate review and release

Keep the existing DB URL, DB username and password. Do not run the earlier
runtime-ownership transition proposal. No additional SQL migration is required
for this amendment if the already-installed expansion passes the pinned catalog.

```env
WEATHER_ALLOW_LEGACY_POSTGRES=true
```

This line is an operator instruction for the reviewed new artifact, not evidence
that a running deployment has been changed. Enable `WEATHER_HISTORY_ENABLED`
first, verify startup/read access and farm authorization, then separately enable
collector/backfill/AI evidence as needed and observe bounded work. All four flags
and the compatibility flag remain false by default. History is required for the
other three. Enabling collector/backfill can make real Open-Meteo requests;
local tests do not grant provider or deployment permission.

The main connection may remain the transaction pooler on port 6543. This does not
establish the topology of the separate Import admission connection. Existing
Import direct/session proof requirements remain unchanged by this amendment.

## Disablement and rollback

Disable all four Weather flags to stop Weather bean creation and future scheduled
work, using the normal operator-controlled release process; account for in-flight
requests before stopping the old process. Retain Weather tables/history/volumes.
Setting compatibility false while history stays true with elevated `postgres`
will deliberately fail startup. An older artifact will likewise reject that role
when Weather is enabled, so disable Weather before rolling back the artifact.
There is no ownership/credential migration to reverse for this amendment.

## Verification record

Exact commands, initial fixture bootstrap error, final named XML results, source
hashes, full candidate/amendment patches and protected original index checks are
recorded under
`E:/CTU/LuanVan/verification/weather-001-postgres-compatibility-2026-11-15`.
Production startup, all-flags live acceptance, provider behavior and deployment
are separate, not established by disposable tests. Canonical shared docs are
unchanged; this task-owned amendment supplies the thesis traceability follow-up.
