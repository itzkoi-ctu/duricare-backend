# Reviewed release and later owner-run rollout

The restored service remains on its existing image/configuration. Do not run the previous failed operator packet or migrate again while reviewing this branch.

1. Review the full diff, tests and thesis evidence; authorize publication separately. The human creates/merges the PR. Existing CI/CD remains unchanged.
2. After the fixed artifact is deployed, verify the actual image and JAR digest. The absent public companion tables retain the legacy-compatible path; the private holding schema remains forensic evidence and is not deleted automatically.
3. Pin that JAR and generate a new packet, for example:

```text
python -B generate_operator_packet.py --jar /path/to/reviewed-release.jar --schema public --out /path/to/new-evidence-folder
```

`--resources` exists for local fixture/review only; it is not a release attestation. Inspect MANIFEST.json and hash all inputs/outputs. The renderer refuses old catalog resources and refuses overwriting different output bytes.

4. Reconfirm target database/schema/owner and the frozen publication IDs/manifests, queue and writer inventory. Read the holding-schema inventory if present. Obtain a separate maintenance window. Pause governance/import/review/publication writers and workers through the existing authorized process; account for other instances, not only Docker on one host.
5. Apply02-expand.sql then03-verifiers.sql only if target origin tables/functions are absent. Existing partial expansion is a diagnosis/review case, not permission to rerun or drop objects. The two files have separate transactions; a failed second step leaves the first committed.
6. Execute04-postcheck.sql. Its short read-only transaction fixes deparser visibility and checks the complete catalog, exact schema-bound function bodies and successor verifier readiness. Raw equality against the unbound template JSON is not this check. On failure keep evidence and follow the specifically approved recovery policy; never weaken the guard or rewrite expected metadata to match an unexplained database.
7. Resume the compatible image only after approved acceptance predicates pass. Verify startup, public HTTP and real authenticated draft/review/publication/citation scopes on approved TEST data before closing origin rollout. Provider/disclosure/budget and corpus replacement remain separate approvals.

The holding schema is retained; no automatic deletion, archival or migration-history rewrite is supplied. No one-click or zero-downtime rollback is promised. Follow the existing migration runbook's failure rules and review any preservation recovery before execution.
