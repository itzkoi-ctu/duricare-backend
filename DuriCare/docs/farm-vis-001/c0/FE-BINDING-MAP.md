# FARM-VIS-001 FE binding and complete flow map

PROPOSED C0-v2 backend handoff; no FE implementation or visual approval. Source packet
`farm-vis-001-design`, exact hash inventory in BASELINE.json/SOURCE-READING.json.
Project 12367919978060270881, screens desktop ba0ea3c0714846a591445a3eabe19ce1;
mobile 4276c070c3e5412ebbcb8500898e41b8; forms-desktop 3b74f8b9a9794181aef367906c156081;
forms-mobile 09adbdb3fa274661bc5a6cfe0622a055. Local cleaned HTML/PNG are proposal
references; *.stitch.* is provenance, not a competing implementation requirement.

| Surface / flow | Desktop / mobile reference | Real binding / recovery |
| --- | --- | --- |
| Farm selection and overview | desktop.html / mobile.html | ADMIN existing farm list; OWNER auth farmId and scoped LayoutView header; invalidate pending old-Farm reads |
| Diagram and selected Zone inspector | desktop.html / mobile.html screen1 | LayoutView current Zone IDs; latest metrics/alerts existing scoped APIs with real timestamps; no “normal” from a single moisture reading |
| List alternative / Zone detail navigation | desktop lower list / mobile list tab | Existing Zone DTO and approved detail page; preserve stable numeric IDs/code encoding/Farm context |
| Edit layout / position form | forms-desktop editor / forms-mobile edit board | Integer grid↔percent display without physical-area conversion; snapshot PUT and exact operation recovery |
| Create Zone dialog / full-screen form | forms-desktop add / forms-mobile add | Existing7 ZoneRequest fields; ADMIN only; no tree count/depth; date null behavior preserved |
| Edit Zone dialog / full-screen form | forms-desktop edit / forms-mobile edit | Same request; prefill variety/date from ADMIN tree detail; code and Farm locked under proposed coordination gate, metadata saves keep growth stage |
| Source drawer / sheet | forms-desktop source / forms-mobile source | Existing own-Zone assignments/sensors; distinguish current vs effectiveTo history; no physical identity claim |
| Source selection and confirmation | forms-desktop replace / forms-mobile variant | New ADMIN paged registry; latestAssignmentVersion, exact sensor type/unit/topic; explicit reason; reactivatePolling default false |
| Unsaved changes dialog | forms-desktop discard / forms-mobile sheet | Keep editing primary; discard outline-danger; no close/discard as successful save while request outcome unknown |
| Loading/empty/missing metrics/error 403 | both forms boards edge panels | Distinguish absent layout vs no Zones vs unplaced vs 403/503; retry performs actual authorized request |
| Conflict 409 and timeout | both forms boards recovery panels | Retain draft; fetch catalog/version; exact UUID receipt readback; do not blindly auto-resubmit changed body |
| OWNER view | same screens read-only | No layout/Zone/source mutation actions, no global registry loading; existing unrelated OWNER growth-stage API not expanded or removed |
| Shell, focus, scroll and child detail | existing approved shell/detail, both form boards | Reuse logo/navigation; explicit native browser keyboard/date-picker behaviors; do not redesign shell/detail in BE task |

New FARM-VIS version tokens (`version`, `expectedVersion`, `appliedVersion`) are
canonical decimal strings, including "0"/"1" and values above JS safe-integer range.
Keep the exact text in state, pending operation bodies, receipts and equality checks;
never Number/parseInt/float conversion or numeric JSON output. BigInt may compare tokens
but must be stringified as canonical text before JSON serialization. Snapshot/receipt
projection identity still determines whether a result can update the current editor.
Legacy/source `latestAssignmentVersion` and AssignmentRequest.expectedVersion keep
their existing numeric contract; do not apply a global version coercion helper.
Saves continue beyond the former 1,000-operation threshold. Only technical BIGINT
exhaustion returns FV_VERSION_EXHAUSTED; no resetting version/UUID/history to bypass it.
Receipt history is retained; storage growth is an operator concern, not a new UI quota.

Each form must bind required inputs, per-field errors, submit/cancel disabled state,
busy double-submit guard, error retry, conflict handling, focus trap/return and
independent body/footer scrolling. Canvas/new-Zone updates and source callbacks
must use abort/generation guards when Farm/Zone/modal selection changes; never
apply a stale response to a newly selected target.

Design fidelity checklist to carry into FE prompt after approval: desktop 1440,
mobile 375/390 with actual shell; preserve columns, inspector/card order, action
position/grouping and primary/secondary hierarchy. Source disclosure closed by
default on mobile. Board rules: badges 26px/radius 6, body 14px/22px, mobile inputs 16px,
touch actions>=44px; primary mobile action above cancel; safe areas/reduced motion.
Pin screenshot/HTML hashes from the design manifest. Compare same viewport/theme/
fixture and relevant geometry; class-string tests alone are insufficient.
Exact screen resources and artifact SHA-256 values are retained in SOURCE-READING.json,
not inferred from screenshot filenames. Current proposal palette includes primary
#004489, background #f8f9ff, white cards and Inter; do not substitute the shell/logo
from Stitch for the existing approved application shell. Read actual cleaned HTML
per component: board body 14/22 differs from the main screen's body-md14/20 token.
This is a named typography mapping distinction to review, not permission to globally
flatten both to one value. Action positions/groups must be pinned to each selected
board/screen after HUMAN visual approval; C0 does not grant that approval.

Named design/contract gaps requiring HUMAN review:

1. Unit ha in mock is unproven: areaUnit=null with neutral label until separately
   confirmed; no backend conversion. This is a visible proposed binding change.
2. Edit code/Farm are locked by D05 in this MVP; used-route rename workflow and
   coordinated firmware/broker changes remain gated. Don't claim mock's editable
   MQTT field is implemented by renaming Zone.code.
3. Replacement can be a nonexclusive stream assignment; no atomic “only source”
   swap exists. Display assignment/disable separately and actual intermediate gap.
4. Dark theme, real iPhone/keyboard, focus geometry, long labels/URLs, mobile board
   variants and shell mapping are NOT RUN; prior static render QA is not app QA.
5. Legacy Zone CRUD has no metadata version/idempotency and some generic errors.
   A layout receipt must not be reused as proof of a Zone metadata/source mutation.
6. Registry-only stream means no verified acquisition adapter; topology/credentials/
   provider coverage cannot be inferred from a selector option.

No new frontend commit, screen edit, screenshot render or role bypass in C0.
