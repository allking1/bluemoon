# Property API — BM-006 (Unit) & BM-007 (Ownership & Billing Responsibility)

**Trạng thái:** Đang hoàn thiện theo code nhánh `residency` (lưu ý tạm trước PR `S-2`: `BusinessException` hiện trả `422` với khóa `errorCode`, sau `S-2` chuẩn hóa về `400` kèm khóa `code`).

**Phạm vi:**
- **BM-006:** Quản lý tài sản/căn hộ (`unit`): tạo nháp (`DRAFT`), tra cứu/lọc có phân trang, sửa nháp hoặc sửa vị trí (`unitCode`, `floorNumber`) khi đã `ACTIVE`, xóa cứng khi còn `DRAFT`, kích hoạt (`ACTIVE`), và cung cấp contract đọc tóm tắt cho module khác.
- **BM-007:** Quản lý quan hệ sở hữu (`unit_ownership` — hỗ trợ đồng sở hữu, tỷ lệ có thể `null`), đại diện chịu phí / `BUILDING_TENANT` (`billing_responsibility`), đóng kỳ ngoài luồng chuyển nhượng (`POST .../close`), chuyển nhượng quyền sở hữu theo ngày (`POST /api/v1/units/{unitId}/ownerships/transfer`), và cung cấp snapshot đối tượng chịu phí ngày `01` của kỳ cho `billing`.

**Base path:** `/api/v1/units`. Request/response JSON dùng `camelCase`. Thời điểm thao tác trả về theo UTC dạng ISO-8601 (`Instant`), khoảng hiệu lực dùng `LocalDate` theo quy ước nửa mở `[validFrom, validTo)` tại múi giờ nghiệp vụ `Asia/Ho_Chi_Minh`. Không seed danh sách căn hộ thật.

---

## 1. Phân quyền

Identity/Security tạo `UserPrincipal` từ account và role tin cậy trong JWT; module `property` lấy `accountId` từ principal qua `PropertyActor` (`SecurityPropertyActor`), kiểm tra trạng thái tài khoản `ACTIVE` và role tương ứng:

| Nhóm thao tác | Endpoint | Quyền yêu cầu |
|---|---|---|
| Xem / tìm kiếm tài sản, sở hữu, người chịu phí | `GET /api/v1/units`<br>`GET /api/v1/units/{id}`<br>`GET /api/v1/units/{unitId}/ownerships`<br>`GET /api/v1/units/{unitId}/ownerships/{ownershipId}`<br>`GET /api/v1/units/{unitId}/billing-responsibilities`<br>`GET /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}` | Account `ACTIVE` có `ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT` |
| Tạo / sửa / xóa nháp / kích hoạt tài sản | `POST /api/v1/units`<br>`PUT /api/v1/units/{id}`<br>`DELETE /api/v1/units/{id}`<br>`POST /api/v1/units/{id}/activate` | Account `ACTIVE` có `ROLE_MANAGER` |
| Ghi nhận / đóng kỳ / chuyển nhượng sở hữu & người chịu phí | `POST /api/v1/units/{unitId}/ownerships`<br>`POST /api/v1/units/{unitId}/ownerships/{ownershipId}/close`<br>`POST /api/v1/units/{unitId}/ownerships/transfer`<br>`POST /api/v1/units/{unitId}/billing-responsibilities`<br>`POST /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}/close` | Account `ACTIVE` có `ROLE_MANAGER` |

---

## 2. BM-006 — Quản lý Tài sản / Căn hộ (`Unit`)

### 2.1. Dữ liệu Request / Response

Request dùng cho `POST /api/v1/units` (`SaveDraftUnitRequest`):

```json
{
  "unitCode": "A-101",
  "floorNumber": 1,
  "unitType": "APARTMENT",
  "billableAreaM2": 75.50
}
```

Request dùng cho `PUT /api/v1/units/{id}` (`UpdateUnitRequest`, kèm optimistic `version`):

```json
{
  "unitCode": "A-101",
  "floorNumber": 1,
  "unitType": "APARTMENT",
  "billableAreaM2": 75.50,
  "version": 0
}
```

