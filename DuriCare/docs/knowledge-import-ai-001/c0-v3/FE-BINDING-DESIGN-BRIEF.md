# FE binding and complete Stitch brief — proposed, no design approval

CODEX_BE supplies contract; STITCH designs all surfaces; ANTIGRAVITY_FE
implements only the HUMAN-approved exact design packet. No existing FE source
is modified/copied by C0. Initial FE5442d3a advanced during C0: HUMAN merged origin taskb4a4997
via PR31; chosen FE baseline728bee149b14b683cfba9044a4444b56f566ffa3.
Merged src matches taskhead; preserve those existing origin forms. Do not delete origin validation to
make AI import convenient. No Stitch generation/publication or FE coding here.

## Binding and local editor apply
Keep KnowledgeImportPage upload/manual editor/confirm routes. Add a dedicated
useImportAiSuggestions state controller and typed API/types only after approval;
reuse client auth/error handling. No token in DTO/storage. Get owned capabilities
and map after preview; provider calls only explicit consent+submit. Freeze
create operationId/body and persisted recovery key before POST; poll GET every
5s while visible (max60reads/job), stop/backoff on429/503, pause when hidden,
on reopen do one readback, never autoPOSTnewUUID. Do not manufacture %progress.
Retry with same UUID/body after uncertain POST only; unknown provider state
requires explicit finite recovery, no new model job shortcut.

UI auth generation uses validated user/session state. Switch actor/import/map
increments generation, closes/discards apply UI and fences prior responses.
Persist recoverable editor buffer only after explicit browser-storage opt-in;
see retention/storage-failure limits. Restore requires reauth + owned READY
preview+hash; stale content view read-only until manual review, not autoapply.

Result review keeps server originalExcerpt/locator/spans read-only while editing
suggested title/topic/stage and separate notes. Server null topic blocks confirm
until human chooses; null stage remains valid. Mark every suggestion unreviewed
initially. Multi-select only valid suggestions. Selecting all never includes
blocked table/oversize/invalid suggestions. Source highlighting uses exact UTF16
spans against the owned extraction; no model page number or HTML injection.

Apply opens a diff dialog with APPEND default or REPLACE_SELECTED with named
editor keys and explicit confirmation. Follow EDITOR-CAS-PROTOCOL.md for every
durable mutation: freeze expected persisted epoch/instance/version/hash, prepare
candidate/result hash outside IndexedDB, then in ONE readwrite transaction read
persisted scope+buffer+journal, compare expected pins, write version+1 buffer and
ledger. Show success only on complete. A tab-local reducer cannot authorize a
stale persisted write. No network/WebCrypto await inside transaction. Autosave,
undo/redo, manual edits and conflict merge follow same protocol; loser retains
unsaved content and requires explicit reconciliation. Replay syncs current buffer
without putting old snapshot; never force-overwrite the winning tab.
Fresh owned result GET before prepare proves current server eligibility only;
local/persisted checks fence editor changes. Same-actor token refresh updates
request generation and reauths GET without a new AI job/result invalidation.
Logout/actor switch/TTL follow scopeEpoch rules; memory-only opt-in has separate
tab instance and no shared-durable promise. Existing confirm remains authority.

Copy EXACT_SPAN fields only if excerpt/content/locator remain exactly server
reconstructed; edits/split/merge follow existing import editor invalidation and
provenance rules. Never retain EXACT_SPAN after content changed. After apply,
clear reviewConfirmed and frozen confirm request, preserve manually entered
origin facts but invalidate any content-bound confirmation/review hash. Do not
set Tier, declarationConfirmed, displayAuthorized, checkedOrigin or expert checks.
Apply only affects buffer. Confirm uses unchanged import endpoint and draft
validation/origin; missing origin input may still permit incomplete DRAFT per
existing contract but cannot bypass submission/publication checks.

## Visual references and tokens
Required baseline surfaces: current import page/upload/extraction panel/chunk
editor/confirm/session recovery and pending origin declaration components.
C0 records source paths/hashes, not claimed approved screen IDs. Stitch must
inventory existing approved CTU design exports and obtain exact project/screen
IDs plus HTML/assets/hashes for the following board before FE implementation.
Any missing reference is a design gate, never a guessed green CTA/gradient.
Use existing CTU blue CTA, shell/sidebar active+hover, typography/radius/spacing
and badge geometry. No new decorative dashboard/glassmorphism/brand palette.
Desktop reference1440px, mobile375px and actual shell content widths; light/dark
and VI/EN. Long filenames/titles/locators/table excerpts and200%zoom covered.
Touch targets≥44px, keyboard/focus-visible, labeled controls/live regions;
reduced motion removes nonessential transitions; explicit scroll/focus plan.

