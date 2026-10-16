# DuriCare Backend — Skill (quy ước bắt buộc cho mọi task backend)

Agent phải đọc file này trước khi sửa code. Khi quy ước trong prompt mâu thuẫn
với file này, dừng lại và hỏi, không tự chọn.

## 0. Cách làm việc (quan trọng nhất)

1. **Đọc code hiện tại trước khi sửa.** Không giả định một bản sửa trước đó đã
   tồn tại. Từng có lần báo "đã sửa dedup" nhưng thực tế chưa, dữ liệu thật vẫn
   162 cảnh báo.
2. **Kiểm tra API thư viện theo đúng phiên bản trong pom.xml** (Spring AI, Qdrant
   client, JJWT, Paho). Không viết theo trí nhớ.
3. **Không báo "xong" khi chưa có bằng chứng** (mục 8). Không chạy được thì nói rõ
   "chưa verify", tuyệt đối không viết "đã xong".
4. Không mở rộng phạm vi. Thấy lỗi ngoài task thì báo cáo, không tự sửa lan.
5. Không commit trừ khi được yêu cầu.

## 1. Stack
Java + Spring Boot, Lombok, Spring Data JPA, PostgreSQL (Supabase), Spring AI
(Gemini chính, DeepSeek fallback), Qdrant (Docker), Eclipse Paho MQTT, Spring
Security + JJWT. Gốc package: `ctu.project.DuriCare`. Cấu trúc hiện có:
`device` (controller, dto, entity, enums, repository, service, mqtt, alert,
exception), `agent` (tool, scheduler, knowledge, config), `notification`,
`auth`. Xem thư mục thật trước khi tạo package mới.

Cấu hình: biến môi trường qua `${VAR}` trong application.yml, giá trị mẫu trong
`.env.example`. Không hard-code secret. Schema hiện dùng `ddl-auto=update`;
không tự thêm Flyway/Liquibase.

## 2. Code style
- Service: interface `I<Name>Service` + `<Name>Service`; Lombok
  `@RequiredArgsConstructor`, `@Slf4j`; constructor injection.
- Controller chỉ nhận/trả **DTO, không bao giờ trả Entity**. Entity có quan hệ hai
  chiều nên serialize sẽ gây StackOverflow.
- Entity mới dùng `@Getter @Setter`, không dùng `@Data`. Không log nguyên object
  entity. Không sửa entity cũ nếu task không yêu cầu.
- Ngoại lệ dùng chung: `ResourceNotFoundException` (404), `ForbiddenException`
  (403, body `{"error":"forbidden"}`), xử lý ở `@ControllerAdvice`.
- Map Entity ↔ DTO bằng private method trong service, không thêm MapStruct.
- Truy vấn: tránh N+1, một vài query cho cả danh sách thay vì vòng lặp.

## 3. Bảo mật (mặc định: từ chối)
- Mọi endpoint `/api/**` yêu cầu đăng nhập, chỉ `/api/auth/**` công khai.
- Vai trò: `ADMIN` (farmId null, toàn quyền, cấu hình Farm/Zone/Tree) và `OWNER`
  (gắn một farmId).
- **Mỗi truy cập dữ liệu theo zone/farm phải qua `CurrentUserContext`
  (`assertZoneAccess` / `assertFarmAccess`).** Role check ở controller chưa đủ.
  Danh sách của OWNER lọc ngay ở repository, không lọc sau trong Java.
- OWNER không được truyền `farmId` đè lên farm của mình. ADMIN gọi overview phải
  nêu farmId rõ ràng.
- Không log token, mật khẩu, refresh token, API key. Refresh token chỉ lưu hash.
- Cookie refresh: HttpOnly + Secure; SameSite lấy từ env; CSRF đang bật cho
  /refresh và /logout. Không nới lỏng khi sửa code.
- Không thêm endpoint đọc dữ liệu mà không gắn scoping.

## 4. Quy tắc AI Agent (lấy từ các lỗi đã gặp)
- **Mọi tool nằm trong `DuriCareToolRegistry` duy nhất**, dùng chung cho đường
  `/api/agent/ask` và scheduler. Không tạo danh sách tool thứ hai.
- Tool là lớp mỏng bọc service sẵn có, không viết lại truy vấn. Mô tả tool phải
  nói rõ khi nào dùng và khi nào **không** dùng.
- **Danh tính truyền qua `ToolContext`.** `zoneCode` do LLM chọn là input không
  tin cậy: tool phải `assertZoneAccess`, bị từ chối thì trả lời từ chối an toàn
  bằng chữ (không ném exception làm hỏng vòng gọi tool). Tuyệt đối không có cờ
  "bypass" mà LLM điều khiển được.
