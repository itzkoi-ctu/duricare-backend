# FE integration — exact C0 v1

Trạng thái packet: chờ HUMAN duyệt exact, chưa phải runtime đã có field.

## Wire map

| Nơi đọc | Đường dẫn | Ý nghĩa |
| --- | --- | --- |
| GET proposal | response.prospectiveBudget | Java live read preview, ngoài response.result |
| GET plan detail | response.prospectiveBudget | Preview bản nháp; có replacingPlanId query khi xem thay lịch |
| Ledger captured | response.result.inputBasis.ledger | Bối cảnh đã chụp, không được sửa/mượn thành live preview |
| Cycle bound cap | context.cycle.document.ceilingTotal / old ledger | Trần đã gắn, có thể null trước activation lần đầu |
| Totals hiển thị dự kiến | prospectiveBudget.totals | Đúng đơn vị g dinh dưỡng toàn nhóm, không khối lượng sản phẩm |

Không đoán field từ C0 cũ. Chỉ tích hợp sau khi human chốt hash packet; backend deploy mới có dữ liệu thật.

## Gate theo status

- READY + đầy đủ bindings khớp actor/farm/zone/candidate/version/hash/cycle/profile/rule/window/replacement: đủ thay phần gate ledger/trần dự kiến; giữ review checkbox, expiry, đang submit và mọi điều kiện khác.
- UNBOUND_RULE: hiển thị “Trần dự kiến theo khung đã thẩm định”; null boundCycleCeilingTotal không phải thiếu completed/reserved.
- BOUND_CYCLE: hiển thị “Trần đã gắn chu kỳ”.
- BLOCKED: reason dịch allowlist; không totals giả, không dùng READY đã cache để bật nút.
- UNAVAILABLE/field thiếu/schema lạ: thông báo chưa đọc được ngân sách dự kiến, cho đọc lại; không bỏ qua kiểm tra.
- NOT_APPLICABLE: nonnumeric theo flow cũ; không mở numeric chỉ vì NOT_APPLICABLE.

ADOPT_DRAFT không giải phóng kế hoạch cũ. Khi DRAFT cần thay lịch, FE xác định target trong UI và truyền replacingPlanId cho GET plan detail; preview operation SUPERSEDE/replacement phải khớp plan được người dùng đang xem. Không tự đoán/POST supersede từ kết quả GET.

Không lấy tổng từ trang lịch, null thành0, hay nhét event giả vào summary. Không tự tick reviewed. Số dinh dưỡng/trần/projected lấy trực tiếp Java preview; phần format hiển thị không đổi giá trị.

## Async/read recovery

Cô lập request theo actor/farm/zone/candidate id/version/hashes/date/replacingPlanId. Đổi scope, logout hoặc response binding khác thì hủy/loại response cũ. GET lỗi phải đánh dấu dữ liệu hiện tại chưa được xác minh; không giữ nút enabled nhờ preview cũ.
F5 read cùng proposal/draft, không create lại. Preview GET không gọi model. Sau adopt thành công đọc đúng plan mới; không tiếp tục dùng preview ADOPT_DRAFT để mở activation.

## Phạm vi màn

CareAiProposalReviewPanel: thay nhầm lẫn ledger.ceilingTotal null bằng preview status/binding, đồng bộ bảng totals.
CareDraftReviewAndAccept: dùng preview ACTIVATE/SUPERSEDE; không bắt bound ceiling có trước lần activation đầu.
Các modal xác nhận vẫn hiển thị đúng replacement/budget. Non-numeric, OFF/readback, timeout outcome-unknown và receipts giữ nguyên.
F1 thủ công: phân biệt summary/detail và v1/v2 theo prompt FE riêng; C0 này không thêm manual variable-dose editor.

Xem TEST-MATRIX.md: phải test cả bước đầu và bước draft, không chỉ bật nút ở proposal.