## Full surface/state map (design IDs intentionally NOT YET ASSIGNED)
| ID | Surface/component | Controls and validation | Required state/focus/scroll |
| --- | --- | --- | --- |
| UI-A01 | Existing preview AI entry | Secondary Gợi ý bằng AI beside manual editor controls; manual primary unchanged | enabled/disabled/loading/readiness error, readable TTL; no auto-call |
| UI-A02 | Scope selector form | whole document or contiguous block interval; exact scope limit and omitted content | empty/oversize/table/invalid boundary, keyboard selection, source scroll |
| UI-A03 | Provider/privacy review modal | DeepSeek, exact sent text, selection count, explicit unchecked consent | confirm disabled until valid consent; back retains scope; return focus |
| UI-B01 | Job panel/status banner | phase, elapsed time, remaining preview validity; close/reopen/cancel | queued/running/retry/unknown, no fake percent, aria-live polite |
| UI-B02 | Recovery drawer | same retained operation lookup, finite same-body retry only |404nonterminal, network error, auth refresh/expiry, storage unavailable; no duplicate calls |
| UI-B03 | Cancel confirmation | different copy before/after possible dispatch; manual continue | busy/version conflict/late response, no false no-charge promise |
| UI-C01 | Suggestion/source review | desktop source left+suggestions right; mobile Source/Suggestions tabs | exact highlight, source-bound scroll, no squeezed two columns |
| UI-C02 | Suggestion editor card | editable title/topic/stage, short rationale, flags, selected checkbox | null topic, nullable stage, invalid/blocked suggestion, long text |
| UI-C03 | Bulk select/selection footer | select valid/reviewed items, count, Apply button | max20/combined chunk limits; keyboard; mobile action placement pinned in approved design |
| UI-C04 | Source context/details | physical page vs printed page notice, continuation/table warnings | multi-page/columns/scan missing context and out-of-scope content |
| UI-D01 | Apply diff modal | APPEND default / REPLACE_SELECTED, exact affected chunk keys | manual edits preserved, explicit replacement, stale generation/result conflict |
| UI-D02 | Post-apply editor | manual chunks retained, new suggestions labeled draft/unreviewed | undo/local snapshot, review checkbox reset, origin confirmations invalidated |
| UI-D03 | Existing confirm modal | unchanged draft validation, origin checks from approved FE origin dependency |400/409/410/timeout recoverable confirm; never autosubmit |
| UI-E01 | No suggestions panel | explain exact processed scope, manual continue | no fabricated chunks or generalized agricultural advice |
| UI-E02 | AI error state | provider429/5xx, schema invalid, attempt budget, unknown | local form retained; safe error; support details collapsed |
| UI-E03 | Stale/expired/consumed state | read-only digest info, no apply, manual recovery path | late completion after preview invalidation, no TTL extension |
| UI-E04 | Permission/session state | sign-in/reload status, no cross-actor content | same-actor refresh reauths GET without new job; actor switch fences result; no sensitive error detail |
| UI-F01 | Browser storage consent/error | opt-in local draft saving, data/expiry disclosure | quota denied/memory-only warning, no silent persistence assumption |
| UI-F02 | Leave/reload/actor-switch confirm | preserve/export manual edits only by explicit user action | dirty/clean/busy/outcome-unknown, never autoaccept leave warning |
| UI-F03 | Old result details | nonapplicable summary, why stale, no reuse key | source changed, auth changed, expired, purged content |
| UI-F04 | Existing upload/session picker | formats/TTL unchanged; AI jobs attached only to owned preview | navigation/back/direct URL/reload; scope never borrows another preview |

Each UI-A01..F04 board cell needs desktop/mobile light/dark VI/EN references
or explicit reused-component variant mapping, normal/loading/empty/error/
validation/recovery screenshots and keyboard/focus expectations. Main page
alone cannot satisfy design completeness. State coverage sheet must bind
exact APIs and fixture states, screen IDs, HTML/assets and approval hash.
Native browser permission/login prompts are operator actions, not fake designs.
No actual screen IDs/design files/visual fidelity results are invented here.

## FE dependency acceptance
FE-RAG-ORIGIN-002 adds origin form/validation/import-confirm binding and review/
public preview fields; initial main lacked that caller wiring, but HUMAN merged PR31 during this
investigation. Current chosen main728bee149 has it, and src matches taskhead.
AI must work with that integrated origin form; merge alone is not deployed UI
acceptance or approval of this new AI contract. Existing split/merge edits can invalidate source
bindings; AI additions must not copy its source spans blindly across modified
content. No worktree cherry-pick or validation bypass is authorized by this C0.