- **Số liệu chỉ đến từ output của tool hoặc từ KB.** Thiếu căn cứ thì trả lời
  "chưa có căn cứ", không ước lượng, không dùng kiến thức chung cho ngưỡng/liều
  lượng. Từng có lần agentic alert bịa 35% trong khi thực tế 100%.
- **Phép tính do Java làm, LLM chỉ diễn giải.** (xu hướng, dự báo, so ngưỡng,
  đếm ngày.)
- **Ngưỡng chỉ có một nơi:** `ThresholdPolicy`/`SoilThresholdTable`. Hard alert,
  overview và tool cùng đọc từ đó.
- Hai đường gọi tool là chủ ý thiết kế: `/ask` để LLM tự chọn tool; scheduler thì
  Java nạp sẵn evidence rồi LLM suy luận. Không "thống nhất" hai đường này.
- Luồng chạy nền (không người giám sát) phải dùng structured output
  (`AgenticAssessment`) và được phép chặn bằng luật Java trước khi lưu.
- Fallback DeepSeek chỉ khi Gemini trả HTTP 429; tắt thinking/reasoning; mọi câu
  trả lời gắn `modelUsed`. Embedding vẫn dùng Gemini.
- KB: **không bịa nguồn.** Đoạn thiếu nguồn mang tier UNKNOWN. Trọng số tầng tính
  lúc truy vấn từ cấu hình, không lưu cứng vào vector.
- Mọi tiến trình chạy nền phải có trạng thái quan sát được (giờ máy chủ, loại lượt chạy, lịch sử vài lượt gần nhất) và có cảnh báo khi dừng.

## 5. Cảnh báo
- Hard alert chạy đồng bộ khi có SensorReading mới, **không gọi LLM**.
- Dedup: không tạo alert mới nếu đã có alert HARD chưa resolve cùng (zone, type).
  Khóa dòng Zone (`findByIdForUpdate`) để chặn race. Giá trị trở lại bình thường
  thì auto-resolve.
- Agentic: bỏ qua zone đã có alert AGENTIC chưa resolve và còn mới; alert quá
  `agentic-alert.max-age-hours` coi là cũ. Đã bỏ qua thì **không** gọi LLM.
- Giá trị ngoài khoảng hợp lý của cảm biến là `SENSOR_FAULT`, không phải vượt
  ngưỡng nông học.
- Gửi Telegram lỗi không được làm hỏng luồng chính.

## 6. Dữ liệu và MQTT
- Listener MQTT không bao giờ ném exception ra ngoài. JSON sai thì log và bỏ qua.
- `zoneCode` (từ payload/firmware) là khóa nối với Zone; không tạo zone tự động.
- Mỗi lần tạo Zone tự sinh 1 Tree đại diện + 3 Sensor (TEMPERATURE, HUMIDITY,
  SOIL_MOISTURE). Quyết định cố ý: 1 Zone = 1 Tree. Không CRUD Sensor.

## 7. Phạm vi sản phẩm (không mở lại)
Hệ thống chỉ tư vấn và nhắc việc, **không điều khiển thiết bị** (van, bơm). Kênh
thông báo là Telegram. Không chẩn đoán bệnh trừ khi có nguồn tầng A/B trong KB.
Một farm là phạm vi triển khai thật; logic phải đúng cho nhiều farm.

## 8. Định nghĩa "xong" (bắt buộc, kèm trong báo cáo)
1. Danh sách file đã tạo/sửa.
2. Diff của các method quan trọng (logic nghiệp vụ, bảo mật).
3. Test tự động liệt kê theo tên và kết quả pass/fail, không chỉ "all passed".
4. **Chạy thật với backend đang chạy**: lệnh curl hoặc request cụ thể kèm output.
   Với tính năng AI: log `AI tool invoked` và `toolsUsed` của chính request đó.
5. Với tính năng đọc dữ liệu: đối chiếu số trong câu trả lời với số trong DB.
6. Dữ liệu test đã dọn, hoặc được đánh dấu rõ ràng (tiền tố `TEST-`).
7. Mục "Chưa verify / giới hạn" nêu thẳng những gì chưa kiểm chứng được.

## 9. Test
- Logic thuần (analyzer, rule, xếp hạng) có unit test với `Clock` cố định và dữ
  liệu tổng hợp.
- Có test cho đường từ chối quyền (403/404) của mọi endpoint mới.
- Thay đổi AI phải test cả đường DeepSeek fallback.
- Không dùng dữ liệu mô phỏng làm bằng chứng độ chính xác.