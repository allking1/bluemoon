# Property API — BM-006 & BM-007 (Unit, Ownership & Billing Responsibility)

**Trạng thái:** Confirmed / Implemented & Verified (Cập nhật 2026-12-01).

**Phạm vi chức năng:**
- **BM-006 (Story):** Quản lý tài sản/căn hộ (`unit` — migration `V4__create_property_unit.sql`): tạo căn nháp (`DRAFT`), xem chi tiết, tra cứu/lọc phân trang, cập nhật với Optimistic Locking (`version`), kích hoạt (`ACTIVE`), xóa cứng khi còn `DRAFT`.
- **BM-007 (Story — tách `BM-007a..007d`):** Quản lý sở hữu căn hộ (`unit_ownership`), đại diện chịu phí / khách thuê tòa nhà (`billing_responsibility`), đóng kỳ ngoài chuyển nhượng (`POST .../close`), và chuyển nhượng quyền sở hữu theo ngày (`POST .../transfer` — giữ lịch sử, kèm `closed_by_account_id`, `closed_at` theo migrations `V5`, `V8`).
- **Hợp đồng liên module:** Cung cấp các bean trong `com.project.bluemoon.property.api`: `UnitLookup` (cài đặt bởi class package-private `UnitLookupImpl` ủy quyền vào `UnitService`) cho `residency`/`billing`, và `PropertyBillingLookup` (cài đặt bởi class package-private `PropertyBillingLookupImpl` ủy quyền vào `UnitService` & `UnitOwnershipService`, kèm DTO công khai `BillingRecipient` và enum `ResponsibilityType`) cho `billing` để truy vấn danh sách căn `ACTIVE` và người chịu phí tại ngày `01` của kỳ tháng.

**Base URL:** `/api/v1`

**Quy ước định dạng chung cho Frontend:**
- Request/Response body dùng JSON với định dạng `camelCase`.
- Thời điểm thao tác (`createdAt`, `activatedAt`, `recordedAt`, `closedAt`) trả về UTC dạng ISO-8601 (`Instant`, ví dụ: `2026-10-30T01:00:00Z`).
- Ngày hiệu lực (`validFrom`, `validTo`, `transferDate`, `effectiveOn`) dùng `LocalDate` (định dạng `YYYY-MM-DD`); "hôm nay" được tính theo múi giờ **`Asia/Ho_Chi_Minh`**.
- Khoảng hiệu lực dùng quy ước nửa mở **`[validFrom, validTo)`**: có hiệu lực từ ngày `validFrom` đến hết ngày trước `validTo`; `validTo = null` nghĩa là đang mở vô thời hạn (bản ghi hiệu lực tại ngày `d` khi `validFrom <= d` và `validTo == null || validTo > d`).
- Tuyệt đối không seed dữ liệu căn hộ thật hoặc thông tin cư dân thật vào mã nguồn/migration.

---

## 1. Mô hình Phân quyền & Bảo mật

### 1.1. Vai trò (Role) và Trạng thái tài khoản (Account Status)
- **Role được phép truy cập module `property`:**
  - `MANAGER`: Ban quản lý chung cư — toàn quyền xem và thao tác ghi (tạo/sửa/kích hoạt/xóa nháp căn hộ, ghi nhận/đóng kỳ/chuyển nhượng sở hữu, gán/đóng người chịu phí).
  - `ACCOUNTANT`: Kế toán — chỉ có quyền xem (`GET`) thông tin căn hộ, lịch sử sở hữu và lịch sử người chịu phí.
  - Các role khác (`ADMIN`, `USER`) không có quyền gọi các API của module `property` (`403 Forbidden`).
- **Điều kiện trạng thái tài khoản:** Mọi request đều yêu cầu gửi header `Authorization: Bearer <access-token>` của tài khoản ở trạng thái **`ACTIVE`**. Tài khoản `PENDING_VERIFICATION` hoặc `DISABLED` sẽ bị chặn (`403 Forbidden`).

### 1.2. Ma trận phân quyền theo Endpoint

