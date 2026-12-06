# NOTIFICATION-ZONE-001 — C0 đề xuất cần HUMAN duyệt

Ngày: 2026-12-06, Asia/Bangkok. Status: PROPOSED / NOT IMPLEMENTED. Đây là contract cần duyệt, không phải mô tả tính năng đã chạy.

## Vấn đề đã xác minh trong source

Backend main qua GitHub MCP: `39758abb8b0bf30dffba104bbf6f3061f8c8117b` (merge MQTT-SOIL PR64). Ở revision này:

- `notification/service/NotificationSender` chỉ có `send(String message)`.
- `notification/client/TelegramNotificationSender` luôn gửi cùng cấu hình `notification.telegram.chat-id`; không tìm người nhận theo user/Farm/Zone.
- HardAlertRuleEngine, AgenticAlertEvaluationService và IotLabHealthService gọi đường gửi chung. Các prefix zone trong text không phải metadata phân quyền.
- Không có bảng subscription hoặc liên kết Telegram cá nhân trong module notification đã kiểm tra.

Do đó cần định tuyến trong BE bằng Zone ID và người nhận được cấp quyền, không chỉ sửa chữ tin nhắn hoặc hướng dẫn người dùng nhập email/mã zone.

## Luồng người dùng được đề xuất

1. Người dùng đăng nhập DuriCare, vào Nhận thông báo → Liên kết Telegram.
2. DuriCare sinh link dùng một lần, hạn10phút, gắn đúng tài khoản hiện tại. Người dùng bấm link, mở bot và bấm Start.
3. Bot ghi nhận ứng viên Telegram nhưng chưa được đọc danh sách zone hoặc nhận cảnh báo. DuriCare hiển thị tài khoản Telegram dự kiến, người dùng bấm Xác nhận liên kết. Bước này tránh link bị chuyển tiếp gắn nhầm người.
4. Bot `/zones` hoặc `/settings` hiển thị nút bật/tắt theo từng zone được quyền xem; không cần nhập email/mã zone. Portal có thể dùng cùng API để hiển thị checkbox.
5. Chọn zone nào thì nhận cảnh báo của zone đó trong chat riêng. Không tự đăng ký tất cả zone hiện tại hay zone mới tương lai. Có thể chọn riêng cảnh báo ngưỡng và nhận định AI.
6. `/stop` yêu cầu xác nhận, sau đó ngắt liên kết và tắt các đăng ký cá nhân. Có thể làm cùng thao tác trong DuriCare. Không gửi ngược các cảnh báo cũ khi liên kết/đăng ký lại.

Email + mã zone không là bằng chứng quyền. Không nhận mật khẩu qua Telegram. Không đọc toàn bộ nội dung chat của người dùng; chỉ xử lý commands/callback được hỗ trợ.

## D01–D08 cần duyệt

| ID | Đề xuất cụ thể |
|---|---|
| D01 | MVP nhận Telegram riêng từng người; một tài khoản DuriCare có tối đa một binding, một chat riêng không được dùng cho hai tài khoản. Không làm nhóm riêng theo zone trong MVP. |
| D02 | Chỉ ADMIN/OWNER đang enabled được liên kết/đăng ký. OWNER chỉ zone thuộc Farm hiện tại; ADMIN chọn zone được phép, không tự subscribe tất cả; EXPERT không được mở thêm quyền operational. Kiểm tra ở request, bot callback và trước khi dự định gửi. |
| D03 | Link256bit ngẫu nhiên, hashSHA256 trong DB, hạn10phút, single-use; chỉ privatechat. Tách Start/CANDIDATE khỏi xác nhận web. Cấm silent takeover, tên Telegram chỉ để hiển thị đã escape, không làm khóa xác thực. Auth epoch của OWNER đổi thì yêu cầu liên kết lại; logout/refresh thông thường không tự hủy binding đã xác nhận. |
| D04 | Mỗi(user,zone) có hai lựa chọn hardAlerts/agenticAlerts, mặc địnhfalse; stable zone_id, không khóa theo code có thể đổi. UI và bot dùng cùng service/CAS. Không backfill alert trước thời điểm bật đăng ký. In-app alert list vẫn theo quyền hiện hành, không bị lọc theo Telegram subscription. |
| D05 | FeatureOFF giữ hành vi legacy nguyên trạng. FeatureON gửi HARD/AGENTIC tới private subscribers; không fallback vào kênh tổng khi không có subscriber/lỗi quyền/lỗi DB. Copy sang kênh ADMIN chung là lựa chọn operator riêng, mặc địnhOFF trong mode mới; chỉ bật sau khi HUMAN xác nhận ACL kênh. IotLab pipeline-health vẫn là thông báo vận hành legacy, không tự phát raw diagnostic cho OWNER. |
| D06 | Structured notification event mang alertId/zoneId/farmId/kind, không parse text để quyết định quyền. Outbox additive ghi cùng transaction tạo alert; worker thực hiện Telegram HTTP sau commit, không giữ connection/transaction trong HTTP. Thay đổi atomicity này phải kiểm thử từng nhánh hard/agentic/governed; không sửa quy tắc tạo/dedup/resolve cảnh báo. |
| D07 | Nhận Start/callback bằng webhook HTTPS dùng secret header; endpoint exactPOST được kiểm tra secret riêng, không mở rộng public API hoặc nới CSRF/auth hiện hành. update_id được dedup bền vững cùng transaction xử lý. Không tự đăng ký webhook hoặc đổi getUpdates/webhook đang tồn tại. |
| D08 | Migration explicit cho5bảng additive + indexes; flags mới mặc địnhOFF. Không hard cap suốt đời về số alert/lần đăng ký. Lưu trạng thái gửi và metadata tối thiểu; không tự purge, retention/archival là contract sau. Timeout/5xx có thể đã gửi → UNKNOWN, không blindretry/exactly-once claim. |

