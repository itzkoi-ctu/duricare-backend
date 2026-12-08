# CARE-AI-ADMISSION-001

## Motivation and observed scope

Browser smoke found that the default 09–22 December 2026 request exceeded zoneA's current cycle ending
before 20 December. Such requests became NEEDS_INPUT jobs and consumed actor-day admissions before provider
dispatch. A later submission with valid dates was blocked after the actor had reached five admissions.
The UI showed record-not-found text. Its exact POST response was not captured, so the frontend cause
requires reproduction against the actual error shape.

## Behavior

CROP_CARE_AI_MAX_ACTOR_JOBS_PER_UTC_DAY controls admissions for each actor per UTC calendar day.
Its Spring property override is care.ai.max-actor-jobs-per-utc-day. Default5, minimum1, maximum50.
Invalid bounds stop settings initialization. Global50/day and one running job per actor are retained.
Admitted jobs remain in the ledger, including terminal failed jobs. Reducing a configured limit below
current usage blocks new admissions. It does not remove or refund prior jobs.

Capability aiProposal.maxActorJobsPerUtcDay reports the effective value as the existing decimal string.
No endpoint or schema is added.

Before reserving a new admission, create validates windowStart>=cycle.start_date and
windowEnd<cycle.end_date using the locked cycle row. The request end is inclusive and cycle end exclusive.
An invalid window returns HTTP422 with CCPA_WINDOW_OUTSIDE_CYCLE. No AI job or provider reservation is
created. Worker-time capture repeats the same validation for later context changes.

Existing actor/UUID/body replay remains before flag, quota and current-context preflight. Scope
authorization and receipt behavior retain their existing ordering.

## Testing and rollout

Isolated tests cover Spring default, env/property binding and precedence, invalid bounds, cycle boundaries,
uncharged rejected admissions, five exhausted admissions, one configured extra admission, replay at quota,
and returning to a lower limit while retaining old jobs.

ANTIGRAVITY-PROMPT.md in the task review packet specifies FE preflight and error recovery testing.
Frontend and live post-deploy acceptance remain separate gates. .env.example documents the new setting.
A deployment must pass the setting into the backend container explicitly through its approved configuration.
Merely adding a host dotenv variable does not guarantee container propagation.
