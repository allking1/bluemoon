# Triển khai BlueMoon bằng Docker Compose

Bản production chạy 4 container. Chỉ **nginx công khai** (`proxy`) mở cổng ra ngoài; nó định tuyến theo host và path:

| Địa chỉ | Đi tới | Dùng cho |
|---|---|---|
| `http://bluemoon.local/` | `frontend`: bản build tĩnh của web, phục vụ bằng nginx | Người dùng |
| `http://bluemoon.local/api/` | `backend` (Spring Boot, cổng 8080 nội bộ) | Web gọi API cùng origin |
| `http://api.bluemoon.local/` | `backend` | Postman, tích hợp (BM-019), Swagger nếu bật |
| Host khác, hoặc truy cập bằng IP | Đóng kết nối | — |

Web gọi API qua `bluemoon.local/api/` (cùng origin), không gọi sang `api.bluemoon.local`, vì hai lý do:
- **CORS:** backend chưa cấu hình CORS (`security/SecurityConfig.java`), nên trình duyệt sẽ chặn request khác origin.
- **Cookie:** cookie refresh token được đặt theo host. Gọi cùng origin thì cookie vẫn hoạt động như khi chạy dev.

`api.bluemoon.local` dành cho client không phải trình duyệt.

```text
            :80 / :443
 Internet ──► proxy (nginx) ──┬─► frontend (nginx, file tĩnh)          mạng edge
                              └─► backend (Spring Boot) ──► db (MySQL)  mạng data (internal)
```

- `db` chỉ nằm trên mạng `data`; mạng này là internal, nên `proxy` và `frontend` không kết nối tới được DB.
- `db` không mở cổng ra máy chủ.
- Backend kết nối DB bằng user `bluemoon`, user này chỉ có quyền trên database `bluemoon`; mật khẩu root chỉ dùng cho quản trị và backup.

Thư mục này **không** dùng chung với `frontend/dev/` (môi trường dev, có Vite và tài khoản dev) và `demo/` (bản trình diễn trong LAN, có sẵn dữ liệu mẫu; xem [demo/README.md](../demo/README.md)). Đây là phần việc của BM-020; theo backlog, mục đó còn cần diễn tập backup và restore trước khi tuyên bố sẵn sàng vận hành.

## Chạy lần đầu

Cần Docker có `docker compose`. Mọi lệnh chạy trong thư mục `deploy/`.

1. Tạo `deploy/.env` (đã gitignore) từ mẫu rồi điền mật khẩu và khóa:

   ```bash
   cp .env.example .env
   # Điền DB_PASSWORD, DB_ROOT_PASSWORD (vd openssl rand -base64 24)
   # và JWT_SECRET (ít nhất 32 ký tự, vd openssl rand -base64 48).
   ```

   Mẫu đặt sẵn `AUTH_REFRESH_COOKIE_SECURE=false` để chạy được bằng HTTP. Nếu biến này là `true` (hoặc thiếu, backend mặc định `true`) mà chạy HTTP, trình duyệt bỏ cookie giữ phiên: đăng nhập được nhưng tải lại trang là bị đăng xuất. Khi bật HTTPS không cần sửa biến này (xem mục HTTPS).

2. Trên máy dùng để thử, trỏ hai tên miền về máy chủ. Nếu chạy ngay trên máy đó thì dùng `127.0.0.1`. Thêm vào `/etc/hosts` (Windows: `C:\Windows\System32\drivers\etc\hosts`):

   ```text
   127.0.0.1  bluemoon.local api.bluemoon.local
   ```

   - Linux/macOS: `echo '127.0.0.1 bluemoon.local api.bluemoon.local' | sudo tee -a /etc/hosts`
   - Windows (PowerShell chạy bằng quyền Administrator): `Add-Content -Path "$env:SystemRoot\System32\drivers\etc\hosts" -Value '127.0.0.1 bluemoon.local api.bluemoon.local'`

   Muốn dùng tên miền khác thì đổi `WEB_HOST` và `API_HOST` trong `.env`.

3. Build và chạy. Lần đầu mất vài phút để tải JDK 25, Node 24 và các dependency:

   ```bash
   docker compose up -d --build
   docker compose logs -f backend   # chờ dòng "Started BluemoonApplication"
   ```

4. Tạo tài khoản ADMIN đầu tiên. Script hỏi username, họ tên và mật khẩu; mật khẩu không được lưu vào file nào:

   ```bash
   ./create-admin.sh
   ```

   Trên Windows: dùng `create-admin.sh` trong Git Bash hoặc WSL. Bản PowerShell `create-admin.ps1` (`powershell -ExecutionPolicy Bypass -File .\create-admin.ps1`) **chưa hoàn thiện và chưa thử trên Windows**; xem ghi chú đầu file. Thành viên dùng Windows sẽ kiểm tra và sửa.

5. Mở <http://bluemoon.local> và đăng nhập. ADMIN duyệt các tài khoản cư dân tự đăng ký và gán vai trò cho ban quản lý và kế toán.

## HTTPS

Cần một chứng chỉ phủ cả `WEB_HOST` và `API_HOST`. Đặt nó vào `deploy/certs/`; thư mục này đã gitignore:
- `fullchain.pem`: chứng chỉ, kèm chuỗi chứng chỉ trung gian;
- `privkey.pem`: khóa riêng.

