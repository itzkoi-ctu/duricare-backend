# Phase 1B — ma trận nghiệm thu và bàn giao

Contract chuẩn: [phase-1b-contract.md](phase-1b-contract.md).
Ma trận gốc: 2026-10-18. Phạm vi GOV-001 được human chốt là K01–K09 và các bảo vệ nền 1B-1;
xem [báo cáo GOV-001 và kết quả kiểm chứng cô lập hiện tại](GOV-001-IMPLEMENTATION-REPORT.md). Các số liệu kiểm chứng 1B-1 trước GOV-001 chỉ là bằng chứng lịch sử trong workspace gốc. Những tình huống thuộc phase sau
vẫn là yêu cầu chưa triển khai, không được hiểu là đã PASS.

## Phân chia phase

| Phase | Thực hiện | Chưa làm | Bằng chứng giao tiếp theo |
| --- | --- | --- | --- |
| 1B-0 | Contract, state machine, tier policy, DTO/API, test matrix | Không Java/FE/SQL execution | Tài liệu nhất quán, JSON/links kiểm tra được |
| 1B-1 | Source, revision DRAFT, chunk, audit, CRUD + ownership + SQL guards liên quan | Không submit/review | HTTP CRUD thật, rollback/visibility/version tests |
| 1B-2 | Submit, withdraw SUBMITTED, immutable snapshots, clone revision/history | Chưa assign/decide | Snapshot bất biến, giới hạn active revision, clone đúng |
| 1B-3 | Assign/reassign, candidates/queues, review snapshot, withdraw IN_REVIEW | Chưa decision | Scope theo assignment, thay reviewer và race tests |
| 1B-4 | Decisions, tier assessment, permissions/concurrency hoàn chỉnh | Chưa publish/LLM | Vòng đời đầy đủ qua HTTP, audit/DB đối chiếu |
| 1B-5 | FE owner draft/source/version/submission | Chưa FE reviewer/admin queue | CRUD + gửi/sửa bản mới trên UI thật |
| 1B-6 | FE admin assign và reviewer decisions | Chưa publish | Hai browser session, version conflicts, permissions |
| 1B-7 | Nghiệm thu đa tài khoản, regression, rollout guide | Không tự deploy | Báo cáo tổng hợp và giới hạn |

1B-1 chuẩn bị enum revision đầy đủ, nhưng chỉ tạo DRAFT; không thêm endpoint giả
trả thành công cho phase chưa có. 1B-2 kiểm tra clone CHANGES_REQUESTED/APPROVED bằng
fixture DB trong test, không tạo API test giả để quyết định. Khi 1B-4 có thật phải
chạy lại vòng đời HTTP. Script schema từng phase nối tiếp, giữ an toàn dữ liệu 1A.

## Ma trận test bắt buộc

