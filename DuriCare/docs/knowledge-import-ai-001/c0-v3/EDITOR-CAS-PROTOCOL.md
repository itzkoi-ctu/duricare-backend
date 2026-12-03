# KIA-EDITOR-CAS-1 — one shared recoverable buffer, no blind tab writes

Proposed protocol closes review F2. Same actor/import/extraction may be opened in
two tabs, but persistence is a single versioned editor buffer, not tab-local
authority. Existing manual flow without the new persistence is unchanged. New
AI editor saves/apply/undo must all follow this protocol when persistence chosen.

## Records and identity
IndexedDB database version fixed in implementation proposal; stores editorScopes,
editorBuffers and editorMutations are created in one upgrade (blocked upgrades
show a reload/close-other-tabs prompt; no silent fallback deleting existing DB).
Keys use stable server actor ID + import UUID + extractionIdentityHash/blockMapHash.
Never key by bearer/jti; refresh token rotation does not create another buffer.
editorScopes actor row: scopeEpoch UUID and writable boolean (no single preview
TTL on this actor row; each buffer uses its own preview expiry). One shared
editorBuffers row: bufferInstance UUID, persistedVersion safe integer, canonical
bufferHash, payload(metadata/chunks/notes/bindings/origin), expiresAt. Mutation
row key(scope,mutationUUID): requestHash, kind, priorVersion/hash, committedVersion/
hash, bufferInstance and scopeEpoch. No keys/tokens/raw binary persisted.
ScopeEpoch and instance UUID prevent stale-tab resurrection after purge/logout;
version alone restarting at0 is not sufficient. Different actor/import/map never
shares a buffer. Aggregate content+ledger budget remains2MiB/preview,3previews/actor;
on exhaustion pause persistence, preserve unsaved memory and explain limits. No
silent ledger eviction that could make an old applyUUID reusable.

## All writes use the same compare/read/write transaction
1. Outside IndexedDB: check current validated actor/import/extraction and TTL;
   flush pending local edit intent as required; freeze immutable candidate payload,
   expected(scopeEpoch,bufferInstance,persistedVersion,bufferHash), mutationUUID,
   operation kind and local UI generation. Compute KIA-CANON-2 buffer/request
   digest outside transaction. For AI apply, do network GET eligibility and show
   append/replace diff BEFORE transaction; retain its result/map/selection pins.
   Never await fetch, WebCrypto, timer, modal or user input inside an IDB transaction.
2. Open ONE `readwrite` transaction spanning ALL three stores. Within its request
   callbacks read the persisted actor scope, buffer row and mutation record. No
   separate readonly preflight transaction substitutes for this read. IndexedDB
   serializes overlapping readwrite scopes across same-origin connections; thus
   the second writer reads the first committed value, then must compare it.
3. Recheck writable scopeEpoch, nonexpired TTL, bufferInstance and current local
   auth/UI generation. A known mutationUUID with the exact requestHash is a replay:
   do not apply it again; read/sync the CURRENT persisted buffer rather than put
   a historical payload. SameUUID/differenthash is conflict. Otherwise require
   expectedVersion AND expectedHash equal persistedVersion/hash. New buffer is
   add-if-absent seeded with an instance UUID in THIS transaction, no blind put.
4. On match, write candidate buffer with version=previous+1 (overflow blocks),
   corresponding immutable mutation ledger and consented metadata in this SAME
   transaction. Buffer update, origin/review invalidation and ledger are atomic.
   On mismatch abort all stores, no overwrite. A correct own-tab reducer check
   cannot override a failed persisted compare.
5. Show durable success/update committed reducer baseline ONLY after transaction
   `complete`, never request `success`. Quota/error/abort keeps pending memory
   changes marked UNSAVED. If outcome unclear after tab/process failure, reopen
   read scope+mutationUUID+current buffer; exact journal hit proves commit without
   applying twice. Browser/storage eviction/crash durability is not a backup promise.
   If a new in-tab edit happens after prepare, invalidate that prepared action;
   handle older successful save as prior version, leaving newer edits unsaved.

Autosave, manual chunk/metadata/origin edit save, AI apply, undo, redo, restore-
replacement and explicit conflict merge ALL use this same protocol with fresh
mutation UUIDs and exact expected persisted pins. Undo is a new committed version,
not overwriting version with an old snapshot. Serial queue per tab helps order
events but is not cross-tab correctness. Version/hash cache must update on commit.
On conflict loser retains local unsaved text, displays both versions, offers reload
or user-reviewed merge; merge starts from fresh persisted version and retries CAS
once explicitly. No auto-rebase/last-writer-wins/force-put or newUUID blind retry.
No lost keystroke guarantee on tab close with unsaved edits; disclose UNSAVED state.

BroadcastChannel/storage events may inform other tabs of a commit/signout, and
Web Locks may reduce contention. Neither is the authority; missing messages and
no Web Locks support must still pass persisted CAS tests. Read-only restore may
race with a new commit; the next write then conflicts instead of overwriting it.

## Apply and authentication/TTL boundaries
AI apply additionally compares resultHash/selectionHash and local editor version
to the displayed diff at prepare time. Fresh server GET grants no DB transaction
over browser state; commit checks local generation/expiry/persisted pins. Existing
server confirm still rechecks READY preview/ownership/origin and source binding.
If edit occurs before apply, prepare a new diff and explicit choice, no overwrite.
Preserve manual chunks/notes, append default; replacements target named keys.

Token refresh for SAME actor/current eligible role increments network-response
generation but does not invalidate persisted version, source binding or result.
Retry a failed authenticated GET after normal refresh, same job ID, no newPOST.
On logout/actor switch, clear local UI immediately; schedule one IDB readwrite
transaction that sets old actor scope writable=false, rotates scopeEpoch, clears
plaintext buffers/ledgers. A stale tab holding old epoch cannot re-create rows.
If cleanup/storage unavailable, do not claim cross-tab wipe; block restoration,
show cleanup warning and retry boundedly when storage recovers. New authenticated
restore creates a new scopeEpoch only after reauth/current ownership readback;
old stale tabs remain fenced. No promise to erase plaintext in another process's
already-open RAM or detect logout on server without a report.
TTL is each buffer's original preview expiry; expired buffer denies restore/write immediately;
cleanup may occur next app start. Opt-in memory-only mode has a tab-specific
editorInstance UUID and no shared persistent writes/restore/cross-tab-sync claim.
Transition back to durable mode requires explicit choose/reconcile existing shared
buffer, never auto-put memory over it. No memory-only reload durability claim.

Acceptance KIA-T23a..h and T24a..c use TWO actual same-origin pages and real
IndexedDB, with barriers at persisted read/commit and failures/reload. C0 protocol
examples are not execution results. Reference: W3C IndexedDB3 transaction lifecycle/
scheduling https://www.w3.org/TR/IndexedDB-3/ (working draft; not browser proof).
