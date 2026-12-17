# BlueMoon Web

Giao diện web cho BlueMoon, viết bằng React + Vite + TypeScript, có i18n (tiếng Việt mặc định, tiếng Anh). Giao diện chỉ gọi các API công khai `/api/v1` đã mô tả trong `../docs/api/*.md`.

- Hệ thiết kế, màu, nhãn, quy tắc lỗi và i18n: [DESIGN.md](DESIGN.md).
- Item backlog: BM-021.

## Chạy môi trường dev / demo

### Cách 1 — Chạy trọn bộ 3 container (`db` + `backend` + `frontend`) bằng Docker

Chỉ cần **Docker** (có `docker compose`). Không cần cài JDK, MySQL hay Node trên máy.

1. Tạo file biến môi trường cho dev (đã gitignore):

   ```bash
   cp dev/.env.example dev/.env
   ```

   Điền `DB_ROOT_PASSWORD`, `JWT_SECRET` (ít nhất 32 ký tự, vd `openssl rand -base64 48`) và `DEV_SEED_PASSWORD` (tùy chọn `GEMINI_API_KEY` nếu muốn thử chatbot).

2. Build và chạy cả 3 container (lần đầu mất vài phút để tải image JDK 25, Node 24 và dependency):

   ```bash
   docker compose -f dev/docker-compose.yml up -d --build
   docker compose -f dev/docker-compose.yml logs -f backend   # chờ dòng "Started BluemoonApplication"
   ```

   - Giao diện web (Nginx proxy `/api` → `http://backend:8080`): <http://localhost:5173>
   - Backend: <http://127.0.0.1:8080>, Swagger: <http://127.0.0.1:8080/swagger-ui.html>
   - MySQL dev: `127.0.0.1:3307`

3. Tạo tài khoản dev `dev_admin`, `dev_manager`, `dev_accountant`, `dev_resident` (cư dân) với mật khẩu là `DEV_SEED_PASSWORD`:

   ```bash
   ./dev/seed-dev-accounts.sh
   ```

   Chạy lại script sẽ đặt lại mật khẩu và mở khóa các tài khoản này.

### Cách 2 — Chạy `npm run dev` trên máy (khi cần hot-reload hoặc dùng Mock API)

Cần **Node 24+** và **Docker**:

```bash
docker compose -f dev/docker-compose.yml up -d --build db backend
npm install
npm run dev
```

Mở <http://localhost:5173>. Vite chuyển mọi request `/api` sang backend, nên không cần CORS. Các module backend chưa merge vào `main` có thể dùng mock ngay trong dev server (xem mục dưới).

**Sau khi pull code mới:** `docker compose -f dev/docker-compose.yml up -d --build` (hoặc chỉ thêm `backend` / `frontend` ở cuối để build riêng từng service).
**Dừng:** `docker compose -f dev/docker-compose.yml down` (giữ dữ liệu), thêm `-v` để xóa DB và làm lại từ đầu.

`dev/` chỉ dùng cho phát triển và demo trên máy. Đây không phải cách triển khai hệ thống (triển khai thuộc BM-020).

## Mock API cho module backend chưa merge

Frontend đã có màn hình cho billing, collection, contribution và notification, nhưng backend của các module này còn nằm ở nhánh riêng (`billing`, `collection`, `contribution`, `notification`) và chưa merge vào `main`. Để làm và thử giao diện, `npm run dev` gắn sẵn một mock API trong dev server (`dev/mock/`, plugin Vite, không thêm dependency):

| Module | Đường dẫn được mock | Bám theo |
|---|---|---|
| `billing` | `/api/v1/fee-types/**`, `/api/v1/invoices/**` | `docs/api/billing.md` và DTO trên nhánh `billing` |
| `collection` | `/api/v1/payments/**` | `docs/api/collection.md` và DTO trên nhánh `collection` |
| `contribution` | `/api/v1/contribution-campaigns/**` | `docs/api/contribution.md` trên nhánh `contribution` |
| `notification` | `/api/v1/notifications/**` | `docs/api/notification.md` trên nhánh `notification` |

