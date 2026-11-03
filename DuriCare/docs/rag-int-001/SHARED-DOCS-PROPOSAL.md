# Separate shared documentation proposal

The proposed eight-register/two-record documentation update targets observed docs
main `c7981df9ac6fe054d11449f7402141e7e9af2b0e`. It is retained separately from
the backend patch:

`E:/CTU/LuanVan/verification/rag-int-001/shared-docs.patch`

Its verified input Git blobs, exact proposed files and apply/whitespace/reverse
checks are in `inputs/observed-docs-main`, `shared-docs-proposal` and
`shared-docs-check.json` under that evidence root. The canonical dirty docs
checkout was not edited. The approved nine-file contract remains unchanged.

A unified patch contains required blank context markers. Keep the docs patch as
its own artifact rather than embedding those markers as newly added backend text
lines. No shared docs publication, commit, PR or merge is implied.


2026-11-03 remediation proposal: E:/CTU/LuanVan/verification/rag-int-001-remediation-2026-11-03/shared-docs.patch. The prior2026-11-02 patch above is historical. Both target the verified observed docs revision; neither was applied to the canonical dirty checkout.
