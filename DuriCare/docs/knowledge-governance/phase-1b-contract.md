# Expert Phase 1B — Contract v1.1

Ngày: 2026-10-18. Trạng thái: thiết kế để triển khai, không phải mô tả API đã chạy.

Delta v1.1 (khi triển khai 1B-1): thêm lỗi 503 schema_not_ready nếu bảng do Hibernate
tạo chưa có privacy/audit guards từ SQL upgrade. Không đổi DTO hoặc workflow.

## 1. Mục tiêu và biên giới

Một ADMIN và các EXPERT có thể tạo, gửi, phân công, yêu cầu sửa, duyệt/từ chối
một hồ sơ nguồn. Quyết định luôn truy nguyên được đúng snapshot đã xem.

1B lưu metadata, văn bản và audit trong PostgreSQL. Khai báo URL/tham chiếu và
nhập trích đoạn bằng tay; server không tải URL, không nhận file và không gọi LLM.
Không thay đổi JSON tri thức đang dùng, Qdrant, ranking, tool registry, scheduler,
ThresholdPolicy hoặc farm-scoping. Không gán nguồn suy đoán cho bảy chunk cũ.

Không có xuất bản, hard-delete, chuyển chủ, đồng biên soạn hay public catalog trong 1B.
Không có quyền duyệt đặc biệt cho ADMIN hoặc tác vụ hệ thống/scheduler.

## 2. Từ vựng và ID

- Source: một hồ sơ cho một tài liệu/ấn bản hoặc một biên bản phỏng vấn cụ thể.
- Revision: snapshot metadata nguồn và bộ chunk. Khi đã gửi, content bất biến;
  trạng thái và các timestamp workflow vẫn được cập nhật có kiểm soát.
- Chunk: một đơn vị nội dung có trích đoạn, vị trí và điều kiện áp dụng.
- Assignment: một lần giao reviewer cho đúng revision.
- Decision: một quyết định cuối cùng của assignment; không sửa sau khi gửi.
- `APPROVED` không đồng nghĩa `PUBLISHED` (1B không có trạng thái PUBLISHED).

ID nghiệp vụ mới: UUID string cho source/revision/chunk/assignment/decision/event.
User ID và ExpertProfile ID vẫn là Long; `reviewerUserId` luôn là User ID,
không phải ExpertProfile ID.

`revisionNumber` là số nghiệp vụ 1,2,... trong source. `version` là số optimistic
locking non-negative do server trả về. Client không tự cộng hoặc dự đoán version.
Mọi datetime là UTC ISO-8601; server dùng Clock, client chỉ định dạng hiển thị.

Topic dùng enum hiện có: IRRIGATION, FERTILIZATION, GENERAL.
Stage: KIEN_THIET_CO_BAN, XIET_NUOC, RA_HOA, DAU_TRAI, PHAT_TRIEN_TRAI,
TRUOC_THU_HOACH, CHIN_THU_HOACH. `null` nghĩa là tác giả chủ động chọn áp dụng chung.
Tier dùng enum hiện có: A,B,C,D,E,UNKNOWN.

## 3. Quyền và visibility

Mọi route mới yêu cầu Bearer qua filter hiện tại. Tài khoản disabled/deleted/token
stale bị 401 theo 1A. Danh tính actor do server xác định, không nhận từ request.

| Hành động | ADMIN enabled | EXPERT VERIFIED enabled | EXPERT PENDING/SUSPENDED enabled | OWNER |
| --- | --- | --- | --- | --- |
| Tạo source | Có | Có | Không | Không |
| List/detail source | Tất cả | Của mình | Của mình, chỉ đọc | Không |
| Sửa DRAFT, gửi, tạo revision mới, rút | Chỉ của mình | Chỉ của mình | Không | Không |
| Hàng chờ, danh sách reviewer, assign/reassign | Có | Không | Không | Không |
| Đọc review snapshot | Tất cả | ACTIVE của mình hoặc COMPLETED mình đã quyết định | Không | Không |
| Gửi decision | Không | ACTIVE của mình, không là contributor | Không | Không |
| Source history | Tất cả | Của mình | Của mình | Không |

