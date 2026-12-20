# ADR-001: Rà soát toàn diện, Hardening bảo mật & Refactor kiến trúc (2026-12-20)

Trạng thái: Accepted (thực thi trên nhánh `refactor/full-audit-hardening`, chờ nhóm review PR & chạy `mvnw verify` trên MySQL test)
Ngày: 2026-12-20
Người/nhóm quyết định: Chủ dự án duyệt theo báo cáo rà soát commit `fccd82e318290ec718ce99917284ed35f5008b16`
Nguồn xác nhận: Phiên rà soát và phê duyệt trực tiếp ngày `2026-12-20`
Backlog / điểm mở liên quan: `BM-001`..`BM-024`, `O-01`, `O-02`, `O-13`

## Bối cảnh

Sau khi hoàn thành Sprint 1–4 cùng `BM-024` (thẻ gửi xe) và luồng VietQR (`V14`–`V17`), đợt rà soát toàn diện Backend, Frontend, file rác và tài liệu trên commit `fccd82e3` phát hiện:

1. **Frontend:** Lỗi đổi tài khoản trên cùng máy tính làm giữ lại thông báo/badge/trạng thái của tài khoản cũ (đa tab ghi đè cookie `refresh_token`, `client.ts` bỏ rơi `data.user` khi refresh, `lookups.ts` singleton cache không xóa, logout lỗi mạng để sót cookie `HttpOnly`, thiếu `key={user.username}`, race retry request cũ, redirect chéo `from`); lỗi chết filter/sort ở `MyInvoicesPage`; lệch 1 ngày `validTo` ở `MyUnitsPage`; theme mặc định `noel` vi phạm `DESIGN.md` 3.2; bảng `PaymentRequestsTab` quá rối và dùng `window.confirm()`.
2. **Backend bảo mật & cấu hình:** `show-sql: true`, `AUTH_REFRESH_COOKIE_SECURE:false` fail-open, `springdoc` chưa tắt mặc định và Swagger mở công khai, `SYSTEM` notification rò rỉ chéo dữ liệu tài chính/PII giữa `ADMIN`/`MANAGER`/`ACCOUNTANT`, thiếu bảo vệ `ADMIN` cuối cùng, thiếu rate limit `/login` & `/register`, timing side-channel trên login, `JwtTokenProvider.parseClaims` thiếu `.requireAudience`, `JwtAuthenticationFilter` nuốt `Exception` chung, `UserPrincipal` giữ bcrypt hash, `GlobalExceptionHandler` không log lỗi DB/lock và trả raw `AuthenticationException.getMessage()` cũng như 500 cho parameter validation, `ChatInputSanitizer` thiếu `(?u)` Unicode case, `ChatbotService` chưa kiểm tra `history` luân phiên.
3. **Backend kiến trúc & toàn vẹn giao dịch:** vòng phụ thuộc ngược `property` → `residency` (`MyUnitService`), hàm deprecated `AuthService.login(LoginRequest, HttpServletResponse)`, `externalAmount` `@Digits(18)` lệch `DECIMAL(18,4)`, `CreateCampaignPaymentRequestRequest.amount` thiếu `@Digits(18)`, lịch rời căn tương lai bỏ lọt thẻ xe `ACTIVE` mở, `generateMonthlyBatch` rollback cả lô khi 1 căn lỗi/retry, `onInvoiceIssued` chạy đồng bộ trong TX phát hành hóa đơn, `getOrCreateForInvoice` chưa gọi `lockOpenByInvoiceId`, `approve()` fallback ngầm `residentBankRef`, xuất Excel cắt âm thầm ở 5.000 dòng và chưa chặn formula injection, `search()` ở `FeeTypeRepository`/`PaymentRequestSpecifications` chưa escape wildcard LIKE.
4. **File rác & tài liệu:** `src/main/java/com/project/bluemoon/identity/README.md` cũ với 7 link hỏng, 40 file `.gitkeep` thừa trong thư mục Java đã có file thật, 2 SVG không dùng, `database/schema_draft.sql` lệch 9 bảng, nhiều tài liệu (`README.md`, `deploy/README.md`, `demo/README.md`, `docs/api/collection.md`, `property.md`, `residency.md`, `billing.md`, `docs/conventions.md`, `docs/roadmap.md`, `docs/sprints/sprint-01.md`, `sprint-05.md`) lệch code thực tế.

## Các quyết định đã chốt và thực thi