| Endpoint | Method | Quyền yêu cầu | Mô tả |
|---|---|---|---|
| `/api/v1/units` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Tạo mới căn hộ ở trạng thái `DRAFT` |
| `/api/v1/units/{id}` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`) | Xem chi tiết căn hộ |
| `/api/v1/units` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`) | Tìm kiếm/lọc danh sách căn hộ có phân trang |
| `/api/v1/units/{id}` | `PUT` | Account `ACTIVE` + `ROLE_MANAGER` | Cập nhật căn hộ (kiểm tra `version`) |
| `/api/v1/units/{id}/activate` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Kích hoạt căn hộ từ `DRAFT` sang `ACTIVE` |
| `/api/v1/units/{id}` | `DELETE` | Account `ACTIVE` + `ROLE_MANAGER` | Xóa cứng căn hộ khi đang `DRAFT` |
| `/api/v1/units/{unitId}/ownerships` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Ghi nhận chủ sở hữu cho căn hộ `ACTIVE` |
| `/api/v1/units/{unitId}/ownerships` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`) | Xem toàn bộ lịch sử hoặc chủ sở hữu tại ngày `effectiveOn` |
| `/api/v1/units/{unitId}/ownerships/{ownershipId}` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`) | Xem chi tiết một bản ghi sở hữu |
| `/api/v1/units/{unitId}/ownerships/{ownershipId}/close` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Đóng kỳ sở hữu ngoài luồng chuyển nhượng |
| `/api/v1/units/{unitId}/ownerships/transfer` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Chuyển nhượng quyền sở hữu theo ngày |
| `/api/v1/units/{unitId}/billing-responsibilities` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Gán người chịu phí (`OWNER` hoặc `BUILDING_TENANT`) |
| `/api/v1/units/{unitId}/billing-responsibilities` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`) | Xem lịch sử hoặc người chịu phí tại ngày `effectiveOn` |
| `/api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`) | Xem chi tiết một kỳ chịu phí |
| `/api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}/close` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Đóng kỳ chịu phí |
| `/api/v1/units/my` | `GET` | Account `ACTIVE` + `ROLE_USER` | Danh sách căn hộ trong phạm vi hiệu lực của cư dân (`owners` ẩn nếu không phải chủ sở hữu) |
| `/api/v1/units/my/{unitId}` | `GET` | Account `ACTIVE` + `ROLE_USER` | Chi tiết một căn hộ thuộc phạm vi hiệu lực của cư dân |

> [!NOTE]
> Quyền thao tác và trạng thái `ACTIVE` được service kiểm tra thống nhất thông qua bean `security.CurrentAccount` (`requireActiveManager()` cho API ghi và `requireActiveViewer()` cho API đọc). Client không cần truyền `accountId` người thao tác trong request body.

---

## 2. BM-006 — Quản lý Tài sản / Căn hộ (`/api/v1/units`)

### 2.1. Tạo mới căn hộ nháp (`POST /api/v1/units`)
Khởi tạo một căn hộ hoặc ki-ốt mới ở trạng thái `DRAFT`. Khi mới tạo nháp, có thể để trống diện tích tính phí (`billableAreaM2 = null`) để bổ sung sau trước khi kích hoạt.

- **Method / Path:** `POST /api/v1/units`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body (`SaveDraftUnitRequest`):**
  ```json
  {
    "unitCode": "A-101",
    "floorNumber": 1,
    "unitType": "APARTMENT",
    "billableAreaM2": 75.50
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `unitCode` | String | Có | `@NotBlank`, tối đa 40 ký tự (`@Size(max=40)`), chỉ gồm chữ cái/số/`-`/`_` (`^\s*[A-Za-z0-9_-]+\s*$`). Tự `trim()` và `toUpperCase` trước khi lưu; duy nhất (`uq_unit_code`). |
  | `floorNumber` | Short | Có | `@NotNull`, từ `-5` đến `200` (`@Min(-5)`, `@Max(200)`). |
  | `unitType` | Enum | Có | `@NotNull`, giá trị hợp lệ: `APARTMENT`, `PENTHOUSE`, `KIOSK`. |
  | `billableAreaM2` | BigDecimal | Không | Có thể `null` khi `DRAFT`; nếu có phải `> 0` (`@DecimalMin("0.0", inclusive=false)`), tối đa 10 chữ số phần nguyên và 2 chữ số thập phân (`@Digits(integer=10, fraction=2)`). |

- **Response (`201 Created` - `UnitResponse`):**
  - Header: `Location: /api/v1/units/{id}`
  ```json
  {
    "id": 7,
    "unitCode": "A-101",
    "floorNumber": 1,
    "unitType": "APARTMENT",
    "billableAreaM2": 75.50,
    "status": "DRAFT",
    "activatedAt": null,
    "createdAt": "2026-10-30T00:00:00Z",
    "version": 0
  }
  ```
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED` (kèm object `errors`), hoặc `INVALID_REQUEST_BODY` (JSON hỏng, tràn `Short`, enum `unitType` sai).
  - `401 Unauthorized` / `403 Forbidden`.
  - `409 Conflict`: `UNIT_CODE_ALREADY_EXISTS` (`code: "DUPLICATE_RESOURCE"`).
  - `422 Unprocessable Entity`: `UNIT_CODE_INVALID`.

---

### 2.2. Xem chi tiết căn hộ (`GET /api/v1/units/{id}`)
- **Method / Path:** `GET /api/v1/units/{id}`
- **Quyền:** Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`)
- **Response (`200 OK` - `UnitResponse`):**
  ```json
  {
    "id": 7,
    "unitCode": "A-101",
    "floorNumber": 1,
    "unitType": "APARTMENT",
    "billableAreaM2": 75.50,
    "status": "ACTIVE",
    "activatedAt": "2026-10-30T01:00:00Z",
    "createdAt": "2026-10-30T00:00:00Z",
    "version": 1
  }
  ```
- **Lỗi:**
  - `400 Bad Request`: `TYPE_MISMATCH` (`id` không phải số hợp lệ).
  - `401 Unauthorized` / `403 Forbidden`.
  - `404 Not Found`: `NOT_FOUND` — Không tìm thấy căn hộ.

---

### 2.3. Tra cứu danh sách căn hộ có phân trang (`GET /api/v1/units`)
Hỗ trợ tìm kiếm theo mã căn (chứa chuỗi, không phân biệt hoa thường, tự escape ký tự `%`, `_`, `\`), tầng, loại căn và trạng thái. Kết quả sắp xếp theo `id` tăng dần.

- **Method / Path:** `GET /api/v1/units?unitCode=A-1&floorNumber=1&unitType=APARTMENT&status=ACTIVE&page=0&size=20`
- **Quyền:** Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`)
- **Query Parameters:**
  | Tham số | Kiểu | Bắt buộc | Mặc định | Mô tả |
  |---|---|---|---|---|
  | `unitCode` | String | Không | — | Chuỗi tìm kiếm gần đúng theo mã căn (`LIKE %...%`). |
  | `floorNumber` | Short | Không | — | Lọc đúng số tầng (`-5..200`). |
  | `unitType` | Enum | Không | — | `APARTMENT`, `PENTHOUSE`, `KIOSK`. |
  | `status` | Enum | Không | — | `DRAFT`, `ACTIVE`. |
  | `page` | Integer | Không | `0` | Số thứ tự trang, bắt đầu từ `0`. |
  | `size` | Integer | Không | `20` | Kích thước trang, từ `1` đến `100`. |

- **Response (`200 OK` - `PageResponse<UnitResponse>`):**
  ```json
  {
    "items": [
      {
        "id": 7,
        "unitCode": "A-101",
        "floorNumber": 1,
        "unitType": "APARTMENT",
        "billableAreaM2": 75.50,
        "status": "ACTIVE",
        "activatedAt": "2026-10-30T01:00:00Z",
        "createdAt": "2026-10-30T00:00:00Z",
        "version": 1
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1
  }
  ```
- **Lỗi:**
  - `400 Bad Request`: `TYPE_MISMATCH` — Tham số số hoặc enum sai kiểu/giá trị.
  - `401 Unauthorized` / `403 Forbidden`.
  - `422 Unprocessable Entity`: `INVALID_PAGE` (`page < 0` hoặc `size < 1` hoặc `size > 100`).

---

### 2.4. Cập nhật thông tin căn hộ (`PUT /api/v1/units/{id}`)
Cập nhật thông tin căn hộ với khóa lạc quan (**Optimistic Locking**) qua trường `version`.