EXPERT đang reviewer không được đọc các revision khác, draft mới, danh sách/history
của source chỉ nhờ có assignment. Review GET chỉ chứa đúng revision và assignment;
không lộ con trỏ draft/latest khác. Reviewer cũ REPLACED/CANCELLED nhận 404.

Sai role hoặc EXPERT chưa đủ trạng thái cho chức năng: 403 `{"error":"forbidden"}`.
Một EXPERT có role đúng nhưng tài nguyên riêng tư không thuộc phạm vi: 404 như
tài nguyên không tồn tại. Áp dụng cả endpoint danh sách, totalElements và history.
List lọc quyền tại repository; không fetch tất cả rồi lọc Java.

EXPERT mutations gọi helper VERIFIED của 1A và kiểm tra ownership/assignment thêm.
PENDING/SUSPENDED chỉ đọc source của mình bằng chính sách read riêng, không bỏ
qua status check trên đường ghi. SUSPENDED không làm mất các decision lịch sử.

## 4. Mô hình lưu trữ logic

Tên bảng dự kiến, DTO không serialize entity. Đây chưa phải migration SQL.

### KnowledgeSource (`knowledge_source`)

- id UUID; ownerUserId immutable FK app_user; createdAt; updatedAt; version.
- latestRevisionId nullable khi tạo trong transaction; chỉ tới revision của source này.
- Owner cũng là contributor duy nhất của mọi revision trong 1B.
- Source không chứa metadata tài liệu mutable; title/author nằm trong revision.

### KnowledgeSourceRevision (`knowledge_source_revision`)

- id, sourceId, revisionNumber, baseRevisionId nullable, status, version.
- title, authors (string), publisher, sourceType, year nullable, edition nullable.
- sourceUrl nullable, evidenceReference nullable, provenanceNotes nullable.
- proposedTier default UNKNOWN, proposedTierRationale nullable.
- createdAt, updatedAt, submittedAt nullable, closedAt nullable.
- submittedBy nullable server actor; withdrawalReason nullable.
- tierPolicyVersion được server chốt khi submit là DURI-1B-v1.
- `sourceType`: OFFICIAL_DOCUMENT, RESEARCH_PUBLICATION,
  RESEARCH_INSTITUTE_GUIDE, COOPERATIVE_MANUAL, COMMERCIAL_GUIDE,
  FIELD_INTERVIEW, OTHER.
- assessedTier/tierRationale lấy từ decision của revision, không được tác giả sửa.

### KnowledgeChunkRevision (`knowledge_chunk_revision`)

- id UUID là ID row; revisionId FK; chunkId UUID là danh tính logic xuyên revision.
- position (0-based), title, topic, stage nullable, content, originalExcerpt, locator.
- applicabilityNotes nullable; measurementNotes nullable.
- UNIQUE(revisionId,chunkId), UNIQUE(revisionId,position).
- Cùng chunkId chỉ được tái sử dụng trong cùng source; cấm lấy ID từ source khác.
- Khi clone revision, giữ chunkId của đoạn cũ; đoạn thêm mới nhận UUID mới.
- Xóa chunk khỏi DRAFT chỉ xóa bản đang sửa, không tác động bản cũ.

### KnowledgeReviewAssignment (`knowledge_review_assignment`)

- id, revisionId, reviewerUserId, assignedBy, assignedAt, assignmentReason, version.
- status: ACTIVE, COMPLETED, REPLACED, CANCELLED.
- closedAt nullable, closedBy nullable, closureReason nullable,
  replacesAssignmentId nullable.
- ACTIVE có thể trỏ reviewer vừa bị đình chỉ; assignment vẫn quan sát được là
  không còn actionable. Không có job tự đổi người; ADMIN reassign hoặc owner withdraw.

### KnowledgeReviewDecision (`knowledge_review_decision`)

- id, assignmentId UNIQUE, revisionId, reviewerUserId, decidedAt.
- outcome: APPROVED, CHANGES_REQUESTED, REJECTED; reason bắt buộc.
- assessedTier, tierRationale nullable theo decision rule bên dưới.
- conflictOfInterestDeclared boolean (phải false khi gửi decision).
- chunkComments: JSON array `{chunkId, comment}`; chỉ ID thuộc revision này.
- checkedSource, checkedFaithfulness, checkedApplicability: boolean.
- Các check là xác nhận của reviewer, không phải kết quả tự kiểm chứng bằng AI.
- Snapshot bất biến, không có API sửa/xóa.

