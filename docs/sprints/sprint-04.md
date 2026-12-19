# Sprint 4 - Tích hợp Toàn trình, Web GĐ2, Hardening Bảo mật và Triển khai Production

## 1. Thông tin

- **Trạng thái kế hoạch:** Closed
- **Ngày bắt đầu / kết thúc và cadence:** `2026-12-13` – `2026-12-19` (1 tuần — Release & Hardening Sprint)
- **Product Owner / Scrum Master:** Hồ Sỹ Toàn (`allking1`)
- **Developers tham gia:** `thanhnguyen4079`, `NhatMinh0311`, `Ha Tien Khiem`, `Le Quang Phuc`, `hunganh`
- **Capacity, ngày vắng và phụ thuộc môi trường:** MySQL 8.4 (`bluemoon_test`), JDK 25, Node 24, Docker Compose + Nginx + Playwright E2E. Phụ thuộc toàn bộ nhánh từ Sprint 3.
- **Nguồn trạng thái item:** [backlog.md](../backlog.md)

## 2. Sprint Goal

Hợp nhất toàn bộ các module Backend và Frontend lên `main` chạy hoàn toàn bằng API thật (không còn mock), hoàn thiện xuất Excel hóa đơn, thông báo sự kiện liên module, trợ lý Chatbot trên giao diện web, khắc phục dứt điểm các vấn đề bảo mật/concurrency từ Code Review toàn hệ thống và đóng gói cấu hình triển khai Docker Compose production.

## 3. Phạm vi được chọn trong Planning

| Backlog ID | Hành vi/kết quả | Acceptance / phụ thuộc | Ước lượng nhóm | Owner |
|---|---|---|---|---|
| BM-010..016 (Tích hợp & Excel) | Hợp nhất `PropertyBillingLookup`, `billing`, `collection`, `contribution` lên `main`; bổ sung xuất Excel hóa đơn `.xlsx` (`BM-012`); nối sự kiện `InvoiceIssued`/`PaymentRecorded`/`CampaignOpened` sang `NotificationPublisher` | Chốt thứ tự migration `V10..V13`; [billing.md](../api/billing.md), [collection.md](../api/collection.md), [contribution.md](../api/contribution.md) | Chưa dùng story point | `thanhnguyen4079`, `hunganh` |
| BM-022 (Tích hợp) | Hợp nhất module `notification` lên `main`, chuẩn hóa `V11__create_notification.sql`, tối ưu batch dedup và sự kiện đăng ký mới báo `ADMIN` | [notification.md](../api/notification.md) | Chưa dùng story point | `Le Quang Phuc`, `hunganh` |
| BM-021b (Web GĐ2 & Polish) | Bổ sung màn hình Billing, Collection, Contribution, Notification, Reports FE; gỡ dev mock API; đồng bộ layout/copy; thêm Noel theme & Playwright E2E | Phụ thuộc các PR backend merge `main` | Chưa dùng story point | `NhatMinh0311`, `Ha Tien Khiem`, `thanhnguyen4079` |
| BM-023b (Chatbot Web & Law) | Tích hợp `ChatWidget` nổi trên FE kèm nút mở rộng và cảnh báo AI; mở rộng kiến thức Luật Nhà ở VN; tinh gọn prompt và dọn bộ nhớ `ChatbotRateLimiter` | [chatbot.md](../api/chatbot.md) | Chưa dùng story point | `Ha Tien Khiem` |
| BM-020 (Đóng gói Production) | Dựng `deploy/` Docker Compose 4 container (`db`, `backend`, `frontend`, `proxy` nginx) + TLS overlay + `create-admin.sh` + hướng dẫn vận hành | [deploy/README.md](../../deploy/README.md) | Chưa dùng story point | `NhatMinh0311` |
| Hardening (Code Review) | Bỏ hardcode JWT secret, bỏ `refreshToken` khỏi JSON body + cấu hình cookie `Secure`/`Path`, khóa bi quan `login()`, chuyển RBAC `identity` vào service, tìm tiền tố CCCD, xử lý `404`/`405`/`400`/`500` ở `GlobalExceptionHandler`, deadlock retry cho `residency` | Báo cáo Code Review toàn hệ thống; [identity.md](../api/identity.md) | Chưa dùng story point | `hunganh` |

- **Ngoài phạm vi Sprint 4:** Backend module `reporting/` (`BM-017`/`BM-018` API server-side — hiện mới có trang tổng hợp phía client), kịch bản tích hợp `BM-019`, diễn tập backup/restore thực địa cho `BM-020`.

## 4. Kế hoạch thực hiện

