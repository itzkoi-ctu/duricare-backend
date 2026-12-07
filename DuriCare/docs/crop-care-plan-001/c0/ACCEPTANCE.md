# Acceptance protocol

All 76 cases are **NOT RUN** at C0. Artifact/hash/reference arithmetic checks are separate and cannot mark these Java/PostgreSQL/browser/Telegram/agronomic protocols PASS.

| ID | Group | Expected scenario | Status |
|---|---|---|---|
| CCP-T01 | Scope | Manual calendar works without AI/rule; numeric path blocked without reviewed recipe | NOT RUN |
| CCP-T02 | Scope | One Zone coherent cohort; mixed age/variety numeric request rejected | NOT RUN |
| CCP-T03 | Scope | Tree representative not census; missing real count asks input | NOT RUN |
| CCP-T04 | Scope | No area/density-derived count or assumption of area unit | NOT RUN |
| CCP-T05 | Scope | Existing growth-stage enum preserved; unsupported rule stage rejected | NOT RUN |
| CCP-T06 | Calculation | Annual amount not copied as per-event amount | NOT RUN |
| CCP-T07 | Calculation | Event fractions and rounding preserve exact cycle ceiling | NOT RUN |
| CCP-T08 | Calculation | Product grams distinguished from nutrient grams and per-tree/total | NOT RUN |
| CCP-T09 | Calculation | Mixed NPK oversupply rejected on other nutrients | NOT RUN |
| CCP-T10 | Calculation | Zero/unknown fraction cannot divide or infer label | NOT RUN |
| CCP-T11 | Calculation | Elemental P/K not silently interpreted as P2O5/K2O | NOT RUN |
| CCP-T12 | Calculation | BigDecimal exact products to16 digits; overflow fail closed | NOT RUN |
| CCP-T13 | Calculation | Malformed/noncanonical decimal/exponent/NaN rejected | NOT RUN |
| CCP-T14 | Calculation | Synthetic telemetry cannot produce field dose readiness | NOT RUN |
| CCP-T15 | Calculation | Published citation alone not executable agronomic approval | NOT RUN |
| CCP-T16 | Calculation | No approved rule returns NEEDS_AGRONOMIC_REVIEW, no invented target | NOT RUN |
| CCP-T17 | Context | Age leap-year/planting-date boundary uses explicit rule convention | NOT RUN |
| CCP-T18 | Context | Stage/profile change invalidates draft and future numeric advice | NOT RUN |
| CCP-T19 | Context | Revoked/withdrawn source and rule suspend numeric future tasks | NOT RUN |
| CCP-T20 | Context | Weather forecast distinguished from measured rainfall and timezone | NOT RUN |
| CCP-T21 | Context | Stale/missing/synthetic/unknown evidence yields review or hold | NOT RUN |
| CCP-T22 | Context | Daily checks never alter dose/date or call LLM/provider | NOT RUN |
| CCP-T23 | Ledger | Two concurrent active plan approvals share cycle ceiling under lock | NOT RUN |
| CCP-T24 | Ledger | Preview regenerated next day does not replenish annual allowance | NOT RUN |
| CCP-T25 | Ledger | Overlapping cycle including closed history rejected | NOT RUN |
| CCP-T26 | Ledger | Supersession releases unfinished reservations atomically, preserves actuals | NOT RUN |
| CCP-T27 | Ledger | Skip/cancel release own unused reservation only | NOT RUN |
| CCP-T28 | Ledger | Completion replaces reservation with actual in same transaction | NOT RUN |
| CCP-T29 | Ledger | Actual over budget retained truthfully, blocks further numeric activation | NOT RUN |
| CCP-T30 | Ledger | Correction chain counts effective leaf only; original immutable | NOT RUN |
| CCP-T31 | Ledger | Legacy history unknown blocks numeric activation | NOT RUN |
| CCP-T32 | Ledger | Legacy create/update/delete/move bumps correct history epochs under locks | NOT RUN |
| CCP-T33 | Ledger | Legacy transient insert-delete cannot hide from history epoch | NOT RUN |
| CCP-T34 | Ledger | Managed CareLog edit/delete rejected; ordinary logs wire preserved | NOT RUN |
| CCP-T35 | Ledger | Linked log/execution/task/receipt rollback atomically on injected error | NOT RUN |
| CCP-T36 | Concurrency | Same actor UUID/body concurrent requests apply once/replay exact result | NOT RUN |
| CCP-T37 | Concurrency | UUID changed body/Zone/kind fails reuse without side effect | NOT RUN |
| CCP-T38 | Concurrency | Different actors cannot read/replay each other receipt | NOT RUN |
| CCP-T39 | Concurrency | Timeout original running plus receipt404 remains unknown | NOT RUN |
| CCP-T40 | Concurrency | Replay after rule withdrawn returns historical receipt, no new activation | NOT RUN |
| CCP-T41 | Concurrency | Current head differs from historical receipt; FE fetches separately | NOT RUN |
| CCP-T42 | Concurrency | Version above JS safe integer round-trips exactly | NOT RUN |
| CCP-T43 | Concurrency | BIGINT max rejects increment without reset/wrap | NOT RUN |
| CCP-T44 | Concurrency | Lock wait then separate state SELECT catches legacy/context change | NOT RUN |
| CCP-T45 | Concurrency | No DB connection held over HTTP/model/Telegram boundary | NOT RUN |
| CCP-T46 | Lifecycle | Scheduled future task never counted as completed care log | NOT RUN |
| CCP-T47 | Lifecycle | Double completion prevented with distinct operation UUIDs | NOT RUN |
| CCP-T48 | Lifecycle | Future performedAt or outside-cycle date rejected | NOT RUN |
| CCP-T49 | Lifecycle | Reschedule preserves task identity, spacing/window, reminder generation | NOT RUN |
| CCP-T50 | Lifecycle | Cancelled/superseded plans retain completed history | NOT RUN |
| CCP-T51 | Auth | Anonymous denied all new data endpoints | NOT RUN |
| CCP-T52 | Auth | EXPERT denied operational path before metadata existence | NOT RUN |
| CCP-T53 | Auth | OWNER cannot override Farm or access foreign Zone/plan/task/cycle | NOT RUN |
| CCP-T54 | Auth | ADMIN requires explicit Farm; Zone relation rechecked | NOT RUN |
| CCP-T55 | Auth | Account disabled/owner transfer denies queued read/send/operation | NOT RUN |
| CCP-T56 | Auth | Prompt injection cannot mutate rules/plans/permissions or activate | NOT RUN |
| CCP-T57 | Reminder | Old hardAlerts/agenticAlerts flags unchanged; care consent default OFF | NOT RUN |
| CCP-T58 | Reminder | No fabricated Alert or common-channel fallback | NOT RUN |
| CCP-T59 | Reminder | Opt-in/current binding/scope/task rechecked before send | NOT RUN |
| CCP-T60 | Reminder | Disconnect/relink/version race suppresses stale target | NOT RUN |
| CCP-T61 | Reminder | Provider accepted then timeout records UNKNOWN, no blind resend | NOT RUN |
| CCP-T62 | Reminder | Restart/two workers use fencing and unique logical delivery key | NOT RUN |
| CCP-T63 | FE | Farm context retained across calendar/Zone/assistant/deep link | NOT RUN |
| CCP-T64 | FE | Delayed responses after actor/Farm/Zone switch cannot replace current state | NOT RUN |
| CCP-T65 | FE | 409/stale draft preserves edits, requires fresh explicit acceptance | NOT RUN |
| CCP-T66 | FE | Unknown command prevents editing/resubmission under new UUID | NOT RUN |
| CCP-T67 | FE | Product/nutrient/time/basis labels and technical disclosure readable | NOT RUN |
| CCP-T68 | FE | All14 surfaces desktop/mobile light/dark VI/EN keyboard/200percent zoom | NOT RUN |
| CCP-T69 | Migration | Explicit refusal C0 never run; implementation migration fresh/upgrade guard probes | NOT RUN |
| CCP-T70 | Migration | Actual runtime role/pooler grants and managed guards enforced | NOT RUN |
| CCP-T71 | Rollback | OFF before writes preserves old functions; no startup DDL/providers | NOT RUN |
| CCP-T72 | Rollback | After first managed write compatible rollback/forward fix retains invariants | NOT RUN |
| CCP-T73 | Performance | Bounded scoped pagination and FK/due indexes; no N+1 or omitted ledger pages | NOT RUN |
| CCP-T74 | Regression | Existing MQTT/IoTLab/source/alert/import/chat/notification flows unchanged | NOT RUN |
| CCP-T75 | Agronomy | Real expert rule/product label/site applicability reviewed separately | NOT RUN |
| CCP-T76 | Acceptance | Synthetic pilot verifies workflow only; field efficacy/AI accuracy not inferred | NOT RUN |