### KnowledgeAuditEvent (`knowledge_audit_event`)

- id, sourceId, revisionId nullable, assignmentId nullable, actorUserId, occurredAt.
- action, previousStatus/newStatus nullable, reason nullable,
  previousVersion/newVersion nullable, metadata JSON có allowlist.
- action: SOURCE_CREATED, DRAFT_SAVED, REVISION_CREATED, SUBMITTED, WITHDRAWN,
  ASSIGNED, REASSIGNED, DECIDED.
- DRAFT_SAVED lưu revision ID/version và các nhóm field/chunkId thay đổi;
  không phải một bản sao đầy đủ sau mỗi lần gõ. Chỉ revision đã submit là snapshot
  lịch sử nội dung được bảo đảm; không hứa khôi phục từng lần lưu draft.
- Không log password/token, request header hoặc toàn bộ văn bản vào application log.
- Chặn sửa/xóa audit và decision, không cascade delete theo user/source.

### Ràng buộc và schema rollout

- UNIQUE(sourceId,revisionNumber); revisionNumber >=1, version >=0.
- Partial unique sourceId với status DRAFT/SUBMITTED/IN_REVIEW: tối đa một revision active.
- Partial unique revisionId cho assignment ACTIVE: tối đa một reviewer active.
- baseRevisionId phải cùng source và đúng bản latest khi tạo; cấm cycle.
- Chỉ DRAFT được thay content/chunk; DB guard bảo vệ snapshot đã submit.
- Các field immutable (owner, revision ancestry, decision identity) không nhận PUT.
- Index FK và đường list: owner/createdAt/id, source/revisionNumber,
  revision status/submittedAt/id, reviewer/status/assignedAt/id, audit source/time/id.
- Dùng schema convention hiện tại; chuẩn bị script SQL tường minh có transaction,
  preflight và chạy lại an toàn cho constraint/trigger/index Hibernate không đảm bảo.
- Nếu DB có anon/authenticated roles: giữ bảng chỉ cho backend, không cấp đọc từ browser.
  Không tạo các role cloud ở DB shared chỉ để chạy test. Kiểm tra grant theo môi trường.
- 1B-0 không thực thi DDL; rollout và rollback instructions thuộc phase triển khai.

## 5. Validation và giới hạn

Quy ước chuỗi: trim đầu/cuối của text thường, giữ xuống dòng nội dung; blank optional
thành null. Không tự đổi số liệu, đơn vị, tên tác giả hoặc rút gọn trích đoạn.
Giới hạn chuỗi đo theo UTF-16 code units (Java String.length/JS length).

| Field | Giới hạn | Lưu draft | Submit |
| --- | --- | --- | --- |
| title nguồn | 300 | Bắt buộc | Bắt buộc |
| authors / publisher | 1000 / 300 | Nullable | Ít nhất một có giá trị |
| sourceType | Enum | Bắt buộc | Bắt buộc |
| year | 1000..năm hiện tại từ Clock | Nullable | Có thể null nếu không biết |
| edition | 100 | Nullable | Nullable |
| sourceUrl | 2048, URL tuyệt đối HTTP(S), không userinfo | Nullable | sourceUrl hoặc evidenceReference |
| evidenceReference | 2000 | Nullable | sourceUrl hoặc evidenceReference |
| provenanceNotes | 4000 | Nullable | FIELD_INTERVIEW/OTHER bắt buộc |
| proposedTier | Enum, mặc định UNKNOWN | Có | Có thể UNKNOWN để reviewer đánh giá |
| proposedTierRationale | 4000 | Bắt buộc nếu đề xuất A–E | Cùng quy tắc |
| chunks | 0..20 | Có thể rỗng | 1..20 |
| chunk title | 200 | Bắt buộc nếu có chunk | Bắt buộc |
| topic | Enum | Bắt buộc nếu có chunk | Bắt buộc |
| stage | Enum hoặc null | Field phải hiện diện | Null = áp dụng chung |
| content | 8000 | Có thể chuỗi rỗng | Không blank |
| originalExcerpt | 12000 | Có thể chuỗi rỗng | Không blank |
| locator | 500 | Có thể chuỗi rỗng | Không blank |
| applicabilityNotes / measurementNotes | 4000 mỗi field | Nullable | Reviewer kiểm tra đủ căn cứ |
| action reason / tierRationale | 4000 | Theo endpoint | Không blank khi yêu cầu |
| chunkComments | Tối đa 20, một comment/chunkId, 4000/comment | N/A | ID thuộc revision |

