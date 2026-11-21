# FARM-VIS-001-CLOSURE — scoped TEST API, SQL and UI PASS

Evidence ID: EVD-FARM-VIS-001-CLOSURE-20261121-TAIL-COMPLETED. This successor report supplements the sealed preparation report without rewriting its historical results, normative packet or approval records.

## Actual execution

HUMAN/operator executed the explicitly approved five-request continuation. Independent read-only SSH receipt verification at 2026-11-21 15:09:46 UTC (22:09:46 Asia/Bangkok) confirmed:

| Step | HTTP | Result |
| --- | ---: | --- |
| Assigned source history | 200 | PASS — exact assignment identity; only JDBC timestamp precision canonicalized |
| Close stream 1 assignment with version 1 | 204 | PASS |
| Closed stream detail | 200 | PASS — no current assignment; latest version remains 1; REGISTRY_ONLY |
| Closed source history | 200 | PASS — original assignment 1 retained and closed |
| Final Farm 4 layout | 200 | PASS — version 6, original items unchanged, fixture zone 10 unplaced |

Assignment 1 is farm 4 / zone 10 / sensor 23 / stream 1 / version 1. Its effectiveFrom is `2026-11-21T13:13:40.764324Z` and effectiveTo is `2026-11-21T15:01:40.563189Z`. History was retained; the record was not deleted. This proves metadata assignment/closure, not physical telemetry or publisher authentication.

The five requests completed within the separate approved 300-second continuation window. Total accounted controlled application requests are 103. No retry, reset, replay, creation, layout write, backend restart or old-window renewal occurred in the continuation. The verifier itself issued zero application HTTP requests and zero SQL statements.

Original runner: 41 HTTP steps with expected statuses, then stopped on the timestamp comparison defect described in DIAGNOSIS.md. It is not reclassified as an originally passing runner. The precision correction was tested separately, and the five remaining operations were completed by a distinct child execution. Earlier failed probes and deadlines remain historical evidence.

## Configuration and evidence binding

The current read-only check confirmed source metadata ON and scoped writer OFF, the unchanged deployed image `sha256:3a748462e0f2767489b08ed9e1de6e1de5d32d2cac39b15a069e462229f9d9e1`, unchanged protected runtime settings/mounts and enabled env-file hash. No migration, source switch or legacy uniqueness removal was performed.

- Parent v5 record: `bf21b680afe8e7d86095f11cc4af7b835db93ed5094972250444f656e53ce207`.
- Parent stopped ledger, unchanged: `7c13fb28672e5183ebb4fc560f20ebdce85b666d2a9c4a5d2a69512e774359a1`.
- Approved continuation record: `66b6f238db3b8e09f5b044fe44a927b7cf7587ba6999b98d0fdcde5edbff6255`.
- Completed child ledger: `7447b8571bb8467879a57d2ef8c40ea51935c1b713b69b81a872edc9c1678b33`.
- Actual structured receipts and file hashes: ACTUAL-TAIL-RECEIPTS.json.
- Read-only verification transport: COMPLETED-TAIL-READONLY-SSH.json and VERIFY-COMPLETED-TAIL-READONLY.py.

No credential/token was collected by the verifier or written in the local report.

## Checks and remaining gates

| Check | Status | Scope |
| --- | --- | --- |
| Actual five-request TEST continuation | PASS | Five expected HTTP results and final semantic assertions, independently recomputed |
| Precision/completion offline tests | PASS | 21 passed, 0 failed, 0 skipped in the prior preparation turn; not rerun after live execution |
| PostgreSQL/JDBC precision proof | PASS, historical | Five disposable round-trips in prior preparation; not a live SQL test |
| Original candidate preservation | PASS | All 12 sealed candidate files unchanged; task index empty |
| Protected backend index | PASS | 41 staged entries; original staged-diff hash still matches |
| Post-execution SQL inventory | PASS — operator-reported evidence | Operator supplied the reviewed query output; 19 offline comparisons passed, including pinned baseline and independently verified API receipt consistency. No agent SQL execution |
| OWNER layout display | PASS — scoped UI observation | Fresh Codex in-app browser at 319x650; Farm4/IOT-LAB, three placed zones, four total, one retained unplaced fixture and View only (Owner). Screenshots saved; no business mutation |
| ADMIN registry/readiness drawer | PASS — scoped UI observation | After explicit 13-read approval and operator ADMIN login, Farm4 selected, sensor/history/Registry loaded, stream1 detail showed expected version1/namespace/REGISTRY_ONLY warning; form cancelled and drawer closed without submission |
| Broad Java/PostgreSQL suites | NOT RUN in this turn | No application source changes; earlier runs retain their original scope/results |
| Physical telemetry, scoped switch, live lost-response injection, actual image rollback | NOT RUN / outside this continuation | No new claim or expanded authorization |

`POST-EXECUTION-READONLY.sql` is byte-identical to the approved S0 inventory, SHA-256 `47eb13117a7cc15058dd5bdcad7519e01caf7521ee57f07527c1e3615dd446df`. It uses BEGIN READ ONLY, a 5-second statement timeout, a 1-second lock timeout and ROLLBACK. It creates no verifier functions and repairs nothing.

Actual operator-supplied SQL inventory matches every expected field: layout version 6 and 6 receipts; original placement items unchanged; one provider, zero nodes, one stream, one assignment; fixtureZoneIds [10]; assignment 1 closed with farm4/zone10/sensor23/version1; fixtureReadings 0; fixtureBinding true; mappingCount 8 and boundMappings 0; mapping fingerprint `7b2574af0e2f7db6b18f3ab31b4ffec7`; progress fingerprint `82e7878f7ed4a9fedf0bf0eb022c2069`; legacyUnique 1. The inventory reports database postgres, schema public and readOnly on. The agent did not independently execute SQL; the operator's SQL execution timestamp was not supplied.

