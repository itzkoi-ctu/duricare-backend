# FARM-VIS-001 controlled TEST proposal — NOT GRANTED

This runbook is prepared, not execution evidence. No migration or runtime mutation
was performed by the agent. Exact record and all helper hashes require HUMAN review.
Do not start another approval window from chat time; runtime budget starts after
operator preflight. The runner never resets or silently resumes an existing ledger.

## S0 findings / current configuration

TEST API https://duricare-api.koictu.id.vn; UI https://duricare.koictu.id.vn.
Supabase project zvuwxyflrtvbgpjlnbxi, public, PostgreSQL17.6; existing Farm4 fixture,
Farm3 negative control. Source function bodies, nullable expected_sensor_id, twelve
guards, relevant FKs/valid indexes and browser exposure are checked in the preparation
evidence. The exact projection body MD5-LF d13a1f693ea4e0e03aa31411b45cb0ac matches the
running image SQL. Do not run either expansion on TEST. FV expansion ledger is already
20261120034050; existing source expansion is an independent prerequisite.

Image release-44677679370, digest sha256:3a748462e0f2767489b08ed9e1de6e1de5d32d2cac39b15a069e462229f9d9e1.
Four Compose files are pinned in EXECUTION-RECORD.json. Knowledge/import mounts,
read-only manifests/topology/CA, private storage and both existing networks are retained.
JAR SQL/application.yml LF hashes match the pinned source resources; this is selected
resource binding, not a full binary-to-source attestation.

FARM_VIS_ENABLED=true, DDL validate, SQL-init never, import/knowledge gates true,
IOTLAB_ENABLED=false observed. Source flags are literal false in the image YAML;
no source env/command override observed. Live UI SOURCE_METADATA_DISABLED is historical
support; authenticated API confirmation is still an operator gate.

Trace tested locally: source-identity.metadata-enabled -> @Value ->
SOURCE_IDENTITY_METADATA_ENABLED -> existing Compose env_file .env.production ->
container environment -> actual Spring component. SourceClosureConfigurationTest
checks this precedence against literal false YAML. Merely editing a local .env is
not sufficient: recreate by the operator and verify actual container + authenticated
routing-contract response. scoped writer must remain false. No new app dependency.

## Preflight, before any approved mutation

1. Review exact EXECUTION-RECORD.json/hash and helper hashes. Pin selected resource/
   catalog evidence; no stale SQL/name-only readiness. Re-run S0-READONLY.sql on the
   confirmed TEST connection in a read-only transaction. Check registry0, bound
   mappings0, missing fixture code, unchanged mapping/progress fingerprints, legacy
   unique1. Keep the actual current layout items/version/catalog; do not assume4.
   Any unavailable/truncated/timed-out query is UNKNOWN/STOP, not zero.
2. Copy the reviewed closure folder to a task-owned operator directory. Do not copy
   production env/private keys or print token values. Record file hashes. Default
   `sudo python3 operator_runtime.py` performs only image/Compose/mount/env-hash preflight.
3. REQUIRED readonly public API preflight BEFORE any env mutation/recreate, hidden tokens in an interactive terminal:
   `python3 acceptance_runner.py --preflight --output ./preflight-evidence`.
   This uses existing ADMIN/OWNER access tokens, not password login/refresh. Tokens
   never enter command args, environment, files or chat. No stdin-heredoc prompts.

Preparation client received public403 even at /api/auth/csrf (Cloudflare header),
whereas backend loopback returned200 for csrf and401 for anonymous layout. Public
access from the operator terminal is therefore UNVERIFIED. Preflight must see public
anonymous401 and correct ADMIN/OWNER200. A public403/other response is STOP before
enablement, not permission to change DNS/firewall/headers or switch the runner target.
The cause of that client-path discrepancy remains UNKNOWN; no application auth bug
is inferred from it. Keep original failed public probe evidence.

## After HUMAN exact approval only — operator owns runtime actions

Execute from an interactive Linux operator terminal (the reviewed hard1200s
signal timer is required). Windows can run default read-only preflight/local unit
tests, but the mutation runner refuses execution without that timer. The ONE deadline
starts immediately before the env change, AFTER operator readiness/public preflight.
Startup and later token entry consume that same window; the API runner reads the
original operator ledger and cannot start another1200 seconds. Prepare fresh tokens
before enabling; do not put them in argv/files/environment to save time.

