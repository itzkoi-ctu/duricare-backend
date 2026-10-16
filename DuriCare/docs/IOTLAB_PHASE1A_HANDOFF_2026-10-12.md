# Bàn giao cho Agent plan — DuriCare sau Phase 1A IoT Lab

Cập nhật ngày 12/10/2026, múi giờ Asia/Bangkok (UTC+7). Tài liệu này tổng hợp thay đổi trong task Phase 1A và các bước khắc phục/xác minh tiếp theo trong cùng cuộc trao đổi. Đây không phải danh sách toàn bộ thay đổi chưa commit của repository.

## 1. Mục tiêu và trạng thái hiện tại

Đã triển khai Phase 1A: kết nối API IoT Lab, quản lý mapping, lấy observations theo thời gian, kiểm tra và lưu vào PostgreSQL theo chế độ **SAVE-ONLY**.

Dữ liệu nguồn IoT Lab là dữ liệu ruộng lúa; chưa được xem là căn cứ tư vấn sầu riêng. Không có Phase 1B trong phạm vi đã triển khai.

Trạng thái bằng chứng:

- Code đã có và đã được kiểm thử tự động, bao gồm backend HTTP thật + PostgreSQL thật trong schema tạm.
- Người dùng đã chạy backend bằng IntelliJ và cung cấp response metadata MATCH, SQL có readings IOTLAB trong DB, cùng kết quả đồng bộ lặp không tạo thêm bản ghi.
- Kết quả live mới nhất được cung cấp: stream 104, station 22, Zone 9, TEMPERATURE; fetched 1686, inserted 0, duplicates 1686, pages 19, errors 0, COMPLETED.
- Bằng chứng live là response/SQL người dùng gửi trong chat, không phải request được coding agent tự thực hiện. Không đồng nhất nó với kiểm thử toàn bộ vận hành hay độ chính xác cảm biến.

## 2. Bối cảnh dự án cần giữ

- Backend: `E:/CTU/LuanVan/duricare-backend/DuriCare`; mở Maven project tại `pom.xml` trong thư mục này.
- Frontend: `E:/CTU/LuanVan/duricare-frontend`.
- Firmware: `E:/CTU/LuanVan/duricare-firmware`.
- Đọc `E:/CTU/LuanVan/duricare-backend/DuriCare/SKILL.md` trước khi sửa backend. Người dùng ban đầu gọi file quy ước này là `duricare-backend-skill.md`; bản trong project hiện là `SKILL.md`.
- Java 17, Spring Boot 4.1.0, Spring AI 2.0.1, PostgreSQL/Supabase, Qdrant, MQTT/Paho, JWT, Telegram. Package gốc `ctu.project.DuriCare`.
- Config dùng environment + spring-dotenv; secret nằm trong `.env`, không đưa vào tài liệu/log/source control.
- ADMIN quản trị toàn cục; OWNER bị giới hạn farm. Truy cập dữ liệu còn phải qua `CurrentUserContext`, không chỉ role check ở controller.
- Một Zone có một Tree đại diện và ba Sensor mặc định: TEMPERATURE, HUMIDITY, SOIL_MOISTURE. Không thêm CRUD Sensor cho task này.
- Hibernate vẫn dùng `ddl-auto=update`; không thêm Flyway/Liquibase.
- Không commit nếu chưa được yêu cầu. Không ghi đè thay đổi của task khác.

## 3. Luồng đã triển khai

```text
ADMIN mapping / lịch đồng bộ
  → IotLabPoller chọn cửa sổ thời gian theo từng mapping
  → IotLabClient lấy token và gọi API observations
  → IotLabIngestService tìm Sensor bằng Zone + SensorType
  → parser kiểm tra số, đơn vị, resultTime và external ID
  → kiểm tra bản ghi đã tồn tại
  → IotLabReadingWriter lưu từng reading trong transaction riêng
  → cập nhật tiến độ, checkpoint và thống kê lượt chạy
```

Metadata validation là API riêng để đối chiếu station/stream/expected sensor. Không được mô tả rằng mỗi lượt sync tự validate lại metadata hoặc đã kiểm chứng hiệu chuẩn cảm biến.

### Client và parser

