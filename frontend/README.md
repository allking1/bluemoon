# BlueMoon Web

Giao diện web cho BlueMoon, viết bằng React + Vite + TypeScript, có i18n (tiếng Việt mặc định, tiếng Anh). Giao diện chỉ gọi các API công khai `/api/v1` đã mô tả trong `../docs/api/*.md`.

- Hệ thiết kế, màu, nhãn, quy tắc lỗi và i18n: [DESIGN.md](DESIGN.md).
- Item backlog: BM-021.

## Chạy môi trường dev

Cần **Node 24+** và **Docker** (có `docker compose`). Không cần cài JDK hay MySQL trên máy: backend và MySQL chạy trong container.

1. Tạo file biến môi trường cho dev (đã gitignore):

   ```bash
   cp dev/.env.example dev/.env
   ```

   Điền `DB_ROOT_PASSWORD`, `JWT_SECRET` (ít nhất 32 ký tự, vd `openssl rand -base64 48`) và `DEV_SEED_PASSWORD`.

2. Build và chạy backend + MySQL (lần đầu mất vài phút để tải image JDK 25 và dependency Maven):

   ```bash
   docker compose -f dev/docker-compose.yml up -d --build
   docker compose -f dev/docker-compose.yml logs -f backend   # chờ dòng "Started BluemoonApplication"
   ```

   Backend: <http://127.0.0.1:8080>, Swagger: <http://127.0.0.1:8080/swagger-ui.html>. MySQL dev mở ở `127.0.0.1:3307`.

3. Tạo tài khoản dev `dev_admin`, `dev_manager`, `dev_accountant` (mật khẩu là `DEV_SEED_PASSWORD`):

   ```bash
   ./dev/seed-dev-accounts.sh
   ```

   Chạy lại script sẽ đặt lại mật khẩu và mở khóa các tài khoản này.

4. Chạy giao diện:

   ```bash
   npm install
   npm run dev
   ```

   Mở <http://localhost:5173>. Vite chuyển mọi request `/api` sang backend, nên không cần CORS.

**Sau khi pull code backend mới:** `docker compose -f dev/docker-compose.yml up -d --build backend`.
**Dừng:** `docker compose -f dev/docker-compose.yml down` (giữ dữ liệu), thêm `-v` để xóa DB và làm lại từ đầu.

`dev/` chỉ dùng cho phát triển trên máy. Đây không phải cách triển khai hệ thống (triển khai thuộc BM-020).

## Lệnh

| Lệnh | Việc |
|---|---|
| `npm run dev` | Chạy dev server ở cổng 5173 |
| `npm run build` | Kiểm tra kiểu (gồm đủ khóa dịch) rồi build vào `dist/` |
| `npm run lint` | Chạy oxlint |
| `npm run preview` | Chạy thử bản trong `dist/` ở cổng 4173 (cần `npm run build` trước; vẫn chuyển `/api` sang backend) |

## Cấu trúc

```text
src/
  api/          client.ts (gắn token, refresh, ApiError), page.ts (chuẩn hóa phân trang)
                và kiểu dữ liệu + hàm gọi theo từng module: auth, identity, property, residency
  auth/         AuthProvider, useAuth, RequireAuth (chặn route theo phiên/trạng thái/vai trò), useRoles
  app/          router và danh sách menu theo vai trò (navigation.ts)
  layout/       AppShell: header, sidebar, badge số đơn chờ duyệt
  pages/        các màn hình; màn có nhiều phần tách thư mục riêng:
                persons/, verifications/, accounts/, units/, households/
  components/   thành phần dùng chung: form (TextField, DateField, SelectField), Dialog/FormDialog,
                Badge/PeriodBadge, Pagination, Tabs, PageHeader, QueryStates, EffectiveDateControl,
                EntityPicker + pickers (chọn người/căn), refs (tên người, mã căn, mã hộ), Alert, icons
  i18n/         khởi tạo i18next, kiểu khóa dịch (keys.ts) và bản dịch (locales/vi.ts là bản gốc)
  lib/          tiện ích: dates (ngày hiệu lực, giờ Việt Nam), format, decimal (số gửi dạng chuỗi),
                validation, errors (ánh xạ lỗi API), useQuery, lookups, events, usePageTitle
  styles/       tokens.css (token màu/kích thước) và base.css
dev/            docker compose cho backend + MySQL dev và script tạo tài khoản dev
```

## Quy ước khi code

- **Không viết chữ cứng trong component.** Thêm khóa vào `src/i18n/locales/vi.ts` và `en.ts`; thiếu khóa thì build báo lỗi.
- **Không viết mã màu trực tiếp.** Dùng biến trong `src/styles/tokens.css`. Vàng/đỏ chỉ dùng để báo cảnh báo/lỗi (DESIGN.md 3.2).
- **Gọi API qua `apiRequest`** trong `src/api/client.ts`, không gọi `fetch` trực tiếp. Client tự gắn access token, tự refresh một lần khi gặp 401, và tuần tự hóa refresh giữa các tab. Lý do: backend thu hồi cả phiên nếu một refresh token bị dùng hai lần.
- Access token chỉ nằm trong bộ nhớ; refresh token nằm trong cookie HttpOnly. Không lưu token vào `localStorage`.
- Hiển thị lỗi qua `errorMessage()` trong `src/lib/errors.ts`; không hiển thị `detail` của backend.
- Ẩn menu theo vai trò chỉ để gọn giao diện; server vẫn là nơi kiểm tra quyền.
