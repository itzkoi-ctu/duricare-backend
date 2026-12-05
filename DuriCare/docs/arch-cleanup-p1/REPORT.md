# Refactor Care và Notification chờ review

Ngày 05/12/2026, Asia/Bangkok. Task ARCH-CLEANUP-P1-CARE-NOTIFICATION; evidence EVD-ARCH-CLEANUP-P1-20261205.
Branch `codex/arch-cleanup-p1-care-notification`, base main `0436e1bb9d951bebacb726966c72f46e99330613`. HUMAN đã yêu cầu tạo worktree và áp dụng bộ prompt. Worktree mới được tạo riêng; C1 Farm/Zone đang review được giữ nguyên, không cherry-pick hoặc overlay vào candidate này.

## Thay đổi đã triển khai

Chuyển 7 class Care vào care.controller/service/repository/entity/dto và 2 class Notification vào service/client. Bốn production caller cập nhật import: CareHistoryTool, AgenticAlertScheduler, HardAlertRuleEngine, IotLabHealthService. Caller tests và entity-scan fixtures cập nhật tương ứng. Không chuyển root package; vẫn ctu.project.DuriCare đến đợt P8.

| FQCN cũ dưới root | FQCN mới dưới root |
|---|---|
| `device.controller.CareLogController` | `care.controller.CareLogController` |
| `device.service.CareLogService` | `care.service.CareLogService` |
| `device.service.ICareLogService` | `care.service.ICareLogService` |
| `device.repository.CareLogRepository` | `care.repository.CareLogRepository` |
| `device.entity.CareLog` | `care.entity.CareLog` |
| `device.dto.CareLogRequest` | `care.dto.CareLogRequest` |
| `device.dto.CareLogResponse` | `care.dto.CareLogResponse` |
| `notification.NotificationSender` | `notification.service.NotificationSender` |
| `notification.TelegramNotificationSender` | `notification.client.TelegramNotificationSender` |

Giữ nguyên simple class/bean/entity names, constructor signatures, service interface methods, public JSON fields, route/method/status, JPA annotations/table/columns, transaction annotations, query strings, permission order và notification payload/timeout/error handling. Thay đổi bổ sung chỉ là normal imports, braces và trình bày ở class được move. Không cài dependency, không đổi pom/resource/API/schema/env/CI/CD, không gọi provider thật.

Baseline source có 462 production file/273 test file. Candidate vẫn 462 production file và thêm 2 test file, cùng một method characterization vào FarmAuthorizationTest. Chưa áp dụng AbstractJpaEntity của C1 trong nhánh này.

## Convention và ngoại lệ

Áp dụng tên package/module, nhóm import, bốn spaces, không wildcard import trong 9 class được chuyển, braces và <=120 cột. Service giữ constructor injection/RequiredArgsConstructor và I-prefix, controller trả DTO. Mọi string literal của 9 class và method body của 4 caller cần được đối chiếu trong VERIFICATION.json.

Các khoản legacy được giữ có chủ đích trong DEPENDENCY-EXCEPTIONS.md: CareLog @Data; controller repository preflight; tool đọc repository; @Value field binding trong Telegram. Không tuyên bố toàn module đã đạt mọi quy tắc kiến trúc chỉ vì class đã được chuyển thư mục. C1 và các đợt boundary cleanup vẫn riêng.

## Kết quả thực tế sau lần chỉnh Java cuối

| Lượt | Kết quả | Phạm vi |
|---|---|---|
| baseline-offline-final / candidate-offline | 59 PASS mỗi lượt, cùng named cases | Characterization notification, care tool, scope, HTTP/security, hard/agentic alert và health |
| baseline-pg / candidate-pg-final subset | 12 PASS trước/sau, cùng named cases | CareLog controller, method security, transaction proxy và PostgreSQL thật |
| candidate-offline-final | 417 PASS, 0 FAIL/ERROR/SKIP | 52 suites chat/routing/citation/history/tools/auth/overview/onboarding/alert và notification |
| candidate-pg-final | 99 PASS, 0 FAIL/ERROR/SKIP | CareLogHttpJpaTest 12; HistoryRepositoryIntegrationTest 4; FarmSetupIntegrationTest 78; SourceQueryJpaTest 5 |
| candidate-boot-safe2-final | 15 PASS, 0 FAIL/ERROR, 1 SKIP | ExpertPhase1AIntegrationTest, app thật localhost + disposable DB; MQTT/Telegram/chat/weather/vector/Qdrant mock |
| composed-c1-pg-final-r2 | 38 PASS, 0 FAIL/ERROR/SKIP, nguồn ghép riêng | 18 unit identity + 8 JPA C1 + 12 CareLog; fixture scan điều chỉnh theo package mới |

