# Persistent agent conversations

Spring AI is 2.0.1 (pom BOM). The installed `spring-ai-client-chat-2.0.1.jar`
was inspected with javap: `ChatClientRequestSpec.messages(List<Message>)` and
`system(Consumer<PromptSystemSpec>)` are used. History is injected explicitly;
there is no Spring AI memory advisor or second token/history store.

## API

All endpoints use the existing JWT gate. Responses are DTOs, never entities.

```http
POST /api/agent/ask
Authorization: Bearer <access token>
Content-Type: application/json

{"question":"Khu zoneA có cần tưới không?","zoneCode":"zoneA"}
```

The existing `{question}` body remains valid. The response adds `conversationId`
and `toolsUsed` to the existing `answer` and `modelUsed` fields. For a subsequent
turn, send the returned UUID:

```json
{"question":"còn khu B thì sao?","conversationId":"<returned UUID>"}
```

`zoneCode` is optional, validated against CurrentUserContext before calling the
LLM, and retained as the viewing hint until updated. It does not restrict the
user's question to that zone or bypass tool authorization. The context also
contains at most 100 authorized zone names/codes. OWNER's directory is queried
by their farm at repository level; ADMIN's directory is global. The model must
resolve natural-language names from this directory, and fetch new live tools
when the follow-up changes zones. Ambiguous/missing names still need clarification.

GET `/api/agent/conversations` lists the current user's conversations, newest
updated first. GET `/api/agent/conversations/{id}/messages` returns chronological
message DTOs. DELETE `/api/agent/conversations/{id}` returns 204 and deletes both
messages and conversation. Another user's UUID yields 404 on read, delete and
continuation, including for ADMIN. List/get/delete do not consume the ask quota.

## Storage, memory and concurrency

Hibernate `ddl-auto=update` creates `agent_conversation` (UUID, FK to app_user)
and `agent_message` (identity ID, FK to conversation, role, text, modelUsed,
JSON-text toolsUsed, latencyMs, timestamp). Titles use the first 60 Unicode code
points. A completed turn stores a USER and ASSISTANT pair atomically. Upstream
failure rolls the transaction back; no incomplete turn is presented as an answer.

```yaml
agent:
  rate-limit-per-minute: ${AGENT_RATE_LIMIT_PER_MINUTE:10}
  memory:
    max-turns: ${AGENT_MEMORY_MAX_TURNS:6}
    max-characters: ${AGENT_MEMORY_MAX_CHARACTERS:12000}
```

One turn means one complete question/answer pair. Only the newest six pairs are
eligible; at most 12,000 content characters are included, in chronological order.
Older pairs are dropped intact, not truncated into partial advice. If the newest
pair alone exceeds the budget, history is empty. The current question is limited
to 4,000 characters; the zone hint is limited to 128. The bounded directory and
shared system instructions are additional to the history budget. The entire DB
conversation remains available from the messages endpoint.

Gemini accepts only one system message. The shared AgentSystemPrompt is augmented
with the context via a template parameter (JSON values are not template syntax).
Historical USER/ASSISTANT messages and the new question remain separate role
messages. History is built once outside the fallback closure: Gemini and DeepSeek
receive identical history/context. Old tool payloads and old tool calls are not
replayed; historical statements are not evidence of current conditions.

A pessimistic DB lock serializes turns/deletion on an existing conversation,
including across backend processes. The transaction/connection remains open
during the LLM request: this trades database connection capacity for strict turn
ordering. Distinct conversations can proceed concurrently. A provider failure
does not trigger retry except the existing Gemini chat 429 -> one DeepSeek retry.
DeepSeek thinking stays disabled; embeddings remain Gemini.

The sliding one-minute quota is per DB user ID, shared across that user's chats,
counted before waiting on a conversation lock. The 11th request returns 429 with
`Bạn đã gửi quá nhiều câu hỏi. Vui lòng thử lại sau một phút.` Failed/denied asks
also count. This quota is process-local, resets on restart, and is not shared
across replicas. It is separate from provider 429 and never invokes fallback.

## Tool-calling evaluation

AuthorizedToolCallback in the single registry wraps all six tools. A trusted,
request-local ToolInvocationRecorder travels through ToolContext, including
callback worker threads. Each actual invocation records:

```json
{"name":"getSensorData","arguments":{"zoneCode":"zoneA"},"outcome":"OK"}
```

Only key arguments (`zoneCode`, `query`, `stage`, `topic`, `limit`) are retained;
strings are capped at 128 characters (query 512). No sensor/weather/care/knowledge
payloads, credentials or unparsed JSON are stored. OK means usable output, EMPTY
means no usable output, DENIED means the exact safe authorization refusal.
No-data snapshots count as EMPTY. Retrieval failures caught by existing tools
also count as EMPTY; this is not a separate upstream-error classification.

Calls from a failed Gemini attempt and the successful fallback are both retained,
in completion order, including repeated calls. `modelUsed` on the answer identifies
the final responding provider; do not interpret toolsUsed as only that provider's
calls or as an accuracy judgment. It is an invocation trace, not proof of correct
selection/arguments or faithful reasoning. Label those separately for Chapter 5.

The same snapshot is returned to the caller and serialized to the ASSISTANT DB
row. USER rows have `[]`, no modelUsed and no latencyMs. Correlation logs:

```text
AI tool invoked requestId=<UUID> name=<tool> arguments=<key args> outcome=<status>
Agent conversation completed requestId=<UUID> conversationId=<UUID> modelUsed=<provider/model> toolsUsed=<JSON> latencyMs=<n>
```

The scheduler uses assess(), not the conversation service. It receives no memory,
recorder, persistence or per-user quota. Existing scheduler evidence/authentication
and model provenance remain intact.

## Supabase privacy

After Hibernate creates the tables, ConversationDatabasePrivacy atomically enables
RLS and revokes PUBLIC/anon/authenticated table grants before the application is
ready. No Supabase Auth policies are created: app_user/JJWT identities are separate
from Supabase Auth UUIDs. Only the privileged backend/table owner accesses these
tables via JDBC; current-user scoping is enforced in the application repositories.
Startup fails if the database role cannot configure these new tables. Repeated
startup is idempotent and does not change existing device/auth table permissions.

This follows [Supabase's guidance for new tables in exposed schemas](https://supabase.com/docs/guides/database/postgres/row-level-security).
