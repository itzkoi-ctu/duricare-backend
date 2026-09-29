# Gemini chat quota fallback

Set `DEEPSEEK_API_KEY` in `.env`. Gemini remains the primary chat provider.
Only a typed HTTP 429 from the Gemini chat model triggers one DeepSeek attempt
with the same user/system prompt and structured-output schema. Both clients
reuse the same five tool beans. Other errors propagate; DeepSeek transport
retries are disabled. A chat request may still make several API calls to finish
its tool loop. If Gemini fails after a tool round, DeepSeek restarts the original
request and may repeat read-only tools.

Qdrant, Gemini embeddings, and `searchKnowledge` retrieval handling are unchanged.
Tool/embedding failures are outside the Gemini chat quota guard.

## Cost settings

This project uses Spring AI 2.0.1. The current documented property is
`spring.ai.deepseek.chat.thinking.type=disabled`. The configured
`spring.ai.deepseek.chat.options.thinking.type=disabled` is the supported legacy
alias in that version, retained here to match the requested options namespace.
Model is `deepseek-flash`, temperature is `0.0`, and `reasoning-effort` is omitted.
Startup fails if thinking is not disabled or any reasoning effort is set.
The HTTP test checks `thinking: {"type":"disabled"}` and absent
`reasoning_effort` on both the initial request and a tool continuation.

References:
- [Spring AI DeepSeek reference](https://docs.spring.io/spring-ai/reference/api/chat/deepseek-chat.html)
- [2.0.1 property aliases](https://github.com/spring-projects/spring-ai/blob/v2.0.1/auto-configurations/models/spring-ai-autoconfigure-model-deepseek/src/main/java/org/springframework/ai/model/deepseek/autoconfigure/DeepSeekChatProperties.java)
- [DeepSeek model release](https://api-docs.deepseek.com/updates/)

## Manual verification

1. Set a valid `DEEPSEEK_API_KEY` and `AGENT_FORCE_GEMINI_429=true` in `.env`.
2. Restart the backend with the usual database, MQTT, and Qdrant services available.
3. In PowerShell, send a request (replace the zone with a real one):

```powershell
Invoke-RestMethod -Method Post -Uri 'http://localhost:6767/api/agent/ask' `
  -ContentType 'application/json' `
  -Body '{"question":"Show the current raw sensor readings for ZONE-01."}'
```

Expected response has `answer` and `modelUsed: "deepseek/deepseek-flash"`.
The suffix uses the model reported by the API, falling back to the configured
model if the provider omits it. The tool invocation log confirms sensor access.

The exact log message formats are:

```text
Agent Gemini chat HTTP 429; retrying same request once via DeepSeek
Agent response completed modelUsed=deepseek/deepseek-flash
```

For scheduler verification, let the scheduled assessment run for a zone without
an unresolved AGENTIC alert. An alert is saved only if the assessment warrants
one. Its `Alert.message` starts with `[modelUsed=deepseek/deepseek-flash] `.
Gemini alerts get the equivalent Gemini prefix. The explanation is shortened
when necessary to keep the complete message within the existing 1000-character
column limit.

4. Set `AGENT_FORCE_GEMINI_429=false` and restart before evaluation. Confirm
   `Agent response completed modelUsed=gemini/gemini-3.1-flash-lite` (or the
   actual model version returned by Gemini).

The flag affects both API requests and scheduled assessments. Filter evaluation
data by the `gemini/` prefix in `modelUsed` or alert metadata to keep Gemini-only
accuracy results separate. Simulated fallback calls still use the paid DeepSeek
API; they do not call Gemini chat. Questions using `searchKnowledge` still use
the normal Gemini embedding pipeline.

Run the isolated regression suite without external services:

```powershell
mvn test '-Dtest=*,!DuriCareApplicationTests'
```

The existing `DuriCareApplicationTests` requires the application's external services.