- Auth dạng form password grant theo contract đã cung cấp; cache token, renew sớm, gặp 401 thì invalidate và thử lại một lần.
- POST `/observations/dataStreamIds/byRange` với JSON array các stream ID dạng số; query `startTime`, `endTime`, `top`, `skip`, `count=true`.
- Có timeout, giới hạn response và mã lỗi cố định; không trả/log secret hay raw exception chứa thông tin nhạy cảm.
- Tách giá trị số hữu hạn và đơn vị từ `result`; bỏ qua dữ liệu không phải số, sai định dạng, sai đơn vị, timestamp/ID không hợp lệ.
- So đơn vị có trim, chuẩn hóa Unicode NFC và không phân biệt hoa thường. Không chuyển đổi đơn vị vật lý.
- `expectedUnit=null` có thể nhận dữ liệu số nhưng đơn vị là chưa xác minh; lưu diagnostic `lastObservedUnit` và cảnh báo có kiểm soát.
- `recordAt` lấy từ `resultTime`, chuyển thành Instant; không dùng thời điểm nhập thay thời điểm đo.

### Mapping và persistence

- Bảng mới `iotlab_stream_mapping`: id, streamId unique, stationId, zone FK, sensorType, expectedSensorId, expectedUnit, enabled; lastObservedUnit, lastResultTime, lastSuccessAt, lastError; pendingFrom, pendingTo, pendingEnd, optimistic version.
- `expectedSensorId` là ID sensor phía IoT Lab, không phải local Sensor primary key.
- Không seed mapping, Zone hoặc credentials. Người dùng tạo mapping bằng API.
- Đổi routing/station/sensor/unit sẽ reset tiến độ để lấy lịch sử lại; không chuyển các readings đã lưu sang Zone mới. Xóa mapping giữ lại readings.
- `sensor_reading` thêm nullable `source`, `external_id` và constraint `UNIQUE (source, external_id)` tên `uk_sensor_reading_source_external`.
- Reading IoT Lab dùng `source='IOTLAB'`, external ID gốc. Dữ liệu cũ/MQTT có thể giữ NULL ở hai cột mới.
- Chống trùng ở service và DB; mỗi insert dùng REQUIRES_NEW + saveAndFlush. Race/insert lỗi rollback riêng, không làm hỏng toàn bộ batch.
- Startup kiểm tra constraint thực tế sau ORM DDL; thiếu constraint thì dừng. Bảng mapping bật RLS và revoke PUBLIC/anon/authenticated theo mô hình backend JDBC hiện có.

## 4. Đồng bộ, phân trang và khả năng tiếp tục

Mặc định code: enabled=false, fixed delay 300000 ms, backfill 3 ngày, overlap 40 phút, page size 90, max pages 50 mỗi lượt. Manual days hợp lệ 1–30. Các giá trị có thể được override bằng env; không xem mặc định là trạng thái runtime hiện tại.

- Mỗi lượt giữ cố định thời điểm kết thúc cửa sổ. Mapping có cùng cửa sổ được nhóm để gọi bulk; checkpoint của một mapping không cắt ngắn lịch sử mapping khác.
- Lượt định kỳ đọc từ lastResultTime trừ overlap; lượt đầu dùng backfill mặc định.
- Phân trang có phòng vệ với trang lặp, count đổi, response thiếu/truncated, lỗi mạng và observations ngoài cửa sổ.
- Lưu pending window trước khi fetch. Nếu chưa lấy hết thì giữ tiến độ trong DB, có thể chia cửa sổ và xử lý phần cũ trước; restart vẫn tiếp tục được.
- Chỉ nâng measurement checkpoint khi phần cửa sổ đã lấy và lưu thành công. lastSuccessAt cập nhật khi toàn bộ pending window hoàn tất, kể cả lượt thành công nhưng rỗng.
- Lượt manual mới ưu tiên hoàn tất pending window cũ trước; không mặc định rằng thay days sẽ lập tức bỏ qua pending work.
- Manual, scheduler và mutation mapping dùng chung khóa trong JVM. BUSY trả 409; DISABLED trả 409. Không có distributed lock cho nhiều instance.
- Manual sync là synchronous, có thể kéo dài vài phút. Lượt live đọc lại 1686 observations mất khoảng 2 phút 55 giây.
- `lastRun.statistics` không phải live progress: ban đầu là snapshot số 0, kết quả được cập nhật khi lượt kết thúc. Thống kê lastRun ở memory; checkpoint/pending fields ở DB.
- Offset pagination/overlap không đảm bảo snapshot tuyệt đối phía server hoặc nhận được mọi observation đến muộn ngoài overlap.

