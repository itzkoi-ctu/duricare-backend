# Future FE binding — no FE implementation permission

Use the approved CTU design tokens/sidebar, equal badge/button heights and radii. Requires a complete Stitch packet (desktop/mobile375,light/dark,VI/EN) and HUMAN approval before Antigravity code. Do not redesign accepted source-management pages beyond a defined entry.

| Surface | Required behavior |
|---|---|
| Current source card | Separate Assigned / PollingOFF / Readings status; sample action is not “turn on device”. |
| Eligibility | ADMIN only; hide writes for OWNER/EXPERT; disabled flag/error/pending/BLOCKED remain distinct. |
| Sample form | Exact Farm/Zone/Sensor/type/unit/source and paused status visible; UTC window controls with local time labels. |
| Confirmation | Explain one page<=10,HTTP cap4,deadline90s, possible partial/history rows, no scheduled checkpoint advance. |
| Submitting | Disable duplicate submits; capture one UUID and exact body; no automatic retries. |
| Unknown/timeout | Keep actor+operation identity, GET historical result; never infer cancellation/rollback from client abort. |
| Inserted sample | Show accepted source-linked rows/time/unit and item refs; separate subsequent source-status refresh. |
| Empty/duplicates/collision | Plain language “Không có dữ liệu mới” / “Dữ liệu cũ thiếu nguồn”; no false success badge. |
| Limited/partial/expired | Explicit number saved and remaining uncertainty, not a full sync or destructive cleanup. |
| Recovery/history | Historical result separate from current mapping; actor switch/logout clears local recovery references safely. |

Technical IDs/UUIDs appear in optional support/recovery details, not primary product prose. Long metadata,keyboard/focus,internal scrolling,unsaved/back,pendingclose and screen-reader states must be designed. All request IDs/versions remain strings. No fake date/count or “device online” inference.
