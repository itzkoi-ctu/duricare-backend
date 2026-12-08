"""Local evidence binding and review report. No SSH or provider calls."""
import datetime
import hashlib
import json
from pathlib import Path
import subprocess

ROOT=Path(__file__).resolve().parent
A=ROOT.parent
sha=lambda value:hashlib.sha256(value).hexdigest()
def write(name,value):
    (ROOT/name).write_text(json.dumps(value,ensure_ascii=False,indent=2),encoding='utf-8')
def git(repo,*args):
    return subprocess.run(['git','-C',str(repo),*args],check=True,capture_output=True).stdout

docs=Path('E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123')
rev='8a3115ee23976b13f48b54662ed18940917a8d4f'
expected={'thesis/FEATURE_LOG.md':'9c17711bb167d945f348b28006d0dae6e9323beee823f55be22ef05ccdb879b8',
          'thesis/evidence/README.md':'d9596fa389516d2457a93fa5f88b93fd23b128366086dfd2d622366f7b6a268f'}
for name,digest in expected.items():
    blob=git(docs,'show',rev+':'+name)
    assert sha(blob)==digest
write('DOCS-BINDING.json',{'root':str(docs),'revision':rev,'files':expected,
                          'immutableBlobsReadAndHashesMatched':True,'canonicalDocsEdited':False})
source=Path('C:/Users/default.LAPTOP-9T9UMS3I/.codex/worktrees/care-ai-output-diagnostics-001/duricare-backend')
assert git(source,'status','--porcelain=v1')==b''
protected=Path('E:/CTU/LuanVan/duricare-backend')
cached=git(protected,'diff','--cached','--binary')
assert sha(cached)=='9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb'
paths=git(protected,'diff','--cached','--name-only').decode().splitlines()
assert len(paths)==41
original=A/'care-ai-check-pilot-r2-20261208'
derivation=json.loads((ROOT/'DERIVATION.json').read_text())
assert sha((original/'pilot_runtime.py').read_bytes())==derivation['originalSha256']
receipt=original/'PILOT-RESULT-53e489574018494493d4899d9a45b618.json'
assert sha(receipt.read_bytes())=='c16c5a1d942a98c1ba409eb2b4cc393c43ce189dfb2d6ceecfbc4723cc2ef3fb'
independent=A/'care-ai-check-pilot-r2-readback-20261208/INDEPENDENT-READBACK.json'
readback=json.loads(independent.read_text())
assert readback['status']=='R2_INVALID_OUTPUT_CONFIRMED_RECOVERY_AND_SCOPE_PASS'
test=json.loads((ROOT/'OFFLINE-TESTS.json').read_text())
assert test['tests']==37 and test['failures']==test['errors']==test['skipped']==0
docker=json.loads((ROOT/'DOCKER-LIFECYCLE.json').read_text())
assert docker['status']=='PASS' and docker['containerRemoved'] and docker['volumesPreserved']
write('PROTECTION-CHECK.json',{'sourceHead':git(source,'rev-parse','HEAD').decode().strip(),
    'sourceWorktreeClean':True,'originalStagedPaths':len(paths),'originalCachedPatchSha256':sha(cached),
    'originalR2HelperUnchanged':True,'r2ReceiptSha256':sha(receipt.read_bytes()),
    'independentReadbackSha256':sha(independent.read_bytes()),'gitWrites':0})

