# RAG-ORIGIN-PUBLIC-001 — READY FOR HUMAN REVIEW

Ngày29/11/2026. Branch be/RAG-ORIGIN-PUBLIC-001, base c771d2c0b02009f7e7b4edc9d5b36ff605453255; chưa commit/push/deploy hoặc migrate lại.

Lỗi phát hiện khi triển khai origin trên Supabase/public làm catalog từ chối bản schema mới. Dịch vụ đã được khôi phục riêng trước task này; bản sửa chỉ ở worktree local đã HUMAN cho phép.

## Thay đổi

1. Chuẩn hóa chỉ tiền tố schema có dấu chấm; không thay public trong publication/publication_id.
2. Pin thân cả5hàm vào đúng SQL đóng gói sau thay schema; chỉ chuẩn hóa CRLF→LF. Giữ kiểm tra strict, không đổi actual catalog để che drift.
3. Đọc catalog qua PublicationCatalogContext có sẵn, giữ connection/savepoint/search_path/deadline và không commit ghi của caller.
4. Migration thu hồi grant mặc định trên đúng4bảng/5hàm mới để đạt owner-only profile. Không sửa default privileges toàn cục hoặc ACL đối tượng khác. Catalog template chỉ thay4hash, giữ định dạng cũ.
5. Renderer sinh packet từ JAR chính xác, pin hash và từ chối resource cũ/schema sai; không kết nối DB. Runbook được cập nhật tránh lặp lại postcheck cũ.
6. Bổ sung fixture public trên DB local riêng có marker; sửa tên DB hardcode trong fixture import. Thêm protocol giữ inventory có dữ liệu qua hold→fresh expansion.

API/DTO, source origin declaration/hash, embedding/vector/ranking/model, env, MQTT, CI/CD và hạ tầng không đổi.

## Kết quả mới thực chạy

- Tái hiện baseline:2FAIL đúng lỗi tên publication và grant mặc định. Đây là bằng chứng đỏ có chủ đích, giữ nguyên log/XML.
- Tập trung:24PASS/0FAIL/0ERROR/0SKIP, gồm7ca public và protocol inventory có dữ liệu.
- Các suite liên quan, lấy kết quả cuối từng suite:129PASS/0FAIL/0ERROR/0SKIP. Không cộng24lần nữa.
- Broad offline:1147PASS/876SKIP, khôngFAIL/ERROR. Các ca cần DB bị guard bỏ qua khi không cấu hình; không gọi đó là DB regression toàn bộ.
- Operator:8PASS; postcheck sinh thực thi thành công trên public local; renderer không chấp nhận resource cũ.
- Maven offline packagePASS;4SQL/catalog resources trong JAR khớp source bytes; packet sinh từ JAR khớp renderer source.

| Suite cuối | PASS | FAIL | ERROR | SKIP |
|---|---:|---:|---:|---:|
| GovernanceStartupIntegrationTest | 3 | 0 | 0 | 0 |
| OriginConsumerIntegrationTest | 11 | 0 | 0 | 0 |
| OriginDeclarationTest | 16 | 0 | 0 | 0 |
| OriginImportIntegrationTest | 23 | 0 | 0 | 0 |
| OriginLegacyIntegrationTest | 16 | 0 | 0 | 0 |
| OriginMigrationTest | 5 | 0 | 0 | 0 |
| OriginPublicSchemaIntegrationTest | 7 | 0 | 0 | 0 |
| OriginReviewDecisionTest | 5 | 0 | 0 | 0 |
| OriginWorkflowIntegrationTest | 26 | 0 | 0 | 0 |
| PublicationCatalogContextIntegrationTest | 9 | 0 | 0 | 0 |
| PublicationCatalogContextTest | 2 | 0 | 0 | 0 |
| PublicationStartupIntegrationTest | 6 | 0 | 0 | 0 |

PostgreSQL disposable17.11(image17có sẵn), loopback-only, owner không superuser/BYPASSRLS/CREATEROLE; public trong DB duricare_origin_public_test tách khỏi base regression DB. Role/default grants mô phỏng Supabase; không khẳng định đây là test Supabase17.6 hoặc PgBouncer thực tế. External provider/vector/MQTT port trong integration dùng doubles/placeholders; không sử dụng khóa thật.

## Các lượt lỗi và cách xử lý

Lượt focused-green đầu có16PASS/7ERROR do normalized hashes của verifier nhúng contract phụ thuộc schema, nên thay hướng thành hash exact SQL sau substitution; không nới assertion. Lượt origin-regression có106PASS/23ERROR vì fixture topology dùng tênDB knowledge_import_test hardcode; chỉ sửa fixture thành tênDB của JDBC đã guard rồi chạy lại đầy đủ23PASS. Lượt broad đầu có1146PASS/1FAIL/876SKIP vì runner gán QDRANT_INITIALIZE_SCHEMA=false trong khi unit test cần đọc đúng mặc định YAML; bỏ override riêng của runner và chạy lại đầy đủ. Các output cũ giữ nguyên, số cuối lấy latest suite.

## Giới hạn và bước sau review

Chưa chạy migration mới trên Supabase/public, restart/deploy, corpus import/revoke hoặc đánh giá chat. Schema giữ riêng sau recovery còn nguyên, không có helper tự xóa. Cần merge/deploy artifact đã review, pin đúngJAR, tạo packet mới và duyệt cửa sổ migration riêng; dùng runbook mới, không chạy packet lỗi cũ. Runtime role khác owner vẫn cần profile quyền đã review. Khả năng hỗ trợ nhận định/citation về ngữ nghĩa chưa được đánh giá bởi task này.

Evidence ngoài repo: C:/Users/default.LAPTOP-9T9UMS3I/.codex/visualizations/2026/11/13/01a1d4ac-c8c0-7b03-95c4-cc66c914340c/rag-origin-public-001-20261129. Xem candidate.patch, CANDIDATE-MANIFEST.json, ARTIFACT-VERIFICATION.json, RESULTS.json và FINAL-SEAL.json. fixture-private.json chỉ chứa credential disposable local, không đưa vào candidate/Git/seal. Logs là lịch sử local, không phải provider live. Container disposable đã dừng sau kiểm thử; giữ volumes, không xóa dữ liệu fixture.