JSON request tối đa 2 MiB (413 khi quá giới hạn). Không URL fetching/SSRF,
file upload hoặc HTML rendering; FE hiển thị text được escape. Liên kết ngoài
chỉ HTTP(S), mở với noopener/noreferrer. Năm không biết phải để null, không bịa.

PUT draft là replace toàn bộ metadata + chunk list, không phải PATCH.
Client round-trip các chunkId cũ; chunk mới gửi chunkId=null, server sinh ID và
trả lại. Không nhận row ID. ChunkId non-null không có trong draft hiện tại bị 400;
không cho client tự đưa ID mới hoặc hồi sinh ID đã xóa. Array order quyết định position.
Server bỏ qua thứ tự nhập fields nhưng không chấp nhận field nghiệp vụ do server
quản lý (owner/status/revisionNumber/assessedTier/reviewer) trong create/update DTO.
Unknown request fields của module mới trả 400 để tránh thao tác tưởng là đã lưu.

## 6. Chính sách tầng DURI-1B-v1

Đây là chính sách nội bộ của đề tài, không được gọi là chuẩn NATO hoặc xác nhận
khoa học cho các trọng số. Không phân tầng tự động chỉ từ sourceType/tên cơ quan.

| Tier | Tiêu chí ứng viên | Bằng chứng cần được reviewer ghi nhận |
| --- | --- | --- |
| A | Văn bản chính thức của cơ quan chuyên ngành; nghiên cứu khoa học đã công bố với xuất xứ và quy trình thẩm định xác định được | Cơ quan/tác giả, tài liệu cụ thể, locator, phạm vi và căn cứ tính chính thức/thẩm định |
| B | Hướng dẫn kỹ thuật do viện/trung tâm nghiên cứu hoặc khuyến nông có chuyên môn phát hành, chưa đủ tiêu chí A | Tài liệu cụ thể và trách nhiệm chuyên môn của đơn vị phát hành |
| C | Quy trình hợp tác xã/tổ chức sản xuất có hồ sơ áp dụng, truy nguyên và người chịu trách nhiệm | Hồ sơ quy trình, bối cảnh áp dụng; nhãn VietGAP đơn lẻ không đủ |
| D | Tài liệu thương mại/nhà cung cấp có xuất xứ và lợi ích thương mại được khai báo | Bên phát hành, tài liệu và phạm vi khuyến nghị |
| E | Kinh nghiệm/phỏng vấn thực địa có biên bản truy nguyên | Mã biên bản, thời gian/bối cảnh, người ghi nhận; có thể dùng mã người tham gia thay tên công khai |
| UNKNOWN | Không đủ bằng chứng phân loại | Giữ unknown, yêu cầu bổ sung hoặc từ chối |

Một bài do chuyên gia viết nhưng không có xuất xứ/quy trình thẩm định không tự
thành A. Chọn tier dựa bằng chứng theo phiên bản; sourceType không quyết định tier.
Khi chưa phân biệt được, giữ UNKNOWN thay vì chọn tầng cao nhất.

Decision APPROVED yêu cầu assessedTier=A–E, tierRationale không blank,
checkedSource/checkedFaithfulness/checkedApplicability=true và no conflict of interest.
CHANGES_REQUESTED/REJECTED có thể assessedTier=UNKNOWN; nếu A–E phải có rationale.
Không sửa proposedTier sau submit để khớp reviewer. UI hiển thị cả proposed và assessed.
Không lưu numeric weight; runtime hiện tại A=1, B=.9, C=.85, D=.5, E=.6, UNKNOWN=.5
chỉ là cấu hình retrieval, không ảnh hưởng quyền hoặc điều kiện thẩm định 1B.

