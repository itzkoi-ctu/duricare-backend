# Scheduler grounding diagnosis and live verification

## Diagnosis before changing registration

Both `AgentTestController.ask` and `AgenticAlertScheduler` call `AgentChatService`.
Its Gemini client is the `chatClient` bean (fallback: `deepSeekChatClient`).
An advisor inspected the actual `ToolCallingChatOptions.getToolCallbacks()` at each
model-call boundary, including the structured `responseEntity(AgenticAssessment.class)` path.

The diagnostic run showed **FULL registration: all five tools**, with the same
ChatClient identity `865814826` for ask and scheduler:
`getAlerts, getCareHistory, getSensorData, getWeather, searchKnowledge`.
See `before-fix-tool-audit.log`. The structured diagnostic successfully requested
all five tools, so structured output did not strip the callback list.

The earlier bad zoneA run returned an assessment without any tool invocation in
the server log. The scheduler accepted it because tool execution was optional:
prompt instructions alone did not enforce evidence collection before saving.

## Change

- `DuriCareToolRegistry` builds one callback list from the five existing tool beans.
  Both provider clients use it, and both entry points still share `AgentChatService`.
- `ToolAuditAdvisor` logs actual callback names and model-requested tool calls on
  each round. Service logs identify the entry point and client instance.
- The scheduler now executes those same tool components in Java before assessment,
  passing their outputs in the prompt. Sensor and knowledge collection therefore
  do not depend on the LLM deciding to call them. Ask retains model-directed tool use.
- Retrieved knowledge and the deterministic `SoilThresholdTable` range are supplied
  separately; the prompt requires reporting conflicts rather than inventing thresholds.
- The warning-only check logs `reason=no_sensor_value_match` if none of the actual
  sensor values occurs in the explanation. It accepts integer and Vietnamese decimal
  formats. It does not veto saves and is not a complete numeric/semantic validator.
- The existing dev/admin trigger accepts `?zoneCode=zoneA` for a targeted run.

## Live result

Rebuilt backend: PID 20324, port 6767. Known-bad AGENTIC alert 401 was resolved through
the existing PATCH endpoint, then POST `/api/admin/agentic-alerts/evaluate?zoneCode=zoneA`
ran from `2026-09-30T11:04:44.108184600Z` to `2026-09-30T11:05:04.111333800Z`.

The resulting latest insight was created at `2026-09-30T11:05:01.207089Z`
(18:05:01 Asia/Bangkok). It cites:

| Fact | Overview / canonical table | New explanation |
|---|---|---|
| Soil moisture | 100.0% | 100.0% |
| Temperature | 30.7°C | 30.7°C |
| Air humidity | 64.5% | 64.5% |
| RA_HOA soil range | 70–80% | 70–80% |

The live trace proves `searchKnowledge` was called with
`Ngưỡng độ ẩm đất sầu riêng giai đoạn RA_HOA (ra hoa)` and returned the passage
containing `độ ẩm đất mục tiêu nên duy trì ở mức 70–80%`.
The model requested no further tools because the application had already collected
the evidence. This run proves actual Java tool/RAG execution, not autonomous LLM
tool selection. Provider: `gemini/gemini-3.1-flash-lite`.

The rebuilt server then handled `/api/agent/ask`, invoked getSensorData, and returned
the same three readings. Both paths logged ChatClient identity `2075632346` and the
full five callbacks. See `after-fix-tool-audit.log`, `ask-after.json`,
`overview-after.json`, and `numeric-comparison.json`.

The stored readings remain dated September 29 and overview marks them `NO_SIGNAL`.
The new assessment is fresh; this work did not manufacture fresh sensor timestamps.

## Validation

81 regression tests passed; the two opt-in live tests were skipped during the normal
suite. The live tool diagnostic was run separately and passed before the registry
refactor. The live HTTP run above verified the final implementation. No commits made.

```powershell
mvn package '-Dtest=*,!DuriCareApplicationTests'
# Explicit opt-in for the paid live tool diagnostic, after loading the app environment:
$env:DURICARE_LIVE_DIAGNOSTIC='true'
mvn test '-Dtest=AgentToolDiagnosticsLiveTest' '-DargLine=-Dfile.encoding=UTF-8 -Djdk.net.unixdomain.tmpdir=E:/CTU/LuanVan/duricare-backend/DuriCare/target'
```
