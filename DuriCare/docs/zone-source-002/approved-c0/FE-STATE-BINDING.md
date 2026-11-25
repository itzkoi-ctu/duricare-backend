# FE binding, complete surface inventory and design gate

No frontend implementation. Existing SourceStreamDrawer.tsx + farmVisual.ts at
6fad89edc595dc4e036c9399a2bb61e47cadf0b0 are reuse anchors; FE-FARM-SETUP-001
candidate is untouched and not a dependency. No approved ZONE-SOURCE Stitch
screens exist. All rows below need desktop/mobile visual design and HUMAN
approval AFTER C0. This is a mapped component/state board, not visual approval.
Load E:/CTU/LuanVan/UI-DESIGN-FIDELITY-POLICY.md and exact shared record.

| ID/surface | Fields, API and role | Action/validation/state | Refresh and desktop/mobile implications |
| --- | --- | --- | --- |
| UI01 Zone source panel | Zone ID/code/Farm, logical Sensor IDs/type/unit; existing sensor GET + new status; ADMIN/own OWNER | No inferred default Sensor by index; loading/empty/read failure independently; 0 Zones belongs existing Farm empty state | Reuse FARM-VIS/Zone context; desktop drawer vs mobile full-height panel to design; retain exact code in context |
| UI02 Current source cards | Current assignment ID/version/time, public source labels, capability, state, age | Separate multiple sources per Sensor; no single exclusive/source-priority badge; error is unavailable, not no data | Status refresh after every successful/historical command; long identifiers wrap, no horizontal phone clipping |
| UI03 Provider/node/stream picker | Existing provider/stream inventory/detail, new node GET; ADMIN only | Bounded Load more; filters reset cursor/selection; retired excluded default; detail not reservation; registry-only clearly unavailable for live assignment | Desktop grouped filters/table; mobile stacked controls; keyboard search is local/filter API, never provider probe |
| UI04 Selected source detail | Provider/node/stream identities, type, exact topic contract, latest closed version; ADMIN | Show compatibility and transport limits; must finish detail loading before confirmation; source changed/retired disables submit | Detail refresh on submit preparation; disclosure defaults chosen in Stitch, not inherited accidentally |
| UI05 Register node form | Existing provider selector, STATION or metadata DEVICE, externalId, optional displayName, reason | REGISTER_NODE command; NUL/surrogate/control/blank/length errors; DEVICE registration cannot claim physical verification | On201/replay recover exact resource then refresh inventory; mobile keyboard/scroll/focus error field |
| UI06 Register stream form | providerId, existing nodeId or exact MQTT topic, externalId,sensorType,reason | REGISTER_STREAM; server namespace, no editable configRef/credential; IoTLab station/raw-ID rules; MQTT metric can remain registry-only | Success does not auto-assign/poll; preserve node if stream fails; own operation IDs per step, never recreate node automatically |
| UI07 Assign/configure form | exact Sensor, selected stream/detail, latest ID/version/state, unit/external expectation/topic/reason | ASSIGN command; default reactivatePolling=false; same-stream config only; no stealing. IoTLab exact existing mapping selection and version, explicit bindIfUnbound; no mapping-creation form | Refresh status/detail/history. Desktop side-by-side review; phone one-column, primary action reachable without hiding warning |
| UI08 Replace form | old exact assignment/stream/version and new stream latest ID/version/state, Sensor, full config/reason | REPLACE command; explicitly name one old row, preserve others; stale/deleted/retired conflict; no exclusive-all-source copy | Before/after cards, explicit confirmation; mobile ordered old→new summary; do not chain two legacy writes |
| UI09 Stop confirmation | selected assignment and transport effect, reason | DISABLE command; MQTT mandatory legacy-continues warning; IoTLab in-flight/previous commits warning; retired close allowed; never device/broker stop | Refresh selected status/history/mapping summary; cancel performs zero writes; focus return to invoking button |
| UI10 Assignment history | new paged zone/Sensor history, original periods; ADMIN or scoped OWNER | Open/closed distinct; select historical row evidence; old close audit UNAVAILABLE; never reconstruct from matching names | Stable ID keyset, live-view explanation; mobile timeline/cards to design; long reasons ADMIN only, full expansion |
| UI11 Recording evidence | exact assignment tuple, readingId, measure/process/accepted timestamps, basis, algorithm/age | NEVER_RECORDED vs RECORDED_OLD vs UNAVAILABLE; no ONLINE or HTTP success inference; show prior-assignment evidence only in history | Read-only refresh explicit, no MQTT/provider test button; labels and timezones accessible desktop/mobile |
| UI12 Loading/empty/error/permission | Per-domain spinner/skeleton/empty/503/401/403/404 | Auth loss preserves harmless pending intent, re-login not false success; disabled schema no automatic migration; OWNER no global selectors | One failed domain must not erase healthy Sensor list; skeleton and retry touch/keyboard targets require design |
| UI13 Conflict review | 409 with current detail/status fetched separately | Preserve edit; show stale old vs new state; no automatic merge/version+1 guess; explicit new intent gets fresh UUID only after resolved | Refresh both streams/mapping + history; direct URL/Back/context switch cancels stale response ownership |
| UI14 Timeout/recovery | operation UUID + immutable canonical body and actor/scope | GET actor-private receipt;404 pending uncertainty,200 historical; exact same body retry allowed by operator/user; no automatic fresh key or mutation retry | Refresh current state separately; retain scoped harmless draft in sessionStorage; clear at logout/account switch; never token/config/password persistence |
| UI15 OWNER read-only | UI01/02/10/11 public scoped rows only | No register/assign/replace/disable/global registry; absence of actions is not backend auth; foreign403 | Same readable labels without confidential topics/external metadata; desktop/mobile permission states |