- **Method / Path:** `PUT /api/v1/units/{id}`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body (`UpdateUnitRequest`):**
  ```json
  {
    "unitCode": "A-101",
    "floorNumber": 1,
    "unitType": "APARTMENT",
    "billableAreaM2": 75.50,
    "version": 0
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `unitCode` | String | Có | `@NotBlank`, tối đa 40 ký tự, pattern `^\s*[A-Za-z0-9_-]+\s*$`. Tự chuẩn hóa chữ hoa và duy nhất. |
  | `floorNumber` | Short | Có | `@NotNull`, từ `-5` đến `200`. |
  | `unitType` | Enum | Có | `@NotNull`, `APARTMENT`, `PENTHOUSE`, `KIOSK`. Bất biến sau khi căn đã `ACTIVE`. |
  | `billableAreaM2` | BigDecimal | Không* | `> 0`, `@Digits(integer=10, fraction=2)`. Bắt buộc giữ nguyên giá trị cũ sau khi căn đã `ACTIVE`. |
  | `version` | Long | Có | `@NotNull`, `@Min(0)`, phiên bản hiện tại của bản ghi `Unit`. |

- **Response (`200 OK` - `UnitResponse`):** Bản ghi sau khi cập nhật với `version` tăng thêm `1`.
- **Chính sách theo trạng thái (lưu ý cho Frontend):**
  - Khi căn đang **`DRAFT`**: Cho phép sửa cả `unitCode`, `floorNumber`, `unitType`, `billableAreaM2`.
  - Khi căn đã **`ACTIVE`**: **Chỉ cho phép sửa `unitCode` và `floorNumber`** (nhập nhầm mã/tầng). Frontend nên khóa (`disabled`) 2 ô `unitType` và `billableAreaM2` trên form sửa nhưng vẫn gửi đúng giá trị hiện có lên trong JSON; nếu bị thay đổi sẽ nhận lỗi `ACTIVE_UNIT_FIELDS_IMMUTABLE`.
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED`, `INVALID_REQUEST_BODY`, `TYPE_MISMATCH`.
  - `401 Unauthorized` / `403 Forbidden`.
  - `404 Not Found`: `NOT_FOUND`.
  - `409 Conflict`:
    - `UNIT_VERSION_CONFLICT` (`code: "CONCURRENCY_CONFLICT"`) — `version` không khớp dữ liệu hiện tại.
    - `UNIT_CODE_ALREADY_EXISTS` (`code: "DUPLICATE_RESOURCE"`) — Trùng mã với căn khác.
    - `ACTIVE_UNIT_FIELDS_IMMUTABLE` (`code: "INVALID_STATE"`) — Cố thay đổi `unitType` hoặc `billableAreaM2` sau khi kích hoạt.
  - `422 Unprocessable Entity`: `UNIT_CODE_INVALID`.

---

### 2.5. Kích hoạt căn hộ (`POST /api/v1/units/{id}/activate`)
Chuyển trạng thái căn hộ từ `DRAFT` sang `ACTIVE` và ghi nhận `activatedAt`. Căn `ACTIVE` mới có thể ghi nhận sở hữu, người chịu phí hoặc xếp hộ cư trú.

- **Method / Path:** `POST /api/v1/units/{id}/activate`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body:** Không có body.
- **Response (`200 OK` - `UnitResponse`):** `status = "ACTIVE"`, có `activatedAt` và `version` tăng lên `1`.
- **Lỗi:**
  - `401 Unauthorized` / `403 Forbidden`.
  - `404 Not Found`: `NOT_FOUND`.
  - `409 Conflict`: `UNIT_CANNOT_ACTIVATE` (`code: "INVALID_STATE"`) — Căn đã `ACTIVE` trước đó hoặc `billableAreaM2` còn `null`.

---

### 2.6. Xóa cứng căn hộ nháp (`DELETE /api/v1/units/{id}`)
Xóa vĩnh viễn căn hộ còn ở trạng thái `DRAFT` và chưa có bản ghi nào tham chiếu khóa ngoại.

- **Method / Path:** `DELETE /api/v1/units/{id}`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Response:** `204 No Content` (không có body).
- **Lỗi:**
  - `401 Unauthorized` / `403 Forbidden`.
  - `404 Not Found`: `NOT_FOUND`.
  - `409 Conflict`:
    - `ONLY_DRAFT_UNIT_CAN_BE_DELETED` — Căn đang ở trạng thái `ACTIVE`.
    - `UNIT_IN_USE` — Căn đang có dữ liệu khác tham chiếu.

---

## 3. BM-007 — Quản lý Sở hữu Căn hộ (`/api/v1/units/{unitId}/ownerships`)

### 3.1. Ghi nhận chủ sở hữu (`POST /api/v1/units/{unitId}/ownerships`)
Ghi nhận quan hệ sở hữu cho một căn `ACTIVE`. Hỗ trợ đồng sở hữu nhiều `Person` trong cùng khoảng ngày hiệu lực `[validFrom, validTo)`.

- **Method / Path:** `POST /api/v1/units/{unitId}/ownerships`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body (`RecordOwnershipRequest`):**
  ```json
  {
    "ownerPersonId": 101,
    "sharePercentage": 60.00,
    "validFrom": "2026-01-01",
    "validTo": null
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `ownerPersonId` | Long | Có | `@NotNull`, ID của hồ sơ `Person` hiện có trong `identity`. |
  | `sharePercentage` | BigDecimal | Không | Có thể `null` (không rõ tỷ lệ). Nếu có phải trong `(0.0, 100.0]` (`@DecimalMin("0.0", inclusive=false)`, `@DecimalMax("100.0")`, `@Digits(integer=3, fraction=2)`). |
  | `validFrom` | LocalDate | Có | `@NotNull`, định dạng `YYYY-MM-DD`, không lớn hơn hôm nay (`Asia/Ho_Chi_Minh`). |
  | `validTo` | LocalDate | Không | Định dạng `YYYY-MM-DD`; `null` nếu còn hiệu lực. Nếu có bắt buộc `validTo > validFrom`. |

- **Response (`201 Created` - `UnitOwnershipResponse`):**
  - Header: `Location: /api/v1/units/{unitId}/ownerships/{ownershipId}`
  ```json
  {
    "id": 10,
    "unitId": 7,
    "ownerPersonId": 101,
    "sharePercentage": 60.00,
    "validFrom": "2026-01-01",
    "validTo": null,
    "recordedAt": "2026-01-02T03:00:00Z",
    "closedByAccountId": null,
    "closedAt": null
  }
  ```
- **Quy tắc nghiệp vụ:**
  - Tại **từng mốc biên thay đổi tập sở hữu hiệu lực** trong `[validFrom, validTo)`, tổng `sharePercentage` của các bản ghi khác `null` không được vượt quá `100.00%`.
  - Cùng một `ownerPersonId` không được có 2 bản ghi sở hữu giao nhau ngày trên cùng căn.
  - Không được ghi nhận sở hữu chồng lấn với kỳ căn đang là `BUILDING_TENANT` (L-03).
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED`, `INVALID_REQUEST_BODY`, `TYPE_MISMATCH`.
  - `401 Unauthorized` / `403 Forbidden`.
  - `404 Not Found`: `NOT_FOUND` (không tìm thấy `Unit` hoặc `Person`).
  - `409 Conflict`:
    - `UNIT_NOT_ACTIVE` (`code: "INVALID_STATE"`)
    - `OWNERSHIP_OVERLAP` (`code: "DUPLICATE_RESOURCE"`)
    - `BUILDING_TENANT_CONFLICT`
    - `OWNERSHIP_SHARE_EXCEEDS_100`
  - `422 Unprocessable Entity`: `EFFECTIVE_DATE_IN_FUTURE`, `INVALID_EFFECTIVE_PERIOD`.