## 5. SAVE-ONLY là ranh giới bắt buộc hiện tại

- Ingest/writer IoT Lab không phụ thuộc alert, NotificationSender, LLM hoặc event publisher.
- HardAlertRuleEngine return sớm nếu source là IOTLAB, trước khi xử lý ngưỡng/cảnh báo.
- Các truy vấn nghiệp vụ hiện tại trong SensorReadingRepository loại IOTLAB trước khi lấy latest/range/aggregate.
- Qua các đường đọc hiện tại, overview, sensor business APIs, moisture analytics/backtests, SensorDataTool và scheduled AI evidence không sử dụng IoT Lab readings.
- Raw repository methods như findAll vẫn có thể đọc IOTLAB cho mục đích nội bộ; không đưa chúng vào consumer nông học trong bước sau mà bỏ qua ranh giới này.
- `IOTLAB_EVALUATE_ALERTS=true` chỉ cảnh báo chưa triển khai, không bật alert/AI.
- Chưa có giao diện frontend IoT Lab, chưa chuyển đổi đơn vị, chưa có zone/source profile Phase 1B, chưa có điều khiển thiết bị.
- Phase 1A không sửa source MQTT listener/SensorIngestService. Tuy nhiên working tree hiện có thay đổi ở các file MQTT từ ngoài phạm vi này; phải đọc code hiện tại, không suy ra toàn bộ diff hiện tại là Phase 1A.

## 6. API quản trị đã có

Base URL local đã dùng: `http://localhost:8386`. Toàn bộ namespace `/api/admin/iotlab/**` yêu cầu ADMIN bearer token DuriCare; OWNER 403, anonymous 401. Controller nhận/trả DTO.

| Method | Route | Chức năng |
|---|---|---|
| GET | `/api/admin/iotlab/mappings` | List mapping + diagnostics/checkpoints |
| PUT | `/api/admin/iotlab/mappings` | Tạo khi thiếu id, cập nhật khi có id |
| DELETE | `/api/admin/iotlab/mappings?id=ID` | Xóa mapping, giữ readings |
| POST | `/api/admin/iotlab/mappings/validate` | Đối chiếu metadata station/stream |
| POST | `/api/admin/iotlab/sync?days=N` | Manual sync synchronous, 1–30 ngày |
| GET | `/api/admin/iotlab/status` | enabled, running, lastRun, mappings |

Mapping live do người dùng tạo, không được coi là ID dùng chung cho môi trường khác:

```json
{
  "id": 1,
  "streamId": 104,
  "stationId": 22,
  "zoneId": 9,
  "sensorType": "TEMPERATURE",
  "expectedSensorId": 1,
  "expectedUnit": "°C",
  "enabled": true
}
```

Station 22/stream 104/sensor 1 đã được người dùng validate live MATCH. Stream 105/sensor 4 chỉ có căn cứ metadata mẫu trong task này. Stream 95 không có trong mẫu station 22 và chưa được xác minh live. Không tự seed các stream còn lại.

## 7. Những file thuộc phạm vi Phase 1A

Package mới: `E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/` gồm 17 class/interface:

- IotLabProperties, IotLabConfig, IotLabException.
- IotLabClient, ObservationResultParser.
- IotLabStreamMapping, IotLabStreamMappingRepository, IIotLabMappingService, IotLabMappingService.
- IIotLabIngestService, IotLabIngestService, IotLabReadingWriter.
- IotLabStats, IotLabExecutionGate, IotLabPoller, IotLabAdminController, IotLabDatabaseSafety.

Các file hiện hữu được Phase 1A sửa: SecurityConfig.java, SensorReading.java, SensorReadingRepository.java, HardAlertRuleEngine.java, application.yml, .env.example.

Thay đổi khắc phục schema sau đó: ConversationDatabasePrivacy.java, application.yml, .env.example, IotLabDatabaseIntegrationTest.java và tài liệu hướng dẫn.

Tests ở `E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/`; có parser/client/mapping/ingest/poller/security/save-only, PostgreSQL integration, opt-in live smoke và test support; station metadata mẫu nằm trong test resources.

Không thêm code frontend/firmware trong task này. Không commit trong cuộc trao đổi này.

## 8. Hai lỗi môi trường đã xử lý

### PostgreSQL search_path trỏ schema test đã xóa