- Mock **không tự xác thực**: nó hỏi backend thật `GET /auth/me` bằng chính access token của người gọi, rồi kiểm tra vai trò theo ma trận quyền trong contract. Căn, người chịu phí, họ tên và hộ cũng lấy từ backend thật, nên hóa đơn khớp dữ liệu thật trong container.
- Mã lỗi, phân trang, `Idempotency-Key`, khoảng `[validFrom, validTo)` và các luật trạng thái giống contract. Dữ liệu mock (loại phí, đơn giá, đợt và thông báo mẫu, cùng mọi thứ tạo thêm) lưu ở `dev/mock/.data/state.json` (đã gitignore). Xóa file đó và chạy lại `npm run dev` để làm lại từ đầu.
- Khác backend thật: mock không đọc được danh sách tài khoản, nên thông báo chỉ tới các tài khoản đã từng gọi mock; gửi theo tầng/căn/hộ được giao cho mọi tài khoản cư dân đã liên kết hồ sơ. Ghi nhận thu chỉ phân bổ được vào hóa đơn và đợt do chính mock quản lý. Mock không dựng file Excel theo template của backend: nút xuất Excel ở trang hóa đơn trả lỗi `501` cho tới khi chạy với backend thật.
- **Khi một module được merge vào `main`**, bỏ nó khỏi mock bằng biến `MOCK_MODULES` trong `frontend/.env.local` (đã gitignore), rồi pull `main` và build lại backend container (`docker compose -f dev/docker-compose.yml up -d --build backend`):

  ```bash
  echo 'MOCK_MODULES=collection,contribution,notification' > .env.local   # vd billing đã merge
  ```

  `MOCK_MODULES=all` (mặc định) mock cả bốn; `MOCK_MODULES=none` tắt mock. Collection cần mock billing và contribution đi cùng, vì nó ghi tiền vào hóa đơn và đợt.
- Báo cáo (BM-017) chưa có API ở bất kỳ nhánh nào, nên màn Báo cáo tự cộng từ danh sách hóa đơn và khoản thu thay vì mock một contract chưa ai chốt.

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
                và kiểu dữ liệu + hàm gọi theo từng module: auth, identity, property, residency,
                billing, collection, contribution, notification
  auth/         AuthProvider, useAuth, RequireAuth (chặn route theo phiên/trạng thái/vai trò), useRoles
  app/          router và danh sách menu theo vai trò (navigation.ts)
  layout/       AppShell: header (chuông thông báo), sidebar, badge số đơn chờ duyệt
  pages/        các màn hình; màn có nhiều phần tách thư mục riêng:
                persons/, verifications/, accounts/, units/, households/,
                fees/, invoices/, payments/, campaigns/, notifications/, reports/
  components/   thành phần dùng chung: form (TextField, DateField, SelectField), Dialog/FormDialog,
                Badge/PeriodBadge, Pagination, Tabs, PageHeader, QueryStates, EffectiveDateControl,
                EntityPicker + pickers (chọn người/căn), refs (tên người, mã căn, mã hộ), Alert, icons
  i18n/         khởi tạo i18next, kiểu khóa dịch (keys.ts) và bản dịch (locales/vi.ts là bản gốc)
  lib/          tiện ích: dates (ngày hiệu lực, giờ Việt Nam), format, money (tiền VND), decimal (số gửi dạng chuỗi),
                validation, errors (ánh xạ lỗi API), useQuery, lookups, events, usePageTitle
  styles/       tokens.css (token màu/kích thước) và base.css
dev/            docker compose cho backend + MySQL dev, script tạo tài khoản dev,
                mock/ (mock API cho module backend chưa merge, xem mục Mock API)
```

## Quy ước khi code

- **Không viết chữ cứng trong component.** Thêm khóa vào `src/i18n/locales/vi.ts` và `en.ts`; thiếu khóa thì build báo lỗi.
- **Không viết mã màu trực tiếp.** Dùng biến trong `src/styles/tokens.css`. Vàng/đỏ chỉ dùng để báo cảnh báo/lỗi (DESIGN.md 3.2).
- **Gọi API qua `apiRequest`** trong `src/api/client.ts`, không gọi `fetch` trực tiếp. Client tự gắn access token, tự refresh một lần khi gặp 401, và tuần tự hóa refresh giữa các tab. Lý do: backend thu hồi cả phiên nếu một refresh token bị dùng hai lần.
- Access token chỉ nằm trong bộ nhớ; refresh token nằm trong cookie HttpOnly. Không lưu token vào `localStorage`.
- Hiển thị lỗi qua `errorMessage()` trong `src/lib/errors.ts`; không hiển thị `detail` của backend.
- Ẩn menu theo vai trò chỉ để gọn giao diện; server vẫn là nơi kiểm tra quyền.
