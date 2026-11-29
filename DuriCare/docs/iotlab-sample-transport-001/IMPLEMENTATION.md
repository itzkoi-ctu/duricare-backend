# IOTLAB-SAMPLE-TRANSPORT-001 — implementation ready for human review

2026-11-29 Asia/Bangkok. Branch `be/IOTLAB-SAMPLE-TRANSPORT-001`, base `215a462cb1451523f5836b03155ec92089a31072`. HUMAN approved C0 packet `b0b6d0f2a0275ef09a47d2ca235d32c29d76eba5a320cf5805ac36f04b64a304` and isolated worktree provisioning. This is not a live execution grant.

## Problem and behavior

The actual earlier S3 receipt admitted201 then terminatedABORTED/ITS_RUNTIME_NOT_READY with0provider reservations because production SampleTransport requiredHTTPS while the installed IoTLab pair usedHTTP. The operatorHTTP grant and clientCSRF repair could not override that backend guard. That historical receipt is preserved.

HTTPS remains default with normal certificate/hostname validation. Manual sample HTTP requires `IOTLAB_SAMPLE_ALLOW_HTTP=true` and `IOTLAB_SAMPLE_HTTP_ENDPOINTS_SHA256` matching the exact configured auth/API pair. HTTP URIs require canonical dottedIPv4 and explicitport; reject DNS/alternate numeric notation, userinfo/query/fragment/control/whitespace/backslash/unsafe path. No URL override from API callers, no TLSdowngrade or redirect following. Both settings defaultdeny and are evaluated on use rather than network-probed at construction.

Pin is SHA256 of UTF8 compact JSON with ordered keysIOTLAB_API_URL thenIOTLAB_AUTH_URL and raw string values, no trim/lowercasing/trailing-slash normalization. Known vector test cross-checks the approvedPython fixture. Pin is not encryption: credentials/token and observations on allowedHTTP remain plaintext on that provider route. No server/credential values are hardcoded.

Fresh admission validates the pure transport policy after actor/target authorization and sameUUID/body replay lookup, before INSERToperation/slot. Invalid policy returns503 ITS_RUNTIME_NOT_READY with no receipt or provider reservation. Exact receiptGET/replay remain available even after HTTPpolicy is disabled; body conflict stays409. Defense-in-depth checks also run before fetch and each physical send. No transaction spans network I/O.

Same isolatedLOGIN/ownedpool, routing fences/permit/atomicreading+item+counter,4physicalHTTPincludingauth/reauth,10rows/top10skip0,90sDBdeadline,5MBbody,24hwindow/30daylookback. No migration/API route/DTO/error-enum/dependency/CI-CD/MQTT/primarydatasource change. Existing scheduledclient behavior is not changed.

## Actual validation

Final focused **204PASS/0FAIL/0ERROR/0SKIP**:43policy/config cases,2security cases,32codec,15restricted-role configuration,112PostgreSQL/localHTTP cases. The112suite uses productionHTTPpolicy/client with a separately authenticated limitedLOGIN pool; it inherits107parser/budget/fence/rollback/expiry/unknownACK/security protocols and adds5fresh-policy/replay/provenance tests. New-only cases50, not added again to204. TLSfailure no-downgrade test injects SSLHandshakeException; redirect test uses actual localHTTPserver and confirms0requests to the redirected destination. No official hostedTLSroute was contacted.

Broad offline **1147PASS/869SKIP**,0FAIL/ERROR. Broad has no DBsettings/providercredentials; integration skips are not evidence of hosted compatibility. Focused and broad overlap; do not add their totals. Named final testcase results and reports are retained outside repository with evidenceIDIST-IMPL-20261129.

JARbuild and packagedSpring policy defaultOFF probePASS on WindowsJava17 and LinuxcachedJRE17 with `--network none`. This is a narrow packagedcomponent probe, **not** full application startup/deploy. Historical firstPG run111PASS/1FAIL was a badtestassertion comparing full readings before/aftervalidinsert; correctedtest retains actualprovenance assertion and inheritedmetadata checks. Next run had a setupERROR because the retained private schema already existed; harness now creates a new disposableDB for everyPG run without deleting history. The final204run passed. Earlier shell quoting helper failure changed no test source and is retained in logs.

## Outstanding gates

No liveprovider/DBwrite/restart/deploy or flagchange. RealIoTLab acquisition/newreading proof, enabled fullapplication/image acceptance and FE remain NOT RUN here. A future eligible<=24h window/newUUID/exactapproval is required; abortedoldUUID must not be reset. Full30Oct–1Nov2026 request includes data older than current30dayguard; this patch deliberately does not permit it. Any olderhistory admission needs a separately reviewed schema/policy proposal.

Shared docs revision `8a3115ee23976b13f48b54662ed18940917a8d4f` verified for11files. Proposed thesis/evidence update is a separately reviewable patch; canonical docs unchanged. Original41staged entries preserved; taskindex0. No stage/commit/push/PR/merge. Full candidate diff includes untracked files and exact source binding in externalreviewpacket.
