# Hợp đồng API Module Identity

Tài liệu hợp đồng REST API cho module `identity` (bao gồm xác thực, phân quyền, quản lý hồ sơ người và xét duyệt xác minh).

**Base URL:** `/api/v1`

---

## 1. Xác thực và phiên làm việc (`/api/v1/auth`)

### 1.1. Đăng nhập
- **Method / Path:** `POST /api/v1/auth/login`
- **Quyền:** Public
- **Request Body:**
```json
{
  "username": "admin",
  "password": "Password123"
}
```
- **Response (200 OK):**
```json
{
  "accessToken": "eyJhbGciOi...",
  "expiresIn": 900,
  "refreshToken": "random_base64url_secret...",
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
- **Set-Cookie Header:** `refresh_token=<token>; HttpOnly; SameSite=Lax; Path=/; Max-Age=604800`
- **Lỗi:**
  - `401 Unauthorized`: Sai tên đăng nhập/mật khẩu, tài khoản bị khóa tạm do nhập sai quá 5 lần (`Bad Credentials`, `Account Locked`).
  - `403 Forbidden`: Tài khoản bị vô hiệu hóa (`Account Disabled`).

### 1.2. Đăng ký tài khoản
- **Method / Path:** `POST /api/v1/auth/register`
- **Quyền:** Public
- **Request Body:**
```json
{
  "username": "resident_a",
  "password": "Password123",
  "claimedFullName": "Nguyễn Văn A",
  "claimedUnitCode": "A-1205"
}
```
- **Response (201 Created):**
```json
{
  "username": "resident_a",
  "status": "PENDING_VERIFICATION",
  "roles": [],
  "person": null
}
```
- **Lỗi:**
  - `400 Bad Request`: Thiếu trường bắt buộc hoặc độ dài không hợp lệ.
  - `409 Conflict`: `USERNAME_EXISTS` - Tên đăng nhập đã tồn tại.

### 1.3. Cấp mới Access Token (Refresh Rotation)
- **Method / Path:** `POST /api/v1/auth/refresh`
- **Quyền:** Public (nhận token qua Cookie `refresh_token` hoặc Request Body)
- **Request Body (tùy chọn khi không dùng Cookie):**
```json
{
  "refreshToken": "secret_base64url_token"
}
```
- **Response (200 OK):**
```json
{
  "accessToken": "eyJhbGciOi...",
  "expiresIn": 900,
  "refreshToken": "new_secret_base64url_token",
  "user": { ... }
}
```
- **Chính sách:**
  - Token cũ được đánh dấu đã dùng (`used_at`).
  - Token mới được cấp trong cùng `family_id` với hạn tuyệt đối không đổi (`expires_at` cố định 7 ngày kể từ login ban đầu).
  - Nếu gửi lại token đã từng dùng (`isUsed() == true`), hệ thống phát hiện **REUSE_DETECTED**, lập tức thu hồi toàn bộ `family_id` đó và trả về `401 Unauthorized`.

### 1.4. Đăng xuất phiên hiện tại
- **Method / Path:** `POST /api/v1/auth/logout`
- **Quyền:** Authenticated hoặc gửi kèm Refresh Token
- **Response (200 OK):**
```json
{
  "message": "Đăng xuất thành công",
  "timestamp": "2026-10-30T09:20:00Z"
}
```
- **Tác động:** Thu hồi toàn bộ dòng trong `family_id` hiện tại (`revoked_at` được gán, `revoke_reason = 'LOGOUT'`), xóa cookie.

### 1.5. Đăng xuất tất cả thiết bị
- **Method / Path:** `POST /api/v1/auth/logout-all`
- **Quyền:** Authenticated
- **Response (200 OK):**
```json
{
  "message": "Đã đăng xuất khỏi tất cả thiết bị",
  "timestamp": "2026-10-30T09:20:00Z"
}
```
- **Tác động:** Tăng `credentials_version` của tài khoản thêm 1, thu hồi toàn bộ refresh token (`revoke_reason = 'LOGOUT_ALL'`).

### 1.6. Đổi mật khẩu
- **Method / Path:** `POST /api/v1/auth/change-password`
- **Quyền:** Authenticated
- **Request Body:**
```json
{
  "currentPassword": "Password123",
  "newPassword": "NewPassword456"
}
```
- **Response (200 OK):**
```json
{
  "message": "Đổi mật khẩu thành công. Vui lòng đăng nhập lại",
  "timestamp": "2026-10-30T09:20:00Z"
}
```
- **Tác động:** Cập nhật password hash, tăng `credentials_version`, thu hồi toàn bộ refresh token cũ.

### 1.7. Xem thông tin tài khoản hiện tại
- **Method / Path:** `GET /api/v1/auth/me`
- **Quyền:** Authenticated
- **Response (200 OK):** `UserProfileResponse`

---

## 2. Quản lý yêu cầu xác minh (`/api/v1/verification-requests`)

### 2.1. Cư dân gửi đơn xác minh
- **Method / Path:** `POST /api/v1/verification-requests`
- **Quyền:** Authenticated
- **Request Body:**
```json
{
  "claimedFullName": "Nguyễn Văn A",
  "claimedUnitCode": "A-1205"
}
```
- **Response (201 Created):** `VerificationRequestResponse`
- **Lỗi:**
  - `409 Conflict`: `PENDING_REQUEST_EXISTS` - Tài khoản đã có đơn đang chờ duyệt.

### 2.2. Xem lịch sử đơn xác minh của bản thân
- **Method / Path:** `GET /api/v1/verification-requests/my`
- **Quyền:** Authenticated
- **Response (200 OK):** `List<VerificationRequestResponse>`

### 2.3. ADMIN xem hàng đợi đơn chờ duyệt
- **Method / Path:** `GET /api/v1/verification-requests/pending?page=0&size=20`
- **Quyền:** `ROLE_ADMIN`
- **Response (200 OK):** `Page<VerificationRequestResponse>`

### 2.4. ADMIN duyệt đơn
- **Method / Path:** `POST /api/v1/verification-requests/{id}/approve`
- **Quyền:** `ROLE_ADMIN`
- **Request Body:**
```json
{
  "matchedPersonId": 15,
  "evidenceRef": "CCCD-001234567890 / HĐ-2026-1002",
  "reviewReason": "Đã đối chiếu thông tin nhân khẩu và hợp đồng sở hữu hợp lệ"
}
```
- **Response (200 OK):** `VerificationRequestResponse`
- **Tác động:**
  - Đơn chuyển trạng thái `APPROVED`.
  - Tài khoản được gán `person_id = matchedPersonId`, trạng thái thành `ACTIVE`.
  - Gán vai trò `USER` cho tài khoản.
  - Tăng `credentials_version` và thu hồi refresh token pending để bắt buộc đăng nhập lại trong ngữ cảnh đã xác minh.

### 2.5. ADMIN từ chối đơn
- **Method / Path:** `POST /api/v1/verification-requests/{id}/reject`
- **Quyền:** `ROLE_ADMIN`
- **Request Body:**
```json
{
  "reviewReason": "Thông tin mã căn hộ và CCCD không trùng khớp",
  "evidenceRef": "Biên bản kiểm tra số 45"
}
```
- **Response (200 OK):** `VerificationRequestResponse`

---

## 3. Quản lý hồ sơ người chuẩn (`/api/v1/persons`)

### 3.1. Tạo hồ sơ Person
- **Method / Path:** `POST /api/v1/persons`
- **Quyền:** `ROLE_MANAGER`, `ROLE_ADMIN`
- **Request Body:**
```json
{
  "fullName": "Trần Thị B",
  "dateOfBirth": "1992-06-15",
  "gender": "FEMALE",
  "identityNumber": "079192000456",
  "phoneNumber": "0908765432",
  "email": "tranthib@example.com"
}
```
- **Response (201 Created):** `PersonResponse`
- **Lỗi:**
  - `409 Conflict`: `IDENTITY_NUMBER_EXISTS` - Số giấy tờ định danh đã có trong hệ thống.

### 3.2. Cập nhật hồ sơ Person
- **Method / Path:** `PUT /api/v1/persons/{id}`
- **Quyền:** `ROLE_MANAGER`, `ROLE_ADMIN`
- **Request Body:**
```json
{
  "fullName": "Trần Thị B Đã Đổi Tên",
  "dateOfBirth": "1992-06-15",
  "gender": "FEMALE",
  "identityNumber": "079192000456",
  "phoneNumber": "0908765432",
  "email": "tranthib.new@example.com",
  "version": 0
}
```
- **Response (200 OK):** `PersonResponse`
- **Lỗi:**
  - `500 Internal Server Error`: Concurrency conflict nếu `version` không khớp bản ghi DB hiện hành.

### 3.3. Xem chi tiết Person
- **Method / Path:** `GET /api/v1/persons/{id}`
- **Quyền:** `ROLE_MANAGER`, `ROLE_ADMIN`
- **Response (200 OK):** `PersonResponse`

### 3.4. Tra cứu Person
- **Method / Path:** `GET /api/v1/persons?fullName=Tran&identityNumber=079&page=0&size=20`
- **Quyền:** `ROLE_MANAGER`, `ROLE_ADMIN`
- **Response (200 OK):** `Page<PersonResponse>`

---

## 4. Quản trị tài khoản và vai trò (`/api/v1/admin/accounts`)

### 4.1. Gán vai trò cho tài khoản
- **Method / Path:** `POST /api/v1/admin/accounts/{id}/roles`
- **Quyền:** `ROLE_ADMIN`
- **Request Body:**
```json
{
  "roleCode": "MANAGER"
}
```
- **Response (200 OK):** `UserProfileResponse`
- **Ràng buộc:** Không được tự gán vai trò cho chính tài khoản đang đăng nhập. Tăng `credentials_version` và thu hồi phiên của tài khoản được gán để yêu cầu đăng nhập lại với quyền mới.

### 4.2. Thu hồi vai trò
- **Method / Path:** `DELETE /api/v1/admin/accounts/{id}/roles/{roleCode}`
- **Quyền:** `ROLE_ADMIN`
- **Response (200 OK):** `UserProfileResponse`

### 4.3. Vô hiệu hóa tài khoản
- **Method / Path:** `POST /api/v1/admin/accounts/{id}/disable?reason=Vi+pham`
- **Quyền:** `ROLE_ADMIN`
- **Response (200 OK):** `UserProfileResponse`

### 4.4. Kích hoạt lại tài khoản
- **Method / Path:** `POST /api/v1/admin/accounts/{id}/enable`
- **Quyền:** `ROLE_ADMIN`
- **Response (200 OK):** `UserProfileResponse`

---

## 5. Cấu trúc lỗi chuẩn (ProblemDetail)

Tất cả các lỗi trả về HTTP Header `Content-Type: application/problem+json` theo RFC 7807 / RFC 9457:

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "Số giấy tờ định danh đã tồn tại",
  "errorCode": "IDENTITY_NUMBER_EXISTS",
  "timestamp": "2026-10-30T09:25:00Z"
}
```
