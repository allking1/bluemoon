# Identity API — BM-001..BM-005 (Authentication, Authorization, Person & Verification)

**Trạng thái:** Confirmed / Implemented & Verified (Cập nhật 2026-11-21).

**Phạm vi chức năng:**
- **BM-001 (Enabler):** Nền tảng thực thi, Flyway migration (`V1__create_identity.sql`, `V3__create_refresh_token_and_audit_log.sql`), bảng biểu `person`, `app_role`, `user_account`, `user_role`, `account_verification_request`, `refresh_token`, `audit_log`.
- **BM-002 (Story):** Đăng nhập xác thực bằng credential (`POST /api/v1/auth/login`), mật khẩu mã hóa BCrypt, khóa đăng nhập tự động (5 lần sai liên tiếp từ một IP khóa 15 phút với IP đó; 50 lần sai liên tiếp khóa cả tài khoản), cấp phát Access JWT (HMAC-SHA256, hạn 15 phút).
- **BM-003 (Story):** Quản lý phiên làm việc, Refresh Token Rotation (`POST /api/v1/auth/refresh`), phân nhóm phiên theo `family_id` với hạn tuyệt đối 7 ngày, phát hiện tái sử dụng Refresh Token (Reuse Detection) và thu hồi phiên tức thì, đăng xuất phiên hiện tại (`POST /api/v1/auth/logout`) và đăng xuất tất cả thiết bị (`POST /api/v1/auth/logout-all`).
- **BM-004 (Story):** Xem hồ sơ danh tính cá nhân (`GET /api/v1/auth/me`), đổi mật khẩu (`POST /api/v1/auth/change-password`), tăng `credentials_version` và thu hồi refresh token để hủy phiên trên các thiết bị khác.
- **BM-005 (Story):** Cư dân tự đăng ký tài khoản (`POST /api/v1/auth/register`), quy trình gửi và xét duyệt xác minh cư dân (`/api/v1/verification-requests`), quản lý hồ sơ người chuẩn (`/api/v1/persons` — tạo, sửa với Optimistic Locking `version`, xem chi tiết, tìm kiếm phân trang), quản trị tài khoản và vai trò (`/api/v1/admin/accounts` — gán/thu hồi role, vô hiệu hóa/kích hoạt tài khoản).
- **Hợp đồng liên module:** Cung cấp `PersonDirectory`, `AccountDirectory` và các domain event xác minh (`VerificationSubmittedEvent`, `VerificationApprovedEvent`) trong `com.project.bluemoon.identity.api` để các module khác (`property`, `residency`, `billing`, `notification`) giao tiếp qua contract công khai mà không truy cập trực tiếp repository/entity nội bộ.

**Base URL:** `/api/v1`

**Quy ước định dạng chung:**
- Request/Response body dùng JSON với định dạng `camelCase`.
- Thời điểm thao tác (timestamps) định dạng ISO-8601 UTC (`Instant`, ví dụ: `2026-10-30T09:20:00Z`).
- Ngày sinh (`dateOfBirth`) dùng `LocalDate` (định dạng `YYYY-MM-DD`) theo múi giờ `Asia/Ho_Chi_Minh`.
- Tuyệt đối không lưu trữ hay seed thông tin CCCD, số điện thoại hoặc dữ liệu cư dân thật vào mã nguồn hoặc migration.

---

## 1. Mô hình Phân quyền & Bảo mật

### 1.1. Vai trò (Role) và Trạng thái tài khoản (Account Status)
- **Role hệ thống:**
  - `ADMIN`: Quản trị viên hệ thống (quản lý tài khoản, gán role, duyệt/từ chối đơn xác minh).
  - `MANAGER`: Ban quản lý chung cư (quản lý hồ sơ người `Person`, quản lý tài sản, căn hộ, cư trú).
  - `ACCOUNTANT`: Kế toán (xem thông tin người, hóa đơn, ghi thu).
  - `USER`: Cư dân đã được xác minh (xem thông tin cá nhân, hóa đơn của chính mình).
- **Trạng thái tài khoản:**
  - `PENDING_VERIFICATION`: Tài khoản người dùng tự đăng ký, chưa được đối chiếu với hồ sơ cư dân thật. Chưa có vai trò nghiệp vụ.
  - `ACTIVE`: Tài khoản đã được kích hoạt/xác minh, được phép gọi các API nghiệp vụ tương ứng với role.
  - `DISABLED`: Tài khoản bị quản trị viên vô hiệu hóa; chặn toàn bộ lượt đăng nhập và gọi API.

### 1.2. Ma trận phân quyền theo Endpoint

| Endpoint | Method | Quyền yêu cầu | Mô tả |
|---|---|---|---|
| `/api/v1/auth/login` | `POST` | Public (`permitAll`) | Đăng nhập hệ thống |
| `/api/v1/auth/register` | `POST` | Public (`permitAll`) | Cư dân tự đăng ký |
| `/api/v1/auth/refresh` | `POST` | Public (`permitAll`) | Cấp mới access token bằng refresh token |
| `/api/v1/auth/logout` | `POST` | Public / Authenticated | Đăng xuất phiên hiện tại |
| `/api/v1/auth/logout-all` | `POST` | Authenticated | Đăng xuất toàn bộ phiên trên mọi thiết bị |
| `/api/v1/auth/change-password` | `POST` | Authenticated | Đổi mật khẩu tài khoản |
| `/api/v1/auth/me` | `GET` | Authenticated | Xem thông tin tài khoản hiện tại |
| `/api/v1/auth/me/capabilities` | `GET` | Authenticated | Xem danh sách view và quyền truy cập giao diện theo JWT hiện tại |
| `/api/v1/verification-requests` | `POST` | Authenticated (`PENDING_VERIFICATION`) | Nộp đơn yêu cầu xác minh cư dân |
| `/api/v1/verification-requests/my` | `GET` | Authenticated | Xem lịch sử đơn xác minh của bản thân |
| `/api/v1/verification-requests/pending` | `GET` | Account `ACTIVE` + `ROLE_ADMIN` | Xem danh sách đơn chờ duyệt |
| `/api/v1/verification-requests/{id}/approve` | `POST` | Account `ACTIVE` + `ROLE_ADMIN` | Duyệt đơn xác minh |
| `/api/v1/verification-requests/{id}/reject` | `POST` | Account `ACTIVE` + `ROLE_ADMIN` | Từ chối đơn xác minh |
| `/api/v1/persons` | `POST` | Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ADMIN`) | Tạo mới hồ sơ người |
| `/api/v1/persons/{id}` | `PUT` | Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ADMIN`) | Cập nhật hồ sơ người |
| `/api/v1/persons/{id}` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER`, `ROLE_ADMIN` hoặc `ROLE_ACCOUNTANT`) | Xem chi tiết hồ sơ người |
| `/api/v1/persons` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER`, `ROLE_ADMIN` hoặc `ROLE_ACCOUNTANT`) | Tìm kiếm/tra cứu danh sách người |
| `/api/v1/admin/accounts` | `GET` | Account `ACTIVE` + `ROLE_ADMIN` | Liệt kê/tìm kiếm danh sách tài khoản |
| `/api/v1/admin/accounts/{id}` | `GET` | Account `ACTIVE` + `ROLE_ADMIN` | Xem chi tiết tài khoản |
| `/api/v1/admin/accounts/{id}/roles` | `POST` | Account `ACTIVE` + `ROLE_ADMIN` | Gán vai trò cho tài khoản |
| `/api/v1/admin/accounts/{id}/roles/{roleCode}` | `DELETE` | Account `ACTIVE` + `ROLE_ADMIN` | Thu hồi vai trò của tài khoản |
| `/api/v1/admin/accounts/{id}/disable` | `POST` | Account `ACTIVE` + `ROLE_ADMIN` | Vô hiệu hóa tài khoản |
| `/api/v1/admin/accounts/{id}/enable` | `POST` | Account `ACTIVE` + `ROLE_ADMIN` | Kích hoạt lại tài khoản |

