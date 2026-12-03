# Đề xuất bổ sung nhật ký luận văn — RUNTIME-EFFICIENCY-001

Ngày 03/12/2026, Asia/Bangkok. Đây là delta đề xuất để đối chiếu và đồng bộ sang shared docs sau review; chưa sửa checkout docs đang có thay đổi.

**Yêu cầu và nguồn ban đầu:** Sau cutover sang PostgreSQL tự host, HUMAN duyệt xử lý log chưa có rotation, kiểm kê release/image cũ và tối ưu truyền catalog khi kiểm tra schema. Main được xác minh qua GitHub MCP và fetch là `f538b69121bddd963e20d934298ba6d5986d2375`. Worktree riêng đã được HUMAN cho phép. Cùng DOCS_REVISION `8a3115ee23976b13f48b54662ed18940917a8d4f`; 11 file immutable đã được nạp và hash, gồm FEATURE_LOG và evidence/README.

**Thiết kế và tác động:** Thay phần thân hàm trong payload catalog bằng SHA-256, tính trên DB và đối chiếu với resource trong binary. Giữ nguyên tất cả predicate bảo vệ, số câu SQL, không cache kết quả guard. Không thay API, schema, migration, provider, MQTT, quyền hoặc cờ runtime. Bổ sung cấu hình logging và operator mặc định chỉ preflight, kèm mẫu PostgreSQL; activation cần recreation riêng.

**Kiểm chứng:** Unit và PostgreSQL fixture kiểm tra Unicode/CRLF, thay body sau một lần đạt, metadata/quyền/trigger drift, privacy, transaction context, startup, worker/retry/cleanup và representation sau restore. Một phép đo raw catalog ở fixture giảm 67.740 xuống 31.394 byte, khoảng 54%; không phải benchmark tốc độ hay egress production. `pg_dump/pg_restore` thật giữa hai server thử nghiệm được đối chiếu hash dữ liệu giả; không dùng dữ liệu giả để kết luận độ chính xác AI. Test operator Linux dùng file giả, còn live VPS chỉ render/preflight; không sửa file production.

**Khó khăn và xử lý:** Lượt đầu testCompile thiếu khai báo SQLException trong test mới; fixture Docker Desktop internal-only không publish port; một test cũ dựng CRCRLF trên Windows; context worker cần placeholder dev tách khỏi test DB. Các lượt lỗi được lưu, nguyên nhân được tách riêng và bộ cuối chạy lại. Lỗi CRLF tái hiện trên source baseline trước khi sửa fixture, không sửa migration để bỏ qua kiểm tra.

**Giới hạn:** Chưa chứng minh giảm CPU COMMIT hay số lượt kiểm tra, chưa bật logging trên container đang chạy, chưa dọn 45 ứng viên release cũ hoặc image, chưa đo lại egress theo kỳ billing, chưa chạy broad toàn hệ thống hoặc live AI smoke. Nguồn dữ liệu/bằng chứng hiện có được giữ; không stage/commit/push/deploy trước HUMAN review. Nội dung 41 staged paths và diff gốc được đối chiếu trước/sau. Kết quả định lượng cuối và danh sách case cụ thể nằm trong report/seal của packet bàn giao.
