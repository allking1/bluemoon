# Môi trường phát triển

Hiện trạng nguồn/config nằm ở [README](../README.md#2-hiện-trạng-có-thể-kiểm-tra). Các lệnh dưới đây là hướng dẫn có điều kiện, không phải báo cáo đã chạy thành công. Format file theo `.editorconfig`/`.gitattributes`; không reformat hàng loạt ngoài phạm vi task.

## 1. Điều kiện và hiện trạng

| Thành phần | Yêu cầu / trạng thái |
|---|---|
| JDK | Project yêu cầu Java 25 trong `pom.xml`; kiểm tra JDK thực tế trước build |
| Maven | Wrapper 3.9.15 qua `mvnw`/`mvnw.cmd`; cần mạng khi cache thiếu Maven/dependency |
| MySQL | Connector đã có; server/version/schema/user chưa được thiết lập |
| Flyway | Chưa có dependency/cấu hình, dự kiến triển khai ở BM-001 |
| JWT | Chưa có giải pháp token/key management được cấu hình |
| Testcontainers/Docker | Chưa cấu hình; dự kiến cho MySQL integration test, không cần chỉ để đọc tài liệu |
| CI | Chưa có workflow; lệnh và điều kiện phải khớp môi trường local khi triển khai |

Không tự đổi Java hoặc Spring Boot để phù hợp JDK trên máy. Nếu nhóm muốn version khác, đánh giá tương thích và ghi quyết định trước khi thực hiện trong nhiệm vụ code phù hợp.

## 2. Kiểm tra công cụ

PowerShell tại root project:

```powershell
java -version
.\mvnw.cmd --version
```

Linux/macOS hoặc môi trường CI tương ứng:

```bash
java -version
./mvnw --version
```

Kiểm tra cả Java mà Maven sử dụng, vì có thể khác `java` trong PATH. Không sửa cấu hình máy toàn cục khi chỉ cần cấu hình cho project/session.

## 3. Cấu hình database khi bắt đầu triển khai

Hiện `src/main/resources/application.properties` chỉ chứa `spring.application.name`. Chưa có `.env.example`, profile hay Docker Compose.

Hướng cấu hình sẽ dùng biến môi trường Spring Boot, ví dụ các **tên biến**, không phải credential sẵn có:

```text
SPRING_DATASOURCE_URL
SPRING_DATASOURCE_USERNAME
SPRING_DATASOURCE_PASSWORD
```

- Tạo DB/user dành cho local, tách DB test và môi trường dùng chung; cung cấp giá trị bằng môi trường hoặc secret store phù hợp.
- `.env` không được Spring Boot tự đọc chỉ vì file tồn tại. Nếu chọn `.env`, phải ghi rõ công cụ nạp, cấu hình ignore và tạo file mẫu không chứa secret.
- BM-001 phải thiết lập Flyway trước chức năng phụ thuộc DB: thêm dependency tích hợp phù hợp Spring Boot/MySQL, dùng SQL tại `src/main/resources/db/migration/`, Hibernate `ddl-auto=validate` và `open-in-view=false` theo [quy tắc migration](architecture.md#4-persistence-và-database-migration). Không dùng `schema.sql`/`data.sql` khởi tạo song song.
- Tài khoản test/admin bootstrap chỉ dùng cơ chế an toàn đã thống nhất, không hardcode password trong source hoặc migration.
- Kiểm chứng migration trên MySQL từ DB trống và từ version trước có dữ liệu giả nếu đã có version trước; kiểm tra dữ liệu/mapping sau nâng cấp. Các thiết lập này chưa có trong runtime hiện tại.

## 4. Các lệnh khi đã đáp ứng điều kiện

PowerShell:

```powershell
.\mvnw.cmd test
.\mvnw.cmd verify
.\mvnw.cmd spring-boot:run
```

Linux/macOS/CI:

```bash
./mvnw test
./mvnw verify
./mvnw spring-boot:run
```

- `test`: chạy test được Surefire discover theo cấu hình.
- `verify`: lifecycle kiểm chứng build; **không tự tạo** Failsafe, lint, coverage hay Docker test nếu project chưa cấu hình.
- `spring-boot:run`: khởi động ứng dụng; cần datasource và security setup phù hợp.

Ở hiện trạng, context test/khởi động có thể thất bại do chưa có datasource. Đây là việc BM-001 cần giải quyết; không tắt JPA/security hoặc bỏ test để che thiếu cấu hình. Sau khi thêm tính năng, kiểm tra log startup và endpoint có xác thực; không coi dòng `BUILD SUCCESS` đơn lẻ là toàn bộ acceptance đã đạt.

## 5. Xử lý lỗi có bằng chứng

| Hiện tượng | Kiểm tra |
|---|---|
| Java release không được hỗ trợ | JDK Maven đang dùng có đúng Java 25 không |
| IntelliJ báo source/release 1.5 hoặc 5 | Kiểm tra Maven sync thành công; POM dùng compiler release 25. Project SDK và Maven importer dùng JDK 25, sau đó Reload All Maven Projects |
| Guice thiếu ArtifactHandlerManager lúc sync | Kiểm tra IDE đã dùng Wrapper 3.9.15 hoặc Maven 3.9.15 cài sẵn; không thêm Guice vào dependency ứng dụng |
| Tải wrapper/dependency thất bại | Mạng, proxy, TLS và cấu hình repository; không tự đổi version để né |
| Không cấu hình được DataSource | URL, driver, biến môi trường và profile thực tế |
| Access denied / connection refused | User/quyền DB, host/port và server hoạt động |
| Lỗi Flyway | Migration cụ thể, schema history và state DB; không tự `clean` DB dùng chung |
| Testcontainers không chạy | Dependency/test setup, Docker daemon và quyền sử dụng |
| API trả 401/403 | Security contract, token, trạng thái account và quyền; không thêm `permitAll` tùy tiện |

Ghi lệnh, lỗi chính và phạm vi ảnh hưởng; không dán secret hoặc toàn bộ thông tin người dùng vào báo cáo.

## 6. Công việc thiết lập còn lại

BM-001 sẽ thiết lập cấu hình, migration, test environment và CI phù hợp. Git được thiết lập bằng nhiệm vụ riêng theo [CONTRIBUTING.md](../CONTRIBUTING.md). Các file cấu hình thực thi chưa được tạo trong đợt viết tài liệu này.
