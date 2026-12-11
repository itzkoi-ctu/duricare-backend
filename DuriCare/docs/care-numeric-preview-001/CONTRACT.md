# CARE-NUMERIC-PREVIEW-001 — C0 exact v1

Status: READY FOR HUMAN REVIEW, NOT IMPLEMENTED. Hướng sửa đã được duyệt; packet này chốt exact wire để duyệt trước khi thay API. Normative files được kê trong MANIFEST.json. Không tự coi việc giao Codex phụ trách là chữ ký duyệt các field chưa trình trước đó.

## 1. Vấn đề và phạm vi

Sổ ledger COMPLETE và cycle.ceilingTotal=null là hợp lệ trước lần kích hoạt numeric đầu tiên. FE hiện chặn trước chính bước sẽ bind trần. Tách ngân sách dự kiến theo rule hiện tại khỏi trần đã gắn, không sửa cycle để mở UI.

BE source được đối chiếu: 97d4fc8207f035961a6fedb4aab7487e53e1551c. FE reference99e7d925318f87f7c9a517ebc73dde03e29b27eb. F1 summary/events vẫn thuộc prompt FE riêng. Không đổi model, schema DB, commands, cách tính liều, nội dung rule hoặc nghĩa state hiện hành.

## 2. Vị trí dữ liệu và HTTP

A. GET /api/v2/care/ai-proposals/{proposalId}?farmId={farmId}&zoneId={zoneId}
Bổ sung top-level prospectiveBudget. schemaVersion ngoài giữ CCP-AI-1. Không chèn vào result, inputBasis, context hoặc các giá trị dùng tính resultHash/contextHash. Chỉ GET enrich; POST create/cancel/replay có thể trả prospectiveBudget=null và FE GET lại cùng ID khi cần. Không POST mới để lấy preview.

B. GET /api/v2/care/plans/{planId}?farmId={farmId}&zoneId={zoneId}[&replacingPlanId={uuid}]
Bổ sung top-level prospectiveBudget, không sửa head/revision/tasks hoặc revision.snapshot/draftHash. zoneId optional hiện hữu vẫn được resolve qua đường scoped đang có. replacingPlanId là tham số đọc optional mới:
- không có kế hoạch ACTIVE khác trong cùng cycle: operation ACTIVATE;
- có ACTIVE khác nhưng thiếu replacingPlanId: BLOCKED/CPB_REPLACEMENT_REQUIRED, không đoán plan cần hủy;
- có replacingPlanId đúng ACTIVE cùng farm/zone/cycle, khác candidate DRAFT: operation SUPERSEDE;
- id sai định dạng: HTTP400 theo parser hiện hành;
- replacement không tồn tại hoặc ngoài scope: HTTP404 giống nhau;
- cùng scope nhưng sai state/cycle hoặc không còn là target phù hợp: BLOCKED/CPB_REPLACEMENT_MISMATCH.

Quyền: giữ ADMIN/OWNER và CurrentUserContext farm/zone; proposal actor-owned như hiện tại. EXPERT không được mở care. Không lộ sự tồn tại của proposal actor khác hoặc replacement ngoài scope. Cache-Control no-store.
Core auth/not-found/schema/store errors giữ HTTP/DTO hiện hành; không biến lỗi root thành HTTP200 với preview rỗng. Projection-only failure chưa làm abort transaction có thể UNAVAILABLE. SQL timeout/transaction abort vẫn đi HTTP503 hiện hữu, không catch rồi giả transaction thành công.

## 3. Exact prospectiveBudget object

JSON Schema kèm packet là normative. Mọi khóa sau đều có mặt; field không biết dùng null, không bỏ khóa:

- schemaVersion: CCP-BUDGET-PREVIEW-1.
- computedAt: UTC RFC3339 instant.
- status: READY | NOT_APPLICABLE | BLOCKED | UNAVAILABLE.
- reason: null nếu READY; ngoài READY dùng đúng allowlist dưới.
- operation: ADOPT_DRAFT | ACTIVATE | SUPERSEDE hoặc null khi chưa xác định.
- ceilingBasis: UNBOUND_RULE | BOUND_CYCLE hoặc null.
- scope: actorId/farmId/zoneId, canonical positive decimal strings; actor là người được authorize cho lượt đọc.
- UUID dùng canonical lowercase đúng CareValue.uuid hiện hành; không áp thêm version/variant restriction khác backend vào schema đọc.
- candidate: kind AI_PROPOSAL | PLAN_DRAFT; id UUID; version positive decimal; contextHash/resultHash/draftHash (string64hex hoặc null).
- profile: revisionId UUID, hash64hex, treeCount positive decimal; hoặc null.
- cycle: id UUID, version positive decimal, historyEpoch/reconciledEpoch nonnegative decimal; hoặc null.
- rule: revisionId UUID, version positive decimal, artifactHash64hex, schemaVersion CCP-ENVELOPE-2 | CCP-RULE-1; hoặc null.
- window: start/end YYYY-MM-DD, inclusive, hoặc null.
- replacement: planId/version/draftHash của ACTIVE target, hoặc null.
- totals: object dưới hoặc null.

