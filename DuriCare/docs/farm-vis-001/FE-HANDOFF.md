# FARM-VIS-001 frontend handoff

Backend base 0b9aefecda845a8bd85de522be3eb235e547aa0b; approved C0-v2 fd3d3a313f6392a9aeac90416818e42a732c02f613365678e278c3d26374c61b.
The approved normative files in c0/ are unchanged; this note adds implementation
binding and verification limits. FE work is owned by Antigravity, not implemented here.

1. Keep new version tokens as exact decimal strings. Existing numeric IDs/versions
   retain their API format; reject unsafe numeric IDs rather than rounding them.
2. Read both version and zoneCatalogHash before editing. New Zones are unplaced,
   deleted/moved placements are omitted/count-only without server data repair.
3. Preserve operation UUID and canonical body across timeout/network uncertainty.
   Operation 404 during an in-flight write is not rollback proof. Historical receipt
   proves only its applied snapshot; never render it as the current scoped layout.
4. Never silently choose new UUIDs or merge conflicts. Preserve user edits and reload
   both concurrency tokens for explicit conflict resolution.
5. OWNER reads only its Farm, ADMIN edits, EXPERT has no grant. Gate/auth/empty/error/
   large-version/overflow/recovery states need explicit components and tests.
6. Use bounded keyset source selectors, re-read chosen detail, retain latest closed
   assignment version, and display REGISTRY_ONLY honestly. Reuse current assignment
   APIs; no code/MQTT rename, automatic exclusive swap or implied provider connection.
7. Match all HUMAN-approved Stitch page, modal/form, badge, button, sidebar active/
   hover and mobile specifications. Do not redesign approved positions or tokens.
8. Zone creation/metadata, layout save and source assignment are separate operations.
   Do not present a multi-API edit as one atomic save. A created Zone remains unplaced
   if its later layout save fails; retain/recover it rather than auto-deleting it.

Backend validation is recorded in the separate evidence report/matrix. Real frontend
and integrated user acceptance are NOT RUN by this backend task.
