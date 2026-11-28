# Why this requires an implementation successor

The current sample code shares the primary DataSource/JPA transaction manager/coordinator. Its legacy ZoneSource catalog requires both existing policies to bind exactly to current_user. Hosted primary user is postgres with BYPASSRLS/CREATEROLE. New sample catalog correctly refuses that role.

Changing only DB_USERNAME fails FarmVisual's pg_has_role(current_user,farm-owner,USAGE) and import's pinned role hash; many existing RLS tables have no limited-role policy. Granting owner membership defeats the limited-role objective. Adding sample role to the two legacy ZS policies makes both policyRuntimeBinding and roleBinding false. Weakening postgres flags or deleting checks changes a live shared security contract and is rejected.

Isolate the sample connection/transaction/capability, keep the existing primary paths and introduce an explicit sample-only structural catalog adapter. This involves application wiring/internal authority changes and therefore needs D01–D08 approval before coding; it is not a ready-to-run env substitution. Existing ITS-1 API and caps do not change. No need to redesign FE or re-embed knowledge for this task.

Observed TLS detail: psql connected to pooler with verify-full and the existing Supabase CA. pg_stat_ssl.ssl=false describes the pooler→DB backend session, not absence of TLS on the psql→pooler link; Java actual-pool TLS/role proof remains NOT RUN. Initial client images/system bundle lacked the relevant CA; two failed verification attempts are retained, no TLS downgrade was used.