totals có đúng tám khóa:
completedTotal; reservedTotalBeforeRelease; releasedByReplacedPlan; reservedTotalAfterRelease; candidateTotal; projectedTotal; ceilingTotal; boundCycleCeilingTotal.
Mỗi total khác boundCycleCeilingTotal phải là object {N,P2O5,K2O} với canonical nonnegative decimal strings, đơn vị **g dinh dưỡng toàn nhóm cây**. boundCycleCeilingTotal được null khi chưa bind. Không chứa khối lượng phân thương phẩm trong các total này.

READY:
- ID/version/epoch strings phải nằm trong signed BIGINT 0..9223372036854775807, giữ yêu cầu dương cho ID/version; treeCount nằm trong1..100000 như calculator hiện hành. Bounds này là semantic constraints ngoài regex string; không parse thành JS Number.
- reason=null, mọi binding/operation/basis/totals đầy đủ; candidate hashes đúng loại: AI có context/result, draftHash=null; PLAN có draftHash, context/result=null.
- Proposal chỉ ADOPT_DRAFT, replacement=null; ACTIVATE cũng replacement=null; SUPERSEDE cần replacement đầy đủ.
- cycle historyEpoch==reconciledEpoch và profile khớp.
- UNBOUND_RULE: boundCycleCeilingTotal=null. BOUND_CYCLE: boundCycleCeilingTotal bằng ceilingTotal và rule bound khớp.
- trạng thái chỉ chứng minh ngân sách/read prerequisites theo snapshot; không phải receipt, quyền ghi hoặc cam kết activation tương lai sẽ thành công.

NOT_APPLICABLE dùng CPB_NOT_NUMERIC hoặc CPB_CANDIDATE_NOT_READY; không có totals/bindings dự kiến và operation/basis=null. Outer result/head vẫn đọc theo contract cũ.
BLOCKED: reason cụ thể, totals=null; thông tin binding chỉ trả nếu đã xác minh cùng scope. Không dùng các binding một phần để bật nút.
UNAVAILABLE: reason CPB_READ_LIMIT hoặc CPB_READ_UNAVAILABLE; totals/basis=null. FE không biến thành0 hoặc tận dụng preview cũ.

Allowlist reason ngoài READY:
CPB_NOT_NUMERIC, CPB_CANDIDATE_NOT_READY, CPB_EXPIRED, CPB_REDACTED,
CPB_STALE_CONTEXT, CPB_PROFILE_MISMATCH, CPB_HISTORY_UNRECONCILED,
CPB_LEDGER_INCOMPLETE, CPB_RULE_UNAVAILABLE, CPB_RULE_MISMATCH,
CPB_EVIDENCE_UNAVAILABLE, CPB_DATE_NOT_APPLICABLE, CPB_REPLACEMENT_REQUIRED,
CPB_REPLACEMENT_MISMATCH, CPB_BUDGET_EXCEEDED, CPB_RECIPE_INVALID,
CPB_READ_LIMIT, CPB_READ_UNAVAILABLE, CPB_UNSUPPORTED_CANDIDATE.
Đây là reason đọc, không phải state/safeError persisted mới của AI job.

## 4. Nguồn số và phép tính

Mọi số do Java BigDecimal/tiện ích Nutrients/FertilizerDoseCalculator hiện có tính. Không FE/LLM suy trần từ mg/kg, summary hoặc annual totals. Decimal chính xác, không exponent/âm/NaN/làm tròn để lọt guard.

Đọc baseline đã xác nhận + effective execution leaves + SCHEDULED reservations đầy đủ, cùng snapshot. Ledger không COMPLETE hoặc thiếu total thật sự => BLOCKED, không coi document field null là completed/reserved=0.

