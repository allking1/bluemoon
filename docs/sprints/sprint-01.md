# Sprint 1 - Nền tảng và Định danh (Identity)

## 1. Thông tin

- **Trạng thái kế hoạch:** Closed
- **Ngày bắt đầu / kết thúc và cadence:** `2026-10-24` – `2026-11-06` (cadence đề xuất 2 tuần)
- **Product Owner / Scrum Master:** Hồ Sỹ Toàn (`allking1`)
- **Developers tham gia:** `Le Quang Phuc` (chính, phụ trách `identity`/`security`/`shared`); `thanhnguyen4079` và `hunganh` (khởi động song song giai đoạn cuối sprint để thăm dò `BM-006`/`BM-008`)
- **Capacity, ngày vắng và phụ thuộc môi trường:** Java 25, Spring Boot 4.0.0, Maven Wrapper 3.9.15, MySQL 8 + Flyway (chạy test cô lập tạm bằng H2 trong Sprint 1 trước khi chuyển sang MySQL thật ở Sprint 2)
- **Nguồn trạng thái item:** [backlog.md](../backlog.md)

## 2. Sprint Goal

Người dùng có tài khoản hợp lệ có thể đăng nhập, truy cập API được bảo vệ theo vai trò và duy trì/thu hồi phiên an toàn bằng Access JWT + Refresh Token rotation; quản trị viên có thể duyệt xác minh cư dân, quản lý hồ sơ `Person` và tài khoản.

## 3. Phạm vi được chọn trong Planning