Structured input is preserved in SQL-POST-EXECUTION-OPERATOR.json with provenance. `verify_post_sql.py` compared its complete key set, every expected inventory field and the API layout/closed-assignment receipts: **19 checks PASS / 0 FAIL**. These are offline evidence comparisons, not 19 application tests. Input hashes and comparison time are in SQL-POST-EXECUTION-COMPARISON.json.

API acceptance, SQL post-inventory and scoped OWNER/ADMIN UI observations are complete for the approved layout/source-metadata flow, with the documented harness correction and evidence provenance. Status: **FARM-VIS-001 CLOSURE READY FOR HUMAN REVIEW — SCOPED TEST ACCEPTANCE PASS**. No staging, commit, push, merge, deployment or canonical-doc edits were performed. This is not a blanket production, visual-design, physical-acquisition or FARM-VIS-002 acceptance.

## UI evidence and approved boundaries

The previously unavailable in-app connection recovered on the user's explicit retry. The existing user tab was read without reload. The agent expanded navigation, followed the observed Zone management link, then scrolled and captured screenshots. The loaded OWNER page automatically selected the first placed zone, showing its existing sensor readings. No zone selection, save, placement, source assignment, authentication operation or direct API call was performed. The four-read UI allocation is conservatively charged for one layout GET plus three latest-reading GETs inferred from the pinned FE reference; actual browser network count was not independently captured. Unrelated pre-existing background traffic is not claimed to be hard-capped.

Fresh screenshots and metadata are in `ui-readonly/OWNER-UI-EVIDENCE.json`. All three JPEGs are 319x650. The page visibly shows Farm4/IOT-LAB, three placed zones, four total zones, the retained unplaced `TEST-FVC-20261121-8F4A` and View only (Owner). The UI renders percentage-rounded coordinates; exact geometry preservation remains supported by the separate SQL/API evidence. This narrow functional observation does not certify full desktop/mobile design fidelity or real device status.

The approved v5 runbook reserved at most four UI API reads. Static inspection of the supplied FE reference showed that a cold drawer requires at least five. This budget-estimate limitation was disclosed before extra navigation. HUMAN subsequently approved `ui-readonly/ADMIN-UI-PROPOSAL.md`; separate approval `ADMIN-UI-APPROVAL.json` preserves the proposal unchanged rather than rewriting its historical NOT_GRANTED status.

After operator-controlled ADMIN login, the browser already displayed Farm3. The agent used the observed picker to select Farm4 without visiting another guessed route or reloading. ADMIN observation ran 2026-11-21 16:43:01.358–16:44:52.792 UTC (23:43:01–23:44:52 Asia/Bangkok), **111.434 seconds**, within the approved 300 seconds. The drawer loaded the selected placed zone's sensor list/history and the global Registry. The synthetic stream1 entry and its verified detail displayed version1, namespace `TOPIC:durian/TEST-FVC-20261121-8F4A/sensors`, REGISTRY_ONLY and the explicit warning that assignment only updates metadata. No SOURCE_METADATA_DISABLED error appeared in the inspected drawer. The reason field stayed empty; no Confirm assignment, layout save, source close, refresh or retry was submitted. The local form was cancelled and drawer closed.

`ADMIN-UI-EXECUTION.json` records the exact action chronology. Ten reads are conservatively charged from the inspected frontend loaders (4 Farm-change reads, 5 drawer reads, 1 stream detail), within the approved 13-read allocation. Combined allocation charged is 103 previously verified controlled requests +4 OWNER reads +10 ADMIN reads =117. Actual whole-browser HTTP count and unrelated background traffic were not independently captured; no measured hard-cap or whole-backend provider/monetary claim is made. No application mutation was initiated in this UI phase.

The source drawer was opened on placed zone TEST-DRY-20261007, whose current/history list was empty. This is not the synthetic zone's history. The synthetic zone remains unplaced; its closed assignment is independently established by the prior exact-zone API and operator SQL evidence. No placement was changed to manufacture a UI path. The default placed-zone sensor is SOIL_MOISTURE while the inspected synthetic stream is TEMPERATURE; no compatibility or new-assignment acceptance is inferred from merely viewing that stream. Actual compatibility/mutation probes remain the named API/local evidence.

Screenshots `admin-source-drawer-ready.jpg`, `admin-source-form-top.jpg` and `admin-stream1-registry-only.jpg`, plus `admin-stream1-detail-dom.txt`, bind the current visible result. The actual ADMIN viewport differed from the earlier OWNER viewport; neither was artificially resized. Full desktop/mobile design fidelity remains NOT RUN and no real-device online status is claimed.

Docs/thesis successor proposal and its reconstruction/evidence manifest are prepared separately under `post-execution-docs-verified/`. It replaces the old seven-file closure proposal as a review candidate against the same immutable docs base; do not blindly stack both patches. Initial incomplete build `post-execution-docs/` and exact-byte CRLF mismatch build `post-execution-docs-final/` are retained as failed preparation attempts. The verified build uses original pinned reference-extra at the same revision and per-command core.autocrlf=false for reconstruction only. Canonical dirty docs, Git configuration and original sealed candidate/packets remain untouched. Documentation publication and any Git operations still require separate explicit HUMAN authorization.