Với mỗi chất:
ceilingTotal = rule.ceilingPerTree × authoritative homogeneous treeCount.
candidateTotal = tổng reservation của toàn bộ task được normalize/revalidate đúng rule.
reservedAfter = reservedBefore - release.
projected = completed + reservedAfter + candidate.

ADOPT_DRAFT: release=0, không giải phóng lịch đang hoạt động ngầm; giữ semantics budget của proposal validator.
ACTIVATE: candidate DRAFT chưa nằm trong reservations, release=0.
SUPERSEDE: chỉ giải phóng SCHEDULED reservations thực sự của đúng ACTIVE replacement cùng cycle; executed contribution không bị trừ. Không trừ candidate hoặc kế hoạch khác, không lấy tổng theo một trang tasks.
Bất kỳ thành phần release>reservedBefore hoặc số âm => BLOCKED/CPB_LEDGER_INCOMPLETE.
projected>ceiling bất kỳ chất => BLOCKED/CPB_BUDGET_EXCEEDED; không giới hạn giả candidate xuống để pass.

Nếu cycle đã bound rule:
- ruleId/hash/profile/cycle semantics không khớp candidate => BLOCKED; không thay bằng envelope khác còn hiệu lực.
- bound ceiling không khớp phép tính của bound rule/frozen profile đang có hiệu lực => BLOCKED/CPB_RULE_MISMATCH; không sửa dữ liệu trong GET.
Rule v1 hiện hữu được revalidate theo luồng v1; numeric AI chỉ chọn envelope v2 như contract cũ. Không bẻ v2 thành fixed events.

## 5. Snapshot, freshness và immutable hashes

GET dùng scoped, bounded read-only REPEATABLE READ snapshot riêng; không mutate isolation của transaction template dùng chung cho worker/commands. DTO gốc và preview phải tham chiếu cùng candidate/version/hash; nếu kiến trúc phải tách snapshot, chỉ được ghép khi xác minh toàn bộ binding liên quan và có protocol test, không READY theo một snapshot không khớp.

Proposal:
- chỉ numeric VALIDATED_DRAFT, chưa hết TTL, payload không redacted mới có READY.
- verify context/result hash bằng thuật toán hiện hành; authorize actor và scope trước đọc.
- dùng existing relevant freshness/knowledge eligibility và rule applicability cho cả window endpoints/task dates, profile, cycle/history; không coi việc cập nhật weather/telemetry thành thay context/result cũ để lấy READY.
- nguồn referenced RAG và rule withdrawn/ineligible/unavailable => BLOCKED/CPB_EVIDENCE_UNAVAILABLE (không phân biệt giả nếu adapter không biết nguyên nhân).
- không re-embed, không completion hoặc tạo job/attempt để tính preview.

Plan:
- chỉ DRAFT numeric; current head/revision/draftHash đúng, profile/history/rule/source/date hợp lệ mới READY.
- draft AI reuse read-only equivalent của existing AI freshness/source checks; planning không import trực tiếp AI controller/DTO.
- ACTIVE/COMPLETED/cancelled/unsupported candidate không được preview như draft chưa dành ngân sách; dùng NOT_APPLICABLE hoặc BLOCKED reason tương ứng, không cộng candidate hai lần.

Mọi failure auth/ownership đi đúng HTTP hiện hữu, không swallow vào preview. Preview không lưu vào DB, không thay trạng thái/version, baseline, rule bind, reservation, hashes hoặc expiry. Cờ tắt admission mới không tự chặn đọc proposal còn hợp lệ nếu policy hiện hành vẫn cho đọc/adopt khi OFF.

Mutation tiếp tục là nguồn thẩm quyền cuối: freshness/hash/source, recipe/date/spacing/event-count, locks, budgets và receipts đều recheck như hiện tại. READY không bypass bất kỳ gate đó.

## 6. FE consumption và tương thích

Xem FE-INTEGRATION.md. New FE + old BE thiếu field phải chặn numeric theo đúng thông báo “chưa có dữ liệu ngân sách dự kiến”, không suy số. Old FE + new BE bỏ qua field mới; lỗi UI cũ có thể còn cho đến FE deploy, không làm sai server state.

POST commands không thêm input preview/hash mới hoặc yêu cầu client gửi trần để server tin. Không migration, không quyền DB mới, không provider call. Không chỉ sửa một màn rồi báo chốt toàn bộ: phải kiểm cả review proposal và draft activation/supersede.
