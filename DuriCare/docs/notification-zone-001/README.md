# NOTIFICATION-ZONE-001 — private per-Zone Telegram routing

Implementation candidate on `codex/notification-zone-001`, base `39758abb8b0bf30dffba104bbf6f3061f8c8117b`. Human approved C0 D01–D08 and separate worktree provisioning. Approval is for implementation and isolated testing only; it does not authorize final commit/push, real migration, deployment, webhook registration or real messages.

Approved C0 aggregate SHA-256: `3ba045de03617cf0f8e690e4aacfa70f1c67ce73ba290bfa0c88718cfa85d888`. See the unchanged contract copies under `approved-c0/` and the implementation verification report delivered with this candidate.

The portal authenticates the current enabled ADMIN/OWNER, creates a ten-minute random challenge, and confirms a private-chat candidate separately. A forwarded link alone grants no Zone access. The bot then provides `/zones` and `/settings` buttons to explicitly enable HARD and/or AGENTIC notifications for selected authorized Zone IDs. Email and Zone code never establish identity. EXPERT receives no new operational grant. `/stop` asks for confirmation and disables all own subscriptions.

OFF retains the existing legacy destination and does not query the new tables. ON routes typed Alert/Zone/Farm IDs into an outbox in the Alert transaction, never inferring scope from message text. Telegram HTTP runs after commit. New delivery admission rechecks enabled account, Farm ownership, epoch, binding generation, per-kind selection and Alert status. No recipients means no private delivery and no broadcast fallback. The in-app Alert list and IoTLab operational-health destination stay unchanged.

The existing Telegram transport retains its component name and properties. `NotificationRouter` is the single `NotificationSender` port bean. Controllers decode bounded requests and delegate; service owns linking and orchestration, repository owns schema-qualified SQL, client owns HTTP, worker triggers delivery cycles. No new persistence entity is scanned by Hibernate and no dependency is added.

Review `API-HANDOFF.md`, `OPERATIONS.md` and `THESIS-PROPOSED.md`. FE still needs its own approved Stitch packet. Do not enable this feature merely because local tests pass.
