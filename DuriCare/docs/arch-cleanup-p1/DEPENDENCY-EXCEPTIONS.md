# Phụ thuộc và convention legacy còn giữ

| Ngoại lệ | Lý do giữ trong P1 | Kiểm chứng | Đợt xử lý tiếp |
|---|---|---|---|
| CareLog có @Data và quan hệ Zone/Tree | Move không đổi entity equality/diagnostics; không trộn với C1 | HTTP/JPA, mapping/table, không serialize entity | Entity-method review riêng, Farm/Telemetry boundary |
| CareLogController đọc CareLogRepository để preflight access | Giữ thứ tự quyền/lỗi/query và service vẫn kiểm tra độc lập | anonymous/EXPERT/foreign farm + direct service tests | Care authorization-use-case extraction riêng trước khi bật strict layer rule |
| CareHistoryTool đọc CareLogRepository | Luồng tool hiện có giữ nguyên, chưa tạo đường service khác | CareHistoryToolTest, scoping, chat regression | P7 assistant/tool contract |
| CareLogService dùng Zone/Tree repositories từ legacy device | Chưa chuyển Farm/Zone module ở P2 | Cross-zone/tree/foreign farm + rollback | P2 Farm-access boundary và explicit JPA associations |
| Telegram config @Value gắn field, tự tạo RestTemplate | Giữ constructor/default timeout/property behavior | Transport stub + one-bean scan/property binding | Notification configuration extraction nếu có task riêng |
| Các caller/test legacy còn wildcard imports hoặc dòng dài | Không format hàng chục file chỉ vì đổi một import | Compile + exact caller body/literal checks | P8 delta tooling có allowlist |

Không dùng public field, bean override, async event hoặc DTO chứa Entity để chữa coupling. Ngoại lệ là trạng thái hiện có được ghi nhận, không phải rule áp dụng cho code mới.
