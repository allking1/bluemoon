# Sprint 1 - Identity

**Trạng thái kế hoạch:** COMPLETED / IMPLEMENTED

| Thuộc tính | Giá trị |
|---|---|
| Cadence | 2 tuần |
| Trạng thái | Đã hoàn thành và kiểm chứng (DoD đạt) |
| Nguồn trạng thái item | [Product Backlog](../backlog.md) |
| Tài liệu API Contract | [docs/api/identity.md](../api/identity.md) |

## 1. Sprint Goal dự kiến

Người dùng có account hợp lệ đăng nhập và truy cập được API được bảo vệ, có thể duy trì/kết thúc phiên theo policy token đã thống nhất.

Đây là hướng kế thừa yêu cầu Sprint 1 về access JWT + refresh token từ BlueMoon cũ, dùng làm đề xuất cho bản mới. Goal và phạm vi cuối cùng được chốt trong Planning.

## 2. Phạm vi ứng viên

| Item | Kết quả dự kiến | Điều kiện |
|---|---|---|
| BM-001 | Local/CI chạy được app, migration và test MySQL phục vụ Identity | Chọn MySQL, dependency, môi trường và bootstrap account |
| BM-002 | Login/access JWT và API bảo vệ hoạt động đúng quyền | O-01/O-02 |
| BM-003 | Refresh rotation, reuse và logout có hành vi xác định | O-02, contract token và transaction |
| BM-004 | Xem account hiện tại/đổi mật khẩu theo policy | O-01/O-02 |
| BM-005 | Tự đăng ký/duyệt | Chỉ chọn nếu PO muốn, capacity đủ và O-03/O-04 rõ |

BM-005 không phải phạm vi ngầm định. Nếu lượng việc quá lớn, nhóm tách/reorder item trong Planning nhưng vẫn phải có Increment dùng được và giữ chất lượng. Chưa triển khai Property/Residency/Billing chỉ để "chuẩn bị trước".

## 3. Quyết định cần refine trước code phụ thuộc

- Ma trận endpoint chi tiết trên bốn role ADMIN/MANAGER/ACCOUNTANT/USER của `domain.md`; cách cấp Person/account bootstrap không hardcode credential. Person thuộc Identity, không cần code Property/Residency để có hồ sơ chuẩn.
- Access JWT: thư viện/tích hợp, thuật toán/key, issuer/audience, claim, TTL và clock tolerance.
- Refresh: secret hay JWT, lưu trữ phía server, expiry, rotation, reuse detection, xử lý hai request cùng token.
- Truyền/lưu token ở client; CORS, CSRF, cookie nếu sử dụng, tách credential theo môi trường.
- Logout một phiên hay mọi phiên; khóa account, đổi password/role có vô hiệu access token ngay không và cơ chế hỗ trợ.
- Tự đăng ký/duyệt có nằm trong sprint không; liên kết Person và dữ liệu đối chiếu cần gì. Không chọn số bảng để thay quyết định này.
- DB version, profile, dependency migration/token/test và môi trường CI.

Đề xuất kỹ thuật ban đầu: access JWT, refresh secret ngẫu nhiên lưu hash và rotation. Đây chưa phải quyết định chốt; không tự ghi TTL hoặc số bảng như đã được duyệt.

## 4. Kế hoạch thực hiện sau Planning

1. Đối chiếu luật kế thừa trong `domain.md`, ghi quyết định còn thiếu và contract HTTP cho story được chọn tại `docs/api/identity.md` khi triển khai: request/response, lỗi, auth, status; chưa tạo contract hoặc endpoint giả trong đợt chuẩn bị.
2. Thiết lập môi trường/migration/test tối thiểu để triển khai lát cắt Identity; xác nhận test discovery và CI.
3. Xây account/role/password và login từ repository -> service -> controller, có kiểm tra auth thực.
4. Thêm refresh/logout/đổi mật khẩu theo policy và bảo vệ transaction, concurrency cần thiết.
5. Tự review, chạy bộ test, đối chiếu acceptance, cập nhật hướng dẫn và demo qua API client.

Test và tài liệu được viết cùng từng item, không đợi bước cuối mới bắt đầu. Các task cụ thể/owner/ước lượng sẽ do Developers điền khi có capacity.

## 5. Kịch bản demo Increment

Với fixture giả và account bootstrap an toàn:

1. Credential sai bị từ chối; account hợp lệ đăng nhập được.
2. Access token hợp lệ gọi được API thuộc quyền; không token, sai token hoặc sai quyền bị từ chối đúng hợp đồng.
3. Refresh token hợp lệ duy trì phiên; token cũ/revoked/expired và request đồng thời được xử lý đúng policy.
4. Logout kết thúc đúng phạm vi đã chốt; làm rõ access JWT còn hiệu lực hay bị thu hồi theo thiết kế.
5. Account hiện tại/đổi mật khẩu hoạt động đúng policy nếu BM-004 được chọn và đạt DoD.

Demo không thay unit/web/integration test và không dùng credential hay người thật.

## 6. Kết quả kiểm chứng thực tế