## Định tuyến và ranh giới quyền

- Recipient query join enabled app_user, ACTIVE binding và enabled subscription theo đúng zone_id. Current owner.farm_id phải trùng zone.farm_id và farmId snapshot của event. Query OWNER lọc tại DB, không load toàn bộ rồi lọc trong Java.
- Worker kiểm tra lại quyền/subscription/binding generation ngay trước khi reserve HTTP attempt. Link/user epoch/zone Farm/subscription thay đổi khi còn PENDING => SUPPRESSED, không reroute sang chat mới.
- Một HTTP request đã reserve và đang gửi có thể đến sau khi người dùng vừa ngắt liên kết. Không thể thu hồi tin Telegram đã gửi; thời điểm quyết định gửi là ranh giới được ghi nhận. Không giữ lock qua HTTP để giả hứa zero-race.
- Tin private chỉ có nội dung cảnh báo công khai được phép hiển thị cho OWNER. Không lộ knowledgeEvidence riêng, reviewernotes, providersecret hoặc raw acquisition/internal diagnostic.
- Kênh chung Telegram không tự trở thành ADMIN-only nhờ app role. Thành viên kênh do Telegram quản lý; app không thể lọc cùng một bài viết theo người đọc. Không tự xóa/ngắt kênh hiện tại khi feature vẫnOFF.

## Gửi bền vững và kết quả chưa rõ

- Outbox unique(alert_id,destination_key), không tăng bản sao do replay hoặc webhook duplicate. Event giữ IDs/snapshot cần thiết, không nhận Farm/Zone từ model hay từ message text.
- PENDING → ATTEMPTING được reserve trong shorttransaction có fencing; HTTP ngoài transaction; SENT chỉ khi Telegram trảoktrue + message_id hợp lệ. Claim hết lease ở ATTEMPTING => UNKNOWN, không tự gửi lại.
- Explicit429 có retry_after: scheduling retry với giới hạn số lần trong protocol triển khai; đề xuất tối đa3 HTTP attempts/job, deadline24giờ từ alert. Đây là giới hạn retry cho một delivery, không quota suốt đời. Explicit400 terminalFAILED; blocked403 làm bindingBLOCKED, cần người dùng kết nối lại.
- Timeout, transport-reset sau khi bắt đầu gửi, malformedack,5xx → UNKNOWN terminal, không coi thất bại chắc chắn và không tự retry. Có thể thiếu một tin trong tình huống chưa rõ; không có exactly-once guarantee từ sendMessage.
- Một recipient lỗi không ngăn các recipient còn lại. Telegram lỗi không rollback SensorReading/Alert đã commit. Outbox insert lỗi DB trước commit có thể làm transaction alert không commit; không được nuốt lỗi rồi báo atomic enqueue thành công. Đây là tác động DB đáng chú ý của D06, cần tests/runtime gate trước bật.
- Không thêm resendAPI/manualtestsend trong MVP. Nghiệm thu gửi thật cần duyệt riêng và target allowlist.

## Cấu hình mới đề xuất, chưa áp dụng

- NOTIFICATION_ZONE_ENABLED=false.
- NOTIFICATION_LEGACY_ADMIN_COPY_ENABLED=false, chỉ có tác dụng trong mode mới.
- TELEGRAM_BOT_USERNAME dùng tạo deep link; không suy ra từ token.
- TELEGRAM_WEBHOOK_SECRET secret ngẫu nhiên riêng bot token, chỉ bắt buộc khi featureON/webhookON. Không log hoặc trả cho FE.
- Giữ bot token/chat-id legacy đang có. Không đổi credential/URL, không tự setWebhook/deleteWebhook, không gọi provider trong C0.

Cần xác minh bot hiện có webhook/getUpdates consumer nào trước activation; source chỉ chứng minh sender hiện tại, không chứng minh runtime không có consumer ngoài repo.

## Java architecture và implementation boundary

Giữ root `ctu.project.duricare`, feature-first layered module notification với controller/service/repository/entity/dto/client/worker theo trách nhiệm thực. Controllers trả DTO; constructor injection; query/SQL ở repository; Telegramtransport ở client; lifecycle worker không chứa domainpermissions. Dùng narrow interfaces khi có boundary, không tạo lớp/interface hình thức. Tuân JAVA-CONVENTIONS/MODULE-BOUNDARIES main mới, không quay lại package hoa DuriCare hoặc bố cục horizontal root.

Không sửa frontend đang Anti triển khai MQTT, MQTT/IoTLab ingestion, threshold/LLM/tool registry, CI/CD/Docker/production. Portal thông báo sau này phải có Stitch cho link/pending/confirmation/subscriptions/error/mobile/dark trước Anti code; bot message/keyboards cần preview nhưng không thay UI đã duyệt của MQTT.

## Gate tiếp theo

HUMAN duyệt D01–D08 và cấp quyền provision worktree mới từ main39758abb…; sau đó CODEX_BE mới code/test. Proposal approval không là duyệt finaldiff/commit/push/migrate/deploy/webhookregistration/realnotifications. Chưa tạo worktree trong C0 này.
