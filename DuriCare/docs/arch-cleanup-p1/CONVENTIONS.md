# Convention áp dụng trong đợt Care và Notification

Theo lựa chọn HUMAN, tổ chức theo nghiệp vụ rồi controller/service/repository/entity/dto. Root legacy giữ đến P8; không thêm application/domain/infrastructure bắt buộc.

- UpperCamelCase cho type, lowerCamelCase cho member, UPPER_SNAKE_CASE cho constant; tên class giữ nếu trách nhiệm không đổi.
- Bốn spaces, braces, normal imports, nhóm JDK/external/project/static và <=120 cột trên 9 class được chuyển.
- Constructor injection, dependency private final; giữ I<Name>Service và private service DTO mapping; không thêm framework.
- Controller trả DTO; service điều phối, repository lưu/truy vấn. Những đường legacy còn được liệt kê trong DEPENDENCY-EXCEPTIONS.md.
- Entity mới tránh @Data. CareLog là entity legacy được move nguyên semantics; identity-method migration không được gộp âm thầm.
- Không đổi strings/query/annotation semantics, API/schema/role/farm scope hoặc provider lifecycle vì chỉnh format.
- Kiểm tra delta không phải chứng nhận toàn backend clean code/SOLID; không bật formatter/linter/CI/plugin mới.