---

### 3.2. Xem danh sách / lịch sử sở hữu (`GET /api/v1/units/{unitId}/ownerships`)
- **Method / Path:** `GET /api/v1/units/{unitId}/ownerships?effectiveOn=2026-06-01`
- **Quyền:** Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`)
- **Query Parameters:**
  | Tham số | Kiểu | Bắt buộc | Mặc định | Mô tả |
  |---|---|---|---|---|
  | `effectiveOn` | LocalDate | Không | — | Nếu truyền (`YYYY-MM-DD`): trả các bản ghi hiệu lực tại ngày đó (`validFrom ASC, id ASC`). Nếu bỏ trống: trả toàn bộ lịch sử (`validFrom DESC, id DESC`, không phân trang). |

- **Response (`200 OK` - `List<UnitOwnershipResponse>`):**
  ```json
  [
    {
      "id": 10,
      "unitId": 7,
      "ownerPersonId": 101,
      "sharePercentage": 60.00,
      "validFrom": "2026-01-01",
      "validTo": "2026-06-15",
      "recordedAt": "2026-01-02T03:00:00Z",
      "closedByAccountId": 5,
      "closedAt": "2026-06-15T04:15:00Z"
    }
  ]
  ```
- **Lỗi:** `400 TYPE_MISMATCH`, `401 Unauthorized`, `403 Forbidden`, `404 NOT_FOUND` (không tồn tại `unitId`).

---

### 3.3. Xem chi tiết bản ghi sở hữu (`GET /api/v1/units/{unitId}/ownerships/{ownershipId}`)
- **Method / Path:** `GET /api/v1/units/{unitId}/ownerships/{ownershipId}`
- **Quyền:** Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`)
- **Response (`200 OK` - `UnitOwnershipResponse`):** Chi tiết một kỳ sở hữu.
- **Lỗi:** `400 TYPE_MISMATCH`, `401 Unauthorized`, `403 Forbidden`, `404 NOT_FOUND` (không tồn tại hoặc không thuộc `unitId`).

---

### 3.4. Đóng kỳ sở hữu ngoài chuyển nhượng (`POST /api/v1/units/{unitId}/ownerships/{ownershipId}/close`)
Dùng để kết thúc một quan hệ sở hữu (ví dụ sửa dữ liệu hoặc một đồng sở hữu rút khỏi căn ngoài giao dịch chuyển nhượng trọn căn).

- **Method / Path:** `POST /api/v1/units/{unitId}/ownerships/{ownershipId}/close`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body (`ClosePeriodRequest`):**
  ```json
  {
    "validTo": "2026-06-15"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `validTo` | LocalDate | Có | `@NotNull`, định dạng `YYYY-MM-DD`, thỏa `validFrom < validTo <= today` (`Asia/Ho_Chi_Minh`). |

- **Response (`200 OK` - `UnitOwnershipResponse`):** Bản ghi đã cập nhật `validTo`, `closedByAccountId` và `closedAt`.
- **Ràng buộc:** Nếu còn kỳ `billing_responsibility` (`OWNER`) tham chiếu tới `ownershipId` này mà kéo dài quá `validTo` yêu cầu (`validTo == null` hoặc `> requested validTo`), phải đóng/chỉnh kỳ chịu phí trước.
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED`, `INVALID_REQUEST_BODY`, `TYPE_MISMATCH`.
  - `401 Unauthorized` / `403 Forbidden`.
  - `404 Not Found`: `NOT_FOUND`.
  - `409 Conflict`: `UNIT_NOT_ACTIVE`, `OWNERSHIP_ALREADY_CLOSED`, `OWNERSHIP_HAS_ACTIVE_BILLING_RESPONSIBILITY` (cả 3 đều có `code: "INVALID_STATE"`).
  - `422 Unprocessable Entity`: `EFFECTIVE_DATE_IN_FUTURE`, `INVALID_EFFECTIVE_PERIOD`.

---

### 3.5. Chuyển nhượng quyền sở hữu (`POST /api/v1/units/{unitId}/ownerships/transfer`)
Thực hiện chuyển nhượng nguyên tử trong một transaction: giữ nguyên lịch sử chủ cũ và tự động mở kỳ sở hữu mới từ ngày `transferDate`.

- **Method / Path:** `POST /api/v1/units/{unitId}/ownerships/transfer`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body (`TransferOwnershipRequest`):**
  ```json
  {
    "transferDate": "2026-05-15",
    "newOwners": [
      {
        "ownerPersonId": 202,
        "sharePercentage": 100.00
      }
    ],
    "billingResponsiblePersonId": 202,
    "billingEvidenceRef": "HD-CN-2026-05"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `transferDate` | LocalDate | Có | `@NotNull`, `YYYY-MM-DD`, `<= today` (`Asia/Ho_Chi_Minh`), và phải `>` `validFrom` của toàn bộ `unit_ownership` và `billing_responsibility` hiện có trên căn. |
  | `newOwners` | List | Có | `@NotEmpty`, danh sách chủ mới (nếu chuyển nhượng một phần giữa đồng sở hữu, phải gửi lại cả các đồng sở hữu cũ tiếp tục giữ phần). |
  | `newOwners[].ownerPersonId` | Long | Có | `@NotNull`, không trùng lặp trong `newOwners`, tồn tại trong `identity`. |
  | `newOwners[].sharePercentage` | BigDecimal | Không | Có thể `null`; nếu có phải trong `(0.0, 100.0]`, tổng không quá `100.00%`. |
  | `billingResponsiblePersonId` | Long | Không | Nếu truyền, bắt buộc phải thuộc danh sách `newOwners`. |
  | `billingEvidenceRef` | String | Không | Tối đa 255 ký tự (`@Size(max=255)`), lưu vào kỳ `billing_responsibility` mới nếu chỉ định người chịu phí. |

- **Response (`200 OK` - `List<UnitOwnershipResponse>`):** Danh sách các bản ghi sở hữu **mới** vừa được tạo (`validFrom = transferDate`, `validTo = null`).
- **Tác động nghiệp vụ:**
  - Đóng kỳ `billing_responsibility` đang hiệu lực tại `transferDate` (nếu có) với `validTo = transferDate`, lưu `closedByAccountId`, `closedAt`.
  - Đóng toàn bộ `unit_ownership` đang hiệu lực tại `transferDate` với `validTo = transferDate`, lưu `closedByAccountId`, `closedAt` trước khi thêm chủ mới.
  - Tạo các bản ghi `unit_ownership` mới bắt đầu từ `transferDate`.
  - Nếu có `billingResponsiblePersonId`, tự động tạo bản ghi `billing_responsibility` mới loại `OWNER` từ `transferDate`. Nếu bỏ trống (`null`), căn tạm chưa có người chịu phí từ `transferDate` cho tới khi gán sau.
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED`, `INVALID_REQUEST_BODY`, `TYPE_MISMATCH`.
  - `401 Unauthorized` / `403 Forbidden`.
  - `404 Not Found`: `NOT_FOUND` (unit hoặc bất kỳ `ownerPersonId` nào không tồn tại).
  - `409 Conflict`: `UNIT_NOT_ACTIVE`, `NO_ACTIVE_OWNERSHIP_TO_TRANSFER` (`code: "INVALID_STATE"`), `INVALID_TRANSFER_DATE`, `OWNERSHIP_SHARE_EXCEEDS_100`.
  - `422 Unprocessable Entity`: `EFFECTIVE_DATE_IN_FUTURE`, `DUPLICATE_NEW_OWNER`, `BILLING_REPRESENTATIVE_NOT_IN_NEW_OWNERS`.

