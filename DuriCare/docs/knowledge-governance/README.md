# Knowledge governance — Expert Phase 1B

<!-- GOV-NEXT-SYNC-20261029 -->

## Latest FE remediation and next-phase reconciliation — 2026-10-29

The latest R8.6 candidate passed independent local/mock review with no remaining blocking finding in the reviewed scope. Its exact tested sources are now committed on the remote task branch at `a2386d1c4f9df95e2f795aa8803745f98a28d092` (MCP verified); FE main remains `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Merge/deployed R8.6 acceptance is not established. Earlier integrated FE/main deployment and this remediation are separate milestones.

The earlier open-FE/no-manual-evidence statements in this document are historical. Latest scoped manual/mock results and limits are centralized in [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md).

See the local shared packet `DOCS_ROOT/KNOWLEDGE-NEXT-PHASES-2026-10-29.md` and `DOCS_ROOT/thesis/evidence/GOV-002/2026-10-29-R86-CLOSURE.md`. These new docs are local/unpublished; approved DOCS_REVISION remains 3903e3a3. No new contract approval or release permission.


## Deployment update — 2026-10-29

**GOV-ID-001 and FE-GOV-002: DEPLOYED — HUMAN REPORTED.** Backend GOV-002 /
GOV-ID-001 is integrated through PR #17; frontend through PR #6. See the
[dated deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md) for exact SHAs,
historical test results, the separate test-project migration and two open FE P2
callback reproductions. Independent runtime/integration acceptance is not
established. APPROVED remains distinct from publication/RAG. The earlier
local-only and awaiting-review statements below describe their original dates;
this local documentation follow-up is not yet published.

## Current local handoff — 2026-10-28

The GOV-001 status below is a historical snapshot. The local GOV-002 1B-2/3/4
candidate and its evidence are described in [GOV-002 implementation report](GOV-002-IMPLEMENTATION-REPORT.md).
Code-review readiness does not establish merge, migration, FE integration or production readiness.

The ADMIN ownership integration gap is documented separately; Governance v1.1 is
not rewritten:

- [GOV-ID-001 identity addendum](GOV-002-IDENTITY-ADDENDUM.md): one server-supplied user.id in login and /me; no capability aliases.
- [Backend implementation prompt](GOV-002-IDENTITY-IMPLEMENTATION-PROMPT.md): inspect pre-existing code and complete tests/evidence.
- [Identity acceptance ID01–ID12](GOV-002-IDENTITY-ACCEPTANCE.md): fresh backend results; FE integration remains separately unverified.
- [Identity FE reconciliation](GOV-002-IDENTITY-FRONTEND-HANDOFF.md): real response contract, ownership/status checks and unresolved browser gates.
- [Original GOV-002 frontend handoff](GOV-002-FRONTEND-HANDOFF.md): eleven Governance APIs and their approved behavior.

The earlier 35-file/final-offline-03 evidence applies to its recorded candidate.
Fresh identity implementation/test evidence and full/identity-only diffs are in
[GOV-ID-001 implementation report](GOV-ID-001-IMPLEMENTATION-REPORT.md). These local documents are not remotely published.
The historical sections below retain their original context.


Ngày chốt thiết kế: 2026-10-18 (Asia/Bangkok).

**Trạng thái GOV-001: contract v1.1 và K01–K09 được human phê duyệt; candidate backend 1B-1 được triển khai và kiểm chứng trong worktree/DB cô lập. Chờ ChatGPT Planner review và human phê duyệt Git. Các phase 1B-2 trở đi chưa triển khai.**

- [Contract v1.1](phase-1b-contract.md): phạm vi, quyền, dữ liệu, trạng thái, API và ví dụ.
- [Ma trận nghiệm thu và bàn giao](phase-1b-acceptance.md): các phase nhỏ, test và bằng chứng bắt buộc.
- [Báo cáo GOV-001](GOV-001-IMPLEMENTATION-REPORT.md): phạm vi candidate, migration/readiness/privacy, kết quả test hiện tại và giới hạn production.
- Các báo cáo `phase-1b1-implementation.md` / `phase-1b1-verification.md` và số liệu 20 test trước đây là bằng chứng lịch sử trong workspace `feature/expert-role`; không được nhập vào candidate này hoặc cộng vào kết quả hiện tại.

Contract là đầu vào chung cho backend và frontend. Khi phát hiện cần đổi contract,
ghi quyết định và tăng phiên bản tài liệu trước khi đổi code/API. Không tự thêm
trạng thái, endpoint hay quyền khác trong từng prompt triển khai.

Điểm xuất phát đã đọc trong repository:

- `expert/ExpertAuthorization.java`: kiểm tra EXPERT VERIFIED từ DB ở mỗi lần gọi.
- `expert/ExpertDtos.java`: profile và version từ Phase 1A; user/profile dùng Long ID.
- `auth/CurrentUserContext.java`: EXPERT không có quyền vận hành farm.
- `device/enums/GrowthStage.java`: 7 giai đoạn hiện có.
- `agent/knowledge/KnowledgeEntry.java`: Topic và Tier dùng chung hiện có.
- `agent/knowledge/KnowledgeProperties.java`: trọng số retrieval lấy từ cấu hình.
- `src/main/resources/db/expert-phase1a.sql`: cách nâng cấp DB tường minh hiện tại.
- Frontend có ExpertShell, `/knowledge`, `/settings/experts`, shared axios và role guards.

Tài liệu này không xác nhận một lần deploy, thay đổi DB hoặc test nghiệp vụ 1B.
Luồng RAG hiện tại được mô tả riêng tại [knowledge-retrieval.md](../knowledge-retrieval.md).

## Quyết định thiết kế v1

| Mã | Quyết định |
| --- | --- |
| D01 | Duyệt một phiên bản gồm metadata nguồn và toàn bộ chunk, chưa duyệt từng chunk độc lập. |
| D02 | Nội dung đã gửi là snapshot bất biến; yêu cầu sửa tạo revision mới. |
| D03 | ADMIN điều phối; chỉ EXPERT VERIFIED được phân công mới quyết định chuyên môn. |
| D04 | Một source có tối đa một revision đang hoạt động; một revision có tối đa một assignment ACTIVE. |
| D05 | Rút SUBMITTED/IN_REVIEW thành WITHDRAWN, không mở khóa bản cũ. |
| D06 | Đổi reviewer tạo assignment mới và đánh dấu assignment cũ REPLACED trong cùng transaction. |
| D07 | Không upload/fetch URL/OCR/embedding/LLM/publication trong 1B. |
| D08 | Phân tầng dùng chính sách riêng DURI-1B-v1; UNKNOWN không đủ điều kiện APPROVED. |
| D09 | Chủ hồ sơ là người tạo, không chuyển chủ hoặc sửa chéo trong 1B. |
| D10 | Tất cả hành động có version và audit; actor/owner lấy từ identity server. |
| D11 | Chỉ admin và chủ hồ sơ đọc toàn bộ source; reviewer chỉ đọc đúng snapshot được cấp qua review endpoint. |
| D12 | APPROVED chỉ nghĩa là đã thẩm định; chưa đưa vào Agent. |
| D13 | v1.1: API governance trả 503 schema_not_ready nếu thiếu RLS/trigger upgrade; ddl-auto không đủ để mở chức năng. |

## Kiểm chứng tài liệu 1B-0

Đã kiểm tra ngày 2026-10-18: 3 tài liệu, 4 ví dụ JSON parse thành công,
4 link Markdown nội bộ resolve được, 17 method/path API không trùng và 7 stage
khớp enum hiện tại. `git diff --check` không có lỗi whitespace trên thay đổi tracked.
Đây là snapshot kiểm tra contract ngày 2026-10-18; tại thời điểm đó 46 tình huống trong ma trận vẫn là yêu cầu chưa triển khai. Trạng thái GOV-001 hiện tại chỉ bao gồm K01–K09 và các bảo vệ nền 1B-1, xem báo cáo được liên kết ở trên.