> [!NOTE]
> Các endpoint nghiệp vụ của `identity` (như quản lý `Person`, quản trị `Admin`, duyệt xác minh) yêu cầu tài khoản người thao tác phải ở trạng thái `ACTIVE` cùng vai trò tương ứng, được kiểm tra trực tiếp tại tầng service thông qua `CurrentAccount`.

### 1.3. Cấu trúc Token & Quản lý phiên
- **Access JWT:**
  - Ký bằng thuật toán HMAC-SHA256 (`HS256`), thời hạn sống 15 phút (900 giây).
  - Claims tiêu chuẩn và mở rộng:
    - `sub`: `accountId` (dạng chuỗi ID của `user_account`).
    - `iss`: `bluemoon-backend`.
    - `aud`: `bluemoon-api`.
    - `username`: Tên đăng nhập.
    - `roles`: Danh sách mã vai trò (ví dụ: `["ADMIN"]`, `["MANAGER"]`).
    - `cv`: `credentialsVersion` (số nguyên tăng dần mỗi khi đổi mật khẩu, gán/hủy role hoặc logout-all).
    - `fid`: `familyId` (UUID định danh chuỗi phiên xoay vòng refresh token).
- **Refresh Token & Cookie Policy:**
  - Token ngẫu nhiên an toàn 32 bytes CSPRNG mã hóa Base64 URL không padding.
  - Lưu trữ trong cơ sở dữ liệu dưới dạng băm nhị phân SHA-256 (`BINARY(32)`).
  - Được thiết lập **chỉ qua header `Set-Cookie` (`HttpOnly`)**, không trả về trong JSON body để bảo vệ trước XSS:
    ```http
    Set-Cookie: refresh_token=<secret_base64url_token>; Path=/api/v1/auth; Max-Age=604800; HttpOnly; SameSite=Lax
    ```
    *(Cờ `Secure` cấu hình qua `bluemoon.auth.refresh-cookie-secure` / biến môi trường `AUTH_REFRESH_COOKIE_SECURE`, mặc định `false` cho môi trường HTTP cục bộ và đặt `true` khi triển khai HTTPS; `Path` cấu hình qua `bluemoon.auth.refresh-cookie-path`, mặc định `/api/v1/auth`).*
  - Thời hạn tuyệt đối cố định 7 ngày kể từ thời điểm đăng nhập ban đầu của `family_id`.

---

## 2. BM-002, BM-003, BM-004 — Xác thực & Quản lý Phiên (`/api/v1/auth`)

### 2.1. Đăng nhập (`POST /api/v1/auth/login`)
Xác thực tài khoản bằng tên đăng nhập và mật khẩu. Nếu đăng nhập thành công, reset số lần nhập sai về 0, sinh `family_id` mới và cấp Access JWT kèm Refresh Token.

