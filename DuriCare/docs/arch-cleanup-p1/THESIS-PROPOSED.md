# Đề xuất ghi nhận refactor Care và Notification

Feature F-ARCH-CLEANUP-P1; evidence EVD-ARCH-CLEANUP-P1-20261205. Ngày 05/12/2026, Asia/Bangkok. Branch codex/arch-cleanup-p1-care-notification, base 0436e1bb9d951bebacb726966c72f46e99330613. Chưa commit/PR/merge/deploy mới.

HUMAN chọn module theo nghiệp vụ, phân tầng quen thuộc và cho phép tạo worktree để áp dụng đợt đầu. Implemented: 9 class move và caller/fixture scan updates; không đổi API/schema/env/dependency. Legacy exceptions được ghi rõ, chưa tuyên bố toàn kiến trúc đã chuyển xong.

Tested: baseline/candidate parity 71 named cases; candidate regression 417 offline PASS, 99 PostgreSQL PASS, Boot fixture 15 PASS/1 live-browser SKIP; tổng candidate unique 531 PASS/1 SKIP. 38 ca ghép với pending C1 chạy trên nguồn riêng và không cộng vào tổng. Test-scan compatibility patch của C1 cần được review khi tích hợp.

Khó khăn: Windows long paths, CRLF patch representation và placeholder/topic giả của runner Boot. Giữ evidence các helper/lượt thử lỗi; không thay nghiệp vụ để vượt test. Verification/static/hash không thay thế runtime hoặc concurrency tests.

Limits: chưa full broad/live browser/provider/production smoke, chưa benchmark/AI accuracy. Shared docs checkout không sửa; đây là nội dung đề xuất cho FEATURE_LOG.md/evidence README sau khi diff được duyệt. Không phát sinh tham chiếu commit/PR tương lai.
