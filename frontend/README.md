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

### Cách 2 — Chạy `npm run dev` trên máy (khi cần hot-reload)

Cần **Node 24+** và **Docker**:

```bash
docker compose -f dev/docker-compose.yml up -d --build db backend
npm install
npm run dev
```

Mở <http://localhost:5173>. Vite chuyển mọi request `/api` sang backend, nên không cần CORS. Nếu cổng 8080 trên máy đã bị chiếm, chạy backend ở cổng khác (`BACKEND_PORT=8092` trong `dev/.env`) và trỏ Vite tới đó bằng `BACKEND_URL=http://127.0.0.1:8092` trong `frontend/.env.local` (đã gitignore).

**Sau khi pull code mới:** `docker compose -f dev/docker-compose.yml up -d --build` (hoặc chỉ thêm `backend` / `frontend` ở cuối để build riêng từng service).
**Dừng:** `docker compose -f dev/docker-compose.yml down` (giữ dữ liệu), thêm `-v` để xóa DB và làm lại từ đầu.

`dev/` chỉ dùng cho phát triển và demo trên máy. Đây không phải cách triển khai hệ thống (triển khai thuộc BM-020).

## Báo cáo

Báo cáo (BM-017) chưa có API, nên màn Báo cáo tự cộng từ danh sách hóa đơn và khoản thu. Khi tách tiền phí và tiền đóng góp, màn phải mở từng khoản thu, nên chỉ làm khi khoảng thời gian có tối đa 300 khoản thu. Có API thì chuyển sang gọi API.

## Lệnh

| Lệnh | Việc |
|---|---|
| `npm run dev` | Chạy dev server ở cổng 5173 |
| `npm run build` | Kiểm tra kiểu (gồm đủ khóa dịch) rồi build vào `dist/` |
| `npm run lint` | Chạy oxlint |
| `npm run preview` | Chạy thử bản trong `dist/` ở cổng 4173 (cần `npm run build` trước; vẫn chuyển `/api` sang backend) |
| `npm run test:e2e` | Chạy kiểm thử E2E bằng Playwright (`e2e/`) |

### Kiểm thử E2E

Chạy trên dev stack đang bật (backend + `npm run dev`), sau khi đã tạo tài khoản dev bằng `dev/seed-dev-accounts.sh`. Test tự tạo dữ liệu riêng qua API (căn hộ, loại phí, hóa đơn có hậu tố thời gian), nên chạy được cả trên DB mới.

```bash
npx playwright install chromium          # lần đầu
export DEV_SEED_PASSWORD=...             # mật khẩu tài khoản dev, lấy trong dev/.env
npm run test:e2e
```

| File | Kiểm tra |
|---|---|
| `session.spec.ts` | Đổi tài khoản trên một máy: đăng xuất tải lại trang, đăng nhập vào trang tổng quan, tab khác theo phiên mới, quay lại tab thì tải lại dữ liệu |
| `qr-payment.spec.ts` | Cư dân báo chuyển khoản VietQR, kế toán duyệt, cả hai phía thấy hóa đơn đã thu đủ |
| `role-pages.spec.ts` | Mở mọi mục menu (và trang chi tiết đầu tiên) của 4 vai trò, không lỗi JavaScript hay API |
| `labels.spec.ts` | Khoản thu bị hủy hiện "Đã hủy"; thông báo khẩn có tag đỏ, tag loại có màu riêng |
| `noel-theme.spec.ts` | Giao diện Noel |

Test chạy lần lượt (`workers: 1`) vì cùng dùng các tài khoản dev. Mỗi lần chạy đăng nhập khoảng 25 lần, mà backend giới hạn 60 lần/phút mỗi IP, nên chạy lại cách nhau hơn một phút.

## Cấu trúc

```text
src/
  api/          client.ts (gắn token, refresh, authEpoch, ApiError), page.ts (chuẩn hóa phân trang)
                và kiểu dữ liệu + hàm gọi theo từng module: auth, identity, property, residency,
                billing, collection, contribution, notification, chatbot, parkingCards
  auth/         AuthProvider (đồng bộ đa tab BroadcastChannel), useAuth, RequireAuth (key theo username), useRoles
  app/          router, lazyPages và danh sách menu theo vai trò (navigation.ts)
  layout/       AppShell: header (chuông thông báo), sidebar, badge số đơn chờ duyệt
  pages/        các màn hình; màn có nhiều phần tách thư mục riêng:
                home/, persons/, verifications/, accounts/, units/, households/, parking/,
                fees/, invoices/, payments/, campaigns/, notifications/, reports/
  components/   thành phần dùng chung: form (TextField, DateField, SelectField), Dialog/FormDialog,
                Badge/PeriodBadge, Pagination, Tabs, PageHeader, QueryStates, EffectiveDateControl,
                EntityPicker + pickers (chọn người/căn), refs (tên người, mã căn, mã hộ),
                ChatWidget, AccountMenu, LanguageSwitcher, ThemeToggle, NoelDecorations, SnowfallOverlay,
                Alert, icons
  i18n/         khởi tạo i18next, kiểu khóa dịch (keys.ts) và bản dịch (locales/vi.ts là bản gốc)
  lib/          tiện ích: dates (ngày hiệu lực, giờ Việt Nam), format, money (tiền VND), decimal (số gửi dạng chuỗi),
                validation, errors (ánh xạ lỗi API), useQuery, lookups (có clearAllLookups), events,
                theme, ThemeProvider, useDownload, useTableData, tableSort, pageSize, usePageTitle
  styles/       tokens.css (token màu/kích thước) và base.css
e2e/            kiểm thử Playwright E2E; support/ chứa đăng nhập, gọi API và dựng dữ liệu cho test
dev/            docker compose cho MySQL + backend + frontend dev, script tạo tài khoản dev
```

## Quy ước khi code

- **Không viết chữ cứng trong component.** Thêm khóa vào `src/i18n/locales/vi.ts` và `en.ts`; thiếu khóa thì build báo lỗi.
- **Không viết mã màu trực tiếp.** Dùng biến trong `src/styles/tokens.css`. Vàng/đỏ chỉ dùng để báo cảnh báo/lỗi (DESIGN.md 3.2).
- **Gọi API qua `apiRequest`** trong `src/api/client.ts`, không gọi `fetch` trực tiếp. Client tự gắn access token, tự refresh một lần khi gặp 401, và tuần tự hóa refresh giữa các tab. Lý do: backend thu hồi cả phiên nếu một refresh token bị dùng hai lần.
- Access token chỉ nằm trong bộ nhớ; refresh token nằm trong cookie HttpOnly. Không lưu token vào `localStorage`.
- Hiển thị lỗi qua `errorMessage()` trong `src/lib/errors.ts`; không hiển thị `detail` của backend.
- Ẩn menu theo vai trò chỉ để gọn giao diện; server vẫn là nơi kiểm tra quyền.
