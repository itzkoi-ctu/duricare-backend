# CHAT-QUALITY-001 — current candidate

The current combined candidate adds HUMAN-approved DeepSeek-primary chat routing
to the earlier source/tier citation correction in the same isolated worktree.

- [Current DeepSeek routing,503 tests, env and review report](DEEPSEEK-PRIMARY-REPORT.md)
- [Current machine-readable test results](deepseek-test-results.json)
- [Historical citation-only implementation](IMPLEMENTATION-REPORT.md)
- [Citation scenario matrix](SCENARIOS.md)
- [Thesis traceability](THESIS-NOTE.md)

Default chat: DeepSeek → Gemini on chat429 only. Scheduler: Gemini → DeepSeek
on chat429 only. Embedding: existing Gemini. Optional rollback setting:
AGENT_CHAT_PRIMARY_PROVIDER=gemini. No migration; no deploy/commit/push performed.