Every submit has explicit busy guard and cancel/back behavior. Scope key includes
actor + Zone ID + code + Sensor ID + form instance; late responses cannot change
another Farm, current form or close it. Pending command context stays bound to
original target even when user navigates away. Operation200 after navigation is
not applied to the newly displayed target. No stored credentials. Receipt is a
historical result; refresh status separately before rendering “current”.

## Sequence/state board

```mermaid
stateDiagram-v2
 [*] --> Loading
 Loading --> ReadOnly: OWNER scope allowed
 Loading --> Inventory: ADMIN scope allowed
 Inventory --> RegisterMetadata
 RegisterMetadata --> Inventory: resource receipt recovered
 Inventory --> ReviewAssign
 Inventory --> ReviewReplace
 Inventory --> ReviewDisable
 ReviewAssign --> Pending: one command + UUID
 ReviewReplace --> Pending: one command + UUID
 ReviewDisable --> Pending: one command + UUID
 Pending --> Uncertain: timeout / lost response / retryable503
 Uncertain --> Uncertain: receipt404
 Uncertain --> HistoricalResult: exact receipt200
 Pending --> HistoricalResult: committed201 or replay200
 Pending --> Conflict:409
 Conflict --> Inventory: refresh and explicit decision
 HistoricalResult --> Inventory: separate current-state refresh
```

## Visual handoff checklist — NOT YET DESIGNED

For UI01–UI15 provide approved Stitch project/screen IDs, desktop/mobile HTML
and screenshot files/hashes, related modal/drawer/component variants, exact
shell/sidebar, button placement/grouping, colors, typography, spacing, borders,
badge geometry, disclosure defaults and focus/scroll states. Preserve existing
approved FARM-VIS layout/OWNER/EXPERT surfaces. No visual departure by this C0.
Test same viewport/theme/fixture; long topics/external IDs/reasons, 44px targets
where approved, visible permission/error states, no clipped labels. Actual
desktop/mobile screenshots, browser behavior and fidelity are NOT RUN.
After C0 approval: Stitch → HUMAN visual approval → Antigravity implementation.

## C0-v2 concurrency outcome binding

UI07/08/09 and UI13 retain explicit selected source/Sensor and request identity.
The shared backend admission protocol serializes new and legacy mutation paths;
no selector becomes a reservation. An ambiguity409 preserves the edit, reloads
current sources/details and asks for an explicit selection; do not disable an
unselected source, retry with version+1 or call an older endpoint to bypass the
conflict. Bounded busy/timeout retains uncertainty and same UUID/body recovery.
Display user-facing conflict/busy language, not SQL/lock/JWT internals. Multiple
legitimate sources per Sensor remain a normal card/list state. No new visual
surface or approved Stitch design is inferred from this contract remediation.