Triệu chứng: `no schema has been selected to create in`, tiếp theo `agent_conversation does not exist`. Read-only probe xác nhận bảng thật ở public vẫn tồn tại nhưng pooled session giữ search_path tới test_iotlab đã xóa. Đây là trạng thái phiên còn sót từ kiểm thử trước.

Sửa: Hibernate `default_schema: ${DB_SCHEMA:public}`; ConversationDatabasePrivacy validate/quote schema và qualify bảng; native aggregates dùng `{h-schema}`. Không reset global role/database/pool settings. Test privacy thật dưới empty search_path, dùng SET LOCAL trong transaction rồi rollback; bỏ mock privacy khỏi integration startup test.

### Qdrant bị dừng

Log user: connection refused localhost:6334, vectorStore/knowledgeIngestService không tạo được, backend dừng. Docker Engine hoạt động nhưng container `duricare-qdrant` đã dừng khoảng 11 giờ.

Coding agent đã chạy `docker start duricare-qdrant`; kiểm tra gRPC 6334 qua IPv4/IPv6 đều reachable, REST `/collections` dùng API key hiện có trả 200, collection `duricare_knowledge` tồn tại. Không sửa code để bỏ qua Qdrant. Đây là trạng thái đã kiểm tra tại thời điểm xử lý, không phải cam kết service luôn đang chạy.

Compose có sẵn tại `E:/CTU/LuanVan/duricare-backend/DuriCare/docker-compose.yml`, image `qdrant/qdrant:v1.17.1`, REST 6333, gRPC 6334, named volume qdrant_data.

## 9. Bằng chứng kiểm thử và live

### Kiểm thử tự động đã chạy trong task

- Lượt regression Phase 1A: 241 tổng, 238 PASS, 3 SKIP, 0 failure/error. Command: `mvn -o '-Dtest=*Test,!DuriCareApplicationTests' test` với IOTLAB_DB_TEST=true. ContextLoads cũ bị loại khỏi lượt đó; Boot startup/HTTP thật được kiểm tra trong integration schema tạm. Các live opt-in bị skip không được tính là pass.
- Integration ban đầu: synthetic remote observations, backend HTTP thật, PostgreSQL thật; sync đầu insert 2, sync lặp insert 0/duplicate 2; kiểm tra authorization, legacy rows, unique constraint/races và durable backfill reload.
- Sau sửa schema: 14/14 PASS với `IotLabDatabaseIntegrationTest,AgentConversationServiceTest,ConversationApiTest`. Thêm test privacy thật với search_path rỗng.
- Cleanup đã kiểm tra tại thời điểm kết thúc test: 0 test_iotlab schemas, 0 IoT Lab test zones trong public.
- Đây là các lượt kiểm thử lịch sử. Working tree hiện có thêm nhiều thay đổi bên ngoài task; không tuyên bố rằng toàn bộ snapshot hiện tại vừa được chạy lại regression.

### Live evidence người dùng cung cấp

- Mapping ID 1 → station 22 / stream 104 / Zone 9 / TEMPERATURE; validation MATCH sensor 1.
- SQL public.sensor_reading có source IOTLAB, external ID và giá trị nhiệt độ; excerpts có dữ liệu 28/09 và 12/10.
- Dòng mới nhất trong excerpt: id 5300, value 28.1, record_at `2026-10-12T02:47:20.058Z`, external_id `6acc4a38e81c9b7d66cf543f`.
- Sync lặp: started `2026-10-12T03:03:52.995667500Z`, completed `2026-10-12T03:06:47.875527200Z`; COMPLETED; fetched 1686; inserted 0; duplicates 1686; pages 19; errors và mọi skipped bằng 0.
- LastResultTime khớp timestamp dòng trên; lastSuccessAt `2026-10-12T03:06:47.691625Z`; lastError null; cả ba pending fields null.
- 1686 là số fetched/duplicate của lượt sync này, không phải một tổng số rows toàn DB được xác minh độc lập.
- BUSY/409 đã xuất hiện đúng lúc running=true. Statistics số 0 trong RUNNING là snapshot đầu lượt, không phải bằng chứng bị treo.

Lưu ý đính chính: lượt 3 ngày ban đầu trả empty, nhưng lượt 30 ngày sau có observations trong cả 3 ngày gần nhất. Chưa xác định được nguyên nhân lượt empty ban đầu; không kết luận rằng nguồn chỉ có dữ liệu cũ.

## 10. Cấu hình local đã hướng dẫn người dùng