Kiểm tra nội dung gồm đơn vị đo, cách đo, giống cây, đất, stage và phạm vi áp dụng.
Nguồn chất lượng cao không chứng minh mọi diễn giải đều đúng. Không coi phần trăm
sensor mặc nhiên cùng đại lượng với độ ẩm trọng lượng/thể tích trong tài liệu.

## 7. State machine

| Trước | Hành động | Sau | Assignment |
| --- | --- | --- | --- |
| DRAFT | owner save | DRAFT | Không |
| DRAFT | owner submit | SUBMITTED | Không |
| SUBMITTED | admin assign | IN_REVIEW | Tạo ACTIVE |
| IN_REVIEW | admin reassign | IN_REVIEW | Cũ REPLACED, mới ACTIVE |
| SUBMITTED | owner withdraw | WITHDRAWN | Không |
| IN_REVIEW | owner withdraw | WITHDRAWN | ACTIVE -> CANCELLED |
| IN_REVIEW | reviewer decision | APPROVED / CHANGES_REQUESTED / REJECTED | ACTIVE -> COMPLETED |
| APPROVED / CHANGES_REQUESTED / REJECTED / WITHDRAWN | owner create next revision | Bản mới DRAFT; bản cũ không đổi | Không copy assignment/decision |

WITHDRAWN là bổ sung đã chốt ở 1B-0 để có đường rút mà không mở khóa snapshot.
Không có terminal -> DRAFT trên cùng row. Không có reassign khi terminal.
Không có submit lặp, decide lặp, assign khi DRAFT hoặc rút bản APPROVED.
Mọi thao tác lặp/stale/không hợp trạng thái trả 409, không âm thầm thành công.

Tạo revision tiếp theo chỉ clone bản latest terminal trong cùng source; revisionNumber
tăng tuần tự dưới khóa source. proposedTier được copy, assessedTier/decision không copy.
Source mới có revision 1 DRAFT, tạo cùng transaction. Không cho nhiều nhánh song song.

Rút chỉ bởi owner còn đủ quyền ghi; lý do bắt buộc. ADMIN không rút thay owner.
Owner bị đình chỉ không rút/sửa; hồ sơ vẫn chờ và ADMIN vẫn có thể phân công người
đủ quyền đánh giá. Đây là không gian thẩm định, chưa có dữ liệu đưa vào RAG.

Reassign bắt buộc reviewer khác, lý do và expected activeAssignmentId; không tái
sử dụng row cũ. Cũ mất quyền ngay ở request tiếp theo. Decision hoàn tất từ trước
không bị xóa do đình chỉ tài khoản hoặc thay đổi trạng thái hồ sơ chuyên gia.

## 8. Đồng thời và ranh giới transaction

Quyền/check status/version/state phải được kiểm tra trong transaction ghi.
Không coi một lần requireVerifiedExpert() trước transaction là đủ bảo vệ race.
1B triển khai khóa account/profile liên quan để serialize với disabled/suspend;
đọc lại trạng thái sau khi lấy khóa, không dùng entity cached trước khóa.

Thứ tự khóa thống nhất: app_user theo ID tăng -> expert_profile theo ID tăng ->
source -> revision -> assignment. Giữ transaction ngắn, không gọi HTTP/LLM trong khóa.
Tất cả mutator 1B tuân cùng thứ tự; phối hợp row lock UPDATE của 1A khi suspend.
Kết quả race quyết định/đình chỉ được tuyến tính hóa theo khóa: request lấy khóa
sau một đình chỉ đã commit phải bị từ chối; request đã hoàn thành trước đó giữ lịch sử.

Client phải gửi expected `version` của revision; assign/reassign/decision tăng
revision.version dù không thay content. Decision cũng gửi assignmentVersion.
DB unique constraints là hàng rào cuối cho active revision/assignment và decision.
Audit + status + assignment/decision commit hoặc rollback cùng nhau.
Hai decision cùng version: đúng một 200, một 409; không hai audit DECIDED.
PUT với phiên bản cũ 409, không áp dụng phần nào của request.

