# Môi trường phát triển

Hiện trạng nguồn/config nằm ở [README](../README.md#2-hiện-trạng-có-thể-kiểm-tra). Format file theo `.editorconfig`/`.gitattributes`; không reformat hàng loạt ngoài phạm vi task.

## 1. Điều kiện và hiện trạng

| Thành phần | Yêu cầu / trạng thái |
|---|---|
| JDK | Java 25 (`pom.xml` compiler release `25`) |
| Maven | Wrapper `3.9.15` qua `mvnw`/`mvnw.cmd` |
| MySQL | MySQL 8.0 / 8.4 (có sẵn trong `frontend/dev/docker-compose.yml`, `demo/docker-compose.yml`, `deploy/docker-compose.yml`) |
| Flyway | Đã tích hợp (`src/main/resources/db/migration/`, 16 migration `V1`, `V3`–`V17`), Hibernate `ddl-auto: validate`, `open-in-view: false` |
| JWT | `jjwt` `0.12.6`, cấu hình qua biến môi trường (`JWT_SECRET`, `JWT_ISSUER`, `JWT_AUDIENCE`, `JWT_EXPIRATION_MINUTES`) |
| Frontend | React/Vite/TypeScript tại `frontend/` (cần Node 24+ hoặc chạy bằng container trong `frontend/dev/`) |
| Deploy / Demo | Production: [deploy/README.md](../deploy/README.md) · Demo LAN: [demo/README.md](../demo/README.md) |

Không tự đổi Java hoặc Spring Boot để phù hợp JDK trên máy.

## 2. Kiểm tra công cụ

PowerShell tại root project:

```powershell
java -version
.\mvnw.cmd --version
```

Linux/macOS:

```bash
java -version
./mvnw --version
```

## 3. Cấu hình database & biến môi trường

Ứng dụng dùng `src/main/resources/application.yaml` (không còn `application.properties`) và đã có `.env.example` ở root (cùng `frontend/dev/.env.example`, `demo/.env.example`, `deploy/.env.example`).

Các biến môi trường chính:

```text
SPRING_DATASOURCE_URL
SPRING_DATASOURCE_USERNAME
SPRING_DATASOURCE_PASSWORD
JWT_SECRET
JWT_ISSUER
JWT_AUDIENCE
JWT_EXPIRATION_MINUTES
AUTH_REFRESH_COOKIE_SECURE      # mặc định true (ADR-001); đặt false chỉ khi chạy HTTP local
AUTH_RATE_LIMIT_ENABLED         # mặc định true (ADR-001)
BLUEMOON_ASYNC_ENABLED          # mặc định true; test đặt false để listener sau commit chạy đồng bộ
SPRINGDOC_API_DOCS_ENABLED      # mặc định false (ADR-001)
SPRINGDOC_SWAGGER_UI_ENABLED    # mặc định false (ADR-001)
```

* Test dùng `src/test/resources/application.yaml` đọc `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` trỏ tới DB MySQL test **trống, riêng biệt** (ví dụ `bluemoon_test`). Không commit file `.env` chứa secret.
* Flyway chạy tự động khi khởi động (`ddl-auto: validate`, `baseline-on-migrate: false`). Không dùng `schema.sql`/`data.sql` khởi tạo song song.
* Tạo nhanh bộ `db + backend + frontend` để dev: xem [frontend/README.md](../frontend/README.md).

## 4. Các lệnh kiểm chứng

PowerShell:

```powershell
.\mvnw.cmd test
.\mvnw.cmd verify
.\mvnw.cmd spring-boot:run
```

Linux/macOS:

```bash
./mvnw test
./mvnw verify
./mvnw spring-boot:run
```

Frontend (trong `frontend/`):

```bash
npm install
npm run lint
npm run build
npm run test:e2e
```

## 5. Xử lý lỗi thường gặp

| Hiện tượng | Kiểm tra |
|---|---|
| Java release không được hỗ trợ | JDK Maven đang dùng có đúng Java 25 không |
| IntelliJ báo source/release 1.5 hoặc 5 | Dùng Maven Wrapper `3.9.15`, đặt Project SDK và Maven importer về JDK 25 rồi Reload |
| `Access denied` / `connection refused` | URL, user/quyền DB, host/port (ví dụ `3306`/`3307`/`3308`) và trạng thái MySQL/Docker |
| Lỗi Flyway | Migration cụ thể, schema history và DB test; không chạy `clean` trên DB dùng chung |
| Cookie `refresh_token` không gửi khi dev HTTP | Đặt `AUTH_REFRESH_COOKIE_SECURE=false` trong môi trường dev HTTP (`frontend/dev/docker-compose.yml` đã đặt sẵn) |
| API trả `401`/`403` | Token, trạng thái tài khoản `ACTIVE`, role và ma trận `SYSTEM` notification theo [ADR-001](decisions/ADR-001-full-audit-and-refactor.md) |