---

## 4. BM-007 — Quản lý Đại diện Chịu phí & `BUILDING_TENANT` (`/api/v1/units/{unitId}/billing-responsibilities`)

### 4.1. Gán người chịu phí (`POST /api/v1/units/{unitId}/billing-responsibilities`)
Chỉ định đối tượng chịu trách nhiệm thanh toán phí/dịch vụ cho căn hộ theo một trong hai hình thức: đại diện chủ sở hữu (`OWNER`) hoặc khách thuê trực tiếp của tòa nhà (`BUILDING_TENANT`).

- **Method / Path:** `POST /api/v1/units/{unitId}/billing-responsibilities`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body (`AssignBillingResponsibilityRequest`):**

  *Ví dụ trường hợp 1 — `OWNER`:*
  ```json
  {
    "responsiblePersonId": 101,
    "responsibilityType": "OWNER",
    "ownershipId": 10,
    "validFrom": "2026-01-01",
    "validTo": null,
    "evidenceRef": "Bien ban thong nhat dai dien chu so huu"
  }
  ```

  *Ví dụ trường hợp 2 — `BUILDING_TENANT`:*
  ```json
  {
    "responsiblePersonId": 305,
    "responsibilityType": "BUILDING_TENANT",
    "ownershipId": null,
    "validFrom": "2026-02-01",
    "validTo": null,
    "evidenceRef": "HD-THUE-2026-01"
  }
  ```

  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `responsiblePersonId` | Long | Có | `@NotNull`, ID của `Person` hiện có trong `identity`. |
  | `responsibilityType` | Enum | Có | `@NotNull`, giá trị: `OWNER`, `BUILDING_TENANT`. |
  | `ownershipId` | Long | Theo loại | Bắt buộc khi `OWNER` (phải thuộc đúng `unitId` + `responsiblePersonId` và bao phủ `[validFrom, validTo)`). Bắt buộc **`null`** khi `BUILDING_TENANT`. |
  | `validFrom` | LocalDate | Có | `@NotNull`, `YYYY-MM-DD`, `<= today` (`Asia/Ho_Chi_Minh`). |
  | `validTo` | LocalDate | Không | `YYYY-MM-DD`, `null` nếu còn hiệu lực; nếu có phải `> validFrom`. |
  | `evidenceRef` | String | Theo loại | Tối đa 255 ký tự (`@Size(max=255)`). Tùy chọn khi `OWNER`; **bắt buộc có nội dung** khi `BUILDING_TENANT`. |

- **Response (`201 Created` - `BillingResponsibilityResponse`):**
  - Header: `Location: /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}`
  ```json
  {
    "id": 22,
    "unitId": 7,
    "responsiblePersonId": 101,
    "responsibilityType": "OWNER",
    "ownershipId": 10,
    "validFrom": "2026-01-01",
    "validTo": null,
    "evidenceRef": "Bien ban thong nhat dai dien chu so huu",
    "recordedAt": "2026-01-02T03:05:00Z",
    "closedByAccountId": null,
    "closedAt": null
  }
  ```
- **Quy tắc nghiệp vụ (L-03):**
  - Tại mỗi ngày, mỗi căn chỉ có **tối đa 01** `billing_responsibility` hiệu lực.
  - Khi `BUILDING_TENANT`, căn **không được có bất kỳ `unit_ownership` nào chồng lấn** trong khoảng `[validFrom, validTo)`.
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED`, `INVALID_REQUEST_BODY`, `TYPE_MISMATCH`.
  - `401 Unauthorized` / `403 Forbidden`.
  - `404 Not Found`: `NOT_FOUND` (`Unit`, `Person` hoặc `UnitOwnership`).
  - `409 Conflict`: `UNIT_NOT_ACTIVE` (`INVALID_STATE`), `BILLING_RESPONSIBILITY_OVERLAP` (`DUPLICATE_RESOURCE`), `OWNERSHIP_MISMATCH`, `RESPONSIBILITY_OUTSIDE_OWNERSHIP`, `UNIT_HAS_OWNER_IN_PERIOD`.
  - `422 Unprocessable Entity`: `EFFECTIVE_DATE_IN_FUTURE`, `INVALID_EFFECTIVE_PERIOD`, `OWNERSHIP_ID_REQUIRED`, `BUILDING_TENANT_FORBIDS_OWNERSHIP`, `EVIDENCE_REQUIRED`.

---

### 4.2. Xem danh sách / lịch sử người chịu phí (`GET /api/v1/units/{unitId}/billing-responsibilities`)
- **Method / Path:** `GET /api/v1/units/{unitId}/billing-responsibilities?effectiveOn=2026-06-01`
- **Quyền:** Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`)
- **Query Parameters:**
  | Tham số | Kiểu | Bắt buộc | Mặc định | Mô tả |
  |---|---|---|---|---|
  | `effectiveOn` | LocalDate | Không | — | Nếu truyền (`YYYY-MM-DD`): trả danh sách tối đa 01 phần tử đang hiệu lực tại ngày đó (hoặc `[]`). Nếu bỏ trống: trả toàn bộ lịch sử (`validFrom DESC, id DESC`, không phân trang). |