| ID | Phase | Tình huống | Kết quả |
| --- | --- | --- | --- |
| K01 | 1 | ADMIN và VERIFIED tạo source | Source + revision 1 + chunks + audit commit cùng nhau |
| K02 | 1 | OWNER, PENDING/SUSPENDED create/update | 403; không ghi DB |
| K03 | 1 | A tạo draft, B gọi list/detail/update/history | B không thấy row/count, direct 404 |
| K04 | 1 | ADMIN đọc draft A rồi cố sửa | Đọc được, sửa bị từ chối |
| K05 | 1 | Invalid enum, quá giới hạn, duplicate chunkId, ID source khác | 400; không lưu một phần |
| K06 | 1 | Lỗi insert chunk sau source | Rollback source/revision/audit |
| K07 | 1 | Hai PUT cùng version | Một 200, một 409; không trộn nội dung |
| K08 | 1 | Giả owner/status/tier được duyệt trong payload | 400; server không nhận quyền từ client |
| K09 | 1 | Page/size/status, query ownership | Bounds đúng; tổng count đúng phạm vi |
| K10 | 2 | Draft thiếu locator hoặc excerpt | Lưu được; submit 400 fieldErrors |
| K11 | 2 | Submit hợp lệ | SUBMITTED; snapshot và submittedAt đúng fixed Clock |
| K12 | 2 | Sửa metadata/chunk sau submit qua service và SQL | Bị chặn; snapshot không đổi |
| K13 | 2 | Withdraw SUBMITTED | WITHDRAWN; lý do/audit; không mở lại content |
| K14 | 2 | Clone latest terminal | revisionNumber mới, content copy, chunkId giữ, decision không copy |
| K15 | 2 | Clone từ bản cũ hoặc hai clone đồng thời | 409; tối đa một active revision |
| K16 | 2 | Submit/withdraw lặp hoặc stale | 409, không nhân audit |
| K17 | 3 | Assign reviewer hợp lệ | IN_REVIEW + ACTIVE + audit atomic |
| K18 | 3 | Assign self, ADMIN, disabled, unverified, suspended | 403/400 theo contract; không active assignment |
| K19 | 3 | Reviewer B đọc đúng snapshot | 200; không thấy draft/phiên bản khác/source history |
| K20 | 3 | Reviewer C chưa được giao | Review list rỗng, GET 404 |
| K21 | 3 | Reassign B -> C | Cũ REPLACED, mới ACTIVE; B 404, C 200 |
| K22 | 3 | Hai assign/reassign cùng version | Một thành công, một 409; chỉ một ACTIVE |
| K23 | 3 | Withdraw IN_REVIEW | Revision WITHDRAWN, assignment CANCELLED, quyền reviewer mất |
| K24 | 3 | Reviewer bị suspend | Queue read/decision bị từ chối; admin thấy assignment để đổi người |
| K25 | 4 | B quyết định APPROVED đủ căn cứ | Revision approved, assignment completed, decision+audit |
| K26 | 4 | UNKNOWN/missing rationale/checks false + APPROVED | 400; không quyết định |
| K27 | 4 | CHANGES_REQUESTED -> clone -> submit -> assign -> approve | Vòng đời HTTP thật; v1 giữ nguyên |
| K28 | 4 | REJECTED và lý do | Lưu kết quả; bản mới có thể được tạo theo contract |
| K29 | 4 | Reviewer chưa assigned/self/ADMIN/system identity | Không quyết định được |
| K30 | 4 | Suspend/disable đã commit trước decision | 403/401; không decision mới |
| K31 | 4 | Đồng thời suspend và decision | Kết quả theo thứ tự khóa, không quyền cached |
| K32 | 4 | Hai decision hoặc decision/reassign/withdraw race | Chỉ một chuyển hợp lệ, bên thua 409; audit khớp |
| K33 | 4 | Sửa/xóa/truncate audit; sửa/xóa decision | DB guard chặn trong DB test |
| K34 | 4 | Reviewer đã COMPLETED | Đọc lại snapshot mình quyết định; không đọc source revisions khác |
| K35 | 4 | chunkComments ID ngoài revision hoặc lặp | 400 |
| K36 | 4 | Reviewer tự khai conflict of interest | Không duyệt; hướng dẫn đổi reviewer |
| K37 | 4 | Lookup, submit, decision thiếu quyền | Không lộ metadata qua lỗi, count hoặc nested DTO |
| K38 | 4 | Toàn bộ workflow với provider clients có spy | Zero embedding/LLM/Qdrant calls từ module governance |
| K39 | 5 | Lưu form, reload, submit, read-only | Khớp dữ liệu DB/API; không fake persisted state |
| K40 | 5 | UTF-16/size/enum/chunk limits và mất kết nối | Validation đúng; không tự gửi lại mutation |
| K41 | 6 | Props/version thay đổi khi dialog đang mở | Capture version giữ nguyên; yêu cầu review mới |
| K42 | 6 | 409 thật từ hai phiên admin/reviewer | Không auto-retry; giữ reason; reload rồi explicit confirm |
| K43 | 6 | Reviewer mất quyền khi đã mở màn | Backend chặn, UI chặn; không loop |
| K44 | 5/6 | 375/768/1440, light/dark; loading/error/empty | Không tràn, đủ ảnh, mock trạng thái được ghi rõ |
| K45 | 7 | Auth, refresh, farm tools, Expert 1A regression | Không nới quyền, không làm hỏng scheduler |
| K46 | 7 | SQL upgrade lần đầu/lặp, invalid preflight | Repeatable; abort giữ dữ liệu và constraint cũ |