IntelliJ: main `ctu.project.DuriCare.DuriCareApplication`, Java 17, working directory `E:/CTU/LuanVan/duricare-backend/DuriCare`.

```text
SPRING_PROFILES_ACTIVE=local;IOTLAB_ENABLED=true;DB_SCHEMA=public
```

VM options nếu cần cho Windows IPC:

```text
-Dfile.encoding=UTF-8 -Djdk.net.unixdomain.tmpdir=E:/CTU/LuanVan/duricare-backend/DuriCare/target
```

Biến IoT Lab: IOTLAB_AUTH_URL, IOTLAB_API_URL, IOTLAB_USERNAME, IOTLAB_PASSWORD, IOTLAB_CLIENT_ID; các giới hạn/lịch có env riêng trong application.yml. Đọc tên biến cần thiết, không in credentials.

## 11. Những việc Agent plan cần xem xét tiếp

1. Xác minh một lượt scheduler tự động riêng biệt sau checkpoint live: lastRun mới, hoàn tất, không lỗi, chỉ thêm observation mới nếu nguồn có dữ liệu mới.
2. Đối chiếu trực tiếp một số raw observations với DB: external ID, value, đơn vị, resultTime/timezone, đúng mapping. SQL excerpts hiện chưa cung cấp raw payload độc lập để đối chiếu.
3. Thu thập observation history thực tế để phân tích coverage, timestamp gaps, duplicate IDs, cadence và dữ liệu đến muộn; không suy ra chu kỳ cố định từ count hay một vài timestamp.
4. Nếu cần, tái hiện request 3 ngày từng trả empty và lưu request window/response metadata đã sanitize để tìm nguyên nhân; không giả định đây là lỗi parser hay dữ liệu cũ.
5. Xác minh SAVE-ONLY trên phiên chạy thật theo đúng luồng nhập: không dùng dữ liệu IoT Lab cho tư vấn/cảnh báo; không suy ra điều này chỉ vì tổng số Telegram của toàn hệ thống không đổi.
6. Validate live các stream khác trước khi lập mapping. Không tự map stream 95 dựa vào mẫu hiện có.
7. Nếu vận hành nhiều instance, cần kế hoạch distributed coordination. Nếu cần tiến độ realtime, hiện status chưa có live counters; nếu cần lịch sử run lâu dài, hiện lastRun chưa được persist.
8. Phase 1B, UI quản trị/quan sát kỹ thuật, profile nguồn/Zone và việc dùng dữ liệu cho nông học cần phạm vi riêng. Giữ SAVE-ONLY cho tới khi có quyết định và thiết kế phù hợp.

Không tự thay đổi mapping live, relocate readings, xóa dữ liệu thật, bật alerts/LLM hoặc đưa dữ liệu ruộng lúa vào logic tư vấn chỉ vì bản bàn giao này. Đọc code/diff hiện tại và đề xuất kế hoạch dựa trên bằng chứng đã phân loại.

## 12. Tài liệu tham chiếu trong workspace

- Quy ước backend: `E:/CTU/LuanVan/duricare-backend/DuriCare/SKILL.md`.
- Hướng dẫn vận hành: `E:/CTU/LuanVan/duricare-backend/DuriCare/docs/IOTLAB_PHASE1A.md`.
- Báo cáo implementation/test: `E:/CTU/LuanVan/duricare-backend/DuriCare/verification/iotlab-phase1a/REPORT.md`.
- Inventory test: `E:/CTU/LuanVan/duricare-backend/DuriCare/verification/iotlab-phase1a/test-results.json`.
- Method diff lịch sử: `E:/CTU/LuanVan/duricare-backend/DuriCare/verification/iotlab-phase1a/important-methods.diff` (relative HEAD tại lúc tạo, có phần pre-existing; không coi là diff sạch của riêng task).
- Live operator evidence: `E:/CTU/LuanVan/duricare-backend/DuriCare/verification/iotlab-phase1a/live-operator-verification-2026-10-12.md`.
- Báo cáo sửa schema: `E:/CTU/LuanVan/duricare-backend/DuriCare/verification/intellij-schema-startup/REPORT.md`.

Các báo cáo gốc có câu "chưa live verify" hoặc "public schema chưa được cập nhật" phản ánh thời điểm implementation/test ban đầu. Bằng chứng live của người dùng ngày 12/10 bổ sung trạng thái mới; không tiếp tục mô tả rằng chưa từng có readings IOTLAB trong public.
