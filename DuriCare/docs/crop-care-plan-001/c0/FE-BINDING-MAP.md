# Proposed frontend surfaces and state binding

Use approved CTU style, existing shell, Farm selector, VI/EN, theme and accessible controls. New routes proposed /care?farmId=&zoneId=, /care/plans/{id}?farmId=&zoneId=. Entry from Zone detail and assistant read-only action suggestion retains exact Farm/Zone context. Existing /zones/:zoneCode, /agent, /settings/notifications remain. No changes to other tasks' source.

| Surface | Required states and binding |
|---|---|
| CC-UI01 Zone calendar/list | Loading/empty/error/retry; date/Zone filters; future vs actual separate; scoped pagination |
| CC-UI02 cohort/profile | Actual count, dates/stage/variety; representative Tree disclaimer; heterogeneous/missing evidence blocks numeric path |
| CC-UI03 cycle reconciliation | Completed baseline versus reservations; unknown history blocks; show old notes without extracting fake amounts |
| CC-UI04 create/manual plan | Work type/title/date; no AI required; dates within approved bounds |
| CC-UI05 fertilizer input | Eligible rule and recipe, actual label evidence; no arbitrary LLM formula |
| CC-UI06 draft review | Per-tree versus total, product versus nutrient, period versus event, source/version and assumptions; no auto-approve checkbox |
| CC-UI07 acceptance | Show exact draft hash/version internally; one human action; conflict refresh requires rereview |
| CC-UI08 daily detail | As-of/expiry, forecast/model vs field, REVIEW/HOLD reasons; no green safety guarantee |
| CC-UI09 task change | Reschedule/skip/cancel confirmation; no silent adjustment or completed-task deletion |
| CC-UI10 record actual | Planned/actual comparison, performed date, actual products/count; over-budget truthful warning |
| CC-UI11 correction/history | Append-only correction, original history visible, actor/time; managed log link |
| CC-UI12 timeout/recovery | Unknown receipt vs current state split, same command retry, 404 inconclusive, no new UUID to escape outcome |
| CC-UI13 reminders | Separate careReminders opt-in; current verified private binding; HARD/AGENTIC unchanged |
| CC-UI14 permissions/withdrawal | EXPERT hidden/denied; OWNER own Farm; sources withdrawn/context stale suspend numeric advice |

Each surface desktop1440x1000/mobile375x844, light/dark, VI/EN; normal/loading/empty/validation/403/409/503; long names, keyboard/focus/scroll/200%zoom. Newly touched controls44px, mobile input font16px. No UUID dump in main reading flow; technical details in disclosure. Show synthetic/unknown/mixed provenance consistently, not only on soil cards.

API decimals and versions remain strings; use BigInt only for compare/validation, never Number conversion for IDs >JS safe integer. No JS floating arithmetic to replace authoritative dose. Render backend calculated products/nutrients with locale formatting only. Never infer success from optimistic UI/version+1. Active plan, future task, completed actual and Telegram delivery statuses remain independent.

All async reads fenced actor+Farm+Zone+view generation; discard late responses and clear private cache on logout/actor change. Form draft retains user edits across validation/network errors. Unknown operation disables edits of the submitted command until readback; after resolved stale-context conflict user can start a new reviewed command. No silent background acceptance.

Stitch design and screenshots have not been produced by C0. Use STITCH-DESIGN-BRIEF.md only after contract approval, then stop for design approval before FE coding.
