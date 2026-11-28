# Proposed thesis record — RR-INV-20261128

Requirement: safely deploy a bounded manual sample without granting the sample data path owner privileges. Initial source d174323/merge a75c752 uses primary JPA/JDBC resources; hosted postgres has BYPASSRLS/CREATEROLE. Source investigation identified FarmVisual owner-membership, import role hash and ZS exact current_user policy contracts. Decision proposed: an independently authenticated sample pool plus sample-only readiness, keeping accepted primary paths intact.

Verified: read-only VPS metadata and DB catalog inventory; TLS verify-full client to pooler;11 SQL probes on a copied local PostgreSQL fixture. Not implemented: successor application/transaction wiring, new live role/grants/config and deployment. All20 acceptance cases NOT RUN. No new role/schema on hosted DB, cloud write, provider request, source/CI/CD/infra change. Before/after state and failed TLS/Docker startup probes retained. This finding corrects the assumption that a limited user can be substituted as one environment value.

Future shared thesis/evidence updates must use the approved docs revision, include exact implementation/test/PR references when real and stop for human academic review. No full phase closure, security isolation of the whole backend process or performance guarantee claimed.