FE giữ version khi mở dialog; nếu profile/revision đổi, yêu cầu xem lại và xác nhận
lại. Không tự retry mutation sau 409 hoặc timeout không rõ kết quả. Timeout có thể
đã commit: GET lại trạng thái/history trước khi gửi mới. 1B không có idempotency-key API.

## 9. DTO đọc chung

Page<T>: `{content: T[], page: number, size: number, totalElements: number, totalPages: number}`.
page mặc định 0, size mặc định 20, tối đa 100; sort cố định timestamp DESC, id DESC.
Tất cả field optional trong response dùng null, collection dùng []; không dựa vào omission.

SourceSummary: id, ownerUserId, ownerDisplayName, createdAt, updatedAt, version,
latestRevision {id, revisionNumber, status, title, version}.
SourceDetail: các field SourceSummary + `latestRevisionId`. Không có field
`revisions` trong response này; GET revisions riêng trả Page<RevisionSummary>.
Không nhúng toàn bộ revisions/chunks vào list. GET revision trả full snapshot.
RevisionSummary: id, sourceId, revisionNumber, status, title, version, submittedAt, updatedAt.
RevisionDetail: summary + baseRevisionId, metadata, chunks, createdAt, closedAt,
tierPolicyVersion, assessedTier, tierRationale, activeAssignment nullable, decision nullable.
Metadata là object đúng các field section 4/5; proposedTier và rationale nằm trong metadata.
Chunks trả chunkId và fields section 5, position; không trả JPA row ID.
Assessed tier/rationale trong response lấy từ decision, null khi chưa có decision.

AssignmentSummary: id, revisionId, reviewerUserId, reviewerDisplayName, assignedBy,
assignedAt, assignmentReason, status, version, closedAt, closureReason,
replacesAssignmentId. `closedBy` là user ID nullable, cũng trả trong summary/detail.
DecisionDetail: id, assignmentId, revisionId, reviewerUserId, decidedAt và toàn bộ
field của DecisionRequest trừ `version`/`assignmentVersion` (các version kỳ vọng là
điều kiện ghi, không phải version hiện tại). Snapshot quyết định luôn gắn revisionId.
AuditEventResponse: id, sourceId, revisionId, assignmentId, actorUserId,
actorDisplayName, occurredAt, action, previousStatus, newStatus, reason,
previousVersion, newVersion, metadata (allowlist). History trả Page<AuditEventResponse>.

AssignmentDetail: id, revisionId, reviewerUserId, reviewerDisplayName, assignedBy,
assignedAt, assignmentReason, status, version, closedAt, closureReason,
replacesAssignmentId, revision (full snapshot), decision nullable.
Không trả email của mọi user từ lookup; chỉ ID, displayName, affiliation, specialties
của reviewer ứng viên cần cho phân công.

Mutation response: 201 cho create source/revision/assignment, 200 cho save,
submit/withdraw/decision. Create source trả `{source: SourceDetail, revision: RevisionDetail}`;
save/submit/withdraw/new revision trả RevisionDetail; assign/reassign trả AssignmentDetail;
decision trả `{decision: DecisionDetail, revision: RevisionDetail, assignment: AssignmentSummary}`.
Location header trên 201 trỏ resource mới; assignment Location dùng review GET chung.

## 10. API và phase sở hữu