- **Response (`200 OK` - `List<BillingResponsibilityResponse>`):**
  ```json
  [
    {
      "id": 22,
      "unitId": 7,
      "responsiblePersonId": 101,
      "responsibilityType": "OWNER",
      "ownershipId": 10,
      "validFrom": "2026-01-01",
      "validTo": null,
      "evidenceRef": "Bien ban thong nhat dai dien chu so huu",
      "recordedAt": "2026-01-02T03:05:00Z",
      "closedByAccountId": null,
      "closedAt": null
    }
  ]
  ```
- **Lỗi:** `400 TYPE_MISMATCH`, `401 Unauthorized`, `403 Forbidden`, `404 NOT_FOUND`.

---

### 4.3. Xem chi tiết một kỳ chịu phí (`GET /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}`)
- **Method / Path:** `GET /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}`
- **Quyền:** Account `ACTIVE` + (`ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT`)
- **Response (`200 OK` - `BillingResponsibilityResponse`):** Chi tiết một bản ghi chịu phí.
- **Lỗi:** `400 TYPE_MISMATCH`, `401 Unauthorized`, `403 Forbidden`, `404 NOT_FOUND`.

---

### 4.4. Đóng kỳ chịu phí (`POST /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}/close`)
Dùng để kết thúc kỳ chịu phí khi đổi đại diện trong nhóm đồng sở hữu hoặc kết thúc hợp đồng thuê `BUILDING_TENANT` trước khi bán căn.

- **Method / Path:** `POST /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}/close`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body (`ClosePeriodRequest`):**
  ```json
  {
    "validTo": "2026-04-01"
  }
  ```
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |---|---|---|---|
  | `validTo` | LocalDate | Có | `@NotNull`, `YYYY-MM-DD`, thỏa `validFrom < validTo <= today` (`Asia/Ho_Chi_Minh`). |

- **Response (`200 OK` - `BillingResponsibilityResponse`):** Bản ghi đã cập nhật `validTo`, `closedByAccountId` và `closedAt`.
- **Lỗi:**
  - `400 Bad Request`: `VALIDATION_FAILED`, `INVALID_REQUEST_BODY`, `TYPE_MISMATCH`.
  - `401 Unauthorized` / `403 Forbidden`.
  - `404 Not Found`: `NOT_FOUND`.
  - `409 Conflict`: `UNIT_NOT_ACTIVE`, `BILLING_RESPONSIBILITY_ALREADY_CLOSED` (`code: "INVALID_STATE"`).
  - `422 Unprocessable Entity`: `EFFECTIVE_DATE_IN_FUTURE`, `INVALID_EFFECTIVE_PERIOD`.

---

## 5. Contract Giao tiếp Liên Module (`UnitLookup` & `PropertyBillingLookup`)