K18: caller không đủ role là 403; ADMIN đủ quyền nhưng chọn candidate không hợp
lệ là 400 `invalid_reviewer`, không trả chi tiết tài khoản không tồn tại. Khi
version/activeAssignment đã đổi giữa lookup và assign: 409. Thống nhất rule này
trong DTO/error mapper, không để mỗi endpoint trả tùy ý.

## Evidence và dữ liệu test

- Một ADMIN và ít nhất ba EXPERT: A owner, B reviewer, C người ngoài rồi được giao lại.
- User/profile không lấy ID cố định từ production; tạo fixtures trong DB test riêng.
- Dùng fixed Clock cho unit/integration kiểm tra timestamp/year; HTTP runtime
  evidence ghi timestamp thực và không gọi đó là nguồn nông học được xác minh.
- Các nguồn/đoạn test prefix TEST; không gán tác giả/cơ quan thật để giả tier.
- Seed source có tier giả lập chỉ nhằm test cơ chế; giữ nhãn đó trong evidence.
- HTTP evidence gồm method/path/status và DTO an toàn; không password/token/cookie.
- DB evidence đối chiếu actor, revision, assignment, decision và số audit.
- Không xóa audit shared. Cleanup bằng drop schema/database test sở hữu riêng;
  nếu không thể cleanup an toàn, ghi fixture IDs còn lại, không tắt trigger để xóa.
- Lưu tên test và kết quả thực tế. Tests phải gọi service/component thật, không
  viết lại thuật toán trong test rồi dùng nó làm bằng chứng implementation.
- Screenshot 375/1440 light/dark cho owner form, source detail/version, admin queue,
  assignment dialog, reviewer page và decision dialog; kiểm tra thêm 768.
- Browser phải chứng minh prop update trong dialog, không chỉ backend 409.
- UNKNOWN -> A/E giả lập trong test không phải bằng chứng chất lượng hay nguồn thật.

## Definition of done cho từng lượt

1. Đọc contract hiện hành (v1.1) và code hiện tại; nêu delta nếu cần sửa contract.
2. Chỉ implement endpoint/logic phase đó, dùng skill backend/frontend tương ứng.
3. Test đúng phạm vi + regressions cần thiết; không báo green từ artifact cũ.
4. Bằng chứng HTTP/browser tương ứng và DB cleanup.
5. Báo file đổi, schema steps, contract deviations, tests và giới hạn.
6. Không commit/push/deploy nếu chưa được yêu cầu.

## Bàn giao sang 1B-1

Prompt 1B-1 phải tham chiếu contract và ma trận này, chỉ giao:
source + DRAFT revision/chunks + audit, DTO validation, ownership, pagination,
optimistic locking, schema upgrade liên quan và K01–K09.
Kiểm tra thêm fail-closed 503 khi schema thiếu SQL guards (delta contract v1.1).

Không tạo review assignment/decision endpoints giả trong 1B-1. Dữ liệu forecast,
farm, Expert 1A và RAG hiện tại giữ nguyên. Module package đề xuất
`ctu.project.DuriCare.knowledge.governance` để phân biệt authoring với
`agent.knowledge` đang truy xuất runtime. Tái sử dụng Topic/Tier/GrowthStage,
CurrentUserContext và ExpertAuthorization; không tạo auth stack thứ hai.

## Verification của chính 1B-0

Chỉ kiểm tra tài liệu: các link local tồn tại, JSON fenced examples parse được,
endpoint method/path không trùng trong contract, tên enum khớp code và diff sạch.
Không chạy JUnit/browser hoặc gọi DB để giả làm bằng chứng functionality 1B.