| Method + path | Request/query | Quyền | Phase |
| --- | --- | --- | --- |
| POST /api/knowledge/sources | {metadata, chunks} | ADMIN / VERIFIED | 1B-1 |
| GET /api/knowledge/sources | page,size,status? (latest revision) | ADMIN all, EXPERT own | 1B-1 |
| GET /api/knowledge/sources/{id} | — | ADMIN / owner read | 1B-1 |
| GET /api/knowledge/sources/{id}/revisions | page,size | ADMIN / owner read | 1B-2 |
| GET /api/knowledge/revisions/{id} | — | ADMIN / owner read | 1B-1 |
| PUT /api/knowledge/revisions/{id} | {version,metadata,chunks} | owner writable + DRAFT | 1B-1 |
| GET /api/knowledge/sources/{id}/history | page,size | ADMIN / owner read | 1B-1 |
| POST /api/knowledge/revisions/{id}/submit | {version} | owner writable | 1B-2 |
| POST /api/knowledge/revisions/{id}/withdraw | {version,reason} | owner writable | 1B-2 |
| POST /api/knowledge/sources/{id}/revisions | {baseRevisionId,baseVersion} | owner writable | 1B-2 |
| GET /api/admin/knowledge/submissions | page,size,status? | ADMIN | 1B-3 |
| GET /api/admin/knowledge/revisions/{id}/reviewer-candidates | page,size | ADMIN | 1B-3 |
| POST /api/admin/knowledge/revisions/{id}/assign | {version,reviewerUserId,reason} | ADMIN | 1B-3 |
| POST /api/admin/knowledge/revisions/{id}/reassign | {version,activeAssignmentId,reviewerUserId,reason} | ADMIN | 1B-3 |
| GET /api/knowledge/reviews/assigned | page,size,status? ACTIVE/COMPLETED | VERIFIED own | 1B-3 |
| GET /api/knowledge/reviews/{assignmentId} | — | ADMIN / eligible reviewer | 1B-3 |
| POST /api/knowledge/reviews/{assignmentId}/decision | DecisionRequest bên dưới | VERIFIED assigned only | 1B-4 |

Hàng chờ admin mặc định SUBMITTED/IN_REVIEW; status khác thuộc enum revision được
chấp nhận để tra cứu kết quả, DRAFT không thuộc submissions (400). Filter sai enum 400.
History trả audit với actor ID/displayName, không token/email riêng của người khác.
Reviewer-candidates trả Page<{userId, fullName, affiliation, specialties}>, lọc
enabled VERIFIED và bỏ owner từ DB. Không phải danh sách chuyên gia công khai.
Server phải kiểm tra lại candidate tại assign, không tin kết quả lookup đã cũ.
ADMIN chọn reviewer không tồn tại/không đủ điều kiện/tự duyệt: 400 với
`error=validation`, `code=invalid_reviewer`, thông báo chung; không tiết lộ lý do
riêng của tài khoản. Caller sai role vẫn 403; tài nguyên revision ngoài phạm vi 404.

Các endpoint đã có `/api/admin/knowledge/search`, `/api/agent/knowledge/ingest`
giữ nguyên; không trùng mapping và không bị gọi bởi module biên tập mới.

DecisionRequest:

```json
{
  "version": 5,
  "assignmentVersion": 0,
  "outcome": "CHANGES_REQUESTED",
  "reason": "TEST: cần bổ sung vị trí trích đoạn để đối chiếu.",
  "assessedTier": "UNKNOWN",
  "tierRationale": null,
  "conflictOfInterestDeclared": false,
  "checkedSource": false,
  "checkedFaithfulness": true,
  "checkedApplicability": false,
  "chunkComments": [
    {"chunkId": "20000000-0000-4000-8000-000000000001", "comment": "TEST: bổ sung tên mục."}
  ]
}
```

version là revision version hiện tại, không phải source.version. Server buộc
assignment.revisionId khớp revision và owner != reviewer. Reviewer phải tự xác nhận
không là tác giả gốc hoặc có xung đột lợi ích; nếu khai có, từ chối decision 400 và
đề nghị ADMIN đổi người. 1B chưa tự suy luận danh tính tác giả từ tên trong tài liệu;
không tuyên bố phát hiện mọi xung đột lợi ích. UI phải hiển thị authors trước xác nhận.

## 11. Lỗi

- 401: auth chain hiện tại; không đổi envelope toàn ứng dụng.
- 403: `{"error":"forbidden"}`, không tiết lộ trạng thái/tài nguyên riêng tư.
- 404: `{"error":"not_found","message":"Không tìm thấy hồ sơ hoặc phiên bản."}`.
- 400: input/enum/field/validation không hợp lệ; trả fieldErrors không chứa rejected values.
- 409: stale_version, invalid_transition, active_revision_exists,
  active_assignment_exists, assignment_changed hoặc decision_exists.