HUMAN approves NOT_GRANTED record digest and supplies an approval reference; keep the
record unchanged and save that approval as a separate successor artifact. Never make
a NOT_GRANTED record appear approved merely by editing its status.

```
sudo python3 operator_runtime.py --enable-approved --approved-record-sha256 <exact-reviewed-sha256> --approval-reference <HUMAN-reference>
python3 acceptance_runner.py --execute-approved --operator-state ./operator-state.json --approved-record-sha256 <same-sha256> --approval-reference <HUMAN-reference> --output ./execution-evidence
```

The first command appends only a marked two-boolean block to .env.production after
requiring both keys absent, without copying/displaying the whole env file. It pins
the same image and four Compose inputs, validates config quietly, then uses no-build,
pull-never, no-deps backend recreate. It compares full protected env/mount/network/
entrypoint invariants without logging their values. It is an operator change, NEVER
an agent action under the preparation prompt. Preserve operator-state.json privately;
it has hashes/mount paths and approved booleans, no credentials.

The second command reserves at most70 HTTP attempts durably BEFORE each request;
records exact business bodies/digests and sanitized response digests; uses only the
remaining time in the original1200s operator window; creates at most2 layout receipts with ORIGINAL geometry,
one new synthetic Zone, one MQTT/synthetic-config provider, no node, one stream,
one assignment, then closes that assignment. No telemetry publish, mapping bind,
ingestion/provider/LLM/Telegram request or migration. Final Zone remains unplaced;
registry and immutable audit history are retained. Source versions numeric; layout
versions strings. Correctness failures stop immediately without synthetic cleanup.

The recorded HTTP allocations total<=120: runner70 + startup readiness30 + optional
scoped UI reads10 + one failure readback3 =113. UI operator must count/capture only
up to10 API reads for the source drawer after reload; no unbounded navigation/retry.
Background app traffic and provider cost are NOT hard-capped by this allocation.
The runner itself uses only the allowlisted backend APIs; no provider endpoint.
Startup probes have one shared30-attempt cap across enable and restore (at most15
per invocation). Restore after a failure has a separate180s fail-safe budget and
cannot resume or extend the expired acceptance window. No extra business calls.

## Final-state checks and recovery

Re-run the ONE reviewed S0-READONLY.sql. Expect two additional receipts, original
items, one new retained fixture Zone/provider/stream, one closed assignment/version1,
no node, zero fixture readings, zero bound mappings, unchanged mapping/progress
fingerprints, legacy uniqueness retained. No rollback/deletion of receipts. Confirm
actual UI refresh shows sensors/history and source state; retain sanitized status/
screenshots separately. UI evidence is not produced by this Python API runner.

If a write response is lost, keep the exact output directory/body/operation key.
Stop sequence. Read only the attempted A or B once:
`python3 acceptance_runner.py --readback-operation A --output ./execution-evidence`.
It writes a distinct bounded child ledger, never rewrites the original. Missing
receipt404 remains unresolved. Do not retry the whole sequence or allocate new IDs.
Further mutation/reconciliation needs review of the stopped state.

If startup/config fails, the operator may use the separately approved restore action:
`sudo python3 operator_runtime.py --restore-off-approved --approved-record-sha256 <same-sha256> --approval-reference <HUMAN-reference>`.
It removes only the exact unchanged appended block after a full env-file hash check,
keeps the same image/overrides/mounts and recreates. Unexpected env/image/config drift
refuses restore rather than overwriting. No volume/network/credential change. Test
data/history remain. Missing/changed operator state is a STOP, not permission to reset.

Normal final intent is metadata ON. If restore-OFF was needed, record runtime
enablement pending and do not close the phase. .env.production is the existing
Compose env_file, so these keys persist on same-file/image recreate. The pinned
deployment workflow/helper uses that env file; future overwrite from another operator
source or deploy still requires a post-deploy flag/mount/HTTP check. No CI/CD changes
are made and persistence across a future deploy has NOT been rehearsed here.
