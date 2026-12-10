# Đề xuất ghi nhận luận văn — CARE-NUMERIC-PREVIEW-001

Ngày công việc: 11/12/2026, Asia/Bangkok. Chờ con người duyệt diff và kết luận học thuật.

## Yêu cầu và trạng thái ban đầu

Giao diện cần xem xét ngân sách dinh dưỡng trước khi tiếp nhận/kích hoạt một đề xuất số. Trần của chu kỳ chỉ được
gắn lúc kích hoạt, nên việc dùng riêng trần đã gắn để mở bước trước đó tạo ra điều kiện chặn không phù hợp.
Nguồn ban đầu là backend main `97d4fc8207f035961a6fedb4aab7487e53e1551c`; task nằm trên nhánh
`codex/care-numeric-preview-001`. Chưa có commit/PR của task tại lúc soạn.

## Quyết định thiết kế đã duyệt

C0 hash `a988f90d3520ba02adc73a6b69bdf01e8e4904d8c66610e810f0d64fdc70d44f` bổ sung phép chiếu đọc
`prospectiveBudget`, không đổi dữ liệu đề xuất đã chụp hay tự gắn trần chu kỳ. Phép tính Java tách g dinh dưỡng
toàn nhóm cây khỏi g sản phẩm. Khi thay lịch chỉ giải phóng giữ chỗ SCHEDULED đúng lịch được chọn; phần đã thực
hiện vẫn được cộng vào ngân sách. READY phản ánh kiểm tra tại snapshot, không thay thế kiểm tra khi ghi.

## Phạm vi triển khai

DTO đọc có phiên bản; dịch vụ tính toán/kiểm tra; truy vấn ACTIVE có phạm vi; mở rộng hai GET; hợp đồng kiểm tra
nguồn chỉ đọc; kiểm thử PostgreSQL/HTTP cô lập và unit tests. Không có migration, thay đổi schema/env/model,
khung liều hoặc lệnh nghiệp vụ. Không suy liều từ N/P/K đất.

## Khó khăn và cách kiểm chứng

Luồng ghi dùng khóa chia sẻ nguồn, không phù hợp PostgreSQL READ ONLY; phép đọc mới dùng cùng kho kiểm chứng
nguồn nhưng không lấy khóa admission. Lỗi DB/catalog không được đổi thành một HTTP 200 sau giao dịch bị lỗi.
Fixture cũ mở nhiều kết nối ngắn trên Windows; pool thử nghiệm có giới hạn được đóng sau từng schema để tránh
cạn cổng tạm. Đây là điều chỉnh fixture, không phải tối ưu hiệu năng production đã được đo.

Bằng chứng: `EVD-CARE-NUMERIC-PREVIEW-001-UNIT-20261211`,
`EVD-CARE-NUMERIC-PREVIEW-001-PG-20261211`,
`EVD-CARE-NUMERIC-PREVIEW-001-HTTP-20261211`,
`EVD-CARE-NUMERIC-PREVIEW-001-GOVERNED-20261211`,
`EVD-CARE-NUMERIC-PREVIEW-001-REGRESSION-20261211`.
Danh sách tên ca, số PASS/FAIL/SKIP thực tế và lần sửa/rerun nằm trong báo cáo triển khai cùng JUnit XML.
Không dùng số kiểm tra artifact C0 làm số runtime tests.

## Giới hạn

Implemented và Tested cục bộ không đồng nghĩa Verified production. FE do Antigravity triển khai riêng; luồng trình
duyệt live, nguồn production, tạo đề xuất DeepSeek thật, tiếp nhận và kích hoạt sau deploy vẫn phải nghiệm thu
riêng. Fixture dinh dưỡng là dữ liệu tổng hợp để kiểm tra phần mềm, không chứng minh khuyến cáo nông học.
Tài liệu chung được đối chiếu tại revision `8a3115ee23976b13f48b54662ed18940917a8d4f`; checkout bẩn được giữ nguyên.