- **Method / Path:** `POST /api/v1/auth/login`
- **Quyền:** Public
- **Request Body (`LoginRequest`):**
  ```json
  {
    "username": "admin",
    "password": "Password123"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `username` | String | Có | Không rỗng (`@NotBlank`), tối đa 64 ký tự (`@Size(max=64)`) |
  | `password` | String | Có | Không rỗng (`@NotBlank`) |

- **Response (`200 OK` - `AuthResponse`):**
  ```json
  {
    "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "expiresIn": 900,
    "user": {
      "username": "admin",
      "status": "ACTIVE",
      "roles": ["ADMIN"],
      "person": {
        "fullName": "Nguyễn Quản Trị",
        "identityNumber": "001234567890",
        "phoneNumber": "0912345678",
        "email": "admin@bluemoon.vn"
      }
    }
  }
  ```
- **Set-Cookie Header:** `refresh_token=<token>; HttpOnly; SameSite=Lax; Path=/api/v1/auth; Max-Age=604800` (kèm `Secure` khi bật `AUTH_REFRESH_COOKIE_SECURE=true`)
- **Quy tắc nghiệp vụ & Lỗi:**
  - `400 Bad Request`: Thiếu `username` hoặc `password`.
  - `401 Unauthorized`: Sai username hoặc mật khẩu (`BadCredentialsException`). Mỗi lần nhập sai tăng `failed_login_count` thêm 1.
    - Sai 5 lần từ cùng một IP: khóa cặp (username, IP) đó 15 phút; chủ tài khoản ở IP khác vẫn đăng nhập được. Bộ đếm nằm trong bộ nhớ, mất khi backend khởi động lại.
    - `failed_login_count` đạt 50 (cộng dồn mọi IP): khóa cả tài khoản 15 phút (`locked_until = now + 15m`).
    - Username không tồn tại cũng bị đếm và khóa theo IP như tài khoản thật để không lộ username nào có thật.
  - `401 Unauthorized`: Tài khoản đang trong thời gian bị tạm khóa (`LockedException`, title `Account Locked`).
  - `403 Forbidden`: Tài khoản có trạng thái `DISABLED` (`DisabledException`, title `Account Disabled`); chỉ trả khi mật khẩu đúng, sai mật khẩu vẫn là `401`.
  - `409 Conflict`: `AUTH_RATE_LIMIT_EXCEEDED` — Vượt giới hạn số lần đăng nhập mỗi phút.

---

### 2.2. Đăng ký tài khoản (`POST /api/v1/auth/register`)
Cư dân tự tạo tài khoản truy cập. Tài khoản tạo mới luôn có trạng thái `PENDING_VERIFICATION`, không được cấp bất kỳ vai trò nào (`roles = []`) và chưa liên kết với hồ sơ người (`person = null`). Hệ thống đồng thời khởi tạo một yêu cầu xác minh (`AccountVerificationRequest`) ở trạng thái `PENDING`.

- **Method / Path:** `POST /api/v1/auth/register`
- **Quyền:** Public
- **Request Body (`RegisterRequest`):**
  ```json
  {
    "username": "resident_lan",
    "password": "Password123",
    "claimedFullName": "Hoàng Thị Lan",
    "claimedUnitCode": "B-1502"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `username` | String | Có | `@NotBlank`, độ dài 3 đến 64 ký tự |
  | `password` | String | Có | `@NotBlank`, độ dài 6 đến 20 ký tự |
  | `claimedFullName` | String | Có | `@NotBlank`, tối đa 200 ký tự |
  | `claimedUnitCode` | String | Không | Tối đa 40 ký tự |

- **Response (`201 Created` - `AuthUserResponse`):**
  ```json
  {
    "username": "resident_lan",
    "status": "PENDING_VERIFICATION",
    "roles": [],
    "person": null
  }
  ```
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED` — Dữ liệu không thỏa mãn các ràng buộc độ dài hoặc để trống.
  - `409 Conflict`: `USERNAME_EXISTS` — Tên đăng nhập đã tồn tại trong hệ thống.

---

### 2.3. Cấp mới Access Token qua Rotation (`POST /api/v1/auth/refresh`)
Cấp Access JWT mới bằng Refresh Token hợp lệ. Hỗ trợ nhận token qua Cookie `refresh_token` hoặc qua Request Body.

- **Method / Path:** `POST /api/v1/auth/refresh`
- **Quyền:** Public
- **Request Body (`RefreshTokenRequest` — tùy chọn khi không dùng Cookie):**
  ```json
  {
    "refreshToken": "4x_Tz8A1Vb-q_v09r2k8W6L7_g1M9Z8xQ..."
  }
  ```
- **Response (`200 OK` - `AuthResponse`):**
  ```json
  {
    "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "expiresIn": 900,
    "user": {
      "username": "resident_lan",
      "status": "ACTIVE",
      "roles": ["USER"],
      "person": {
        "fullName": "Hoàng Thị Lan",
        "identityNumber": "079192000456",
        "phoneNumber": "0908765432",
        "email": "lan.hoang@example.com"
      }
    }
  }
  ```
- **Set-Cookie Header:** xoay vòng cookie `refresh_token` với `Path=/api/v1/auth` và `Max-Age` còn lại theo hạn tuyệt đối 7 ngày.
- **Chính sách xoay vòng & Reuse Detection:**
  - Token cũ được đánh dấu đã sử dụng (`used_at = now`).
  - Sinh token mới trong cùng `family_id` với hạn tuyệt đối giữ nguyên theo token gốc ban đầu (`expires_at`).
  - **Phát hiện tái sử dụng (Reuse Detection):** Nếu gửi lại một token đã từng được đánh dấu là `isUsed() == true`, hệ thống lập tức thu hồi toàn bộ chuỗi phiên (`revokeFamily(familyId, "REUSE_DETECTED")`), xóa cookie và trả về `401 Unauthorized`.
- **Lỗi:**
  - `401 Unauthorized`: Token rỗng, token không tồn tại, token đã bị thu hồi, token đã hết hạn, hoặc `credentials_version` của tài khoản không khớp.
  - `403 Forbidden`: Tài khoản bị `DISABLED`.

---

### 2.4. Đăng xuất phiên hiện tại (`POST /api/v1/auth/logout`)
Đăng xuất và thu hồi Refresh Token của phiên hiện tại. Token có thể được gửi qua Cookie hoặc Request Body.

- **Method / Path:** `POST /api/v1/auth/logout`
- **Quyền:** Public / Authenticated
- **Request Body (`RefreshTokenRequest` — tùy chọn):**
  ```json
  {
    "refreshToken": "secret_token_here"
  }
  ```
- **Response (`200 OK` - `MessageResponse`):**
  ```json
  {
    "message": "Đăng xuất thành công",
    "timestamp": "2026-10-30T09:20:00Z"
  }
  ```
- **Tác động:** Đánh dấu thu hồi toàn bộ token thuộc `family_id` tương ứng với `revoke_reason = 'LOGOUT'`, xóa Cookie `refresh_token` (`Max-Age = 0`).

---

### 2.5. Đăng xuất tất cả thiết bị (`POST /api/v1/auth/logout-all`)
Đăng xuất người dùng trên mọi trình duyệt và thiết bị đang đăng nhập.

- **Method / Path:** `POST /api/v1/auth/logout-all`
- **Quyền:** Authenticated (`Bearer <access-token>`)
- **Response (`200 OK` - `MessageResponse`):**
  ```json
  {
    "message": "Đã đăng xuất khỏi tất cả thiết bị",
    "timestamp": "2026-10-30T09:20:00Z"
  }
  ```
- **Tác động:**
  - Tăng `credentials_version = credentials_version + 1` của `user_account` (vô hiệu hóa tức thì toàn bộ access token còn hạn của tài khoản khi thực hiện request tiếp theo).
  - Thu hồi toàn bộ refresh token của tài khoản (`revoke_reason = 'LOGOUT_ALL'`).
  - Xóa Cookie `refresh_token` trên client hiện tại.

---

### 2.6. Đổi mật khẩu (`POST /api/v1/auth/change-password`)
Thay đổi mật khẩu cho tài khoản hiện đang đăng nhập.

- **Method / Path:** `POST /api/v1/auth/change-password`
- **Quyền:** Authenticated (`Bearer <access-token>`)
- **Request Body (`ChangePasswordRequest`):**
  ```json
  {
    "currentPassword": "OldPassword123",
    "newPassword": "NewPassword456"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `currentPassword` | String | Có | `@NotBlank` |
  | `newPassword` | String | Có | `@NotBlank`, độ dài 6 đến 20 ký tự |

- **Response (`200 OK` - `MessageResponse`):**
  ```json
  {
    "message": "Đổi mật khẩu thành công. Vui lòng đăng nhập lại",
    "timestamp": "2026-10-30T09:20:00Z"
  }
  ```
- **Tác động:**
  - Kiểm tra mật khẩu hiện tại khớp với BCrypt hash trong cơ sở dữ liệu.
  - Cập nhật mật khẩu mới (BCrypt).
  - Tăng `credentials_version = credentials_version + 1`.
  - Thu hồi tất cả refresh token hiện có (`revoke_reason = 'PASSWORD_CHANGED'`).
  - Xóa Cookie và yêu cầu đăng nhập lại.
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED` — Mật khẩu mới không đủ từ 6 đến 20 ký tự.
  - `401 Unauthorized`: Mật khẩu hiện tại không chính xác.
  - `409 Conflict`: `AUTH_RATE_LIMIT_EXCEEDED` — Sai mật khẩu hiện tại 10 lần liên tiếp, tạm chặn 15 phút.

---

### 2.7. Xem thông tin danh tính cá nhân (`GET /api/v1/auth/me`)
Lấy thông tin tài khoản hiện đang đăng nhập cùng thông tin hồ sơ `Person` tóm tắt nếu đã được liên kết. Tuyệt đối không trả về trường mật khẩu hoặc password hash.

- **Method / Path:** `GET /api/v1/auth/me`
- **Quyền:** Authenticated (`Bearer <access-token>`)
- **Response (`200 OK` - `UserProfileResponse`):**
  ```json
  {
    "accountId": 12,
    "username": "resident_lan",
    "status": "ACTIVE",
    "roles": ["USER"],
    "person": {
      "personId": 15,
      "fullName": "Hoàng Thị Lan",
      "identityNumber": "079192000456",
      "phoneNumber": "0908765432",
      "email": "lan.hoang@example.com"
    },
    "createdAt": "2026-10-25T08:00:00Z"
  }
  ```
  *(Nếu tài khoản `PENDING_VERIFICATION` chưa có hồ sơ người, trường `person` sẽ là `null`).*
- **Lỗi:**
  - `401 Unauthorized`: Chưa đăng nhập hoặc Access Token không hợp lệ.

---

### 2.8. Xem danh sách view/quyền giao diện của tài khoản (`GET /api/v1/auth/me/capabilities`)
Trả về danh sách các view mà tài khoản ứng với Access JWT hiện tại được phép truy cập cùng quyền đọc/ghi tương ứng, phục vụ frontend điều hướng menu/route hoặc hiển thị lỗi không đủ quyền.

- **Method / Path:** `GET /api/v1/auth/me/capabilities`
- **Quyền:** Authenticated (`Bearer <access-token>`)
- **Response (`200 OK` - `AuthCapabilitiesResponse`):**
  ```json
  {
    "accountId": 2,
    "username": "manager_an",
    "status": "ACTIVE",
    "roles": ["MANAGER"],
    "defaultView": "HOME",
    "views": ["HOME", "PROFILE", "UNITS", "HOUSEHOLDS", "PERSONS"],
    "viewCapabilities": [
      { "view": "HOME", "path": "/", "read": true, "write": false },
      { "view": "PROFILE", "path": "/profile", "read": true, "write": true },
      { "view": "UNITS", "path": "/units", "read": true, "write": true },
      { "view": "HOUSEHOLDS", "path": "/households", "read": true, "write": true },
      { "view": "PERSONS", "path": "/persons", "read": true, "write": true }
    ]
  }
  ```
- **Quy tắc ánh xạ view theo `status` và `roles`:**
  - `PENDING_VERIFICATION`: `defaultView = "PENDING_VERIFICATION"`, `views = ["PENDING_VERIFICATION"]` (`/pending`).
  - `ACTIVE`: `defaultView = "HOME"`, luôn gồm `HOME` (`/`), `PROFILE` (`/profile`), cộng thêm theo role:
    - `MANAGER`: `UNITS` (`read=true, write=true`), `HOUSEHOLDS` (`read=true, write=true`), `PERSONS` (`read=true, write=true`).
    - `ACCOUNTANT`: `UNITS` (`read=true, write=false`), `HOUSEHOLDS` (`read=true, write=false`), `PERSONS` (`read=true, write=false`).
    - `ADMIN`: `PERSONS` (`read=true, write=true`), `VERIFICATIONS` (`read=true, write=true`), `ACCOUNTS` (`read=true, write=true`).
    - `USER`: chỉ có `HOME`, `PROFILE`.
- **Lỗi:**
  - `401 Unauthorized` (`UNAUTHORIZED`): Chưa đăng nhập, Access Token không hợp lệ hoặc tài khoản đã bị vô hiệu hóa.

---

## 3. BM-005 — Quản lý Yêu cầu Xác minh Cư dân (`/api/v1/verification-requests`)

### 3.1. Cư dân nộp đơn xác minh (`POST /api/v1/verification-requests`)
Tài khoản ở trạng thái `PENDING_VERIFICATION` có thể gửi yêu cầu xác minh danh tính kèm họ tên và mã căn hộ tự khai.

- **Method / Path:** `POST /api/v1/verification-requests`
- **Quyền:** Authenticated (tài khoản phải có `status = PENDING_VERIFICATION`)
- **Request Body (`VerificationSubmitRequest`):**
  ```json
  {
    "claimedFullName": "Nguyễn Văn An",
    "claimedUnitCode": "A-1205"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `claimedFullName` | String | Có | `@NotBlank`, tối đa 200 ký tự |
  | `claimedUnitCode` | String | Không | Tối đa 40 ký tự |

- **Response (`201 Created` - `VerificationRequestResponse`):**
  ```json
  {
    "requestId": 8,
    "accountId": 25,
    "username": "resident_an",
    "claimedFullName": "Nguyễn Văn An",
    "claimedUnitCode": "A-1205",
    "status": "PENDING",
    "matchedPerson": null,
    "evidenceRef": null,
    "reviewReason": null,
    "submittedAt": "2026-10-30T10:00:00Z",
    "reviewedAt": null,
    "reviewedByAccountId": null
  }
  ```
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED` — Họ tên tự khai rỗng.
  - `409 Conflict`: `ACCOUNT_NOT_ELIGIBLE` — Tài khoản không ở trạng thái `PENDING_VERIFICATION`.
  - `409 Conflict`: `PENDING_REQUEST_EXISTS` — Tài khoản hiện đã có một yêu cầu xác minh đang ở trạng thái `PENDING` chờ duyệt.

---

### 3.2. Cư dân xem lịch sử yêu cầu của bản thân (`GET /api/v1/verification-requests/my`)
- **Method / Path:** `GET /api/v1/verification-requests/my`
- **Quyền:** Authenticated
- **Response (`200 OK` - `List<VerificationRequestResponse>`):** Danh sách các yêu cầu xác minh đã gửi của tài khoản, sắp xếp theo thời điểm gửi (`submittedAt`) giảm dần.

---

### 3.3. ADMIN xem danh sách đơn chờ duyệt (`GET /api/v1/verification-requests/pending`)
- **Method / Path:** `GET /api/v1/verification-requests/pending?page=0&size=20`
- **Quyền:** Account `ACTIVE` có `ROLE_ADMIN`
- **Query Parameters:**
  - `page`: Số thứ tự trang, bắt đầu từ `0` (mặc định `0`).
  - `size`: Kích thước trang, giới hạn tối đa `100` (mặc định `20`).
- **Response (`200 OK` - `PageResponse<VerificationRequestResponse>`):**
  ```json
  {
    "items": [
      {
        "requestId": 8,
        "accountId": 25,
        "username": "resident_an",
        "claimedFullName": "Nguyễn Văn An",
        "claimedUnitCode": "A-1205",
        "status": "PENDING",
        "matchedPerson": null,
        "evidenceRef": null,
        "reviewReason": null,
        "submittedAt": "2026-10-30T10:00:00Z",
        "reviewedAt": null,
        "reviewedByAccountId": null
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1
  }
  ```
  *(Các bản ghi được sắp xếp theo thời gian gửi `submittedAt` tăng dần theo thứ tự FIFO).*

---

### 3.4. ADMIN duyệt yêu cầu xác minh (`POST /api/v1/verification-requests/{id}/approve`)
Quản trị viên đối chiếu thông tin tự khai với hồ sơ cư dân thực tế (`Person`), nhập bằng chứng và duyệt đơn.

- **Method / Path:** `POST /api/v1/verification-requests/{id}/approve`
- **Quyền:** Account `ACTIVE` có `ROLE_ADMIN`
- **Request Body (`VerificationReviewRequest`):**
  ```json
  {
    "matchedPersonId": 15,
    "evidenceRef": "CCCD-001234567890 / HĐMB-2026-1002",
    "reviewReason": "Đã đối chiếu thông tin nhân khẩu và hợp đồng mua bán căn hộ hợp lệ"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `matchedPersonId` | Long | Có | ID của hồ sơ `Person` hiện có trong hệ thống |
  | `evidenceRef` | String | Có | Tham chiếu tài liệu chứng minh, tối đa 255 ký tự |
  | `reviewReason` | String | Có | Lý do duyệt, tối đa 255 ký tự |

- **Response (`200 OK` - `VerificationRequestResponse`):**
  ```json
  {
    "requestId": 8,
    "accountId": 25,
    "username": "resident_an",
    "claimedFullName": "Nguyễn Văn An",
    "claimedUnitCode": "A-1205",
    "status": "APPROVED",
    "matchedPerson": {
      "personId": 15,
      "fullName": "Nguyễn Văn An",
      "identityNumber": "001234567890",
      "phoneNumber": "0912345678",
      "email": "an.nguyen@example.com"
    },
    "evidenceRef": "CCCD-001234567890 / HĐMB-2026-1002",
    "reviewReason": "Đã đối chiếu thông tin nhân khẩu và hợp đồng mua bán căn hộ hợp lệ",
    "submittedAt": "2026-10-30T10:00:00Z",
    "reviewedAt": "2026-10-30T10:30:00Z",
    "reviewedByAccountId": 1
  }
  ```
- **Tác động nghiệp vụ:**
  - Trạng thái yêu cầu chuyển thành `APPROVED`.
  - Tài khoản được liên kết 1-1 với `Person` (`person_id = matchedPersonId`).
  - Trạng thái tài khoản chuyển từ `PENDING_VERIFICATION` sang `ACTIVE`.
  - Tài khoản được cấp vai trò `USER` (`ROLE_USER`).
  - Tăng `credentials_version` của tài khoản và thu hồi toàn bộ refresh token cũ (`revoke_reason = 'ACCOUNT_APPROVED'`) nhằm bắt buộc cư dân đăng nhập lại để nhận JWT mới có đủ quyền `USER`.
  - Ghi vết hành động vào `audit_log`.
- **Lỗi:**
  - `400 Bad Request`: `MISSING_MATCHED_PERSON`, `MISSING_EVIDENCE`, `MISSING_REASON`.
  - `404 Not Found`: Không tìm thấy đơn xác minh hoặc `matchedPersonId` không tồn tại.
  - `422 Unprocessable Entity`: `INVALID_STATUS` — Đơn không ở trạng thái `PENDING`.
  - `409 Conflict`: `ACCOUNT_NOT_ELIGIBLE` — Tài khoản không ở trạng thái `PENDING_VERIFICATION` hoặc đã được liên kết với một `Person`.
  - `409 Conflict`: `PERSON_ALREADY_LINKED` — Hồ sơ `Person` này đã được liên kết với một tài khoản khác trong hệ thống (vi phạm bất biến một người chỉ có một tài khoản theo L-06, L-15).

---

### 3.5. ADMIN từ chối yêu cầu xác minh (`POST /api/v1/verification-requests/{id}/reject`)
- **Method / Path:** `POST /api/v1/verification-requests/{id}/reject`
- **Quyền:** Account `ACTIVE` có `ROLE_ADMIN`
- **Request Body (`VerificationReviewRequest`):**
  ```json
  {
    "reviewReason": "Số CCCD và mã căn hộ không trùng khớp với hồ sơ lưu trữ",
    "evidenceRef": "Biên bản kiểm tra thực địa số 12"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `reviewReason` | String | Có | Lý do từ chối, tối đa 255 ký tự |
  | `evidenceRef` | String | Không | Tham chiếu tài liệu, tối đa 255 ký tự |

- **Response (`200 OK` - `VerificationRequestResponse`):** Trạng thái đơn đổi thành `REJECTED`.
- **Tác động:** Tài khoản vẫn giữ trạng thái `PENDING_VERIFICATION`, có thể chỉnh sửa thông tin và nộp đơn mới.
- **Lỗi:**
  - `400 Bad Request`: `MISSING_REASON` — Thiếu lý do từ chối.
  - `404 Not Found`: Không tìm thấy đơn xác minh.
  - `422 Unprocessable Entity`: `INVALID_STATUS` — Đơn không ở trạng thái `PENDING`.

---

## 4. BM-005 — Quản lý Hồ sơ Cư dân Chuẩn (`/api/v1/persons`)

Hồ sơ `Person` là nguồn sự thật duy nhất về thông tin con người trong toàn bộ hệ thống BlueMoon (dùng chung cho cư dân, chủ hộ, chủ sở hữu, người chịu phí).

### 4.1. Tạo mới hồ sơ Person (`POST /api/v1/persons`)
- **Method / Path:** `POST /api/v1/persons`
- **Quyền:** Account `ACTIVE` có `ROLE_MANAGER` hoặc `ROLE_ADMIN`
- **Request Body (`CreatePersonRequest`):**
  ```json
  {
    "fullName": "Trần Thị Bích",
    "dateOfBirth": "1992-06-15",
    "gender": "FEMALE",
    "identityNumber": "079192000456",
    "phoneNumber": "0908765432",
    "email": "bich.tran@example.com"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `fullName` | String | Có | `@NotBlank`, tối đa 200 ký tự |
  | `dateOfBirth` | LocalDate | Không | Định dạng `YYYY-MM-DD`, không ở tương lai theo `Asia/Ho_Chi_Minh` |
  | `gender` | Enum | Không | Giá trị: `MALE`, `FEMALE`, `OTHER`, `UNSPECIFIED` |
  | `identityNumber` | String | Không | Tối đa 32 ký tự, duy nhất trong hệ thống nếu có |
  | `phoneNumber` | String | Không | Tối đa 32 ký tự |
  | `email` | String | Không | `@Email`, tối đa 254 ký tự |

- **Response (`201 Created` - `PersonResponse`, kèm header `Location: /api/v1/persons/{id}`):**
  ```json
  {
    "id": 16,
    "fullName": "Trần Thị Bích",
    "dateOfBirth": "1992-06-15",
    "gender": "FEMALE",
    "identityNumber": "079192000456",
    "phoneNumber": "0908765432",
    "email": "bich.tran@example.com",
    "version": 0,
    "createdAt": "2026-10-30T11:00:00Z"
  }
  ```
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED` — Họ tên rỗng hoặc email sai định dạng.
  - `422 Unprocessable Entity`: `INVALID_DATE_OF_BIRTH` — Ngày sinh ở tương lai so với ngày hiện tại tại `Asia/Ho_Chi_Minh`.
  - `409 Conflict`: `IDENTITY_NUMBER_EXISTS` — Số định danh (CCCD/CMND) đã tồn tại trên hồ sơ người khác.

---

### 4.2. Cập nhật hồ sơ Person (`PUT /api/v1/persons/{id}`)
Cập nhật thông tin hồ sơ `Person`. Sử dụng cơ chế khóa lạc quan (**Optimistic Locking**) thông qua trường `version` để ngăn ngừa xung đột ghi đè đồng thời.

- **Method / Path:** `PUT /api/v1/persons/{id}`
- **Quyền:** Account `ACTIVE` có `ROLE_MANAGER` hoặc `ROLE_ADMIN`
- **Request Body (`UpdatePersonRequest`):**
  ```json
  {
    "fullName": "Trần Thị Bích Ngọc",
    "dateOfBirth": "1992-06-15",
    "gender": "FEMALE",
    "identityNumber": "079192000456",
    "phoneNumber": "0908765999",
    "email": "bichngoc.tran@example.com",
    "version": 0
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `fullName` | String | Có | `@NotBlank`, tối đa 200 ký tự |
  | `dateOfBirth` | LocalDate | Không | Định dạng `YYYY-MM-DD`, không ở tương lai theo `Asia/Ho_Chi_Minh` |
  | `gender` | Enum | Không | `MALE`, `FEMALE`, `OTHER`, `UNSPECIFIED` |
  | `identityNumber` | String | Không | Tối đa 32 ký tự, duy nhất trong hệ thống nếu có |
  | `phoneNumber` | String | Không | Tối đa 32 ký tự |
  | `email` | String | Không | `@Email`, tối đa 254 ký tự |
  | `version` | Long | Có | `@NotNull`, phiên bản hiện tại của bản ghi |

- **Response (`200 OK` - `PersonResponse`):** Bản ghi sau khi cập nhật với `version` tăng thêm 1.
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED` — Thiếu trường bắt buộc hoặc số điện thoại quá 32 ký tự.
  - `404 Not Found`: `NOT_FOUND` — Không tìm thấy hồ sơ người với ID tương ứng.
  - `409 Conflict`: `PERSON_VERSION_CONFLICT` — Xung đột phiên bản dữ liệu khi cập nhật đồng thời (`version` trong request không khớp với giá trị hiện tại trong cơ sở dữ liệu).
  - `409 Conflict`: `IDENTITY_NUMBER_EXISTS` — Số giấy tờ định danh mới bị trùng với người khác.

---

### 4.3. Xem chi tiết hồ sơ Person (`GET /api/v1/persons/{id}`)
- **Method / Path:** `GET /api/v1/persons/{id}`
- **Quyền:** Account `ACTIVE` có `ROLE_MANAGER`, `ROLE_ADMIN` hoặc `ROLE_ACCOUNTANT`
- **Response (`200 OK` - `PersonResponse`):** Chi tiết hồ sơ `Person`.
- **Lỗi:** `404 Not Found` nếu không tìm thấy ID.

---

### 4.4. Tra cứu danh sách Person có phân trang (`GET /api/v1/persons`)
Hỗ trợ tìm kiếm hồ sơ người theo họ tên (chứa chuỗi, không phân biệt hoa thường) và/hoặc số định danh (chứa chuỗi).

- **Method / Path:** `GET /api/v1/persons?fullName=Tran&identityNumber=079&page=0&size=20`
- **Quyền:** Account `ACTIVE` có `ROLE_MANAGER`, `ROLE_ADMIN` hoặc `ROLE_ACCOUNTANT`
- **Query Parameters:**
  - `fullName`: Chuỗi tìm kiếm theo họ tên (tùy chọn).
  - `identityNumber`: Chuỗi tìm kiếm theo CCCD/CMND (tùy chọn).
  - `page`: Số thứ tự trang, bắt đầu từ `0` (mặc định `0`).
  - `size`: Kích thước trang, giới hạn `1..100` (mặc định `20`).
- **Response (`200 OK` - `PageResponse<PersonResponse>`):**
  ```json
  {
    "items": [
      {
        "id": 16,
        "fullName": "Trần Thị Bích Ngọc",
        "dateOfBirth": "1992-06-15",
        "gender": "FEMALE",
        "identityNumber": "079192000456",
        "phoneNumber": "0908765999",
        "email": "bichngoc.tran@example.com",
        "version": 1,
        "createdAt": "2026-10-30T11:00:00Z"
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1
  }
  ```

---

## 5. BM-005 — Quản trị Tài khoản & Vai trò (`/api/v1/admin/accounts`)

Chỉ dành riêng cho quản trị viên (`ROLE_ADMIN` với tài khoản `ACTIVE`).

### 5.0. Liệt kê & tìm kiếm tài khoản (`GET /api/v1/admin/accounts`) và Xem chi tiết (`GET /api/v1/admin/accounts/{id}`)
- **Method / Path:** `GET /api/v1/admin/accounts?username=staff&status=ACTIVE&role=MANAGER&page=0&size=20`
- **Quyền:** Account `ACTIVE` có `ROLE_ADMIN`
- **Query Parameters:**
  - `username`: Chuỗi tìm kiếm theo tên đăng nhập (chứa chuỗi, không phân biệt hoa thường, tùy chọn).
  - `status`: Lọc theo trạng thái tài khoản (`PENDING_VERIFICATION`, `ACTIVE`, `DISABLED`, tùy chọn).
  - `role`: Lọc theo vai trò (`ADMIN`, `MANAGER`, `ACCOUNTANT`, `USER`, tùy chọn).
  - `page`: Số thứ tự trang, bắt đầu từ `0` (mặc định `0`).
  - `size`: Kích thước trang, giới hạn `1..100` (mặc định `20`).
- **Response (`200 OK` - `PageResponse<UserProfileResponse>`):** Danh sách tài khoản kèm vai trò và thông tin `Person` tóm tắt nếu đã liên kết.
- **Xem chi tiết (`GET /api/v1/admin/accounts/{id}`):**
  - **Response (`200 OK` - `UserProfileResponse`):** Chi tiết tài khoản theo ID.
  - **Lỗi:** `404 Not Found` (`NOT_FOUND`) nếu không tìm thấy tài khoản.

### 5.1. Gán vai trò cho tài khoản (`POST /api/v1/admin/accounts/{id}/roles`)
- **Method / Path:** `POST /api/v1/admin/accounts/{id}/roles`
- **Quyền:** Account `ACTIVE` có `ROLE_ADMIN`
- **Request Body (`AssignRoleRequest`):**
  ```json
  {
    "roleCode": "MANAGER"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `roleCode` | Enum | Có | `@NotNull`, giá trị: `ADMIN`, `MANAGER`, `ACCOUNTANT`, `USER` |

- **Response (`200 OK` - `UserProfileResponse`):** Thông tin tài khoản với danh sách `roles` cập nhật.
- **Ràng buộc nghiệp vụ:**
  - Quản trị viên không được phép tự gán/sửa vai trò cho chính tài khoản đang đăng nhập của mình (`SELF_MODIFICATION_BLOCKED` - `422`).
  - Tài khoản được gán phải đang ở trạng thái `ACTIVE` (`ACCOUNT_NOT_ACTIVE` - `409`).
  - Không gán trùng vai trò tài khoản đã sở hữu (`ROLE_ALREADY_ASSIGNED` - `409`).
  - Tăng `credentials_version` của tài khoản và thu hồi toàn bộ refresh token cũ (`revoke_reason = 'ROLE_ASSIGNED'`) để bắt buộc đăng nhập lại với quyền mới.

---

### 5.2. Thu hồi vai trò (`DELETE /api/v1/admin/accounts/{id}/roles/{roleCode}`)
- **Method / Path:** `DELETE /api/v1/admin/accounts/{id}/roles/{roleCode}`
- **Quyền:** Account `ACTIVE` có `ROLE_ADMIN`
- **Response (`200 OK` - `UserProfileResponse`):** Thông tin tài khoản sau khi gỡ vai trò.
- **Ràng buộc nghiệp vụ:**
  - Không được tự thu hồi vai trò của chính mình (`SELF_MODIFICATION_BLOCKED` - `422`).
  - Tài khoản phải đang sở hữu vai trò cần thu hồi (`ROLE_NOT_FOUND` - `422`).
  - Tăng `credentials_version` và thu hồi refresh token của tài khoản (`revoke_reason = 'ROLE_REMOVED'`).

---

### 5.3. Vô hiệu hóa tài khoản (`POST /api/v1/admin/accounts/{id}/disable`)
Chuyển trạng thái tài khoản thành `DISABLED`. Tài khoản bị vô hiệu hóa sẽ lập tức bị chặn mọi request tiếp theo và không thể đăng nhập.

- **Method / Path:** `POST /api/v1/admin/accounts/{id}/disable`
- **Quyền:** Account `ACTIVE` có `ROLE_ADMIN`
- **Request Body (`DisableAccountRequest` — khuyến nghị, tùy chọn):**
  ```json
  {
    "reason": "Vi phạm quy định chung cư"
  }
  ```
- **Query Parameter (tương thích ngược, tùy chọn):** `reason` (dùng khi không truyền body; ưu tiên `body.reason`).
- **Response (`200 OK` - `UserProfileResponse`):** `status = DISABLED`.
- **Ràng buộc:** Không được tự vô hiệu hóa tài khoản của chính mình (`SELF_MODIFICATION_BLOCKED` - `422`). Tăng `credentials_version` và thu hồi toàn bộ refresh token (`revoke_reason = 'ACCOUNT_DISABLED'`).

---

### 5.4. Kích hoạt lại tài khoản (`POST /api/v1/admin/accounts/{id}/enable`)
Khôi phục tài khoản bị vô hiệu hóa hoặc bị khóa do nhập sai mật khẩu.

- **Method / Path:** `POST /api/v1/admin/accounts/{id}/enable`
- **Quyền:** Account `ACTIVE` có `ROLE_ADMIN`
- **Response (`200 OK` - `UserProfileResponse`):**
  - Nếu tài khoản đã được liên kết với `Person`: Trạng thái chuyển thành `ACTIVE`.
  - Nếu tài khoản chưa liên kết `Person`: Trạng thái chuyển về `PENDING_VERIFICATION`.
  - Reset `failed_login_count = 0` và `locked_until = null`, đồng thời xóa mọi khóa đăng nhập theo IP của tài khoản.
  - Tăng `credentials_version` để đảm bảo an toàn.

---

## 6. Contract Giao tiếp Liên Module (`identity.api`)

Tuân thủ kiến trúc phân tầng tại [architecture.md mục 3.1](../architecture.md#31-ranh-giới-module-tầng-package-api-và-shared):
- Các module khác (`property`, `residency`, `billing`, `notification`) **tuyệt đối không được import** `PersonRepository`, `UserAccountRepository`, entity hoặc service nội bộ của module `identity`.
- Mọi thao tác đọc thông tin người dùng và tài khoản liên module thực hiện thông qua các contract công khai trong `com.project.bluemoon.identity.api`:

### 6.1. `PersonDirectory`
```java
package com.project.bluemoon.identity.api;

public record PersonSummary(Long id, String fullName) {}
```

```java
package com.project.bluemoon.identity.api;

import java.util.Collection;
import java.util.Map;

public interface PersonDirectory {
    void requireExists(Long personId);
    boolean existsById(Long personId);

    /**
     * Đọc thông tin tóm tắt của một hồ sơ cư dân theo personId.
     * Ném ResourceNotFoundException ("Hồ sơ cư dân", "id", personId) nếu không tồn tại.
     */
    PersonSummary getSummary(long personId);

    /**
     * Tra cứu hàng loạt thông tin tóm tắt hồ sơ cư dân theo danh sách personIds.
     * Trả về map theo ID tìm thấy (bỏ qua ID null, không dương hoặc không tồn tại).
     */
    Map<Long, PersonSummary> findSummariesByIds(Collection<Long> personIds);
}
```

### 6.2. `AccountDirectory`
Phục vụ tra cứu chỉ đọc các `accountId` đang `ACTIVE` (không khóa dòng DB, trả về tập/bản đồ bất biến):
```java
package com.project.bluemoon.identity.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface AccountDirectory {
    List<Long> findAllActiveAccountIds();
    List<Long> findActiveAccountIdsByRoleCodes(Collection<String> roleCodes);
    Set<Long> filterActiveAccountIds(Collection<Long> accountIds);
    Map<Long, Long> findActiveAccountIdsByPersonIds(Collection<Long> personIds);
}
```
- `findActiveAccountIdsByRoleCodes`: chấp nhận dạng `"USER"` hoặc `"ROLE_USER"` (không phân biệt hoa thường); ném `IllegalArgumentException` nếu gặp role không hợp lệ.
- `findActiveAccountIdsByPersonIds`: ánh xạ `personId -> accountId` chỉ cho tài khoản đang `ACTIVE`.

### 6.3. Domain Events (`VerificationSubmittedEvent`, `VerificationApprovedEvent`)
- `VerificationSubmittedEvent(long requestId, long accountId, String claimedFullName)`
- `VerificationApprovedEvent(long requestId, long accountId)`

Được phát qua `ApplicationEventPublisher` trong `RegistrationService` và `VerificationService` để các module tầng trên (như `notification`) lắng nghe sau commit (`AFTER_COMMIT`).

---

## 7. Cấu trúc Lỗi Chuẩn (ProblemDetail) & Bảng Tra cứu Mã Lỗi

### 7.1. Định dạng JSON lỗi chuẩn (RFC 7807 / RFC 9457)
Mọi response lỗi đều trả về Header `Content-Type: application/problem+json`:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "Số giấy tờ định danh đã tồn tại",
  "code": "DUPLICATE_RESOURCE",
  "errorCode": "IDENTITY_NUMBER_EXISTS",
  "timestamp": "2026-10-30T09:25:00.123456Z"
}
```

Khi gặp lỗi dữ liệu đầu vào (`400 Bad Request` do `@Valid`), response bổ sung trường `errors`:
```json
{
  "title": "Validation Failed",
  "status": 400,
  "detail": "Dữ liệu yêu cầu không hợp lệ",
  "code": "VALIDATION_FAILED",
  "errorCode": "VALIDATION_FAILED",
  "timestamp": "2026-10-30T09:25:00.123456Z",
  "errors": {
    "username": "Tên đăng nhập phải từ 3 đến 64 ký tự",
    "password": "Mật khẩu không được để trống"
  }
}
```

### 7.2. Bảng tra cứu toàn bộ Mã lỗi của Module Identity

| Mã lỗi (`errorCode` / `code`) | HTTP Status | Điều kiện kích hoạt |
|---|---|---|
| `VALIDATION_FAILED` | `400 Bad Request` | Vi phạm ràng buộc `@Valid` trên DTO |
| `INVALID_REQUEST_BODY` | `400 Bad Request` | Body JSON hỏng hoặc không đúng định dạng |
| `TYPE_MISMATCH` | `400 Bad Request` | Tham số query/path sai kiểu dữ liệu |
| `NOT_FOUND` | `404 Not Found` | Không tìm thấy tài nguyên (UserAccount, Person, VerificationRequest, AppRole) |
| `UNAUTHORIZED` | `401 Unauthorized` | Thiếu token, token hết hạn, hoặc token không hợp lệ |
| `FORBIDDEN` | `403 Forbidden` | Không đủ quyền hạn role hoặc tài khoản không ở trạng thái ACTIVE |
| `USERNAME_EXISTS` | `409 Conflict` | Tên đăng nhập đã tồn tại khi đăng ký |
| `IDENTITY_NUMBER_EXISTS` | `409 Conflict` | Số CCCD/CMND đã tồn tại trên hồ sơ Person khác |
| `PENDING_REQUEST_EXISTS` | `409 Conflict` | Tài khoản đã có đơn xác minh đang chờ duyệt |
| `ACCOUNT_NOT_ELIGIBLE` | `409 Conflict` | Tài khoản không đủ điều kiện gửi đơn (không ở trạng thái `PENDING_VERIFICATION`) |
| `PERSON_ALREADY_LINKED` | `409 Conflict` | Hồ sơ `Person` đã liên kết với tài khoản khác khi duyệt đơn |
| `PERSON_VERSION_CONFLICT` | `409 Conflict` | Xung đột kiểm soát đồng thời (Optimistic lock conflict) khi cập nhật `Person` |
| `ACCOUNT_NOT_ACTIVE` | `409 Conflict` | Gán vai trò cho tài khoản chưa `ACTIVE` |
| `ROLE_ALREADY_ASSIGNED` | `409 Conflict` | Tài khoản đã có sẵn vai trò cần gán |
| `SELF_MODIFICATION_BLOCKED` | `422 Unprocessable Entity` | Quản trị viên tự gán vai trò, tự thu hồi vai trò hoặc tự vô hiệu hóa tài khoản của chính mình |
| `ROLE_NOT_FOUND` | `422 Unprocessable Entity` | Thu hồi vai trò mà tài khoản chưa từng sở hữu |
| `INVALID_STATUS` | `422 Unprocessable Entity` | Duyệt hoặc từ chối đơn xác minh không ở trạng thái `PENDING` |
| `MISSING_MATCHED_PERSON` | `422 Unprocessable Entity` | Thiếu `matchedPersonId` khi duyệt đơn xác minh |
| `MISSING_EVIDENCE` | `422 Unprocessable Entity` | Thiếu `evidenceRef` khi duyệt đơn xác minh |
| `MISSING_REASON` | `422 Unprocessable Entity` | Thiếu `reviewReason` khi duyệt hoặc từ chối đơn xác minh |
| `INVALID_PAGE` | `422 Unprocessable Entity` | Tham số phân trang `page < 0` hoặc `size` ngoài khoảng `1..100` |
