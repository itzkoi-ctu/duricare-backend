# ARCH-CLEANUP-CI-001 — clean-checkout source guard correction

2026-12-05, Asia/Bangkok. Implemented and locally tested; not committed, pushed or deployed.

## Requirement and initial state

Human reported CI failure after PR #62 merged the architecture refactor. Initial source is commit 09d939c5e15479bc27bfd4b9b3d8c030098eed96 on codex/arch-cleanup-p1-care-notification. GitHub reports failed check 145609119413, Actions run 47499191670. Direct remote log access was unavailable (Codex diagnostics connection unavailable, authenticated REST returned 401); the precise remote error text has not been read. Root cause below is independently reproduced from the exact committed source.

WeatherStartupTest.noNewJpaEntityCanReachAutomaticDdl still listed src/main/java/ctu/project/duricare/device/weather after the module moved to ctu/project/duricare/weather. The original Windows worktree retained an empty old directory, allowing a zero-file scan to pass. A fresh git archive has no empty directory and reproduces NoSuchFileException: 2 PASS / 1 ERROR. This corrects a validation gap in ARCH-CLEANUP-ALL; the old sealed packet remains immutable historical evidence, not fresh clean-checkout proof.

## Decision and changes

The guard now scans the current weather module recursively, requires an existing directory and at least one Java file, and retains the existing @Entity refusal and application.yml safety assertions. Three negative cases prove missing directories, empty trees and an entity in a nested package are rejected. Only test source and this task-local thesis/evidence note change; production source, API/DTO, schema, providers, env, Maven dependencies, CI/CD and Docker configuration remain unchanged.

## Actual verification

- ARCH-CI-BEFORE: exact committed source in a fresh Git snapshot, Java17 and offline Maven: 2 PASS / 1 ERROR, NoSuchFileException at the stale path.
- ARCH-CI-AFTER: another fresh Git snapshot with the exact test fix; Maven offline --batch-mode '-Dtest=!DuriCareApplicationTests' verify: BUILD SUCCESS, 1435 PASS / 0 FAIL / 0 ERROR / 999 SKIP. The selection/lifecycle match CI; this run uses existing Maven rather than downloading through the wrapper. DB/opt-in conditions remain disabled; no DB coverage is inferred from SKIP.
- ARCH-CI-LINUX: four source-tree guard cases PASS in network-none Linux Java17; two Mockito-dependent startup cases ERROR because this local JRE image has no compatible Byte Buddy attachment provider (CI uses a full JDK) using existing image and cached Maven/dependencies, no downloads. Linux executes surefire:test on Java17 bytecode produced by the preceding Windows clean-snapshot verify; it is not a full Linux compile/verify run. The Jansi noexec warning and the two fixture errors are retained; this supplementary fixture is not claimed fully green. No product/config change was made to bypass them.
- Named cases/results, fresh snapshot guards, command/exit status and raw logs are retained in the ARCH-CLEANUP-CI-001 evidence packet. Protected original 41 staged entries and 108 shared-doc hashes are checked separately. No production runtime, provider or migration operation occurred.

## Limits and publication boundary

GitHub CI has not been rerun for this unpushed fix. The previous nine baseline DB-test failures are outside this source-guard correction and were not rerun. Shared DOCS_ROOT remains the human-approved 8a3115ee23976b13f48b54662ed18940917a8d4f; this task-local proposal avoids editing dirty shared thesis records. A follow-up commit/push requires human review of this exact two-file diff. No PR creation, merge or deployment by agent.