Có hai cách lấy chứng chỉ:
- **Thử trong mạng nội bộ:** dùng [mkcert](https://github.com/FiloSottile/mkcert) (`mkcert -install`, rồi `mkcert -cert-file certs/fullchain.pem -key-file certs/privkey.pem bluemoon.local api.bluemoon.local`). Máy nào muốn trình duyệt tin chứng chỉ thì phải cài CA của mkcert.
- **Tên miền thật:** dùng chứng chỉ từ CA công khai, ví dụ Let's Encrypt.

Sau đó chạy kèm file TLS:

```bash
docker compose -f docker-compose.yml -f docker-compose.tls.yml up -d
```

HTTP sẽ chuyển hướng sang HTTPS. File `deploy/docker-compose.tls.yml` đặt `AUTH_REFRESH_COOKIE_SECURE=true` cho backend, ghi đè giá trị trong `.env`, để cookie refresh luôn mang cờ `Secure` khi chạy HTTPS.

## Vận hành

| Việc | Lệnh (trong `deploy/`) |
|---|---|
| Cập nhật code mới | `git pull` rồi `docker compose up -d --build` |
| Xem log | `docker compose logs -f backend` (hoặc `proxy`, `db`) |
| Dừng (giữ dữ liệu) | `docker compose down` |
| Backup DB | `docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --routines bluemoon' > backup-$(date +%F).sql` |
| Restore vào DB đang chạy | `docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot bluemoon' < backup.sql` |

- **Migration:** chạy tự động khi backend khởi động (Flyway). Không sửa DB bằng tay để lách lỗi migration (AGENTS.md mục 4).
- **Volume `bluemoon_db-data`:** chứa toàn bộ dữ liệu. `docker compose down -v` xóa volume này, chỉ dùng khi chắc chắn muốn mất dữ liệu.
- **Backup và restore:** lệnh trên mới là mức tối thiểu. Lịch backup, nơi lưu và diễn tập restore thuộc BM-020.

## Cấu hình

Mọi biến có giải thích trong `.env.example`. Ngoài các biến bắt buộc, có:
- `HTTP_BIND`: đặt `127.0.0.1` để chỉ nghe trên máy chủ, ví dụ khi đặt sau một proxy khác. Khi đó phải thêm `set_real_ip_from <IP proxy ngoài>;` và `real_ip_header X-Forwarded-For;` vào template nginx: nginx ghi đè `X-Forwarded-For` bằng IP kết nối tới, nếu thiếu thì mọi người dùng bị tính chung một IP khi giới hạn đăng nhập.
- `HTTP_PORT`, `HTTPS_PORT`: đổi cổng công khai.
- `AUTH_REFRESH_COOKIE_SECURE`: cờ `Secure` của cookie refresh; `false` khi chạy HTTP, bị ghi đè thành `true` khi chạy kèm `docker-compose.tls.yml`.
- `SWAGGER_ENABLED=true`: bật Swagger tại `http://api.bluemoon.local/swagger-ui.html`; nên để `false` khi chạy thật.
- `GEMINI_API_KEY`: khóa cho chatbot.

So với cấu hình mặc định của backend, compose này còn:
- tắt in SQL ra log (`SPRING_JPA_SHOW_SQL=false`);
- cho backend đọc header `X-Forwarded-*` từ nginx (`SERVER_FORWARD_HEADERS_STRATEGY=framework`).

## Hạn chế đã biết (cần người phụ trách backend xử lý)

| Vấn đề | Ảnh hưởng | Cách deploy này xử lý tạm |
|---|---|---|
| Backend chưa cấu hình CORS (`security/SecurityConfig.java`) | Trình duyệt không gọi được `api.bluemoon.local` từ `bluemoon.local` | Web gọi API qua `bluemoon.local/api/` (cùng origin) |
| Chưa có cơ chế tạo ADMIN đầu tiên (docs/development.md: bootstrap phải dùng cơ chế đã thống nhất) | Hệ thống mới không có ai duyệt tài khoản | `create-admin.sh` ghi thẳng một ADMIN vào DB; nhóm cần đồng ý cách này hoặc thay bằng cơ chế trong backend |

## Các file

| File | Vai trò |
|---|---|
| `docker-compose.yml` | 4 service: `db`, `backend`, `frontend`, `proxy` |
| `docker-compose.tls.yml` | Ghép thêm để bật HTTPS |
| `backend.Dockerfile` | Build jar bằng JDK 25, chạy bằng JRE 25 dưới user thường |
| `frontend.Dockerfile` | Build web bằng Node 24, phục vụ bằng nginx |
| `nginx/templates/http/`, `nginx/templates/https/` | Cấu hình nginx công khai; image nginx thay `${WEB_HOST}` và `${API_HOST}` khi khởi động |
| `nginx/frontend.conf` | Nginx trong container frontend: file tĩnh, trả `index.html` cho route của React Router |
| `create-admin.sh` | Tạo ADMIN đầu tiên |
| `create-admin.ps1` | Bản PowerShell cho Windows, **chưa hoàn thiện, chưa thử trên Windows** |
| `.gitattributes` | Giữ LF cho `.sh` và cấu hình nginx khi checkout trên Windows; `.ps1` dùng CRLF |
| `certs/` | Chỗ đặt chứng chỉ HTTPS (gitignore) |
