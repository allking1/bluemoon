# Notification API — BM-022 (In-App Notification Center)

**Trạng thái:** Confirmed / Implemented & Verified (2026-12-05).

**Phạm vi chức năng:**
- **Migration:** `V11__create_notification.sql` (`notification_message`, `notification_message_target`, `notification_recipient`).
- **BM-022a (Inbox):** Hộp thư cá nhân `/api/v1/notifications/my/**` cho mọi tài khoản ở trạng thái `ACTIVE` (xem danh sách có phân trang, đếm chưa đọc, đánh dấu đã đọc từng thông báo hoặc tất cả). Tài khoản `PENDING_VERIFICATION` và `DISABLED` không dùng được Inbox (trạng thái đơn xác minh tiếp tục xem qua `/api/v1/verification-requests/my`).
- **BM-022b (Manage & Publish):** Tạo, xem, cập nhật (`DRAFT`), phát hành và xóa (`DRAFT`) thông báo thủ công tại `/api/v1/notifications/**` dành cho tài khoản `ACTIVE` có role `ADMIN`, `MANAGER` hoặc `ACCOUNTANT`. Hỗ trợ lọc người nhận theo `ALL_ACTIVE_ACCOUNTS`, `BY_ROLE`, `BY_FLOOR`, `BY_UNIT`, `BY_HOUSEHOLD`, `SPECIFIC_ACCOUNTS`.
- **BM-022c (System Events):** Lắng nghe sự kiện sau commit (`AFTER_COMMIT`) với `dedup_key` chống gửi trùng (tích hợp sự kiện duyệt xác minh từ `identity` và cung cấp `notification.api.NotificationPublisher`). Listener chạy bất đồng bộ trên `afterCommitExecutor`, nên thông báo tự động có thể đến sau khi request gốc đã trả về; xem [architecture.md mục 4](../architecture.md#4-persistence-và-database-migration).

**Base URL:** `/api/v1`

**Quy ước chung:**
- JSON `camelCase`.
- Thời điểm thao tác (`createdAt`, `publishedAt`, `deliveredAt`, `readAt`): UTC ISO-8601 (`Instant`).
- Ngày hiệu lực dùng để xác định sở hữu/cư trú hiện tại khi lọc theo tầng/căn/hộ: `LocalDate` theo múi giờ `Asia/Ho_Chi_Minh`.
- Danh sách phân trang trả về `PageResponse<T>` (`page >= 0`, `1 <= size <= 100`, mặc định `page = 0`, `size = 20`).

---

## 1. Phân quyền theo Endpoint

| Endpoint | Method | Quyền yêu cầu | Mô tả |
|---|---|---|---|
| `/api/v1/notifications/my` | `GET` | Account `ACTIVE` (mọi role) | Danh sách thông báo của tài khoản hiện tại |
| `/api/v1/notifications/my/unread-count` | `GET` | Account `ACTIVE` (mọi role) | Số thông báo chưa đọc của tài khoản hiện tại |
| `/api/v1/notifications/my/{recipientId}/read` | `POST` | Account `ACTIVE` + sở hữu `recipientId` | Đánh dấu 1 thông báo đã đọc (idempotent) |
| `/api/v1/notifications/my/read-all` | `POST` | Account `ACTIVE` (mọi role) | Đánh dấu tất cả thông báo chưa đọc là đã đọc |
| `/api/v1/notifications` | `POST` | Account `ACTIVE` + (`ADMIN`, `MANAGER` hoặc `ACCOUNTANT`) | Tạo thông báo `DRAFT` hoặc phát hành ngay |
| `/api/v1/notifications` | `GET` | Account `ACTIVE` + (`ADMIN`, `MANAGER` hoặc `ACCOUNTANT`) | Danh sách thông báo quản lý (kèm thống kê gửi/đọc) |
| `/api/v1/notifications/{messageId}` | `GET` | Account `ACTIVE` + (`ADMIN`, `MANAGER` hoặc `ACCOUNTANT`) | Xem chi tiết thông báo |
| `/api/v1/notifications/{messageId}` | `PUT` | Account `ACTIVE` + (`ADMIN`, `MANAGER` hoặc `ACCOUNTANT`) | Cập nhật thông báo khi còn `DRAFT` (kiểm tra `version`) |
| `/api/v1/notifications/{messageId}/publish` | `POST` | Account `ACTIVE` + (`ADMIN`, `MANAGER` hoặc `ACCOUNTANT`) | Phát hành thông báo `DRAFT` -> `PUBLISHED` |
| `/api/v1/notifications/{messageId}` | `DELETE` | Account `ACTIVE` + (`ADMIN`, `MANAGER` hoặc `ACCOUNTANT`) | Xóa cứng thông báo khi còn `DRAFT` |

Chưa đăng nhập hoặc tài khoản `DISABLED` có JWT bị từ chối `401` tại filter bảo mật; tài khoản `PENDING_VERIFICATION` hoặc thiếu role trả `403`.

---

## 2. Cấu trúc lỗi `ProblemDetail` (`NotificationErrors`)

| HTTP Status | `errorCode` (`ProblemDetail`) | Ý nghĩa |
|---|---|---|
| `400` | `VALIDATION_FAILED` | Lỗi Bean Validation trên request DTO |
| `400` / `422`* | `INVALID_PAGE` | `page < 0` hoặc `size` ngoài khoảng `1..100` |
| `400` / `422`* | `INVALID_TARGET_SPEC` | Bộ lọc đối tượng không khớp `targetType` hoặc giá trị không hợp lệ |
| `404` | `NOT_FOUND` | Không tìm thấy thông báo (hoặc `recipientId` thuộc tài khoản khác) |
| `409` | `NOTIFICATION_ALREADY_PUBLISHED` | Thao tác sửa/xóa/phát hành lại thông báo đã `PUBLISHED` |
| `409` | `NOTIFICATION_VERSION_CONFLICT` | Xung đột `version` khi cập nhật `DRAFT` |
| `409` | `NOTIFICATION_EMPTY_RECIPIENTS` | Phát hành thông báo thủ công nhưng không có tài khoản `ACTIVE` nào phù hợp |

*(\*) `GlobalExceptionHandler` hiện ánh xạ `BusinessException` về `422` kèm `code` và `errorCode`.*

---

## 3. Chi tiết Endpoints

### 3.1 Hộp thư cá nhân (`/api/v1/notifications/my`)

#### `GET /api/v1/notifications/my`
Query params:
- `unreadOnly` (Boolean, optional): `true` chỉ lấy chưa đọc, `false` chỉ lấy đã đọc, bỏ trống lấy tất cả.
- `category` (Enum, optional): `GENERAL | MAINTENANCE | VERIFICATION | BILLING | PAYMENT | CONTRIBUTION`.
- `page` (int, default `0`), `size` (int, default `20`).

Response `200 OK` (`PageResponse<MyNotificationResponse>`):
```json
{
  "items": [
    {
      "recipientId": 101,
      "messageId": 15,
      "sourceType": "MANUAL",
      "category": "MAINTENANCE",
      "priority": "IMPORTANT",
      "title": "Bảo trì thang máy sảnh A",
      "content": "Ban quản lý thông báo bảo trì thang máy từ 09:00 đến 11:00 ngày 06/12/2026.",
      "referenceType": null,
      "referenceId": null,
      "read": false,
      "readAt": null,
      "deliveredAt": "2026-12-05T02:00:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

#### `GET /api/v1/notifications/my/unread-count`
Response `200 OK`:
```json
{
  "unreadCount": 3
}
```

#### `POST /api/v1/notifications/my/{recipientId}/read`
Đánh dấu 1 thông báo đã đọc. Idempotent: gọi lại khi đã đọc giữ nguyên `readAt` ban đầu và trả `200 OK`. Nếu `recipientId` không tồn tại hoặc thuộc tài khoản khác, trả `404`.

#### `POST /api/v1/notifications/my/read-all`
Response `200 OK`:
```json
{
  "markedCount": 3
}
```

---

### 3.2 Quản lý & Phát hành (`/api/v1/notifications`)

#### `POST /api/v1/notifications`
Request (`CreateNotificationRequest`):
```json
{
  "title": "Thông báo cắt nước bảo trì tầng 5",
  "content": "Tạm ngưng cấp nước tầng 5 từ 14:00 đến 16:00.",
  "category": "MAINTENANCE",
  "priority": "URGENT",
  "targetType": "BY_FLOOR",
  "unitAudience": "ALL_RELATED",
  "targetValues": ["5"],
  "referenceType": null,
  "referenceId": null,
  "publishImmediately": true
}
```
- Quy tắc `targetType` & `targetValues`:
  - `ALL_ACTIVE_ACCOUNTS`: `targetValues` rỗng/null, `unitAudience` null.
  - `BY_ROLE`: `targetValues` gồm một hoặc nhiều mã trong `ADMIN`, `MANAGER`, `ACCOUNTANT`, `USER`; `unitAudience` null.
  - `BY_FLOOR`: `targetValues` gồm số tầng nguyên `[-5..200]`; `unitAudience` (`RESIDENTS_ONLY` | `OWNERS_AND_BILLING` | `ALL_RELATED`, mặc định `ALL_RELATED`).
  - `BY_UNIT`: `targetValues` gồm `unitId` nguyên dương; `unitAudience` mặc định `ALL_RELATED`.
  - `BY_HOUSEHOLD`: `targetValues` gồm `householdId` nguyên dương; `unitAudience` null.
  - `SPECIFIC_ACCOUNTS`: `targetValues` gồm `accountId` nguyên dương; `unitAudience` null.
- Trả về `201 Created` kèm header `Location: /api/v1/notifications/{messageId}` với `NotificationManageResponse`.

#### `GET /api/v1/notifications`
Query params: `status` (`DRAFT | PUBLISHED`), `category`, `sourceType` (`MANUAL | SYSTEM`), `targetType`, `page`, `size`.

#### `GET /api/v1/notifications/{messageId}`
Trả về `200 OK` (`NotificationManageResponse`).

#### `PUT /api/v1/notifications/{messageId}`
Cập nhật thông báo còn ở trạng thái `DRAFT`; bắt buộc gửi `version`. Trả `409 NOTIFICATION_ALREADY_PUBLISHED` nếu đã phát hành, `409 NOTIFICATION_VERSION_CONFLICT` nếu lệch `version`.

#### `POST /api/v1/notifications/{messageId}/publish`
Phát hành thông báo `DRAFT` -> `PUBLISHED`, giải quyết danh sách tài khoản `ACTIVE` phù hợp và tạo `notification_recipient`. Trả `409 NOTIFICATION_ALREADY_PUBLISHED` nếu đã phát hành hoặc `409 NOTIFICATION_EMPTY_RECIPIENTS` nếu không có người nhận hợp lệ.

#### `DELETE /api/v1/notifications/{messageId}`
Xóa cứng thông báo còn ở trạng thái `DRAFT` (`204 No Content`). Trả `409 NOTIFICATION_ALREADY_PUBLISHED` nếu đã phát hành.

---

## 4. Contract Giao tiếp Liên Module (`notification.api`)

- `NotificationPublisher` (`public interface`, cài đặt bởi `NotificationPublisherImpl` package-private):
  - `int publishSystemNotification(SystemNotificationCommand command)`
- DTO & enum thuộc `com.project.bluemoon.notification.api`: `SystemNotificationCommand`, `NotificationApiCategory`, `NotificationApiPriority`.
- Bỏ qua an toàn các tài khoản không `ACTIVE` và chặn gửi trùng theo `dedupKey` (`uq_notif_recipient_dedup`).

### Sự kiện thẻ gửi xe (BM-024)

Sau commit, gửi thông báo hệ thống khi có đơn mới cho MANAGER đang ACTIVE và khi có quyết định APPROVED, REJECTED hoặc REVOKED cho tài khoản đứng đơn nếu còn ACTIVE. Dùng `referenceType = PARKING_CARD` và khóa chống trùng `PARKING_CARD_REQUESTED:<id>` hoặc `PARKING_CARD_<decision>:<id>`.