Tuân thủ kiến trúc phân tầng tại [architecture.md mục 3.1](../architecture.md#31-ranh-giới-module-tầng-package-api-và-shared) và `AGENTS.md` mục 7:
- Các module tầng trên (`residency`, `billing`) **tuyệt đối không được import** `UnitRepository`, `UnitEntity`, hoặc service nội bộ của `property` (như `UnitService`, `UnitOwnershipService`).

### 5.1. `UnitLookup`
- Contract đọc thông tin căn trong `com.project.bluemoon.property.api` được tổ chức gồm **1 `public interface`** (`UnitLookup`), các DTO/enum công khai (`UnitSummary`, `UnitType`, `UnitStatus`) và **1 class cài đặt package-private** (`UnitLookupImpl`) gọi ủy quyền vào `UnitService` (không cho `UnitService` trực tiếp `implements UnitLookup`):

```java
package com.project.bluemoon.property.api;

import com.project.bluemoon.shared.exception.ResourceNotFoundException;

public interface UnitLookup {

    /**
     * Đọc thông tin tóm tắt của một căn theo {@code unitId}.
     * Ném {@link ResourceNotFoundException} (404) nếu không tồn tại. Không khóa dòng DB.
     */
    UnitSummary findSummary(long unitId);
}
```

- Class `UnitLookupImpl` (package-private, đánh dấu `@Component` trong `com.project.bluemoon.property.api`) được Spring nạp tự động vào context và ủy quyền cho `UnitService.findSummary(unitId)`.

### 5.2. `PropertyBillingLookup` (cho module `billing`)
- Contract phục vụ lập hóa đơn theo tháng trong `com.project.bluemoon.property.api` gồm `public interface PropertyBillingLookup`, public record `BillingRecipient`, public enum `ResponsibilityType` và class cài đặt package-private `PropertyBillingLookupImpl`:

```java
package com.project.bluemoon.property.api;

import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * Contract đọc thông tin căn và người chịu phí theo tháng dành cho module billing.
 * Không kiểm tra role HTTP bên trong.
 */
public interface PropertyBillingLookup {

    /**
     * Lấy danh sách tất cả căn hộ đang {@code ACTIVE}, sắp xếp theo {@code unitId} tăng dần.
     */
    List<UnitSummary> findAllActiveUnits();

    /**
     * Tra cứu người chịu phí tại ngày 01 của {@code billingMonth} (không khóa dòng DB).
     * Trả {@link Optional#empty()} nếu căn ở trạng thái {@code DRAFT} hoặc chưa gán người chịu phí ngày 01.
     *
     * @throws ResourceNotFoundException (404) nếu {@code unitId} không tồn tại
     * @throws BusinessException với mã {@code INVALID_BILLING_MONTH} nếu {@code billingMonth == null}
     */
    Optional<BillingRecipient> findBillingRecipientForMonth(long unitId, YearMonth billingMonth);

    /**
     * Tra cứu người chịu phí tại ngày 01 của {@code billingMonth} và giữ khóa chia sẻ
     * ({@code PESSIMISTIC_READ} / {@code FOR SHARE}) trên dòng {@code unit} trong transaction
     * đang mở của {@code billing} ({@code Propagation.MANDATORY}), giúp tuần tự hóa với
     * thao tác chuyển nhượng/đóng kỳ chịu phí ({@code FOR UPDATE} trên {@code unit}).
     *
     * @throws IllegalTransactionStateException nếu gọi ngoài transaction đang mở
     */
    Optional<BillingRecipient> findBillingRecipientForMonthForShare(long unitId, YearMonth billingMonth);

    /**
     * Tra cứu hàng loạt người chịu phí tại ngày 01 của {@code billingMonth} cho các {@code unitIds} đang {@code ACTIVE}
     * để phục vụ lập hóa đơn theo lô (tránh N+1 query). Không khóa dòng DB.
     */
    Map<Long, BillingRecipient> findBillingRecipientsForMonth(
            Collection<Long> unitIds, YearMonth billingMonth);
}
```

- Các kiểu dữ liệu công khai đi kèm trong `com.project.bluemoon.property.api`:

```java
public record BillingRecipient(
        Long unitId,
        String unitCode,
        UnitType unitType,
        BigDecimal billableAreaM2,
        Long responsibilityId,
        Long responsiblePersonId,
        ResponsibilityType responsibilityType,
        Long ownershipId,
        LocalDate validFrom,
        LocalDate validTo
) {}

public enum ResponsibilityType {
    OWNER,
    BUILDING_TENANT
}
```

- **Chi tiết cài đặt & ngữ nghĩa hợp đồng:**
  - `PropertyBillingLookupImpl` (package-private `@Component` trong `com.project.bluemoon.property.api`) ủy quyền cho `UnitService.findAllActiveSummaries()` và `UnitOwnershipService`.
  - Mốc ngày hiệu lực luôn là **ngày `01` của `billingMonth`** (`L-04`, không prorate khi chuyển nhượng giữa tháng).
  - `findBillingRecipientForMonth` và `findBillingRecipientForMonthForShare`: ném `ResourceNotFoundException` (`404`) nếu `unitId` không tồn tại; ném `BusinessException` với mã `INVALID_BILLING_MONTH` (`422`) nếu `billingMonth == null`; trả về `Optional.empty()` nếu căn ở trạng thái `DRAFT` hoặc chưa có kỳ chịu phí hiệu lực tại ngày `01`.
  - `findBillingRecipientForMonthForShare`: yêu cầu đã có transaction đang mở (`Propagation.MANDATORY`, ném `IllegalTransactionStateException` nếu gọi ngoài transaction) và giữ khóa `PESSIMISTIC_READ` (`FOR SHARE`) trên dòng `unit` để tuần tự hóa với thao tác chuyển nhượng / đóng kỳ chịu phí (`FOR UPDATE` trên `unit`).
  - `findBillingRecipientsForMonth`: yêu cầu `billingMonth != null` (nếu `null` ném `INVALID_BILLING_MONTH`), bỏ qua các ID `null` hoặc không dương (`<= 0`), chỉ truy vấn theo lô các căn đang `ACTIVE` (tránh N+1 query), không khóa dòng DB và trả về `Map<Long, BillingRecipient>` bất biến chỉ chứa các căn `ACTIVE` có người chịu phí hiệu lực tại ngày `01`.
  - Các method nội bộ kế thừa (`BM-007d`) trên `UnitOwnershipService` (`findBillingRecipientForMonth` / `findBillingRecipientAt` trả `BillingRecipientSnapshot`) vẫn là nội bộ của `property`; các module khác bắt buộc dùng `PropertyBillingLookup`, không được import `UnitOwnershipService`.

---

## 6. Cấu trúc Lỗi Chuẩn (`ProblemDetail`) & Bảng Tra cứu Mã Lỗi

### 6.1. Định dạng JSON lỗi chuẩn (RFC 7807 / RFC 9457)
Mọi response lỗi đều trả về Header `Content-Type: application/problem+json` qua `GlobalExceptionHandler`:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "Unit code already exists",
  "code": "DUPLICATE_RESOURCE",
  "errorCode": "UNIT_CODE_ALREADY_EXISTS",
  "timestamp": "2026-10-30T09:25:00.123456Z"
}
```

Khi gặp lỗi Bean Validation (`400 Bad Request` do `@Valid`), response bổ sung object `errors`:
```json
{
  "title": "Validation Failed",
  "status": 400,
  "detail": "Dữ liệu yêu cầu không hợp lệ",
  "code": "VALIDATION_FAILED",
  "errorCode": "VALIDATION_FAILED",
  "timestamp": "2026-10-30T09:25:00.123456Z",
  "errors": {
    "unitCode": "Unit code must contain only letters, digits, '-' or '_'",
    "floorNumber": "must be less than or equal to 200"
  }
}
```

> [!TIP]
> Với lỗi `409 Conflict`, `GlobalExceptionHandler` có thể gom `code` thành 3 nhóm (`DUPLICATE_RESOURCE`, `CONCURRENCY_CONFLICT`, `INVALID_STATE`), trong khi `errorCode` **luôn giữ nguyên mã chi tiết**. Frontend nên đọc `const errorKey = err.errorCode ?? err.code;` để ánh xạ thông báo tiếng Việt chính xác theo từng tình huống. Các thông điệp lỗi ràng buộc hệ thống chỉ trả mô tả an toàn, không lộ chi tiết bảng/cột/SQL.

### 6.2. Bảng tra cứu toàn bộ Mã lỗi của Module Property

| Mã chi tiết (`errorCode`) | Mã nhóm (`code`) | HTTP Status | Điều kiện kích hoạt |
|---|---|---|---|
| `VALIDATION_FAILED` | `VALIDATION_FAILED` | `400 Bad Request` | Vi phạm `@Valid` trên Request DTO (kèm `errors` theo từng field). |
| `INVALID_REQUEST_BODY` | `INVALID_REQUEST_BODY` | `400 Bad Request` | Body JSON hỏng cú pháp, sai kiểu dữ liệu, tràn `Short`, hoặc giá trị enum không hợp lệ. |
| `TYPE_MISMATCH` | `TYPE_MISMATCH` | `400 Bad Request` | Tham số path/query sai kiểu (`id`, `unitId`, `effectiveOn`, `unitType`, `status`, `page`, `size`). |
| — | — | `401 Unauthorized` | Thiếu Access Token, token hết hạn hoặc không hợp lệ. |
| — | — | `403 Forbidden` | Tài khoản chưa `ACTIVE` hoặc không có role yêu cầu (`MANAGER` / `ACCOUNTANT`). |
| `NOT_FOUND` | `NOT_FOUND` | `404 Not Found` | Không tìm thấy `Unit`, `Person`, `UnitOwnership` hoặc `BillingResponsibility`. |
| `INVALID_PAGE` | `INVALID_PAGE` | `422 Unprocessable Entity` | `page < 0` hoặc `size` ngoài `1..100`. |
| `UNIT_CODE_INVALID` | `UNIT_CODE_INVALID` | `422 Unprocessable Entity` | `unitCode` rỗng hoặc ngoài `[A-Z0-9_-]{1,40}` sau chuẩn hóa. |
| `EFFECTIVE_DATE_IN_FUTURE` | `EFFECTIVE_DATE_IN_FUTURE` | `422 Unprocessable Entity` | `validFrom`, `validTo` (khi đóng kỳ), hoặc `transferDate` lớn hơn hôm nay (`Asia/Ho_Chi_Minh`). |
| `INVALID_EFFECTIVE_PERIOD` | `INVALID_EFFECTIVE_PERIOD` | `422 Unprocessable Entity` | Khoảng ngày `validTo <= validFrom`. |
| `OWNERSHIP_ID_REQUIRED` | `OWNERSHIP_ID_REQUIRED` | `422 Unprocessable Entity` | Gán chịu phí loại `OWNER` nhưng không truyền `ownershipId`. |
| `BUILDING_TENANT_FORBIDS_OWNERSHIP` | `BUILDING_TENANT_FORBIDS_OWNERSHIP` | `422 Unprocessable Entity` | Gán loại `BUILDING_TENANT` nhưng lại truyền `ownershipId != null`. |
| `EVIDENCE_REQUIRED` | `EVIDENCE_REQUIRED` | `422 Unprocessable Entity` | Gán loại `BUILDING_TENANT` nhưng thiếu hoặc rỗng `evidenceRef`. |
| `DUPLICATE_NEW_OWNER` | `DUPLICATE_NEW_OWNER` | `422 Unprocessable Entity` | Chuyển nhượng có `ownerPersonId` bị lặp trong `newOwners`. |
| `BILLING_REPRESENTATIVE_NOT_IN_NEW_OWNERS` | `BILLING_REPRESENTATIVE_NOT_IN_NEW_OWNERS` | `422 Unprocessable Entity` | `billingResponsiblePersonId` không thuộc danh sách `newOwners`. |
| `INVALID_BILLING_MONTH` | `INVALID_BILLING_MONTH` | `422 Unprocessable Entity` | Tham số `billingMonth` bị `null` khi gọi `PropertyBillingLookup`. |
| `UNIT_CODE_ALREADY_EXISTS` | `DUPLICATE_RESOURCE` | `409 Conflict` | Mã `unitCode` sau chuẩn hóa đã tồn tại. |
| `OWNERSHIP_OVERLAP` | `DUPLICATE_RESOURCE` | `409 Conflict` | Cùng `ownerPersonId` đã có khoảng sở hữu chồng lấn trên căn. |
| `BILLING_RESPONSIBILITY_OVERLAP` | `DUPLICATE_RESOURCE` | `409 Conflict` | Căn đã có người chịu phí khác trong khoảng ngày chồng lấn. |
| `UNIT_VERSION_CONFLICT` | `CONCURRENCY_CONFLICT` | `409 Conflict` | `version` gửi khi `PUT` không khớp phiên bản hiện hành (cập nhật đồng thời). |
| `UNIT_CANNOT_ACTIVATE` | `INVALID_STATE` | `409 Conflict` | Căn không ở trạng thái `DRAFT` hoặc chưa có diện tích `billableAreaM2`. |
| `ACTIVE_UNIT_FIELDS_IMMUTABLE` | `INVALID_STATE` | `409 Conflict` | Căn đã `ACTIVE` nhưng request cố thay đổi `unitType` hoặc `billableAreaM2`. |
| `UNIT_NOT_ACTIVE` | `INVALID_STATE` | `409 Conflict` | Thao tác ghi/đóng/chuyển nhượng sở hữu hoặc chịu phí trên căn chưa `ACTIVE`. |
| `OWNERSHIP_ALREADY_CLOSED` | `INVALID_STATE` | `409 Conflict` | Kỳ sở hữu đã kết thúc sớm hơn hoặc bằng `validTo` yêu cầu. |
| `OWNERSHIP_HAS_ACTIVE_BILLING_RESPONSIBILITY` | `INVALID_STATE` | `409 Conflict` | Còn kỳ chịu phí `OWNER` gắn với `ownershipId` vượt quá `validTo` đóng sở hữu. |
| `BILLING_RESPONSIBILITY_ALREADY_CLOSED` | `INVALID_STATE` | `409 Conflict` | Kỳ chịu phí đã kết thúc sớm hơn hoặc bằng `validTo` yêu cầu. |
| `NO_ACTIVE_OWNERSHIP_TO_TRANSFER` | `INVALID_STATE` | `409 Conflict` | Căn chưa có chủ sở hữu đang hiệu lực tại `transferDate`. |
| `ONLY_DRAFT_UNIT_CAN_BE_DELETED` | `ONLY_DRAFT_UNIT_CAN_BE_DELETED` | `409 Conflict` | Cố xóa căn hộ đã ở trạng thái `ACTIVE`. |
| `UNIT_IN_USE` | `UNIT_IN_USE` | `409 Conflict` | Xóa căn `DRAFT` đang được dữ liệu khác tham chiếu. |
| `UNIT_CONSTRAINT` | `UNIT_CONSTRAINT` | `409 Conflict` | Dữ liệu căn hộ vi phạm ràng buộc toàn vẹn hệ thống. |
| `BUILDING_TENANT_CONFLICT` | `BUILDING_TENANT_CONFLICT` | `409 Conflict` | Ghi nhận sở hữu chồng lấn với giai đoạn căn đang là `BUILDING_TENANT`. |
| `OWNERSHIP_SHARE_EXCEEDS_100` | `OWNERSHIP_SHARE_EXCEEDS_100` | `409 Conflict` | Tổng tỷ lệ `sharePercentage` tại một mốc biên vượt quá `100.00%`. |
| `OWNERSHIP_MISMATCH` | `OWNERSHIP_MISMATCH` | `409 Conflict` | `ownershipId` không thuộc đúng cặp `(unitId, responsiblePersonId)`. |
| `RESPONSIBILITY_OUTSIDE_OWNERSHIP` | `RESPONSIBILITY_OUTSIDE_OWNERSHIP` | `409 Conflict` | Khoảng `[validFrom, validTo)` của kỳ chịu phí vượt ngoài khoảng sở hữu tương ứng. |
| `UNIT_HAS_OWNER_IN_PERIOD` | `UNIT_HAS_OWNER_IN_PERIOD` | `409 Conflict` | Gán `BUILDING_TENANT` trong khoảng căn đã có chủ sở hữu. |
| `INVALID_TRANSFER_DATE` | `INVALID_TRANSFER_DATE` | `409 Conflict` | `transferDate <= validFrom` của một bản ghi sở hữu hoặc chịu phí đã có trên căn. |
