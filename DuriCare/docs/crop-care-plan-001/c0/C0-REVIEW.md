# Human review of CROP CARE PLAN 001

Approve or amend D01–D08 in CONTRACT.md against the normative aggregate in PACKET-MANIFEST.json. Approval of this proposal does not sign any scientific recipe or enable production writes. No implementation, Stitch screen or agronomic decision has been made by C0.

Highest-impact choices: new calendar/structured execution tables and managed-log guards; conservative reconciliation when legacy logs change; one coherent Zone cohort/cycle; exact target recipe requires separate real expert review; reminders are separate opt-in and outbox; after first managed write old-image rollback needs explicit compatibility evidence.

Recommended order: C0 -> real rule/reconciliation specification and Stitch -> manual scheduling BE/FE -> numeric draft calculator/acceptance -> daily checks -> optional care reminders. Device control and simulated irrigation command receipt remain future separate tasks. No approval to create implementation worktree is inferred from the plan approval; present that concrete path/base when implementation is requested.

Reviewers should inspect especially whether the added calendar and protected legacy-log behavior are acceptable, whether a homogeneous Zone/cycle fits the orchard model, who will actually review executable recipes, and whether MVP should ship manual scheduling first while numeric recipes remain unavailable. Missing real recipe is an activation gate, not a reason to invent one.

## Tóm tắt quyết định cần duyệt

- D01: lịch thủ công và lịch bón theo quy trình, một nhóm cây đồng nhất/Zone; mặc định xem trước30 ngày.
- D02: nhập số cây thực tế; một chu kỳ dinh dưỡng dùng chung, không tạo lại hạn mức khi lập lịch mới.
- D03: Java tính lượng; quy trình và nhãn phân phải được thẩm định riêng, AI chỉ giải thích/tìm căn cứ.
- D04: người dùng duyệt bản nháp cụ thể; tạo lịch và giữ chỗ lượng phân trong cùng giao dịch, có receipt phục hồi.
- D05: lịch chưa phải nhật ký đã làm; ghi lượng thực tế/cải chính có lịch sử, bảo vệ nhật ký được hệ thống quản lý.
- D06: kiểm tra điều kiện hằng ngày; đề xuất hoãn hoặc rà soát, không tự đổi liều/ngày.
- D07: nhắc chăm sóc Telegram cần opt-in riêng; không dùng quyền nhận cảnh báo cũ.
- D08: migration tường minh, mặc định OFF; chưa điều khiển bơm/van và chưa tạo lệnh tưới mô phỏng.

Chưa có quy trình bón số học nào được chuyên gia ký duyệt trong packet này. Có thể triển khai lịch thủ công trước; tư vấn liều thật chỉ mở sau khi có quy trình và hồ sơ vườn đủ điều kiện.