report='''# Care AI pilot R2 — failure confirmed; offline diagnostic capture ready for review

Recorded 8 December 2026 (Asia/Bangkok). Evidence ID: EVD-CARE-AI-R2-CAPTURE-20261208.

## R2 functional acceptance — FAIL

Proposal `32b93880-2c56-4527-86d3-edbfdf48b788`, actor 3, ended in
`INVALID_OUTPUT / CCPA_INVALID_OUTPUT`, version 5, with no retained result.
The authoritative attempt ledger shows one embedding RETURNED and one completion
RETURNED (`deepseek-flash`), with provider-reported 8,105 input / 1,585 output
tokens. Actual provider HTTP count and cost were NOT MEASURED. Three sources
were captured in an 18,091-byte context. This establishes a rejection during
decode/validation after a provider response, not a valid proposal or a semantic
quality score. No failed provider body is retained; the exact invalid field is
UNKNOWN. No inferred field-level fix is claimed.

## Recovery and scope acceptance — PASS within recorded checks

Independent readback at 10:39:52 UTC / 17:39:52 UTC+7 confirmed AI OFF,
reminders OFF, same image `duricare-backend:release-48026011920`, original env
and files unchanged, health CSRF 200 / anonymous care 401. Previous job and
attempt fingerprints, profile, cycle, care logs and baseline were preserved.
There are two historical AI jobs / four attempts in total, zero active jobs,
zero adoptions, zero plans and zero executions. Human-declared zero fertilizer
history is not a field nutrient measurement. This readback made no business
writes, provider calls, configuration changes or restarts.

## Diagnostic gap — confirmed limitation

R2's OFF recovery recreated the backend before saving the diagnostic from the ON
container. Current logging is Docker `json-file`, without a configured file
sink. Searches of accessible logs found no matching diagnostic; old ON logs were
not recoverable through those checks. No destroy event for the old container was
observed. This capture-order defect explains missing detail, not the invalid AI
output itself. Reusing the old UUID, silently repairing responses, resetting the
daily budget, or another paid retry was not performed.

## Offline helper change — implemented, not staged to VPS

`diagnostic_capture.py` reads at most 2 MiB / 2,000 log lines with a three-second
read deadline (bounded child cleanup can add about one second). It accepts only
the diagnostic logger grammar, exact actor/proposal, fixed Java reason/field
enums, bounded index/length and content digest. It never saves raw logs, model
content, prompt, KB text, credentials or arbitrary fields. A missing match is
NOT_FOUND, never success. Atomic private Linux mode-0600 sidecar writes preserve
a prior CAPTURED record on later empty/failed readback. Matching records are
capped at eight; output outside these limits is not diagnosed by this helper.

`pilot_runtime_candidate.py` is a derived OFF-recovery candidate. Capture occurs
after original image/env/file checks and before recreate. Capture or save failure
does not prevent OFF. Existing drift guards remain. The candidate has no live
command runner or ON implementation; CLI exits 2. It is not an executable R3
operator, has no fresh pilot contract, and was not copied to production.

Changed artifacts only: diagnostic_capture.py, build_candidate.py (derivation),
pilot_runtime_candidate.py (derived candidate), candidate.patch,
test_capture.py, docker_lifecycle_test.py, finalize.py, and task-local evidence
and review documents in this directory. Application/API/DB/config/dependencies
were not changed; no new backend commit or PR was made.

## Fresh checks

- Offline Python suite: **37 PASS / 0 FAIL / 0 ERROR / 0 SKIP** on Windows.
  Actual subprocess timeout, output cap, stderr/nonzero handling; strict parser
  privacy/boundaries and Java enum parity; real local file persistence; injected
  restore order/failure/image/env guards; disabled live runner/window/CLI.
  Restore Docker/API/health operations here are doubles, not production tests.
- Actual local Docker lifecycle: **PASS**. One owned container, cached
  eclipse-temurin:17-jre-jammy image, network none, read-only root, no mounts,
  synthetic diagnostic stdout. Capture succeeded before removal, saved metadata
  survived removal and was not replaced by READ_FAILED. Exact existing container
  and volume inventories were preserved; fixture was removed.
- Current task backend source remains clean. Protected original 41 staged paths
  and binary diff hash match. Original R2 helper and result bytes unchanged.
- Initial 33-case Windows attempt: 1 failure / 7 errors retained separately:
  enum test regex omitted digits; four Linux-fchmod fixture errors and three
  restricted-temp rename errors. Harness regex and Windows fixture save were
  corrected; final tests ran with local temp-file access. A corrected 33-case
  pass preceded the expanded final 37-case suite; counts are not additive.
- Linux execution of the Python helper, VPS integration of the new helper,
  another AI pilot, new proposal adoption/activation, fertilizer dose validation
  and complete system acceptance: **NOT RUN**. Historical 181 JUnit results were
  not rerun and are not included in these counts.

## Next gate

Review this exact helper candidate first. Any subsequent live pilot needs a
fresh approved contract/window/budget and verified pre-OFF capture binding; do
not run R2 again. Keep AI and reminders OFF meanwhile. Application remediation
must be based on an actual diagnostic, not the generic INVALID_OUTPUT label.

Evidence: OFFLINE-TESTS.json, OFFLINE-TESTS-initial-Windows.json,
DOCKER-LIFECYCLE.json, DOCKER-SYNTHETIC-CAPTURE.json, DERIVATION.json,
PROTECTION-CHECK.json and ../care-ai-check-pilot-r2-readback-20261208/INDEPENDENT-READBACK.json.
Shared thesis files were loaded and SHA-256 matched at approved docs revision
8a3115ee23976b13f48b54662ed18940917a8d4f; canonical dirty docs were not edited.
'''
(ROOT/'REVIEW-REPORT.md').write_text(report,encoding='utf-8')
(ROOT/'THESIS-PROPOSED.md').write_text('''# Thesis evidence proposal — Care AI pilot R2

EVD-CARE-AI-R2-CAPTURE-20261208; 8 December 2026, Asia/Bangkok.

Motivation: obtain a reviewable check-only care proposal for 200 homogeneous Ri6
trees at zoneA, preserving human acceptance before any plan creation. Initial
deployed code includes PR #71 diagnostics (main c0997165ac03b5b2a7838750fb3d158b99be92ea;
task commit 9dfaad4bc46b75d3a0297279a5526d6481b259d9).

Actual pilot R2 returned INVALID_OUTPUT after one embedding and one DeepSeek
completion. Provider-reported token usage 8105/1585; cost and transport HTTP count
not measured. Recovery and bounded data-scope readback passed; no adoption,
activation, irrigation actuation or fertilizer schedule was produced.

Challenge: container recreation removed access to the diagnostic before the
operator harvested it. Exact invalid field remains unknown. A task-local
metadata-only collector and derived recovery candidate now capture before
recreation and preserve OFF recovery on collection failure. Application, API,
schema and production configuration were not changed during this correction.

State: pilot attempted / functional acceptance failed; recovery verified within
named checks; helper implemented and tested offline, not production-verified.
Fresh tests: 37 Python PASS plus separate local Docker lifecycle PASS. These are
technical checks, not agronomic quality or efficacy results. Earlier 181 JUnit
results remain historical. Exact failed/intermediate records are retained.

No new branch, commit or PR for this artifact-only investigation. Canonical docs
unchanged. Next live attempt and academic conclusions require separate review.
See REVIEW-REPORT.md and sealed task-local evidence for actual bindings.
''',encoding='utf-8')
files={p.name:sha(p.read_bytes()) for p in sorted(ROOT.iterdir())
       if p.is_file() and p.name!='FINAL-SEAL.json'}
write('FINAL-SEAL.json',{'status':'OFFLINE_HELPER_READY_FOR_REVIEW_R2_FUNCTIONAL_FAIL',
    'createdUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'files':files,
    'aggregateSha256':sha(json.dumps(files,sort_keys=True,separators=(',',':')).encode()),
    'newProviderCalls':0,'newProductionWrites':0,'liveExecutionEnabled':False})
print(json.dumps({'status':'REVIEW_READY','offlinePass':37,'dockerLifecycle':'PASS',
                  'protectedStagedPaths':41,'sourceClean':True,'filesSealed':len(files)}))