| Backlog ID | Hành vi/kết quả | Acceptance / phụ thuộc | Ước lượng nhóm | Owner |
|---|---|---|---|---|
| BM-001 | Dựng nền chạy ứng dụng, Flyway migration (`V1`, `V3`), cấu hình môi trường `.env` và kiểm thử tự động | Phụ thuộc: chọn stack Spring Boot 4, JDK 25, Flyway; [backlog.md](../backlog.md#2-acceptance--bằng-chứng-kiểm-chứng-identity-bm-001bm-005) | Chưa dùng story point | `Le Quang Phuc` |
| BM-002 | Đăng nhập bằng credential, mã hóa BCrypt, khóa tạm 15 phút sau 5 lần sai, cấp Access JWT `HS256` (15 phút) | O-01, O-02; [identity.md](../api/identity.md) | Chưa dùng story point | `Le Quang Phuc` |
| BM-003 | Xoay vòng Refresh Token (`family_id`, hash SHA-256, hạn tuyệt đối 7 ngày), phát hiện tái sử dụng (`REUSE_DETECTED`), logout đơn phiên và `/logout-all` | O-02; [identity.md](../api/identity.md) | Chưa dùng story point | `Le Quang Phuc` |
| BM-004 | Xem hồ sơ hiện tại (`/auth/me`) không lộ password hash; đổi mật khẩu tăng `credentials_version` và thu hồi phiên cũ | O-01, O-02; [identity.md](../api/identity.md) | Chưa dùng story point | `Le Quang Phuc` |
| BM-005 | Tự đăng ký (`PENDING_VERIFICATION`), nộp/duyệt/từ chối xác minh liên kết 1-1 `Person` + cấp `USER`, quản lý `/persons` và `/admin/accounts` | O-03, O-04; [identity.md](../api/identity.md) | Chưa dùng story point | `Le Quang Phuc` |

- **Ngoài phạm vi Sprint 1:** Property (`BM-006`, `BM-007`), Residency (`BM-008`, `BM-009`), Billing/Collection/Contribution/Reporting, Frontend web.
- **Điểm chặn ghi nhận:** `hunganh` bắt đầu thăm dò `BM-008` ngày `29/10` (`3913f9b`, `d531833`) nhưng phải tạm hoãn phần phụ thuộc `identity` (`34ad144`) để chờ `identity` hoàn thiện trước khi tích hợp ở Sprint 2.

## 4. Kế hoạch thực hiện

Chia làm 3 luồng phối hợp trong cùng sprint:

1. **Track 1 — Khung dự án & tài liệu nền (`allking1`, `24/10`):**
   - Khởi tạo repo, bộ tài liệu baseline (`domain.md`, `architecture.md`, `agile.md`, `backlog.md`, `roadmap.md`, `testing.md`), bản thảo schema và định hướng `identity` (`7ce8ce4`..`ce0e7d6`).
2. **Track 2 — Lõi Identity & Security (`Le Quang Phuc`, `28/10`–`30/10`):**
   - Thiết lập Flyway migration `V1__create_identity.sql` và `V3__create_refresh_token_and_audit_log.sql`, cấu hình đọc `.env` (`502e916`..`5fe853e`).
   - Triển khai tầng `repository` → `service` → `controller`, `JwtTokenProvider`, `JwtAuthenticationFilter`, `SecurityConfig`, `GlobalExceptionHandler` theo chuẩn `ProblemDetail` (`f6bea1e`).
   - Viết unit test và MockMvc integration test, cập nhật contract [docs/api/identity.md](../api/identity.md) (`7a044dd`).
3. **Track 3 — Thăm dò song song cho Sprint 2 (`thanhnguyen4079`, `hunganh`, `29/10`–`02/11`):**
   - `thanhnguyen4079` dựng trước bản thảo migration `V4` và khung API `BM-006` trên nhánh riêng (`c0d39df`..`45eaff4`).
   - `hunganh` dựng bản thảo schema `household` và tách phần phụ thuộc `identity` chờ Sprint 2 (`3913f9b`..`34ad144`).

## 5. Acceptance và demo

- **Điều kiện chuẩn bị:** Chạy ứng dụng với dữ liệu fixture giả, không dùng thông tin cư dân thật.
- **Kịch bản demo xuyên API:**
  1. Đăng nhập sai 5 lần liên tiếp bị khóa tạm 15 phút (`401 Account Locked`); tài khoản hợp lệ nhận Access JWT và cookie `refresh_token`.
  2. Gọi `/api/v1/auth/me` bằng Bearer token hợp lệ trả về đúng `UserProfileResponse`; thiếu token trả `401`, sai quyền trả `403`.
  3. Xoay vòng refresh token qua `/api/v1/auth/refresh`; tái sử dụng token cũ lập tức thu hồi toàn bộ `family_id` (`REUSE_DETECTED`).
  4. `/api/v1/auth/logout-all` và `/api/v1/auth/change-password` tăng `credentials_version`, vô hiệu hóa ngay Access JWT cũ.
  5. Tự đăng ký `/api/v1/auth/register` tạo tài khoản `PENDING_VERIFICATION`; `ADMIN` duyệt đơn liên kết 1-1 `Person`, cấp `ROLE_USER` và chuyển sang `ACTIVE`.

## 6. Kiểm chứng và DoD

Áp dụng [DoD](../testing.md#4-definition-of-done-của-increment):
- **Unit tests (25 tests):** `JwtTokenProviderTest` (2), `AuthServiceTest` (9), `RegistrationServiceTest` (2), `VerificationServiceTest` (5), `PersonServiceTest` (4), `AccountAdminServiceTest` (3).
- **Integration tests MockMvc + Spring Security (15 tests):** `AuthControllerIntegrationTest` (5), `VerificationControllerIntegrationTest` (3), `PersonControllerIntegrationTest` (3), `AccountAdminControllerIntegrationTest` (3), `BluemoonApplicationTests` (1).
- **Lệnh & kết quả cuối Sprint 1:** `.\mvnw.cmd clean verify` → **40/40 tests PASS**, `BUILD SUCCESS` (37.967 s). *(Lưu ý: Sprint 1 dùng H2 test profile tạm thời; chuyển sang MySQL thật ở Sprint 2).*

## 7. Theo dõi thay đổi phạm vi

| Thời điểm | Thay đổi | Lý do | Tác động Sprint Goal |
|---|---|---|---|
| `2026-10-30` | Hoàn thành luôn `BM-005` (đăng ký, xác minh, `/persons`, `/admin/accounts`) trong Sprint 1 | `BM-005` từng để tùy chọn nhưng nhóm có đủ năng lực hoàn thiện trọn khối Identity | Tăng giá trị bàn giao, mở khóa sớm cho Property và Residency |
| `2026-10-29` – `2026-11-02` | `thanhnguyen4079` và `hunganh` khởi động nhánh riêng cho `BM-006`/`BM-008` | Chuẩn bị trước phần độc lập cho Sprint 2, chưa merge vào `main` | Không làm loãng Goal Sprint 1 |

## 8. Sprint Review

- **Sprint Goal:** **Đạt 100%.**
- **Increment bàn giao:** Toàn bộ `BM-001`..`BM-005` với 20 endpoint định nghĩa tại [docs/api/identity.md](../api/identity.md), `40/40` test xanh.
- **Phần chưa đạt chuẩn dài hạn (ghi nhận để xử lý ở Sprint 2):**
  - Bộ test vẫn chạy trên H2 in-memory thay vì MySQL thật + Flyway `ddl-auto: validate`.
  - Chưa có contract liên module (`identity.api.PersonDirectory`), bean kiểm tra quyền dùng chung (`security.CurrentAccount`), `shared.api.PageResponse` và `shared.time.TimeConstants` để `property`/`residency` gọi mà không phụ thuộc entity nội bộ.

## 9. Sprint Retrospective

| Điều cần cải thiện | Hành động cụ thể | Người chịu trách nhiệm | Thời điểm xem lại |
|---|---|---|---|
| Test chạy trên H2 không bắt được lỗi cú pháp/constraint đặc thù MySQL 8 | Gỡ H2, chuyển `src/test/resources/application.yaml` sang MySQL local `bluemoon_test` + Flyway + `ddl-auto: validate` | `Le Quang Phuc` | Giữa Sprint 2 (`17/11`) |
| Nhiều người chuẩn bị code song song dễ import trực tiếp entity/service nội bộ của module khác | Chốt luật phân tầng, ranh giới `<module>.api`, bảng phân quyền sửa file trong `AGENTS.md` và `docs/conventions.md` | `allking1` & cả nhóm | Đầu/giữa Sprint 2 (`14/11`) |
| `ObjectMapper` của Spring Boot 4 cần cấu hình `JavaTimeModule` và trải phẳng `ProblemDetail` | Hoàn thiện `AppConfig` và đồng bộ mã lỗi `code`/`errorCode` trong `GlobalExceptionHandler` | `Le Quang Phuc` | Sprint 2 / đầu Sprint 3 |

## 10. Bàn giao sang sprint sau

- Toàn bộ `BM-001..BM-005` làm nền cho Sprint 2.
- Nhánh khởi động `BM-006` (`thanhnguyen4079`) và `BM-008` (`hunganh`) chuyển thành phạm vi chính của Sprint 2 cùng đợt chuẩn hóa `shared`/`security`/`identity.api` trước khi hợp nhất vào `main`.