| # | Chủ đề | Quyết định | Lý do |
|---|---|---|---|
| 1 | `BusinessException` HTTP status | **Giữ `422 Unprocessable Entity`** làm chuẩn chính thức (cập nhật `docs/conventions.md`) | Đúng ngữ nghĩa dữ liệu đúng cú pháp nhưng vi phạm luật nghiệp vụ; khớp code, 7 file `docs/api/*.md`, Frontend và toàn bộ test hiện có |
| 2 | Theme mặc định Frontend | **Mặc định `'default'` (C3 · Ban ngày)**, giữ `'noel'` làm tùy chọn bật qua `ThemeToggle` | Tuân `DESIGN.md` mục 3.2 (vàng/đỏ chỉ dùng cảnh báo/lỗi); bảng số liệu dễ đọc lâu hơn; người thích Noel vẫn bật 1 click |
| 3 | `POST /api/v1/payment-requests/{id}/approve` *(BREAKING CHANGE nhỏ)* | **Bắt buộc `bankReference` không rỗng từ sao kê ngân hàng**; bỏ fallback ngầm `residentBankRef`. UI vẫn điền sẵn gợi ý kèm nhắc đối chiếu | Ngăn duyệt nhầm mã giao dịch cư dân gõ sai/giả thành chứng từ kế toán chính thức |
| 4 | Phân quyền `SYSTEM` notification | **Lọc theo ma trận `role ↔ category / referenceType`**: `ADMIN` chỉ xem `VERIFICATION`; `ACCOUNTANT` xem `BILLING`/`PAYMENT`/`CONTRIBUTION`; `MANAGER` xem `GENERAL`/`MAINTENANCE`/`BILLING`/`PAYMENT`/`CONTRIBUTION` (chỉ `MANAGER` xem `PARKING_CARD`). `MANUAL` giữ quyền chung | Khớp sát `docs/domain.md` mục 5 mà không phải thêm endpoint mới trong V1 |
| 5 | `database/schema_draft.sql` | **Xóa hẳn** và cập nhật `AGENTS.md:89` trỏ thẳng tới `src/main/resources/db/migration/` | Schema cũ 20 bảng vs 29 bảng thật (thiếu 10 bảng, còn `residency_event` đã bỏ), dễ gây hiểu nhầm |
| 6 | Phá vòng `property` ↔ `residency` | **Chuyển `MyUnitController`, `MyUnitService`, `MyUnitResponse`, `MyUnitOwnerView` từ `property` sang `residency`**; mở rộng `property.api.UnitLookup` (`UnitDetailSnapshot`, `UnitOwnershipSnapshot`, batch ownership query hết N+1). **Giữ nguyên URL `/api/v1/units/my` và `/api/v1/units/my/{unitId}`** | Đúng thứ tự tầng `residency -> property.api`, không đổi REST contract |
| 7 | `generateMonthlyBatch` & `onInvoiceIssued` | **Mỗi căn chạy trong transaction `REQUIRES_NEW` riêng** (1 căn xung đột/lỗi chỉ skip, không rollback cả lô); `InvoicePaymentRequestEventListener.onInvoiceIssued` chuyển sang `AFTER_COMMIT` + `REQUIRES_NEW` | Cô lập lỗi giữa phát hành hóa đơn và tạo mã VietQR, idempotent hơn khi retry đồng thời |
| 8 | Đồng bộ đa tab & cache Frontend | Thêm `BroadcastChannel('bluemoon-auth')` (+ fallback `storage`), `authEpoch` + `setRefreshHandler` trong `client.ts`, `clearAllLookups()`, `key={user.username}` trên `RequireAuth`, validate `from` cùng user cũ, cảnh báo `logoutFailed`/`accountSwitched` | Xử lý triệt để rò rỉ/nhầm lẫn trạng thái và thông báo khi đổi tài khoản trên cùng máy tính |
| 9 | Làm sạch `AuthService` & rate limit | Gỡ `@Deprecated AuthService.login(LoginRequest, HttpServletResponse)`; thêm dummy BCrypt check; thêm `AuthRateLimiter` cấu hình qua env (mặc định 30/min per user, 60/min per IP cho login; 15/min per IP cho register) | Gỡ phụ thuộc HTTP khỏi Service, giảm timing side-channel và chống brute-force / spam đăng ký |
| 10 | Bảo vệ `ADMIN` cuối cùng | Khóa bi quan danh sách `ADMIN ACTIVE` theo thứ tự `id ASC` trong `AccountAdminService.removeRole` và `disableAccount` | Ngăn 2 `ADMIN` đồng thời tước quyền / vô hiệu hóa nhau làm mất sạch quyền quản trị |
| 11 | Fail-closed cấu hình production | Mặc định `application.yaml`: `show-sql: false`, `baseline-on-migrate: false`, `AUTH_REFRESH_COOKIE_SECURE: true`, `springdoc` tắt mặc định (`SecurityConfig` chỉ mở Swagger khi bật property). `frontend/dev/docker-compose.yml` override cho dev local; `deploy/docker-compose.tls.yml` ép `AUTH_REFRESH_COOKIE_SECURE: "true"` | Ngăn lộ SQL/Swagger/cookie không `Secure` khi quên biến môi trường production |
| 12 | `PaymentRequestsTab` UX | Tách chi tiết items/note/reason/link/voided alert vào `DetailsDialog`, thay `window.confirm()` bằng `CancelDialog` (`FormDialog`), gỡ cột `Version`/`Account ID`/`#id` thừa ở các bảng danh mục | Giảm rối mắt, tuân `DESIGN.md` và thống nhất tương tác hộp thoại |