Candidate có **531 unique PASS / 1 SKIP** qua ba lượt cuối, không cộng lại 59 focused/baseline hoặc 38 ca của nguồn ghép. Case SKIP là browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled, cần bật chủ động và tài khoản pilot thật; không nằm trong nghiệm thu provider/browser live của task này. Không có new functional FAIL/ERROR ở các lượt cuối. Full project broad suite chưa chạy; không gọi kết quả 531 là tổng tất cả tests của backend.

18 characterization mới gồm 12 HTTP/JPA, 5 notification và 1 anonymous CareLog method (kiểm tra 5 routes). HTTP/JPA kiểm tra CRUD/status/field/timestamp/null tree, OWNER repository filtering/order, foreign zone/log/tree denial, EXPERT denial, direct service access, rollback sai tree/zone, unknown resource, physical columns/metamodel và transaction proxy. Anonymous route test chạy qua security filter thật trong FarmAuthorizationTest. Telegram dùng MockRestServiceServer, không gửi request ra Internet; context scan có đúng một bean và property binding giữ nguyên.

Offline Maven clean được chạy sau move để tránh class cũ còn trong target. JAR kiểm tra đủ 9 class mới, không còn 9 class cũ và Start-Class không đổi. PACKAGE-RESULT.json giữ JAR hash và kết quả thực tế.

## Tương thích với C1 đang chờ review

P1 được làm từ main sạch vì không cần thay Farm/Zone methods để chuyển Care/Notification. Tuy nhiên, fixture JPA của candidate C1 cũ chỉ scan device.entity và đòi đủ 7 entity; CareLog chuyển package làm fixture đó cần scan thêm care.entity.

Đã chuẩn bị C1-TEST-SCAN-COMPATIBILITY.patch và kiểm chứng bản sao kết hợp bằng 38 ca. Patch này chỉ sửa scan test, không sửa production, và **chưa áp dụng vào worktree C1 gốc**. Khi tích hợp hai nhánh, cần review/apply patch này cùng diff tích hợp và reseal báo cáo C1 nếu sửa candidate đó. Không merge hai candidate rồi bỏ qua thay đổi scan đã biết.

Bản ghép là build-only copy trong evidence root, không phải worktree/branch mới. Không cộng kết quả đó vào số PASS của candidate P1.

## Những trở ngại kiểm thử đã xử lý

Lần provision đầu gặp tracked historical path quá dài trên Windows; target bị Git tự gỡ, branch vẫn tồn tại. Đã kiểm tra rồi tạo lại đúng branch với core.longpaths=true cho riêng lệnh, không đổi global config hoặc reset workspace.

Lượt Boot đầu lỗi placeholder DB_URL vì runner loại env thật. Lượt sau lỗi topic giả hai tầng không hợp validator. Runner cuối dùng placeholder giả với dev DB port 1 không được phép kết nối, guard override sang đúng DB task-owned và topic TEST/+/sensors; 15 ca PASS, một live-browser case SKIP. Giữ các log/error reports đầu, không coi chúng là lỗi production đã sửa.

Helper copy nguồn ghép và reader XML gặp giới hạn đường dẫn dài; sau đó dùng Windows extended paths. Patch C1 cần normalize CRLF của hai file baseline trong bản sao build. Giữ log Maven trước đã 38 PASS, chạy lại với reader đúng để chốt JSON. Không sửa code/SQL để che lỗi test.

## Ranh giới nghiệm thu và bàn giao

Chưa deploy, chưa smoke production/browser, chưa gọi LLM/IoTLab/MQTT/Telegram thật. Không có benchmark hoặc kết luận độ chính xác AI. PostgreSQL fixture do task sở hữu phải dừng và giữ volume theo PG-STOP.json trước khi seal.

Exact changed-file list, full patch gồm untracked/deletions, class map, source snapshots, apply/reverse/reconstruction và protected hash checks ở packet EVD-ARCH-CLEANUP-P1-20261205. Shared docs dùng revision 8a3115ee23976b13f48b54662ed18940917a8d4f; checkout docs dirty không bị sửa. Thesis proposed đi kèm diff này. 41 staged paths/diff gốc và C1/plan/prompt seals được kiểm tra riêng.

Dừng trước stage/commit/push. HUMAN review exact diff và tự tạo/merge PR. Không bắt đầu Farm/Zone/Setup hay module khác trong branch pilot này. Rollback dự kiến là code/image trước P1, không cần restore DB hoặc migration; live rollback chưa diễn tập.