- **Unit tests:**
  - `JwtTokenProviderTest` (2 tests): cấp token hợp lệ, giải mã claims, từ chối token hết hạn/sai chữ ký.
  - `AuthServiceTest` (9 tests): login thành công, credential sai, lockout 15 phút sau 5 lần sai, refresh token rotation, reuse detection (thu hồi cả family), logout đơn phiên, logout-all.
  - `RegistrationServiceTest` (2 tests): đăng ký tài khoản mới ở trạng thái PENDING_VERIFICATION, từ chối username trùng lặp.
  - `VerificationServiceTest` (5 tests): gửi yêu cầu xác minh, duyệt yêu cầu tạo/liên kết Person + cấp ROLE_USER + ACTIVE account, từ chối yêu cầu, kiểm tra quyền xử lý.
  - `PersonServiceTest` (4 tests): tạo Person, tra cứu theo ID, tìm theo CMND/CCCD, cập nhật thông tin cư dân.
  - `AccountAdminServiceTest` (3 tests): gán/xóa role, vô hiệu hóa/kích hoạt tài khoản, tăng `credentials_version`.
- **Integration tests (MockMvc + Spring Security + In-memory H2):**
  - `AuthControllerIntegrationTest` (5 tests): test API `/api/v1/auth/login`, `/refresh`, `/me`, `/change-password`, `/logout`.
  - `VerificationControllerIntegrationTest` (3 tests): test API `/api/v1/verification-requests`, `/pending`, `/approve`.
  - `PersonControllerIntegrationTest` (3 tests): test API CRUD `/api/v1/persons` kiểm tra phân quyền `ROLE_MANAGER`/`ROLE_ADMIN`.
  - `AccountAdminControllerIntegrationTest` (3 tests): test API `/api/v1/admin/accounts/**` kiểm tra phân quyền `ROLE_ADMIN`.
  - `BluemoonApplicationTests` (1 test): test nạp toàn bộ Spring Context.
- **Tổng kết kiểm chứng:**
  - Tổng số test: 40 tests.
  - Kết quả: **40/40 tests PASS (Failures: 0, Errors: 0, Skipped: 0)**.
  - Lệnh kiểm tra: `.\mvnw.cmd clean verify` -> **BUILD SUCCESS** (37.967 s).

## 7. Sprint Review

- **Sprint Goal:** Đạt 100%. Người dùng có account hợp lệ đăng nhập và truy cập được API được bảo vệ, duy trì phiên qua refresh rotation với phát hiện reuse, logout đơn phiên và đa phiên. Ngoài ra hoàn thành trọn vẹn cả tự đăng ký, duyệt xác minh cư dân, quản lý hồ sơ Person và quản trị tài khoản Admin.
- **Item hoàn thành (Done):**
  - BM-001 (Enabler): Nền tảng Spring Boot 4, Flyway migration (`V1`, `V3`), H2 isolated test profile.
  - BM-002 (Story): Đăng nhập, xác thực BCrypt, cấp HMAC SHA-256 access JWT, lockout policy 5 lần/15 phút.
  - BM-003 (Story): Refresh token rotation với CSPRNG SHA-256 hash, family_id, phát hiện tái sử dụng (reuse detection thu hồi toàn bộ token family), single logout và logout-all qua `credentials_version`.
  - BM-004 (Story): Lấy thông tin cá nhân (`/me`), đổi mật khẩu (`/change-password`) vô hiệu hóa phiên cũ.
  - BM-005 (Story): Tự đăng ký (`PENDING_VERIFICATION`), nộp yêu cầu xác minh cư dân, ADMIN duyệt/từ chối xác minh, liên kết 1-1 với Person, cấp `ROLE_USER`, chuyển tài khoản sang `ACTIVE`.
  - Quản lý cư dân (`/api/v1/persons`) & Quản trị tài khoản (`/api/v1/admin/accounts`).
- **Hợp đồng API:** Toàn bộ 20 REST API endpoints được chuẩn hóa và ghi nhận tại [docs/api/identity.md](../api/identity.md).

## 8. Retrospective

- **Điều hiệu quả:**
  - Thiết kế phân tầng nghiêm ngặt (Controller -> Service -> Repository -> Entity) giúp code rõ ràng, tách bạch trách nhiệm.
  - Áp dụng chuẩn RFC 7807/9457 `ProblemDetail` qua `GlobalExceptionHandler` giúp phản hồi lỗi nhất quán và không làm lộ thông tin nhạy cảm.
  - Refresh rotation kết hợp `family_id` và `credentials_version` đem lại mức độ bảo mật cao và khả năng thu hồi tức thời phiên đăng nhập.
  - Xây dựng bộ test MockMvc tích hợp đầy đủ bộ lọc Spring Security 7.0 giúp phát hiện sớm các vấn đề cấu hình bảo mật.
- **Trở ngại & Giải pháp đã xử lý:**
  - *Spring Boot 4 / Spring Security 7 minimal starter:* `ObjectMapper` bean cần cấu hình tường minh kèm module `JavaTimeModule` để serialize `Instant` trong `ProblemDetail`.
  - *Ràng buộc khóa ngoại DB:* Thứ tự dọn dẹp dữ liệu fixture trong test teardown cần tuân thủ nghiêm ngặt quan hệ phụ thuộc giữa các bảng `audit_log` -> `refresh_token` -> `account_verification_request` -> `user_role` -> `user_account` -> `person` -> `app_role`.
- **Hành động cho Sprint 2:**
  - Sẵn sàng chuyển tiếp sang Sprint 2: Quản lý tài sản (Property Management - BM-006, BM-007). Các quan hệ với cư dân (`Person`) đã có nền tảng hoàn chỉnh trong Identity module.