## Hạng mục hoãn lại cho đợt sau (chưa sửa trong nhánh này)

1. **Vòng phụ thuộc ngang `security` ↔ `identity`:** `security` hiện vẫn import `identity.entity.*` và `identity.repository.*` vì `CurrentAccount.hasRole(RoleCode)` được dùng rộng rãi; cần refactor theo kế hoạch riêng mà không phá chữ ký `AGENTS.md` mục 7.
2. **Tối ưu bulk fanout `notification`:** thay `saveAll` (`GenerationType.IDENTITY`) bằng `JdbcTemplate.batchUpdate` / `INSERT IGNORE` và tóm tắt `targetValues` trong API danh sách.
3. **Tách `InvoiceService.java` (1.200+ dòng)** thành `InvoiceBatchGenerator`, `InvoiceAllocationService` và gom helper `containsConstraint` dùng chung.
4. **Chuẩn hóa `READ_COMMITTED` + retry deadlock** cho `HouseholdService.transferHead` / `cancelHeadTransfer`, và migration mới (`V18+`) dọn `active_license_plate` dư thừa + bổ sung CHECK lifecycle (`V6`/`V7`/`V16`).
5. **Chống tạo trùng QR khi chưa có bản ghi mở nào:** `lockOpenByInvoiceId` đã khóa các bản ghi đang mở; muốn chặn cả trường hợp 0 bản ghi mở cần denormalize `invoice_id` hoặc bảng khóa phụ trong migration mới.
6. **Chặn giả mạo `ASSISTANT` history trong `chatbot` ở mức mật mã:** hiện đã kiểm tra bắt đầu bằng `USER` và luân phiên; nếu cần bảo đảm tuyệt đối cần ký HMAC hoặc lưu history server-side.
7. **Đồng bộ thêm các tài liệu phụ** (`docs/development.md`, `docs/architecture.md`, `frontend/README.md`, `frontend/DESIGN.md`, banner lưu trữ `docs/reviews/BM-*.md`).

## Hệ quả và cách kiểm chứng

### Đã kiểm chứng thật trong sandbox (2026-12-20)
* `npm.cmd run lint` (`oxlint`, 124 files): **0 warnings, 0 errors**.
* `.\mvnw.cmd -q test-compile`: **exit 0** (compile toàn bộ main + test Java).
* Unit tests không cần Mockito dynamic attach / MySQL:
  * `GlobalExceptionHandlerTest`: **7/7 PASS**
  * `InvoiceExcelExporterTest`: **5/5 PASS**
  * `ChatInputSanitizerTest`: **2/2 PASS**
  * `NotificationTargetValidatorTest`: **2/2 PASS**
  * `JwtTokenProviderTest`: **4/4 PASS**

### Cần thành viên nhóm chạy ở máy local / CI để chốt PR
1. Frontend: `cd frontend && npm install && npm run build && npm run test:e2e` (sandbox thiếu `node_modules/qrcode` nên `tsc -b` chỉ báo 2 lỗi sẵn có ở `QrCodeImage.tsx:2,15`).
2. Backend: chạy `.\mvnw.cmd verify` với `TEST_DB_URL`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` trỏ tới MySQL test trống (sandbox không có MySQL test và bị treo khi Mockito self-attach trên JDK 25).
3. **Lưu ý khi test `PaymentRequestIntegrationTest`:** kiểm tra lại các case gọi `POST /api/v1/payment-requests/{id}/approve` không truyền `bankReference` — theo quyết định #3 nay sẽ trả `422 INVALID_BANK_REFERENCE`.
4. Kiểm thử thủ công kịch bản **2 tab đổi tài khoản** (Tab 1 `PENDING`/`ADMIN`, Tab 2 đăng nhập `USER`/`ACCOUNTANT`) và kiểm tra filter/sort trên `/my-invoices`.

## Tài liệu đã cập nhật

* [AGENTS.md](../../AGENTS.md)
* [CONTRIBUTING.md](../../CONTRIBUTING.md)
* [README.md](../../README.md)
* [docs/conventions.md](../conventions.md)
* [docs/roadmap.md](../roadmap.md)
* [docs/backlog.md](../backlog.md)
* [docs/api/billing.md](../api/billing.md)
* [docs/api/collection.md](../api/collection.md)
* [docs/api/property.md](../api/property.md)
* [docs/api/residency.md](../api/residency.md)
* [docs/sprints/sprint-01.md](../sprints/sprint-01.md), [sprint-05.md](../sprints/sprint-05.md)
* [deploy/README.md](../../deploy/README.md), [demo/README.md](../../demo/README.md)

## Thay thế

Không có ADR cũ bị thay thế.
