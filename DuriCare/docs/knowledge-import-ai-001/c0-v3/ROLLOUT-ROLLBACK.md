# Rollout/rollback proposal, not executable authority

1. HUMAN approves exact C0 D01–D08. Implement BE locally on pinned baseline;
   no copying pending FE code. Preserve origin UI merged by HUMAN in PR31 at FE728bee149; reconcile its
   exact caller/form bindings, with runtime/visual acceptance separately.
2. KIA-ROLE-1 chooses existing PRIMARY DataSource, explicit operator-approved
   PRIVILEGED_COMPAT_V1, no role/credential/pool change. Profile defaultsUNVERIFIED;
   ON requires exact sanitized role evidence file+SHA, actual inventory/readiness.
   Runtime may be same owner postgres with BYPASSRLS; no tenant-RLS guarantee.
   New KNOWLEDGE_IMPORT_AI_ENABLED=false default and dedicated settings under
   knowledge.import.ai; reuse secret reference DEEPSEEK_API_KEY server-side,
   no secret duplication into browser or packet. Model/policy pinned in contract.
   No chat-primary/embedding/worker/activation/runtime efficiency change.
3. Add JDBC-only schema/verifier through explicit successor migration; render
   actual schema/owner/runtime identifiers after inventory. Keep private schema
   out of Data API; no PUBLIC/anon/authenticated grants/policies or inherited access.
   RLS constrains ordinary browser roles, not privileged backend; do not try FORCE
   RLS as a fix for BYPASSRLS. No SECURITY DEFINER convenience, SET ROLE, session
   advisory lock, ALTER ROLE, role creation or primary credentials change.
   Full schema/ACL/trigger/function bodies verified from disposable PG catalog.
   OFF/missing schema starts without DDL; ON/missing/drift fails closed;
   OFF/present schema janitor continues private transient content cleanup.
4. Test old/new images OFF/ON on fixtures, nonempty preservation, TTL purge,
   unknown provider outcomes, two replicas/global slot, current-account/role revocation, refresh-compatible result recovery,
   no DB connection during stub delay, bounded actual attempts and HTTP/body
   limits, prompt observations/logging redaction, legacy import/governance/origin.
   Static C0 checks do not substitute for those tests.
5. Stitch designs full FE brief against approved contract; HUMAN approves exact
   visual packet, Antigravity implements then tests desktop/mobile/theme/lang,
   keyboard/reduced-motion/source highlight and all recovery states. Full FE
   integration blocked by missing approved design, not solved by mock success.
6. Real pilot needs separate exact document scope/privacy approval, configured
   key/project/provider/model/pricing, finite attempt/token/planning exposure,
   controlled target/image/writer inventory and permitted data writes. C0
   provides no live-provider, migration, restart, config or dispatch approval.
   Verify no other scheduler/model retry consumes this lane's budgets; no claim
   hard cap over backend-wide spend. No credentials sent in chat.

Safe disable: stop accepting new AI requests, fence queued jobs, request local
cancellation of active HTTP, leave uncertain provider slot quarantined; janitor
must still remove expired transient content. Preserve own minimal readback/
idempotency keys and manual buffer. Retain new schema/tombstones and confirmed
import provenance; no SQL down/drop or draft deletion as rollback compensation.
Old binary may ignore additive objects but cannot enforce AI privacy janitor;
require verified standalone cleanup/operator plan and all flights disposed
before rolling to a pre-feature image. Unknown/quarantined flight is a rollback
gate, not permission to clear global slot or refund attempt budget.

Admission/dispatch/runtime state changes use short transactions compatible
with direct or proven transaction pooling; statement pooling unsupported.
Existing import upload's dedicated DIRECT admission topology and session lock
remain unchanged. No implication that AI job design makes transaction pooling
safe for that separate upload contract.

Failed pilot: retain sanitized attempt counters/hashes/digest/usage UNKNOWN
where unmeasured; do not retain raw prompt/provider response forever. No repeat
under new UUID to escape unknown status/budget. Human chooses next scope after
reviewing evidence. No automatic fallback or activation.