| Trường | Quy tắc |
|---|---|
| `unitCode` | Bắt buộc, không trắng, tối đa 40 ký tự, chỉ gồm chữ/số/`-`/`_` (`^[A-Z0-9_-]{1,40}$` sau `trim()` + `toUpperCase(Locale.ROOT)`). Mã sau chuẩn hóa phải duy nhất (`uq_unit_code`). |
| `floorNumber` | Bắt buộc, kiểu `Short`, trong khoảng `-5..200`. |
| `unitType` | Bắt buộc: `APARTMENT`, `PENTHOUSE`, `KIOSK` (theo L-01). |
| `billableAreaM2` | Có thể `null` khi `DRAFT`; nếu có phải `> 0`, tối đa 10 chữ số phần nguyên và 2 chữ số thập phân. Khi kích hoạt sang `ACTIVE` bắt buộc phải có `billableAreaM2 > 0`. |
| `version` | Bắt buộc ở `UpdateUnitRequest` (`>= 0`); nếu không khớp `version` hiện tại trả `409 UNIT_VERSION_CONFLICT`. |

Response (`UnitResponse`):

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

### 2.2. Danh sách Endpoint BM-006

| Method & Path | Request | Thành công | Quy tắc nghiệp vụ |
|---|---|---|---|
| `POST /api/v1/units` | `SaveDraftUnitRequest` | `201 Created`, `UnitResponse`, header `Location: /api/v1/units/{id}` | Tạo unit ở trạng thái `DRAFT`; `billableAreaM2` có thể `null`. |
| `GET /api/v1/units/{id}` | Không có body | `200 OK`, `UnitResponse` | Xem chi tiết căn `DRAFT` hoặc `ACTIVE`. |
| `GET /api/v1/units` | Query: `unitCode`, `floorNumber`, `unitType`, `status`, `page` (mặc định `0`), `size` (mặc định `20`, `1..100`) | `200 OK`, `PageResponse<UnitResponse>` | Lọc theo mã căn (chứa chuỗi, không phân biệt hoa thường, escape `%`, `_`, `\`), tầng, loại căn, trạng thái; sắp xếp theo `id` tăng dần. |
| `PUT /api/v1/units/{id}` | `UpdateUnitRequest` | `200 OK`, `UnitResponse` | Bắt buộc khớp `version` (lệch trả `409 UNIT_VERSION_CONFLICT`). Khi `DRAFT`: sửa toàn bộ trường. Khi `ACTIVE`: chỉ được sửa `unitCode` và `floorNumber` (nhập nhầm); nếu đổi `unitType` hoặc `billableAreaM2` trả `409 ACTIVE_UNIT_FIELDS_IMMUTABLE`. |
| `DELETE /api/v1/units/{id}` | Không có body | `204 No Content` | Chỉ xóa thật (`DELETE`) khi căn còn `DRAFT`; nếu `ACTIVE` trả `409 ONLY_DRAFT_UNIT_CAN_BE_DELETED`; nếu đang có tham chiếu khóa ngoại trả `409 UNIT_IN_USE`. |
| `POST /api/v1/units/{id}/activate` | Không có body | `200 OK`, `UnitResponse` | Chỉ căn `DRAFT` đã có `billableAreaM2 > 0` mới kích hoạt được; trái lại trả `409 UNIT_CANNOT_ACTIVATE`. |

---

## 3. BM-007 — Sở hữu, Đại diện chịu phí & Chuyển nhượng

Quy ước khoảng ngày hiệu lực chung (O-06):
- Dùng khoảng nửa mở **`[validFrom, validTo)`** (`validTo = null` là còn hiệu lực). `validFrom`, `validTo` (khi đóng kỳ) và `transferDate` không được ở tương lai so với ngày hiện tại theo `Asia/Ho_Chi_Minh`.
- Một bản ghi có hiệu lực tại ngày `d` khi: `validFrom <= d` và `(validTo IS NULL OR validTo > d)`.
- Hai khoảng `[from1, to1)` và `[from2, to2)` giao nhau khi: `(to2 IS NULL OR from1 < to2) AND (to1 IS NULL OR to1 > from2)`.
- **Không phân trang danh sách lịch sử trên một căn:** số lượng bản ghi sở hữu/người chịu phí gắn với một căn hộ trong toàn vòng đời rất nhỏ, contract chấp nhận trả toàn bộ `List` cho một căn theo thứ tự `validFrom DESC, id DESC`.

Mẫu `UnitOwnershipResponse`:
```json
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
```

Mẫu `BillingResponsibilityResponse`:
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

### 3.1. BM-007a — Ghi nhận, Xem & Đóng Sở hữu (`unit_ownership`)

- **Ghi nhận chủ sở hữu:** `POST /api/v1/units/{unitId}/ownerships` (`201 Created`, header `Location: /api/v1/units/{unitId}/ownerships/{ownershipId}`)
  ```json
  {
    "ownerPersonId": 101,
    "sharePercentage": 60.00,
    "validFrom": "2026-01-01",
    "validTo": null
  }
  ```
  - Căn phải ở trạng thái `ACTIVE`; `ownerPersonId` phải tồn tại trong `identity`.
  - Hỗ trợ đồng sở hữu nhiều `Person` trong cùng kỳ; `sharePercentage` có thể `null` (theo L-02 không bịa tỷ lệ còn thiếu). Nếu có truyền, tổng các tỷ lệ `!= null` tại **từng mốc biên thay đổi tập sở hữu hiệu lực** trong `[validFrom, validTo)` không vượt quá `100.00%`.
  - Không cho phép cùng một `Person` có 2 dòng sở hữu chồng lấn ngày trên cùng căn (`409 OWNERSHIP_OVERLAP`).
  - Không cho phép thêm sở hữu chồng lấn với giai đoạn căn đang có `BUILDING_TENANT` (`409 BUILDING_TENANT_CONFLICT`, theo L-03).

- **Xem chủ sở hữu:**
  - `GET /api/v1/units/{unitId}/ownerships?effectiveOn=YYYY-MM-DD` (`200 OK`, `List<UnitOwnershipResponse>`): khi truyền `effectiveOn`, trả các bản ghi hiệu lực tại ngày `effectiveOn` (`validFrom ASC, id ASC`); khi không truyền `effectiveOn`, trả toàn bộ lịch sử sở hữu của căn (`validFrom DESC, id DESC`).
  - `GET /api/v1/units/{unitId}/ownerships/{ownershipId}` (`200 OK`, `UnitOwnershipResponse`): xem chi tiết một bản ghi sở hữu gắn với căn.

- **Đóng kỳ sở hữu ngoài chuyển nhượng:** `POST /api/v1/units/{unitId}/ownerships/{ownershipId}/close` (`200 OK`, body `ClosePeriodRequest {"validTo":"YYYY-MM-DD"}`)
  - Cập nhật `validTo` (`validFrom < validTo <= today`), lưu `closedByAccountId`, `closedAt`. Nếu đã đóng sớm hơn hoặc bằng `validTo` trả `409 OWNERSHIP_ALREADY_CLOSED`; nếu còn kỳ chịu phí `OWNER` gắn với `ownershipId` kéo dài sau `validTo` trả `409 OWNERSHIP_HAS_ACTIVE_BILLING_RESPONSIBILITY`.

### 3.2. BM-007b — Đại diện chịu phí, `BUILDING_TENANT` & Đóng kỳ (`billing_responsibility`)

- **Gán người chịu phí:** `POST /api/v1/units/{unitId}/billing-responsibilities` (`201 Created`, header `Location: /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}`)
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
  - Tại mọi ngày `d`, mỗi căn chỉ có **tối đa 01** `billing_responsibility` hiệu lực (`409 BILLING_RESPONSIBILITY_OVERLAP` nếu chồng lấn).
  - Nếu `responsibilityType = OWNER`:
    - Bắt buộc có `ownershipId` của đúng `(unitId, responsiblePersonId)` (`OWNERSHIP_ID_REQUIRED` / `OWNERSHIP_MISMATCH`).
    - Khoảng `[validFrom, validTo)` của `billing_responsibility` phải nằm gọn trong `[validFrom, validTo)` của `unit_ownership` (`409 RESPONSIBILITY_OUTSIDE_OWNERSHIP`).
  - Nếu `responsibilityType = BUILDING_TENANT`:
    - `ownershipId` phải là `null` (`BUILDING_TENANT_FORBIDS_OWNERSHIP`).
    - Bắt buộc có `evidenceRef` không rỗng (`EVIDENCE_REQUIRED`).
    - Căn **không được có bất kỳ `unit_ownership` nào giao với khoảng `[validFrom, validTo)`** (`409 UNIT_HAS_OWNER_IN_PERIOD` theo L-03).

- **Xem người chịu phí:**
  - `GET /api/v1/units/{unitId}/billing-responsibilities?effectiveOn=YYYY-MM-DD` (`200 OK`, `List<BillingResponsibilityResponse>`): khi truyền `effectiveOn`, trả bản ghi đang hiệu lực tại ngày `effectiveOn` (tối đa 1 phần tử); khi không truyền `effectiveOn`, trả toàn bộ lịch sử (`validFrom DESC, id DESC`).
  - `GET /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}` (`200 OK`, `BillingResponsibilityResponse`): xem chi tiết một kỳ chịu phí gắn với căn.

- **Đóng kỳ chịu phí (đổi đại diện đồng sở hữu hoặc kết thúc `BUILDING_TENANT` trước khi bán căn):**
  - `POST /api/v1/units/{unitId}/billing-responsibilities/{responsibilityId}/close` (`200 OK`, body `ClosePeriodRequest {"validTo":"YYYY-MM-DD"}`) -> lưu `validTo`, `closedByAccountId`, `closedAt`; nếu đã kết thúc sớm hơn hoặc bằng `validTo` trả `409 BILLING_RESPONSIBILITY_ALREADY_CLOSED`.

### 3.3. BM-007c — Chuyển nhượng quyền sở hữu giữ lịch sử

- **Thực hiện chuyển nhượng:** `POST /api/v1/units/{unitId}/ownerships/transfer` (`200 OK`, `List<UnitOwnershipResponse>`)
  ```json
  {
    "transferDate": "2026-05-15",
    "newOwners": [
      { "ownerPersonId": 202, "sharePercentage": 100.00 }
    ],
    "billingResponsiblePersonId": 202,
    "billingEvidenceRef": "HD-CN-2026-05"
  }
  ```
  - Thực hiện nguyên tử trong 01 `@Transactional` với `units.lockById(unitId)`:
    1. Phải có ít nhất một chủ sở hữu đang hiệu lực tại `transferDate` (`409 NO_ACTIVE_OWNERSHIP_TO_TRANSFER`); mọi bản ghi `unit_ownership` **và mọi bản ghi `billing_responsibility`** trên căn phải có `validFrom < transferDate` (`409 INVALID_TRANSFER_DATE`).
    2. Đóng bản ghi `billing_responsibility` đang hiệu lực tại `transferDate` (nếu có) bằng `validTo = transferDate`, ghi `closedByAccountId`, `closedAt`, và `saveAndFlush`.
    3. Đóng toàn bộ bản ghi `unit_ownership` cũ đang hiệu lực tại `transferDate` bằng `validTo = transferDate`, ghi `closedByAccountId`, `closedAt`, và `saveAllAndFlush` trước khi tạo mới (giữ nguyên lịch sử, không ghi đè).
    4. Tạo các dòng `unit_ownership` mới có `validFrom = transferDate`, `validTo = null`.
    5. Nếu truyền `billingResponsiblePersonId` (phải thuộc danh sách `newOwners`), tự động mở luôn bản ghi `billing_responsibility` (`OWNER`) từ `transferDate`. Nếu **không** truyền `billingResponsiblePersonId`: kỳ chịu phí cũ vẫn bị đóng tại `transferDate` và từ `transferDate` căn tạm chưa có người chịu phí cho tới khi được gán sau.
  - *Lưu ý về chuyển nhượng một phần giữa các đồng sở hữu:* API đóng toàn bộ tập chủ cũ đang mở tại `transferDate`; các đồng sở hữu tiếp tục ở lại phải được gửi lại trong `newOwners`.

---

## 4. Contract Công khai cho Module Khác (`residency`, `billing`)
Các module khác chỉ gọi qua package công khai `property.api` (phần BM-007d hiện gọi qua `UnitOwnershipService`; không gọi qua `UnitRepository` nội bộ, không kiểm tra role HTTP bên trong):
1. **`com.project.bluemoon.property.api.UnitLookup.findSummary(long unitId)` -> `UnitSummary`**
   - Trả `(id, unitCode, unitType, billableAreaM2, status)` với `UnitType` / `UnitStatus` thuộc `property.api` cho `residency` và `billing`.
   - *Chuyển tiếp:* `UnitService.findSummary(long unitId)` -> `UnitSummaryResponse` đã đánh dấu `@Deprecated(forRemoval = true)`, chỉ giữ tạm trong lúc `residency` đổi import sang `property.api`.
2. **`UnitOwnershipService.findBillingRecipientForMonth(long unitId, YearMonth billingMonth)` / `findBillingRecipientAt(long unitId, LocalDate effectiveDate)` -> `Optional<BillingRecipientSnapshot>` (BM-007d)**
   - Lấy mốc `billingMonth.atDay(1)` (ngày `01` của kỳ tháng theo L-04, không prorate chuyển nhượng giữa tháng).
   - Trả snapshot gồm `(unitId, unitCode, unitType, billableAreaM2, responsibilityId, responsiblePersonId, responsibilityType, ownershipId, validFrom, validTo)` khi căn đang `ACTIVE` và có đúng 1 `billing_responsibility` hiệu lực tại ngày `01`.
---

## 5. Bảng Mã Lỗi (`PropertyErrors` & `ProblemDetail`)

Toàn bộ lỗi được xử lý tập trung qua `GlobalExceptionHandler` trả `ProblemDetail` (RFC 7807/9457). *(Lưu ý chuyển tiếp: trước PR `S-2`, `BusinessException` trả `422` với khóa `errorCode`, sau `S-2` trả `400` với khóa `code`; `ConflictException` trả `409`; `ResourceNotFoundException` trả `404`.)*

| Tình huống | Ngoại lệ | `code` |
|---|---|---|
| Dữ liệu đầu vào vi phạm Bean Validation (`@Valid`) | `MethodArgumentNotValidException` (`400`) | `VALIDATION_ERROR` (sau `S-2`) |
| `page < 0` hoặc `size` ngoài `1..100` | `BusinessException` | `INVALID_PAGE` |
<<<<<<< HEAD
| `validFrom`, `validTo` (khi đóng kỳ) hoặc `transferDate` ở tương lai (`> today` tại `Asia/Ho_Chi_Minh`) | `BusinessException` | `EFFECTIVE_DATE_IN_FUTURE` |
=======
| `unitCode` rỗng hoặc ngoài `[A-Z0-9_-]{1,40}` sau chuẩn hóa | `BusinessException` | `UNIT_CODE_INVALID` |
| Ngày bắt đầu `validFrom` hoặc `transferDate` ở tương lai (`> today` tại `Asia/Ho_Chi_Minh`) | `BusinessException` | `EFFECTIVE_DATE_IN_FUTURE` |
>>>>>>> origin/fix/property-bm006-hardening
| Khoảng ngày hiệu lực `validTo <= validFrom` | `BusinessException` | `INVALID_EFFECTIVE_PERIOD` |
| Trùng `ownerPersonId` trong danh sách `newOwners` hoặc đại diện không thuộc `newOwners` | `BusinessException` | `DUPLICATE_NEW_OWNER` / `BILLING_REPRESENTATIVE_NOT_IN_NEW_OWNERS` |
| `OWNER` thiếu `ownershipId` hoặc `BUILDING_TENANT` truyền `ownershipId` / thiếu `evidenceRef` | `BusinessException` | `OWNERSHIP_ID_REQUIRED` / `BUILDING_TENANT_FORBIDS_OWNERSHIP` / `EVIDENCE_REQUIRED` |
| Không tìm thấy `Unit`, `Person`, `UnitOwnership` hoặc `BillingResponsibility` | `ResourceNotFoundException` (`404`) | `NOT_FOUND` (sau `S-2`) |
| Mã `unitCode` đã tồn tại (`uq_unit_code`) | `ConflictException` (`409`) | `UNIT_CODE_ALREADY_EXISTS` |
| Sửa `unitType` hoặc `billableAreaM2` khi unit đã `ACTIVE` | `ConflictException` (`409`) | `ACTIVE_UNIT_FIELDS_IMMUTABLE` |
| Xóa unit đã `ACTIVE` | `ConflictException` (`409`) | `ONLY_DRAFT_UNIT_CAN_BE_DELETED` |
| Kích hoạt unit không ở trạng thái `DRAFT` hoặc chưa có diện tích | `ConflictException` (`409`) | `UNIT_CANNOT_ACTIVATE` |
<<<<<<< HEAD
| Ghi nhận / đóng sở hữu hoặc người chịu phí cho unit chưa `ACTIVE` | `ConflictException` (`409`) | `UNIT_NOT_ACTIVE` |
| Tổng `sharePercentage` tại mốc biên vượt quá `100.00%` | `ConflictException` (`409`) | `OWNERSHIP_SHARE_EXCEEDS_100` |
=======
| `version` gửi khi `PUT` không khớp `version` hiện tại của `Unit` | `ConflictException` (`409`) | `UNIT_VERSION_CONFLICT` |
| Xóa `DRAFT` unit đang được bản ghi khác tham chiếu (FK) | `ConflictException` (`409`) | `UNIT_IN_USE` |
| Vi phạm ràng buộc DB khác trên bảng `unit` | `ConflictException` (`409`) | `UNIT_CONSTRAINT` |
| Ghi nhận sở hữu / người chịu phí cho unit chưa `ACTIVE` | `ConflictException` (`409`) | `UNIT_NOT_ACTIVE` |
| Tổng `sharePercentage` vượt quá `100.00%` | `ConflictException` (`409`) | `OWNERSHIP_SHARE_EXCEEDS_100` |
>>>>>>> origin/fix/property-bm006-hardening
| Trùng/chồng lấn khoảng sở hữu hoặc khoảng chịu phí | `ConflictException` (`409`) | `OWNERSHIP_OVERLAP` / `BILLING_RESPONSIBILITY_OVERLAP` |
| Sở hữu chồng lấn với `BUILDING_TENANT` hoặc ngược lại | `ConflictException` (`409`) | `BUILDING_TENANT_CONFLICT` / `UNIT_HAS_OWNER_IN_PERIOD` |
| Khoảng chịu phí `OWNER` vượt ngoài khoảng sở hữu hoặc không khớp chủ | `ConflictException` (`409`) | `RESPONSIBILITY_OUTSIDE_OWNERSHIP` / `OWNERSHIP_MISMATCH` |
| Đóng sở hữu còn kỳ chịu phí `OWNER` vượt quá `validTo`, hoặc đóng kỳ đã kết thúc sớm hơn/bằng `validTo` | `ConflictException` (`409`) | `OWNERSHIP_HAS_ACTIVE_BILLING_RESPONSIBILITY` / `OWNERSHIP_ALREADY_CLOSED` / `BILLING_RESPONSIBILITY_ALREADY_CLOSED` |
| Chuyển nhượng khi chưa có chủ hiện tại hoặc `transferDate <= validFrom` của bất kỳ sở hữu/kỳ chịu phí nào trên căn | `ConflictException` (`409`) | `NO_ACTIVE_OWNERSHIP_TO_TRANSFER` / `INVALID_TRANSFER_DATE` |