Triển khai theo **5 Track song song** và liên tục merge PR ngắn vào `main` (PR #12 → #27):

1. **Track 1 — Hợp nhất Backend lõi & Notification Events (`thanhnguyen4079`, `Le Quang Phuc`, `hunganh`):**
   - Merge `PropertyBillingLookup` (**PR #13**, `15/12`), bổ sung xuất Excel hóa đơn (`a4b7abb`, `15/12`).
   - Merge `collection` + `billing` + `contribution` (**PR #15**, `17/12`) và `notification` (**PR #18**, `17/12`), sửa thống nhất đánh số migration `V10` (`contribution`), `V11` (`notification`), `V12` (`billing`), `V13` (`collection`) (`752cf96`, `17/12`).
   - Gắn sự kiện tự động phát thông báo từ `billing`/`collection` (`6ba5dd1`, `19/12`) và `contribution` (`2744a7c`, `19/12`).
   - Gia cố `residency` chạy `leave`/`close` qua deadlock retry executor (**PR #22**, `19/12`).
2. **Track 2 — Frontend GĐ2 & Production Deploy (`NhatMinh0311`):**
   - Hoàn thiện màn hình Billing/Collection/Contribution/Notification/Reports (**PR #16**, `17/12`) và gỡ bỏ dev mock API (**PR #20**, `19/12`).
   - Đóng gói triển khai production tại `deploy/` (**PR #23**, `19/12`).
3. **Track 3 — Chatbot Web, Luật Nhà ở & Chuẩn hóa UI (`Ha Tien Khiem`):**
   - Dựng `ChatWidget` (**PR #12**, `15/12`) và full-stack dev Docker Compose (**PR #17**, `17/12`).
   - Mở rộng Luật Nhà ở VN + disclaimer AI (**PR #19**, `19/12`), dọn key inactive ở `ChatbotRateLimiter` (**PR #21**, `19/12`), tinh gọn prompt + mở rộng khung chat (**PR #24**, `19/12`), chuẩn hóa căn chỉnh form/filter FE (**PR #26**, `19/12`).
4. **Track 4 — Security/Identity/Shared/Notification Hardening sau Code Review (`hunganh`):**
   - Thực hiện 6 commit chuẩn hóa tách module cho `shared`, `security`, `config`, `identity`, `notification` và fixture `residency` (**PR #25**, `19/12`).
5. **Track 5 — Giao diện lễ hội & E2E (`thanhnguyen4079`):**
   - Bổ sung giao diện Noel kèm bộ test Playwright E2E (**PR #27**, `19/12`).

## 5. Acceptance và demo

- **Điều kiện chuẩn bị:** Chạy toàn bộ 4 container qua `deploy/docker-compose.yml` (hoặc dev full-stack compose), tạo `ADMIN` đầu tiên bằng `deploy/create-admin.sh`.
- **Kịch bản demo xuyên hệ thống (end-to-end):**
  1. Cư dân tự đăng ký → `ADMIN` tự động nhận thông báo in-app → `ADMIN` duyệt xác minh (tìm nhanh `Person` theo tiền tố CCCD) → cư dân nhận thông báo kích hoạt.
  2. `MANAGER` cấu hình loại phí/đơn giá → lập và phát hành hóa đơn tháng → cư dân nhận thông báo và xem/tải Excel `.xlsx` hóa đơn của chính mình (`L-07`), bị chặn xem hóa đơn người khác.
  3. `ACCOUNTANT` ghi thu tiền mặt/chuyển khoản (kể cả góp chung phí + đóng góp tự nguyện), kiểm tra idempotency và `VOID` hoàn đảo nợ.
  4. Người dùng `ACTIVE` mở `ChatWidget` hỏi quy tắc nghiệp vụ/Luật Nhà ở VN, kiểm tra bảo vệ cookie `HttpOnly` (`Path=/api/v1/auth`, không lộ `refreshToken` ở JSON body).

## 6. Kiểm chứng và DoD

Áp dụng [DoD](../testing.md#4-definition-of-done-của-increment):
- **Backend (`sh ./mvnw verify` trên MySQL 8.4 trống `bluemoon_test`, Flyway 12 migrations `V1`, `V3`–`V13` + `ddl-auto: validate`):** **458/458 tests PASS** (`Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`), đóng gói `bluemoon-0.0.1-SNAPSHOT.jar` thành công (PR #25).
- **Frontend:** `npm run lint` (`oxlint`: 0 cảnh báo, 0 lỗi), `tsc -b && vite build` thành công, có thêm Playwright E2E cho giao diện Noel (PR #27).
- **Toàn bộ PR đã merge lên `origin/main` (`c77d648`):** PR #12, #13, #15, #16, #17, #18, #19, #20, #21, #22, #23, #24, #25, #26, #27.

## 7. Theo dõi thay đổi phạm vi

| Thời điểm | Thay đổi | Lý do | Tác động Sprint Goal |
|---|---|---|---|
| `2026-12-17` | Sửa đánh số migration thống nhất `V10`–`V13` (`752cf96`) | Giải quyết xung đột `V10` giữa `contribution` và `notification` từ Sprint 3 | Đảm bảo Flyway migrate sạch từ DB trống trên `main` |
| `2026-12-19` | Thêm đợt sửa lỗi bảo mật & kiến trúc từ báo cáo Code Review toàn repo (PR #25) | Xử lý lỗ hổng Critical/Required (JWT secret mặc định, `refreshToken` JSON body, race condition `login()`, `NoResourceFoundException` 500, N+1 dedup) trước khi đóng bản phát hành | Tăng độ an toàn production, không làm vỡ 458 test toàn hệ thống |
| `2026-12-19` | Bổ sung Noel theme + Playwright E2E (PR #27) và UI alignment (PR #26) | Hoàn thiện trải nghiệm trình bày demo cuối kỳ | Không ảnh hưởng lõi backend |

## 8. Sprint Review

- **Sprint Goal:** **Đạt.** Toàn bộ luồng lõi Backend + Frontend chạy thật không mock, vượt qua review bảo mật và có bộ cấu hình deploy production.
- **Increment Done (đã merge `main`):** `BM-010..BM-016`, `BM-021` (full web), `BM-022` (Notification + cross-module events), `BM-023` (Chatbot Backend + Web + Luật Nhà ở), hardening PR #25.
- **Phần chưa đạt đủ DoD (minh bạch chuyển lại Backlog / Sprint 5):**
  - `BM-017`, `BM-018`: Chưa có API Backend trong module `reporting/` (hiện FE `ReportsPage.tsx` tổng hợp phía client, giới hạn 30 trang / 3.000 dòng).
  - `BM-019`: Chưa hoàn thiện bộ kịch bản tích hợp độc lập (Postman/curl) cho bàn giao API.
  - `BM-020`: Đã xong `deploy/` Docker Compose + Nginx + TLS + `create-admin.sh`, nhưng **chưa diễn tập backup/restore trên DB thử nghiệm có biên bản**, `create-admin.ps1` chưa kiểm thử trên Windows, và cần thêm biến `AUTH_REFRESH_COOKIE_SECURE=true` vào `docker-compose.tls.yml`.
  - Một số điểm nhỏ từ Code Review FE chưa sửa trong Sprint 4: `RecordPaymentDialog` đổi `Idempotency-Key` khi lỗi `5xx` (nên giới hạn `4xx`), `lookups.ts` chưa xóa cache khi logout, `auth.ts` còn field `refreshToken` thừa, `AppShell`/`HomePage` gọi trùng `unread-count`.

## 9. Sprint Retrospective

| Điều cần cải thiện | Hành động cụ thể | Người chịu trách nhiệm | Thời điểm xem lại |
|---|---|---|---|
| Tài liệu `backlog.md`, `README.md`, `docs/sprints/` và mã `BM-022`/`BM-023` bị tụt hậu so với tốc độ merge PR | Chuẩn hóa lại toàn bộ `sprint-01..05.md` theo `template.md`, tách `BM-023` cho Chatbot và đồng bộ `backlog.md`/`roadmap.md`/`README.md` | `hunganh` & `allking1` | Ngay cuối Sprint 4 / đầu Sprint 5 |
| Chưa có diễn tập vận hành thực tế cho `BM-020` và còn phụ thuộc tổng hợp client-side cho báo cáo | Ưu tiên `BM-017`, `BM-018`, hoàn thiện `BM-020` và sửa 4 điểm review FE ở Sprint 5 | `NhatMinh0311` & nhóm Backend | Sprint 5 Planning |
| Khi thêm domain event mới (`RegistrationService` → `NotificationEventListener`), fixture test ở module khác có thể vướng FK teardown | Khi bổ sung listener tạo dữ liệu ở bảng mới, luôn chạy trọn bộ `./mvnw verify` trên DB sạch trước khi mở PR | Cả nhóm | Mọi PR từ Sprint 5 trở đi |

## 10. Bàn giao sang sprint sau

- `main` tại `c77d648` là bản chạy hoàn chỉnh cho toàn bộ nghiệp vụ quản lý căn hộ, cư trú, lập phí, ghi thu, đóng góp, thông báo, chatbot và giao diện Web.
- Đưa các hạng mục chưa đạt đủ DoD (`BM-017`, `BM-018`, `BM-019`, phần hoàn thiện `BM-020` và các lỗi nhỏ FE) về [backlog.md](../backlog.md) làm ứng viên cho [Sprint 5](sprint-05.md).