- 413: request_too_large.
- 500: thông báo chung; không trả SQL/stack trace.
- 503: `{"error":"unavailable","code":"schema_not_ready","message":"Chức năng tri thức tạm thời chưa sẵn sàng."}` khi SQL guards chưa sẵn sàng. Chỉ module governance bị chặn; không đổi API 1A.

```json
{
  "error": "validation",
  "message": "Hồ sơ chưa đủ điều kiện gửi thẩm định.",
  "fieldErrors": [
    {"field": "chunks[0].locator", "code": "required", "message": "Vui lòng nhập trang hoặc mục trích dẫn."}
  ]
}
```

```json
{
  "error": "conflict",
  "code": "stale_version",
  "message": "Hồ sơ đã thay đổi. Vui lòng tải lại và kiểm tra trước khi thực hiện lại."
}
```

Kiểm tra auth/visibility trước khi trả lỗi version/validation gắn tài nguyên để
không làm lộ sự tồn tại. DTO validation tĩnh không được chứa rejected values.
Response của module không chứa passwordHash, email reviewer không cần thiết hoặc header.

## 12. Ví dụ payload an toàn (chỉ fixture, không phải nguồn thật)

POST /api/knowledge/sources:

```json
{
  "metadata": {
    "title": "TEST — Biên bản kiểm thử quy trình tri thức",
    "authors": "TEST — Người tham gia giả lập",
    "publisher": null,
    "sourceType": "FIELD_INTERVIEW",
    "year": 2026,
    "edition": null,
    "sourceUrl": null,
    "evidenceReference": "TEST-FIXTURE-INTERVIEW-001",
    "provenanceNotes": "Dữ liệu tổng hợp để kiểm thử phần mềm; không dùng làm bằng chứng nông học.",
    "proposedTier": "UNKNOWN",
    "proposedTierRationale": null
  },
  "chunks": [
    {
      "chunkId": null,
      "title": "TEST — Ghi nhận quan sát",
      "topic": "GENERAL",
      "stage": null,
      "content": "TEST: ghi lại thời điểm quan sát trong nhật ký.",
      "originalExcerpt": "TEST: ghi thời điểm quan sát.",
      "locator": "TEST — Mục 1",
      "applicabilityNotes": "Chỉ dành cho kiểm thử phần mềm.",
      "measurementNotes": null
    }
  ]
}
```

Server trả source/revision/chunk IDs và version; client dùng đúng response cho
bước tiếp theo. UUID trong ví dụ DecisionRequest chỉ minh họa, phải thay bằng ID
thực từ revision. Không hard-code version của ví dụ vào test HTTP nối tiếp.

Luồng: create -> save -> submit -> admin assign -> reviewer CHANGES_REQUESTED ->
owner new revision (base latest terminal) -> save -> submit -> admin assign ->
reviewer APPROVED. Tests có thể dùng đánh giá tier giả lập để kiểm chứng workflow,
nhưng toàn bộ fixture phải mang nhãn TEST và không được đưa vào RAG/luận cứ khoa học.

## 13. Frontend contract và phạm vi đợt 2

Giữ `/knowledge` là trang tài khoản 1A. Thêm nguồn của tôi/review queue theo các
route đã lên kế hoạch; ADMIN quản lý dưới `/settings/knowledge`. Reuse shared axios,
AuthContext, Vietnamese status dictionary, RHF, CSS theme và guards hiện tại.
Backend trả trạng thái thực; FE không cấp quyền chỉ nhờ dropdown. OWNER bị chặn.

Revision read-only sau submit. Dialog capture version lúc mở; thay props không
được tự nâng version. Conflict giữ lý do chưa gửi, yêu cầu reload và xác nhận mới.
Khi reviewer đã bị thay/đình chỉ, 403/404 chặn hành động, không cố tự refresh để bypass.

1B APPROVED chưa là eligibleForRetrieval. Đợt 2 sẽ thêm publish decision, manifests,
Qdrant sync/retry và withdrawal of published material. Không đặt một cờ giả
`published=true` trong 1B. Điều kiện thẩm định của tài liệu này không tự thay đổi
ngưỡng vận hành trong ThresholdPolicy.
