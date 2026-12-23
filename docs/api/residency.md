# Residency API

Module Residency quản lý hộ gia đình, thành viên hộ (BM-008) và căn ở chính của hộ (BM-009).

**Quy ước chung:**
- **Base path:** `/api/v1`
- **Ngày hiệu lực:** `LocalDate` (`YYYY-MM-DD`), khoảng nửa mở `[validFrom, validTo)` (`validTo = null` là đang mở). "Hôm nay" tính theo múi giờ `Asia/Ho_Chi_Minh`.
- **Thời điểm ghi nhận:** UTC ISO-8601 (`Instant`, ví dụ `2026-11-11T08:00:00Z`).
- **Quyền truy cập:** Toàn bộ API yêu cầu `Authorization: Bearer <access-token>` của tài khoản ở trạng thái `ACTIVE`. API ghi (`POST`) yêu cầu role `MANAGER`; API đọc quản trị (`GET`) cho phép `MANAGER` hoặc `ACCOUNTANT`; API tự phục vụ `GET /api/v1/households/my` dành cho tài khoản `ACTIVE` có role `USER` (tự xác định `personId` từ token). Tài khoản chưa đăng nhập trả `401`; thiếu quyền (`ADMIN`, hoặc sai role) hoặc chưa `ACTIVE` trả `403`.

## Cấu trúc lỗi `ProblemDetail`

Mọi response lỗi được `GlobalExceptionHandler` dùng chung trả về với `Content-Type: application/problem+json`.

### Ý nghĩa các trường lỗi

- `status`, `title`, `timestamp`: HTTP status code, tiêu đề chuẩn và thời điểm phát sinh lỗi (UTC).
- `detail`: Mô tả ngắn gọn bằng văn bản.
  - Các lỗi do handler dùng chung xử lý trực tiếp (`VALIDATION_FAILED`, `INVALID_REQUEST_BODY`, `TYPE_MISMATCH`, `DUPLICATE_RESOURCE`, `CONCURRENCY_CONFLICT`) dùng thông điệp tiếng Việt an toàn.
  - Các lỗi nghiệp vụ do Residency ném (`ConflictException`, `BusinessException`, `ResourceNotFoundException` của hộ/thành viên/cư trú) dùng thông điệp tiếng Anh. Các lỗi `404` đi qua `identity`/`property` (`Person`, `Unit`) trả `detail` tiếng Việt theo module sở hữu.
  - Response gửi client **không bao giờ** chứa thông báo gốc từ DB, tên bảng/cột/ràng buộc, câu SQL hay stack trace.
- `errors`: Object `Map<String, String>` ánh xạ `<tên trường>: <thông báo validation>`, **chỉ có** khi gặp lỗi Bean Validation (`400 VALIDATION_FAILED`).
- `code` và `errorCode`:
  - Với `400` (`VALIDATION_FAILED`, `INVALID_REQUEST_BODY`, `TYPE_MISMATCH`), `404` (`NOT_FOUND`) và `422` (`INVALID_PAGE`), `code` và `errorCode` giống nhau.
  - Với `409 Conflict`, `errorCode` luôn giữ mã lỗi cụ thể, còn `code` có thể được `GlobalExceptionHandler` gom về nhóm lỗi tổng quát:
    - `DUPLICATE_RESOURCE`: các mã kết thúc bằng `_EXISTS`, `_ALREADY_EXISTS`, `_OVERLAP` (ví dụ `HOUSEHOLD_CODE_EXISTS`, `PERSON_MEMBERSHIP_OVERLAP`, `HOUSEHOLD_OCCUPANCY_OVERLAP`, `UNIT_OCCUPANCY_OVERLAP`, `OCCUPANCY_OVERLAP`), hoặc lỗi ràng buộc toàn vẹn DB chưa phân loại rơi vào handler dùng chung (`code` và `errorCode` đều là `DUPLICATE_RESOURCE`).
    - `INVALID_STATE`: các mã chứa `STATE`, `STATUS`, `ACTIVE`, `ELIGIBLE`, `CLOSED`, `ENDED`, `TRANSITION`, `LOCKED` (trong Residency gồm `HOUSEHOLD_CLOSED`, `MEMBERSHIP_ALREADY_ENDED`, `UNIT_NOT_RESIDENTIAL_ACTIVE`).
    - Các mã `409` còn lại của Residency (ví dụ `CANCELLATION_CONFLICTS_MEMBERSHIP`, `HOUSEHOLD_STILL_OCCUPIED`, `HOUSEHOLD_CONSTRAINT`, `OCCUPANCY_CONSTRAINT`) giữ `code` bằng đúng `errorCode`.
  - Frontend nên đọc `const errorKey = err.errorCode ?? err.code;` để hiển thị thông báo tiếng Việt tương ứng.
  - Với `401 Unauthorized` và `403 Forbidden`, handler bảo mật dùng chung chỉ trả `type`, `title`, `status`, `detail`, `timestamp` (không có `code`/`errorCode`).

### Ví dụ JSON `ProblemDetail`

**1. Lỗi validation DTO (`400 Bad Request` — `VALIDATION_FAILED`):**

```json
{
  "type": "about:blank",
  "title": "Validation Failed",
  "status": 400,
  "detail": "Dữ liệu yêu cầu không hợp lệ",
  "code": "VALIDATION_FAILED",
  "errorCode": "VALIDATION_FAILED",
  "timestamp": "2026-11-11T08:00:00Z",
  "errors": {
    "householdCode": "must not be blank",
    "headPersonId": "must be greater than 0"
  }
}
```

**2. Lỗi body JSON hỏng hoặc sai định dạng ngày (`400 Bad Request` — `INVALID_REQUEST_BODY`):**

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Định dạng dữ liệu yêu cầu không hợp lệ",
  "code": "INVALID_REQUEST_BODY",
  "errorCode": "INVALID_REQUEST_BODY",
  "timestamp": "2026-11-11T08:00:00Z"
}
```

**3. Lỗi tham số path/query sai kiểu (`400 Bad Request` — `TYPE_MISMATCH`):**

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Tham số yêu cầu không đúng kiểu dữ liệu",
  "code": "TYPE_MISMATCH",
  "errorCode": "TYPE_MISMATCH",
  "timestamp": "2026-11-11T08:00:00Z"
}
```

**4. Lỗi nghiệp vụ có nhóm lỗi `code` khác `errorCode` (`409 Conflict` — `UNIT_OCCUPANCY_OVERLAP`):**

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "Unit already has an overlapping occupancy period",
  "code": "DUPLICATE_RESOURCE",
  "errorCode": "UNIT_OCCUPANCY_OVERLAP",
  "timestamp": "2026-11-11T08:00:00Z"
}
```

**5. Lỗi ràng buộc DB chưa xác định nguyên nhân cụ thể (`409 Conflict` — `DUPLICATE_RESOURCE`):**

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "Dữ liệu bị trùng lặp hoặc vi phạm ràng buộc toàn vẹn dữ liệu",
  "code": "DUPLICATE_RESOURCE",
  "errorCode": "DUPLICATE_RESOURCE",
  "timestamp": "2026-11-11T08:00:00Z"
}
```

**6. Lỗi phân trang ngoài giới hạn (`422 Unprocessable Entity` — `INVALID_PAGE`):**

```json
{
  "type": "about:blank",
  "title": "Violation",
  "status": 422,
  "detail": "Page or size is invalid",
  "code": "INVALID_PAGE",
  "errorCode": "INVALID_PAGE",
  "timestamp": "2026-11-11T08:00:00Z"
}
```

---

## BM-008 — Quản lý hộ và thành viên

### Tạo hộ với chủ hộ ban đầu

- **Method/path:** `POST /api/v1/households`
- **Quyền:** account `ACTIVE` có role `MANAGER`; account và role lấy từ access token, không nhận từ body.
- **Request:**

```json
{
  "householdCode": "H-001",
  "headPersonId": 15,
  "validFrom": "2026-11-11"
}
```

`householdCode` không được trắng (`@NotBlank`), tối đa 40 ký tự (`@Size(max=40)`); hệ thống bỏ khoảng trắng đầu/cuối trước khi lưu. `headPersonId` phải dương (`@NotNull @Positive`) và tham chiếu Person hiện có. `validFrom` (`@NotNull`) là ngày bắt đầu hiệu lực của chủ hộ, lưu theo khoảng `[validFrom, validTo)`; API này tạo quan hệ đang mở (`validTo = null`). Theo quyết định BM-008 đã xác nhận, `validFrom` được phép là ngày quá khứ hoặc tương lai.

- **Response `201 Created`:**

```json
{
  "householdId": 7,
  "householdCode": "H-001",
  "status": "ACTIVE",
  "headMembershipId": 12,
  "headPersonId": 15,
  "validFrom": "2026-11-11",
  "closedOn": null,
  "createdAt": "2026-11-11T08:00:00Z"
}
```

- **Lỗi:**
  - `400 VALIDATION_FAILED` (kèm `errors`) hoặc `400 INVALID_REQUEST_BODY` (JSON hỏng, ngày không parse được, sai kiểu trường body).
  - `401` khi chưa xác thực; `403` khi account không `ACTIVE` hoặc thiếu `MANAGER`.
  - `404 NOT_FOUND` khi Person không tồn tại.
  - `409 HOUSEHOLD_CODE_EXISTS` (`code: "DUPLICATE_RESOURCE"`) khi mã hộ đã có.
  - `409 PERSON_MEMBERSHIP_OVERLAP` (`code: "DUPLICATE_RESOURCE"`) khi Person đã thuộc một hộ ở khoảng chồng lấn.
  - `409 HOUSEHOLD_CONSTRAINT` nếu constraint DB phát hiện xung đột đồng thời hoặc tham chiếu thay đổi trong lúc ghi.
- **Tính nguyên tử:** hộ và membership `HEAD` được lưu trong cùng transaction; nếu một bước lỗi thì cả hai không được giữ lại.

### Xem hộ và thành viên

- **Quyền:** account `ACTIVE` có role `MANAGER` hoặc `ACCOUNTANT` cho các API đọc (`GET`); quyền lấy từ access token.
- **`GET /api/v1/households?householdCode=&status=&page=0&size=20`:** tìm kiếm/liệt kê danh sách hộ theo mã hộ (không phân biệt hoa thường, chứa chuỗi, bỏ khoảng trắng đầu/cuối) và trạng thái (`ACTIVE`/`CLOSED`), sắp theo `householdId` tăng dần. `page` từ 0, `size` từ 1 đến 100; mặc định 20. Response `200` là trang `items` (`HouseholdResponse`) cùng `page`, `size`, `totalElements`, `totalPages`.
  - Lỗi: `400 TYPE_MISMATCH` (`status`, `page`, `size` sai kiểu/enum); `401`/`403`; `422 INVALID_PAGE` (`page`/`size` ngoài giới hạn).
- **`GET /api/v1/households/{householdId}`:** trả `200` với cấu trúc `HouseholdResponse` như khi tạo hộ. Các trường `headMembershipId`, `headPersonId`, `validFrom` mô tả HEAD có hiệu lực hôm nay theo `Asia/Ho_Chi_Minh`; nếu hộ chưa bắt đầu, trả HEAD sắp có hiệu lực đầu tiên. `closedOn` là `null` khi `ACTIVE`; hộ `CLOSED` có ngày đóng cụ thể và các trường chủ hộ bằng `null`.
  - Lỗi: `400 TYPE_MISMATCH` (`householdId` không phải số nguyên hợp lệ); `401`/`403`; `404 NOT_FOUND` nếu không có hộ.
- **`GET /api/v1/households/{householdId}/memberships?page=0&size=20`:** trả lịch sử membership của hộ, sắp theo `validFrom` rồi `membershipId` tăng dần. `page` từ 0, `size` từ 1 đến 100; mặc định 20. Response `200`:

```json
{
  "items": [
    {
      "membershipId": 12,
      "householdId": 7,
      "personId": 15,
      "role": "HEAD",
      "relationshipToHead": null,
      "validFrom": "2026-11-11",
      "validTo": null,
      "recordedAt": "2026-11-11T08:00:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

Danh sách chỉ trả ID Person, không nhân bản hồ sơ Identity. Hộ không tồn tại trả `404 NOT_FOUND`; `householdId`/`page`/`size` sai kiểu trả `400 TYPE_MISMATCH`; `page`/`size` ngoài giới hạn trả `422 INVALID_PAGE`. Tất cả các API đọc quản trị trên trả `401` khi chưa xác thực và `403` khi account không `ACTIVE` hoặc không có role `MANAGER`/`ACCOUNTANT`.

### Cư dân xem hộ gia đình hiện tại của mình (`GET /api/v1/households/my`)

- **Method/path:** `GET /api/v1/households/my`
- **Quyền:** account `ACTIVE` có role `USER` (bao gồm nhân viên kiêm role `USER` theo L-15). Hệ thống tự lấy `personId` từ access token, không nhận `householdId` hay `personId` từ client. `ADMIN`, `MANAGER`, `ACCOUNTANT` không có role `USER` hoặc account chưa `ACTIVE` trả `403`; chưa đăng nhập trả `401`.
- **Quy tắc nghiệp vụ:**
  - Mọi thành viên hiện tại (`HEAD` hoặc `MEMBER`) có membership hiệu lực **hôm nay** theo `Asia/Ho_Chi_Minh` (`validFrom <= today` và `validTo == null || validTo > today`) thuộc một hộ đang `ACTIVE` đều xem được thông tin hộ của mình, danh sách thành viên hiện tại của hộ (`HEAD` xếp đầu, kèm `fullName` tra cứu theo lô từ `identity.api.PersonDirectory`) và căn hộ đang cư trú hiệu lực hôm nay (nếu có, kèm `unitCode`, `unitType` từ `property.api.UnitLookup`).
  - Không trả về thành viên đã rời (`validTo <= today`), thành viên chưa tới ngày bắt đầu (`validFrom > today`), hay lịch sử cư trú đã kết thúc/chưa hiệu lực.
  - Nếu tài khoản chưa liên kết `Person`, chưa có membership hiệu lực hôm nay, đã rời hộ, hoặc hộ đã `CLOSED`, trả `200 OK` với `inHousehold = false` và các trường dữ liệu bằng `null` / danh sách rỗng `[]`.
- **Response `200 OK` (`MyHouseholdResponse` — khi thuộc hộ `ACTIVE`):**

```json
{
  "inHousehold": true,
  "household": {
    "householdId": 7,
    "householdCode": "H-001",
    "status": "ACTIVE",
    "headMembershipId": 12,
    "headPersonId": 15,
    "validFrom": "2026-11-11",
    "closedOn": null,
    "createdAt": "2026-11-11T08:00:00Z"
  },
  "myMembershipId": 18,
  "myRole": "MEMBER",
  "members": [
    {
      "membershipId": 12,
      "personId": 15,
      "fullName": "Nguyễn Văn A",
      "role": "HEAD",
      "relationshipToHead": null,
      "validFrom": "2026-11-11",
      "validTo": null
    },
    {
      "membershipId": 18,
      "personId": 22,
      "fullName": "Trần Thị B",
      "role": "MEMBER",
      "relationshipToHead": "Vợ",
      "validFrom": "2026-12-01",
      "validTo": null
    }
  ],
  "currentOccupancy": {
    "occupancyId": 9,
    "unitId": 4,
    "unitCode": "A-101",
    "unitType": "APARTMENT",
    "validFrom": "2026-11-11",
    "validTo": null
  }
}
```

- **Response `200 OK` (`MyHouseholdResponse` — khi chưa thuộc hộ hoặc hộ đã `CLOSED`):**

```json
{
  "inHousehold": false,
  "household": null,
  "myMembershipId": null,
  "myRole": null,
  "members": [],
  "currentOccupancy": null
}
```

- **Lỗi:** `401` khi chưa xác thực; `403` khi account không `ACTIVE` hoặc không có role `USER`.

### Thêm thành viên vào hộ

- **Method/path:** `POST /api/v1/households/{householdId}/memberships`
- **Quyền:** account `ACTIVE` có role `MANAGER`; actor và role `MEMBER` do server xác định.
- **Request:**

```json
{
  "personId": 18,
  "validFrom": "2026-12-01",
  "relationshipToHead": "Vợ"
}
```

`personId` phải dương (`@NotNull @Positive`) và tham chiếu Person hiện có. `validFrom` (`@NotNull`) được phép là ngày quá khứ hoặc tương lai, nhưng không được trước `validFrom` của chủ hộ đầu tiên; bằng ngày chủ hộ được phép. `relationshipToHead` là tùy chọn, tối đa 100 ký tự (`@Size(max=100)`); chuỗi rỗng/khoảng trắng được chuẩn hóa thành `null`. API tạo membership `MEMBER` đang mở (`validTo = null`). Hộ phải ở trạng thái `ACTIVE` và có chủ hộ đang mở. Một Person không được có khoảng membership hộ chính chồng lấn; không thể thêm lại chính chủ hộ như một thành viên.

- **Response `201 Created`:** một `HouseholdMembershipResponse` như phần tử trong danh sách phía trên, với `role = MEMBER` và `relationshipToHead` đã chuẩn hóa.
- **Lỗi:**
  - `400 TYPE_MISMATCH` (`householdId` sai kiểu), `400 VALIDATION_FAILED`, `400 INVALID_REQUEST_BODY`.
  - `401`/`403` theo quyền.
  - `404 NOT_FOUND` khi hộ hoặc Person không tồn tại.
  - `409 HOUSEHOLD_CLOSED` (`code: "INVALID_STATE"`) khi hộ đã đóng.
  - `409 HOUSEHOLD_HEAD_MISSING` khi hộ không có chủ hộ đang mở.
  - `409 MEMBER_BEFORE_HEAD` khi ngày bắt đầu thành viên trước ngày chủ hộ.
  - `409 PERSON_MEMBERSHIP_OVERLAP` (`code: "DUPLICATE_RESOURCE"`) khi Person đã có quan hệ hộ chính chồng lấn.
  - `409 HOUSEHOLD_CONSTRAINT` khi DB phát hiện xung đột đồng thời.

### Rời thành viên

- **Method/path:** `POST /api/v1/households/{householdId}/memberships/{membershipId}/leave`
- **Quyền:** account `ACTIVE` có role `MANAGER`; người ghi nhận lấy từ token.
- **Request:** `{ "validTo": "2026-12-01" }` (`validTo` `@NotNull`). `validTo` là ngày đầu tiên Person không còn là `MEMBER`; cho phép ngày quá khứ hoặc tương lai, nhưng phải sau `validFrom` của membership.
- **Response `200 OK`:** `HouseholdMembershipResponse` của bản ghi đã kết thúc, gồm `validTo` mới.
- **Lỗi:**
  - `400 TYPE_MISMATCH` (`householdId`/`membershipId` sai kiểu), `400 VALIDATION_FAILED`, `400 INVALID_REQUEST_BODY`.
  - `401`/`403` quyền.
  - `404 NOT_FOUND` hộ hoặc membership không thuộc hộ.
  - `409 HOUSEHOLD_CLOSED` (`code: "INVALID_STATE"`), `409 MEMBERSHIP_NOT_MEMBER`, `409 MEMBERSHIP_ALREADY_ENDED` (`code: "INVALID_STATE"`), `409 INVALID_MEMBERSHIP_END`. HEAD phải đổi chủ hộ trước khi rời.

### Đổi chủ hộ

- **Method/path:** `POST /api/v1/households/{householdId}/head-transfers`
- **Quyền:** account `ACTIVE` có role `MANAGER`.
- **Request:** `{ "newHeadMembershipId": 20, "transferDate": "2026-12-01" }` (`newHeadMembershipId` `@NotNull @Positive`, `transferDate` `@NotNull`). Chỉ chọn `MEMBER` đang mở của cùng hộ. `transferDate` được phép ở quá khứ hoặc tương lai, phải sau `validFrom` của `HEAD` hiện tại và `MEMBER` được chọn.
- **Response `200 OK`:** `HouseholdChangeResponse` của lần đổi, gồm `changeId`, `type = HEAD_TRANSFER`, `effectiveOn`, ID/Person của hai membership gốc, người và thời điểm ghi nhận. Client dùng `changeId` để hủy lịch chưa hiệu lực; `GET /api/v1/households/{householdId}` cho biết chủ hộ có hiệu lực **hôm nay** theo `Asia/Ho_Chi_Minh`. Giao dịch kết thúc hai membership cũ tại `transferDate`, tạo `HEAD` mới và `MEMBER` mới cho chủ cũ từ cùng ngày; lịch sử vai trò được giữ nguyên.
- **Lỗi:**
  - `400 TYPE_MISMATCH` (`householdId` sai kiểu), `400 VALIDATION_FAILED`, `400 INVALID_REQUEST_BODY`.
  - `401`/`403` quyền.
  - `404 NOT_FOUND` hộ hoặc membership mới không thuộc hộ.
  - `409 HOUSEHOLD_CLOSED` (`code: "INVALID_STATE"`), `409 HOUSEHOLD_HEAD_MISSING`, `409 NEW_HEAD_NOT_MEMBER`, `409 INVALID_TRANSFER_DATE`, `409 HOUSEHOLD_CONSTRAINT` khi ràng buộc DB xung đột ở bước tạo cặp vai trò mới, hoặc `409 DUPLICATE_RESOURCE` nếu có lỗi ràng buộc DB ở bước lưu sự kiện/đóng vai trò cũ.

### Đóng hộ

- **Method/path:** `POST /api/v1/households/{householdId}/close`
- **Quyền:** account `ACTIVE` có role `MANAGER`.
- **Request:** `{ "closedOn": "2026-11-11" }` (`closedOn` `@NotNull`). `closedOn` là ngày đầu tiên hộ không còn hiệu lực; chỉ hôm nay hoặc quá khứ theo `Asia/Ho_Chi_Minh`. Phải sau `validFrom` của mọi membership thuộc hộ; không được sớm hơn `validTo` của các membership đã kết thúc (bao gồm các lần đổi chủ hộ đã lên lịch). Nếu hộ còn cư trú ở căn qua ngày đóng, phải ghi nhận rời căn trước khi đóng hộ.
- **Response `200 OK`:** `HouseholdResponse` với `status = CLOSED`, `closedOn` bằng ngày đóng và các trường chủ hộ (`headMembershipId`, `headPersonId`, `validFrom`) bằng `null`. Tất cả membership đang mở kết thúc tại `closedOn` trong cùng transaction; không mở lại hộ qua BM-008.
- **Lỗi:**
  - `400 TYPE_MISMATCH` (`householdId` sai kiểu), `400 VALIDATION_FAILED`, `400 INVALID_REQUEST_BODY`.
  - `401`/`403` quyền.
  - `404 NOT_FOUND` hộ không tồn tại.
  - `409 HOUSEHOLD_CLOSED` (`code: "INVALID_STATE"`) khi hộ đã đóng trước đó.
  - `409 INVALID_CLOSE_DATE` khi `closedOn` ở tương lai.
  - `409 CLOSE_CONFLICTS_HISTORY` khi `closedOn` xung đột với lịch sử membership (`closedOn <= validFrom` hoặc `closedOn < validTo` của một membership).
  - `409 HOUSEHOLD_STILL_OCCUPIED` khi hộ còn khoảng cư trú kéo dài qua `closedOn` (`validTo == null || validTo > closedOn`).
  - `409 DUPLICATE_RESOURCE` từ `GlobalExceptionHandler` nếu phát sinh lỗi ràng buộc toàn vẹn DB ngoài dự kiến (`HouseholdService.close()` không ánh xạ lỗi DB sang `HOUSEHOLD_CONSTRAINT`).

Các API Residency của BM-008 chưa gắn hộ với căn; phần nơi ở thuộc BM-009.

### Hủy lịch chưa đến ngày hiệu lực

Chỉ account `ACTIVE` có role `MANAGER` được hủy; `GET /changes` cho phép account `ACTIVE` có role `MANAGER` hoặc `ACCOUNTANT`. Ngày hiệu lực đã ghi phải **sau hôm nay** theo `Asia/Ho_Chi_Minh`; sự kiện đã có hiệu lực hoặc đã hủy không được hủy lần nữa. Hủy giữ dấu vết người/thời điểm đặt lịch và người/thời điểm hủy trong lịch sử thay đổi. Các bản ghi vai trò được lên lịch nhưng chưa từng có hiệu lực sẽ được gỡ khỏi lịch sử membership sau khi hủy; sự kiện hủy vẫn được giữ.

- **`POST /api/v1/households/{householdId}/memberships/{membershipId}/leave/cancel`:** không có request body; hủy lịch rời của `MEMBER` được chỉ định và khôi phục membership đang mở (`validTo = null`). Trả `200 OK` với `HouseholdChangeResponse` đã hủy.
  - `400 TYPE_MISMATCH` khi `householdId` hoặc `membershipId` sai kiểu.
  - `401`/`403` theo quyền.
  - `404 NOT_FOUND` khi hộ hoặc membership không thuộc hộ.
  - `409 HOUSEHOLD_CLOSED` (`code: "INVALID_STATE"`) khi hộ đã đóng.
  - `409 CANCELLATION_NOT_SCHEDULED` khi membership không phải `MEMBER` đang có lịch rời hoặc không tìm thấy sự kiện `LEAVE` đang mở khớp ngày.
  - `409 CANCELLATION_ALREADY_EFFECTIVE` khi ngày rời không còn ở tương lai.
  - `409 CANCELLATION_CONFLICTS_MEMBERSHIP` khi Person đã có khoảng membership khác giao với khoảng được khôi phục (từ kiểm tra trước hoặc ràng buộc DB `uq_membership_active_person`).
  - `409 DUPLICATE_RESOURCE` từ `GlobalExceptionHandler` (với thông điệp chung an toàn, nguyên nhân được ghi log nội bộ) nếu phát sinh lỗi ràng buộc toàn vẹn DB nhưng không xác định được là xung đột `uq_membership_active_person`; giao dịch được rollback toàn phần.
- **`POST /api/v1/households/{householdId}/changes/{changeId}/cancel`:** không có request body; hủy sự kiện `HEAD_TRANSFER` được trả ngay khi đổi chủ hộ hoặc trong `GET /changes`. Hệ thống khôi phục hai membership gốc và xóa hai bản ghi vai trò tương lai trong một transaction. Trả `200 OK` với `HouseholdChangeResponse` đã hủy.
  - `400 TYPE_MISMATCH` khi `householdId` hoặc `changeId` sai kiểu.
  - `401`/`403` theo quyền.
  - `404 NOT_FOUND` khi hộ hoặc `changeId` không thuộc hộ.
  - `409 HOUSEHOLD_CLOSED` (`code: "INVALID_STATE"`) khi hộ đã đóng.
  - `409 CANCELLATION_NOT_SCHEDULED` khi sự kiện không phải `HEAD_TRANSFER`, đã hủy trước đó, hoặc dữ liệu vai trò đích không khớp.
  - `409 CANCELLATION_ALREADY_EFFECTIVE` khi ngày hiệu lực không còn ở tương lai.
  - `409 CANCELLATION_DEPENDENCY` khi đã có thay đổi phụ thuộc sau lần đổi chủ hộ đó (ví dụ lần đổi tiếp theo hoặc lịch rời của vai trò mới); phải hủy theo thứ tự ngược.
  - `409 DUPLICATE_RESOURCE` từ `GlobalExceptionHandler` nếu phát sinh lỗi ràng buộc toàn vẹn DB ngoài dự kiến.
- **`GET /api/v1/households/{householdId}/changes?page=0&size=20`:** lịch sử đặt/hủy lịch, sắp theo `recordedAt`, `changeId` tăng dần; `page` từ 0, `size` từ 1 đến 100. Response `200 OK` là trang `items` cùng `page`, `size`, `totalElements`, `totalPages`. Mỗi item gồm `changeId`, `householdId`, `type` (`LEAVE`/`HEAD_TRANSFER`), `effectiveOn`, `sourceMembershipId`, `targetMembershipId`, `sourcePersonId`, `targetPersonId` (hai trường target là `null` cho `LEAVE`), `recordedByAccountId`, `recordedAt`, `cancelledByAccountId`, `cancelledAt` (hai trường cuối `null` nếu chưa hủy).
  - `400 TYPE_MISMATCH` (`householdId`, `page`, `size` sai kiểu); `401`/`403`; `404 NOT_FOUND` (hộ không tồn tại); `422 INVALID_PAGE` (`page`/`size` ngoài giới hạn).

Chỉ hủy lịch được tạo qua API BM-008 có đủ sự kiện lịch sử trong `household_change`.

---

## BM-009 — Căn ở chính của hộ

Các API ghi (`POST`) dưới đây chỉ dành cho account `ACTIVE` có role `MANAGER`; các API đọc (`GET`) cho phép account `ACTIVE` có role `MANAGER` hoặc `ACCOUNTANT`. Actor lấy từ token. Cư trú là quan hệ giữa **hộ** và **căn**, không suy ra từ sở hữu hay từng account. Chỉ căn `APARTMENT`/`PENTHOUSE` đang `ACTIVE` được nhận hộ; `KIOSK` hoặc căn chưa `ACTIVE` bị từ chối. Một hộ tối đa một căn ở chính và một căn tối đa một hộ chính tại mỗi ngày. Khoảng ngày là `[validFrom, validTo)`, `validTo = null` nghĩa là chưa có ngày rời. Ngày hiệu lực có thể ở quá khứ hoặc tương lai. Ngày nhận căn không được trước ngày bắt đầu chủ hộ đầu tiên; bằng ngày đó được phép. Hộ `CLOSED` không nhận thay đổi mới.

### Nhận căn, chuyển căn, rời căn

| Method/path | Request | Thành công | Điều kiện chính |
|---|---|---|---|
| `POST /api/v1/households/{householdId}/occupancies` | `{ "unitId": 7, "validFrom": "2026-12-01" }` (`unitId` `@NotNull @Positive`, `validFrom` `@NotNull`) | `201`, `OccupancyResponse` | Ghi nhận căn đầu tiên hoặc nhận lại căn sau lần rời trước; không được chồng lấn lịch hộ hoặc căn từ ngày bắt đầu. |
| `POST /api/v1/households/{householdId}/occupancies/transfer` | `{ "unitId": 8, "transferDate": "2027-01-01" }` (`unitId` `@NotNull @Positive`, `transferDate` `@NotNull`) | `200`, `OccupancyResponse` của căn mới | Chuyển từ quan hệ đang mở, sang căn khác (`unitId` khác căn hiện tại). `transferDate` phải sau `validFrom` của căn cũ. Đóng khoảng cũ tại ngày chuyển, mở khoảng mới cùng ngày trong một transaction. |
| `POST /api/v1/households/{householdId}/occupancies/{occupancyId}/leave` | `{ "validTo": "2027-02-01" }` (`validTo` `@NotNull`) | `200`, `OccupancyResponse` đã kết thúc | Chỉ kết thúc quan hệ đang mở của đúng hộ; `validTo` phải sau `validFrom`. |

`OccupancyResponse` gồm `occupancyId`, `householdId`, `unitId`, `validFrom`, `validTo`, `recordedByAccountId`, `recordedAt`. Tra mã căn hiện tại qua Property API bằng `unitId`. Chẳng hạn:

```json
{
  "occupancyId": 15,
  "householdId": 3,
  "unitId": 7,
  "validFrom": "2026-12-01",
  "validTo": null,
  "recordedByAccountId": 2,
  "recordedAt": "2026-11-12T08:00:00Z"
}
```

Mỗi lệnh nhận căn tạo một khoảng đang mở. Vì vậy, muốn nhập một chuỗi biến động cũ phải nhập theo thứ tự ngày; lệnh chuyển/rời tiếp theo đóng khoảng trước. Không ghi đè khoảng đã kết thúc. Nếu có lịch tương lai sai, dùng API hủy dưới đây trước khi đặt lịch thay thế. Căn ở chính không đổi owner hay đại diện chịu phí.

Rời căn bị từ chối với 409 `OCCUPANCY_HAS_PARKING_CARDS` nếu còn thẻ `ACTIVE` bắt đầu vào hoặc sau ngày rời. Hủy lịch `MOVE_IN` trả cùng lỗi nếu làm thẻ `ACTIVE` mất cư trú chính tại ngày bắt đầu thẻ. Chi tiết lỗi nêu số thẻ và biển số cần xử lý trước.

### Tra cứu lịch sử

- `GET /api/v1/households/{householdId}/occupancies?effectiveOn=YYYY-MM-DD&page=0&size=20`: trả trang `items`, `page`, `size`, `totalElements`, `totalPages`, sắp theo `validFrom`, `occupancyId` tăng dần. Không truyền `effectiveOn` thì trả toàn lịch sử; có ngày thì chỉ khoảng có hiệu lực ngày đó (0 hoặc 1 phần tử).
- `GET /api/v1/units/{unitId}/occupancies?effectiveOn=YYYY-MM-DD&page=0&size=20`: cùng response và thứ tự cho lịch sử hộ ở căn. Xem lịch sử của căn `DRAFT` cũng được, thường trả rỗng.
- `GET /api/v1/households/{householdId}/occupancy-changes?page=0&size=20`: trả trang sự kiện nhận/chuyển/rời theo `recordedAt`, `changeId`. Mỗi item có `changeId`, `householdId`, `type` (`MOVE_IN`, `TRANSFER`, `LEAVE`), `effectiveOn`, `sourceOccupancyId`, `targetOccupancyId`, `recordedByAccountId`, `recordedAt`, `cancelledByAccountId`, `cancelledAt`. ID của khoảng bị hủy có thể không còn trong danh sách cư trú, nhưng sự kiện vẫn lưu.

Mọi trang mặc định `page=0`, `size=20`; `page >= 0`, `1 <= size <= 100`. Tham số path/query sai kiểu hoặc định dạng ngày `effectiveOn` sai trả `400 TYPE_MISMATCH`. `page`/`size` ngoài giới hạn trả `422 INVALID_PAGE`. Hộ/căn không tồn tại trả `404 NOT_FOUND`; tài khoản không đủ quyền hoặc chưa `ACTIVE` trả `401`/`403`.

### Hủy lịch chưa hiệu lực

- `POST /api/v1/households/{householdId}/occupancy-changes/{changeId}/cancel`, không có request body; trả `200 OK` với `OccupancyChangeResponse` sau khi hủy.
- Chỉ hủy nếu `effectiveOn` **sau hôm nay** tại `Asia/Ho_Chi_Minh`, hộ còn `ACTIVE`, sự kiện chưa bị hủy và chưa có biến động phụ thuộc. Hủy `MOVE_IN` xóa khoảng chưa từng hiệu lực; hủy `TRANSFER` xóa khoảng căn mới và khôi phục khoảng căn cũ; hủy `LEAVE` khôi phục khoảng căn cũ. Giữ `recordedByAccountId`/`recordedAt`, thêm người/thời điểm hủy. Kiểm tra lại xung đột hộ/căn khi khôi phục.
- **Lỗi:**
  - `400 TYPE_MISMATCH` khi `householdId` hoặc `changeId` sai kiểu.
  - `401`/`403` theo quyền.
  - `404 NOT_FOUND` khi hộ, `changeId`, hoặc bản ghi cư trú liên quan không tồn tại / không thuộc hộ.
  - `409 HOUSEHOLD_CLOSED` (`code: "INVALID_STATE"`) khi hộ đã đóng.
  - `409 CANCELLATION_NOT_SCHEDULED` khi sự kiện đã hủy trước đó.
  - `409 CANCELLATION_ALREADY_EFFECTIVE` khi `effectiveOn` không còn sau hôm nay (`Asia/Ho_Chi_Minh`).
  - `409 CANCELLATION_DEPENDENCY` khi đã có biến động tiếp theo làm thay đổi khoảng nguồn/đích.
  - `409 OCCUPANCY_OVERLAP` (`code: "DUPLICATE_RESOURCE"`, `errorCode: "OCCUPANCY_OVERLAP"`) khi khôi phục khoảng cũ bị chồng lấn với cư trú hiện có (từ kiểm tra trước hoặc ràng buộc DB `uq_occupancy_active_household` / `uq_occupancy_active_unit`).
  - `409 DUPLICATE_RESOURCE` (`code: "DUPLICATE_RESOURCE"`, `errorCode: "DUPLICATE_RESOURCE"`) từ `GlobalExceptionHandler` nếu phát sinh lỗi ràng buộc toàn vẹn DB nhưng không xác định được là xung đột `uq_occupancy_active_household` / `uq_occupancy_active_unit`; nguyên nhân gốc được ghi log nội bộ và toàn bộ giao dịch (gồm bước xóa khoảng đích khi hủy `TRANSFER`) được rollback.

---

## Hợp đồng liên module `residency.api` (BM-016)

Tuân thủ ranh giới module tại `AGENTS.md` mục 7 và `docs/architecture.md` mục 3.1, package `com.project.bluemoon.residency.api` cung cấp giao diện tra cứu hiệu lực hộ cho các module tầng trên (`billing`, `contribution`, `collection`, `reporting`):

- **Thành phần công khai:**
  - `HouseholdStatus` (`enum`: `ACTIVE`, `CLOSED`)
  - `HouseholdEligibility` (`record`): `householdId`, `householdCode`, `status`, `startedOn`, `closedOn`, `effectiveOn`, `eligible`
  - `HouseholdLookup` (`public interface`, cài đặt bởi class package-private `HouseholdLookupImpl` ủy quyền vào `HouseholdService`)
- **Chữ ký:**
  ```java
  HouseholdEligibility findEligibilityOn(long householdId, LocalDate effectiveOn);
  HouseholdEligibility findEligibilityOnForShare(long householdId, LocalDate effectiveOn);
  ```
- **Quy tắc hiệu lực hộ tại ngày `effectiveOn`:**
  - `startedOn` là `MIN(validFrom)` trong các bản ghi `household_membership` có vai trò `HEAD` của hộ (giữ nguyên mốc bắt đầu của chủ hộ đầu tiên dù sau đó có `HEAD_TRANSFER`).
  - `closedOn` là `household.closedOn` (`null` nếu hộ đang `ACTIVE`).
  - Hộ được tính hợp lệ (`eligible = true`) khi và chỉ khi `startedOn != null`, `effectiveOn >= startedOn`, và `(closedOn == null || effectiveOn < closedOn)` (khoảng nửa mở `[startedOn, closedOn)`).
  - Không yêu cầu hộ đang có bản ghi cư trú ở một căn (`household_occupancy`) tại `effectiveOn`; hỗ trợ ghi nhận lùi ngày trước `closedOn` ngay cả khi hộ hiện đã `CLOSED`.
  - Cả hai hàm không tự kiểm tra role HTTP (module gọi tự kiểm tra quyền tại biên use case của mình). `findEligibilityOn` chỉ đọc và không khóa dòng DB; `findEligibilityOnForShare` dùng `Propagation.MANDATORY` (bắt buộc bên gọi đã mở `@Transactional`, gọi ngoài transaction ném `IllegalTransactionStateException`) và giữ khóa chia sẻ (`PESSIMISTIC_READ` / `FOR SHARE`) trên bản ghi `household` trong transaction đang chạy để tuần tự hóa với thao tác đóng hộ (`FOR UPDATE`) và đọc được `closedOn` mới nhất đã commit.
- **Lỗi:**
  - `IllegalTransactionStateException` khi gọi `findEligibilityOnForShare` ngoài transaction đang mở.
  - `422 INVALID_EFFECTIVE_DATE` khi `effectiveOn == null`.
  - `404 NOT_FOUND` khi `householdId` không tồn tại.

### Tổng hợp lỗi thao tác ghi BM-009

- `400`: `TYPE_MISMATCH` (path variable sai kiểu), `VALIDATION_FAILED` (thiếu/sai ràng buộc DTO, kèm `errors`), `INVALID_REQUEST_BODY` (JSON hỏng hoặc ngày không parse được).
- `401`/`403`: thiếu xác thực hoặc tài khoản chưa `ACTIVE` / không có role `MANAGER`.
- `404 NOT_FOUND`: hộ, căn, khoảng cư trú hoặc sự kiện không tồn tại / không thuộc hộ.
- `409 Conflict`: `HOUSEHOLD_CLOSED`, `UNIT_NOT_RESIDENTIAL_ACTIVE` (`code: "INVALID_STATE"`), `HOUSEHOLD_HEAD_MISSING`, `OCCUPANCY_BEFORE_HEAD`, `HOUSEHOLD_OCCUPANCY_OVERLAP`, `UNIT_OCCUPANCY_OVERLAP`, `OCCUPANCY_OVERLAP` (`code: "DUPLICATE_RESOURCE"`), `OCCUPANCY_NOT_OPEN`, `INVALID_OCCUPANCY_DATE`, `SAME_UNIT`, `CANCELLATION_NOT_SCHEDULED`, `CANCELLATION_ALREADY_EFFECTIVE`, `CANCELLATION_DEPENDENCY`, `OCCUPANCY_CONSTRAINT` (ở `moveIn`/`transfer`), hoặc `DUPLICATE_RESOURCE` (lỗi ràng buộc DB chưa phân loại qua handler dùng chung). Đóng hộ khi còn bất kỳ khoảng cư trú kéo dài qua ngày đóng trả `409 HOUSEHOLD_STILL_OCCUPIED`; cần rời căn trước. Các thao tác ghi được khóa và commit nguyên tử, không tạo lịch sử nửa chừng.

---

## Bảng tra cứu nhanh mã lỗi Residency

| `errorCode` | `code` | HTTP Status | Phạm vi |
|---|---|---|---|
| `VALIDATION_FAILED` | `VALIDATION_FAILED` | `400` | Vi phạm annotation validation trên request body |
| `INVALID_REQUEST_BODY` | `INVALID_REQUEST_BODY` | `400` | JSON hỏng, sai kiểu trường body, sai định dạng ngày |
| `TYPE_MISMATCH` | `TYPE_MISMATCH` | `400` | Path variable hoặc query param sai kiểu/enum/ngày |
| `NOT_FOUND` | `NOT_FOUND` | `404` | Không tìm thấy hộ, Person, Unit, membership, occupancy, change |
| `INVALID_PAGE` | `INVALID_PAGE` | `422` | `page < 0` hoặc `size` ngoài `1..100` |
| `INVALID_EFFECTIVE_DATE` | `INVALID_EFFECTIVE_DATE` | `422` | `effectiveOn == null` khi gọi `HouseholdLookup.findEligibilityOn` |
| `HOUSEHOLD_CODE_EXISTS` | `DUPLICATE_RESOURCE` | `409` | Tạo hộ trùng `householdCode` |
| `PERSON_MEMBERSHIP_OVERLAP` | `DUPLICATE_RESOURCE` | `409` | Person có membership chồng lấn |
| `HOUSEHOLD_OCCUPANCY_OVERLAP` | `DUPLICATE_RESOURCE` | `409` | Hộ đã có cư trú chồng lấn khi nhận căn |
| `UNIT_OCCUPANCY_OVERLAP` | `DUPLICATE_RESOURCE` | `409` | Căn đã có hộ khác cư trú chồng lấn khi nhận/chuyển căn |
| `OCCUPANCY_OVERLAP` | `DUPLICATE_RESOURCE` | `409` | Khôi phục cư trú khi hủy lịch gây chồng lấn hộ hoặc căn |
| `DUPLICATE_RESOURCE` | `DUPLICATE_RESOURCE` | `409` | Lỗi ràng buộc DB chưa xác định nguyên nhân cụ thể (handler dùng chung) |
| `HOUSEHOLD_CLOSED` | `INVALID_STATE` | `409` | Hộ đã ở trạng thái `CLOSED` |
| `MEMBERSHIP_ALREADY_ENDED` | `INVALID_STATE` | `409` | Membership đã có `validTo` khi gọi rời hộ |
| `UNIT_NOT_RESIDENTIAL_ACTIVE` | `INVALID_STATE` | `409` | Căn không ở trạng thái `ACTIVE` hoặc là `KIOSK` |
| `HOUSEHOLD_HEAD_MISSING` | `HOUSEHOLD_HEAD_MISSING` | `409` | Hộ thiếu chủ hộ hợp lệ |
| `MEMBER_BEFORE_HEAD` | `MEMBER_BEFORE_HEAD` | `409` | Ngày vào của thành viên trước ngày chủ hộ đầu tiên |
| `MEMBERSHIP_NOT_MEMBER` | `MEMBERSHIP_NOT_MEMBER` | `409` | Gọi rời hộ cho `HEAD` |
| `INVALID_MEMBERSHIP_END` | `INVALID_MEMBERSHIP_END` | `409` | `validTo <= validFrom` khi rời thành viên |
| `NEW_HEAD_NOT_MEMBER` | `NEW_HEAD_NOT_MEMBER` | `409` | Membership được chọn làm chủ hộ mới không phải `MEMBER` đang mở |
| `INVALID_TRANSFER_DATE` | `INVALID_TRANSFER_DATE` | `409` | `transferDate` không sau `validFrom` của cả chủ cũ và thành viên được chọn |
| `INVALID_CLOSE_DATE` | `INVALID_CLOSE_DATE` | `409` | `closedOn` lớn hơn hôm nay (`Asia/Ho_Chi_Minh`) |
| `CLOSE_CONFLICTS_HISTORY` | `CLOSE_CONFLICTS_HISTORY` | `409` | `closedOn` xung đột lịch sử membership |
| `HOUSEHOLD_STILL_OCCUPIED` | `HOUSEHOLD_STILL_OCCUPIED` | `409` | Đóng hộ khi vẫn còn khoảng cư trú kéo dài qua `closedOn` |
| `CANCELLATION_NOT_SCHEDULED` | `CANCELLATION_NOT_SCHEDULED` | `409` | Không có lịch chưa hủy hợp lệ để hủy |
| `CANCELLATION_ALREADY_EFFECTIVE` | `CANCELLATION_ALREADY_EFFECTIVE` | `409` | Ngày hiệu lực không còn sau hôm nay (`Asia/Ho_Chi_Minh`) |
| `CANCELLATION_DEPENDENCY` | `CANCELLATION_DEPENDENCY` | `409` | Đã có thay đổi phụ thuộc phát sinh sau sự kiện cần hủy |
| `CANCELLATION_CONFLICTS_MEMBERSHIP` | `CANCELLATION_CONFLICTS_MEMBERSHIP` | `409` | Hủy lịch rời thành viên gây chồng lấn membership của Person |
| `HOUSEHOLD_CONSTRAINT` | `HOUSEHOLD_CONSTRAINT` | `409` | Lỗi constraint DB khi tạo hộ, thêm thành viên hoặc tạo vai trò đổi chủ hộ |
| `OCCUPANCY_BEFORE_HEAD` | `OCCUPANCY_BEFORE_HEAD` | `409` | Ngày nhận căn trước ngày chủ hộ đầu tiên |
| `OCCUPANCY_NOT_OPEN` | `OCCUPANCY_NOT_OPEN` | `409` | Hộ không có khoảng cư trú đang mở (transfer) hoặc khoảng đã kết thúc (leave) |
| `INVALID_OCCUPANCY_DATE` | `INVALID_OCCUPANCY_DATE` | `409` | `transferDate` hoặc `validTo` không sau `validFrom` |
| `SAME_UNIT` | `SAME_UNIT` | `409` | Chuyển căn sang đúng căn đang ở |
| `OCCUPANCY_CONSTRAINT` | `OCCUPANCY_CONSTRAINT` | `409` | Lỗi constraint DB khi nhận căn hoặc chuyển căn |
| `PARKING_CARD_INVALID_STATUS` | `INVALID_STATE` | `409` | Thao tác không hợp lệ với trạng thái hiện tại của thẻ gửi xe (BM-024) |
| `PARKING_CARD_INVALID_END` | `INVALID_STATE` | `409` | Ngày kết thúc/thu hồi thẻ gửi xe không hợp lệ (BM-024) |
| `PARKING_CARD_NUMBER_EXISTS` | `DUPLICATE_RESOURCE` | `409` | Trùng số thẻ gửi xe đang hiệu lực (BM-024) |
| `PARKING_CARD_PENDING_LIMIT` | `INVALID_STATE` | `409` | Hộ đã có 5 đơn thẻ gửi xe đang chờ duyệt (BM-024) |
| `PARKING_CARD_PERIOD_OVERLAP` | `DUPLICATE_RESOURCE` | `409` | Khoảng hiệu lực thẻ gửi xe bị chồng lấn (BM-024) |
| `PARKING_CARD_PLATE_EXISTS` | `DUPLICATE_RESOURCE` | `409` | Biển số xe đang có đơn chờ hoặc thẻ hoạt động (BM-024) |
| `PARKING_CARD_RESIDENCE_REQUIRED` | `INVALID_STATE` | `409` | Hộ chưa có cư trú hợp lệ tại căn dân cư đang `ACTIVE` (BM-024) |
| `OCCUPANCY_HAS_PARKING_CARDS` | `INVALID_STATE` | `409` | Không thể rời/chuyển căn khi còn thẻ gửi xe bị ảnh hưởng (BM-024) |
| `HOUSEHOLD_HAS_OPEN_PARKING_CARDS` | `INVALID_STATE` | `409` | Không thể đóng hộ khi còn đơn chờ hoặc thẻ xe đang mở (BM-024) |

---

## API nội bộ liên module — `ResidencyLookup`

Contract Java nội bộ cho phép các module tầng cao hơn (như `notification`) tra cứu người nhận theo hộ và theo căn mà không truy cập entity, repository hay service nội bộ của Residency.

- **Package & triển khai:**
  - `public interface com.project.bluemoon.residency.api.ResidencyLookup`
  - Bean package-private `@Component class ResidencyLookupImpl implements ResidencyLookup` trong `com.project.bluemoon.residency.api`, ủy quyền trực tiếp vào service đọc nội bộ `com.project.bluemoon.residency.service.ResidencyReadService`.
  - Giữ độc lập hoàn toàn với `HouseholdLookup` (trên nhánh `contribution`).
- **Quy ước chung:**
  - Chỉ đọc (`@Transactional(readOnly = true)`), không khóa dòng DB và không kiểm tra quyền HTTP / trạng thái tài khoản qua `CurrentAccount`; module gọi tự chịu trách nhiệm kiểm tra phân quyền ở biên nghiệp vụ của mình.
  - Chỉ trả về tập `Set<Long>` bất biến chứa ID (`householdId` hoặc `personId`); không trả JPA entity và không giải quyết sang `accountId` `ACTIVE` hay gửi thông báo (việc ánh xạ `personId -> ACTIVE accountId` thuộc module gọi).
  - Ngày hiệu lực dùng khoảng nửa mở `[validFrom, validTo)` (`validFrom <= effectiveOn` và `(validTo IS NULL OR validTo > effectiveOn)`): ngày bắt đầu được tính, ngày kết thúc bị loại. Module gọi truyền ngày phát hành/hiệu lực theo múi giờ Việt Nam (`Asia/Ho_Chi_Minh`) qua tham số `effectiveOn`.
  - Truy vấn theo lô (`IN (...)`) tại repository, dùng `DISTINCT personId`.
- **Xử lý đầu vào rỗng, trùng lặp và `effectiveOn` bị thiếu:**
  - Nếu `householdIds` hoặc `unitIds` là `null`, rỗng, hoặc chỉ chứa các phần tử `null`, hàm trả `Set.of()` ngay mà không truy vấn DB. Các ID trùng lặp và phần tử `null` trong danh sách đầu vào được khử trùng / bỏ qua trước khi truy vấn theo lô.
  - Nếu `effectiveOn` bị thiếu (`null`), các hàm nhận `effectiveOn` ném `IllegalArgumentException("effectiveOn must not be null")` ngay lập tức (fail-fast, kể cả khi tập ID truyền vào rỗng), vì ngày hiệu lực là tham số bắt buộc của contract nội bộ.

### Danh sách hàm

1. **`Set<Long> filterActiveHouseholdIds(Collection<Long> householdIds)`**
   - Trả về tập `householdId` tồn tại và có trạng thái `ACTIVE` (bao gồm cả hộ chưa gắn căn). Hộ `CLOSED` hoặc ID không tồn tại bị loại.
   - Dùng để module gọi phân biệt hộ không hợp lệ / đã đóng với hộ hợp lệ nhưng chưa có người nhận.

2. **`Set<Long> findActiveMemberPersonIdsByHouseholdIds(Collection<Long> householdIds, LocalDate effectiveOn)`**
   - Trả về tập `personId` (`DISTINCT`) của cả `HEAD` và `MEMBER` có membership đang hiệu lực tại `effectiveOn` theo `[validFrom, validTo)` trong các hộ `ACTIVE`.
   - Hộ `ACTIVE` chưa gắn căn vẫn được tính; hộ `CLOSED` bị loại kể cả khi `effectiveOn` là ngày trước `closedOn`.
   - Ném `IllegalArgumentException` nếu `effectiveOn == null`.

3. **`Set<Long> findActiveResidentPersonIdsByUnitIds(Collection<Long> unitIds, LocalDate effectiveOn)`**
   - Trả về tập `personId` (`DISTINCT`) của cả `HEAD` và `MEMBER` thuộc các hộ `ACTIVE` đang cư trú chính tại các `unitIds` được chọn, trong đó **cả** khoảng cư trú (`household_occupancy`) **và** khoảng thành viên (`household_membership`) cùng có hiệu lực tại `effectiveOn` theo `[validFrom, validTo)`.
   - Vào đúng ngày chuyển căn (`transferDate`), khoảng cư trú cũ kết thúc với `validTo = transferDate` (bị loại) và khoảng cư trú mới bắt đầu với `validFrom = transferDate` (được tính), nên thành viên chỉ xuất hiện trong kết quả của căn mới.
   - Hộ chưa gắn căn hoặc hộ `CLOSED` không xuất hiện trong kết quả.
   - Ném `IllegalArgumentException` nếu `effectiveOn == null`.

4. **`Optional<Long> findActiveHouseholdIdByPersonId(long personId, LocalDate effectiveOn)`**
   - Trả về `householdId` của hộ `ACTIVE` duy nhất mà `personId` đang là thành viên (`HEAD` hoặc `MEMBER`) có hiệu lực tại `effectiveOn` theo `[validFrom, validTo)`.
   - Nếu `personId <= 0`, người chưa có membership hiệu lực tại `effectiveOn`, đã rời hộ hoặc hộ đã `CLOSED` thì trả `Optional.empty()`.
   - Ném `IllegalArgumentException` nếu `effectiveOn == null`.

## BM-024 — Thẻ gửi xe theo hộ

| Method / path (dưới `/api/v1`) | Tài khoản ACTIVE | Request | Response |
|---|---|---|---|
| POST /parking-cards/requests | USER | `vehicleType`, `licensePlate`, `vehicleDescription?` | 201, thẻ PENDING |
| GET /parking-cards/my | USER | `page`, `size` | 200, trang thẻ của hộ hiện tại hoặc trang rỗng nếu chưa thuộc hộ |
| GET /parking-cards | MANAGER, ACCOUNTANT | `status?`, `statuses?`, `householdId?`, `unitId?`, `vehicleType?`, `vehicleTypes?`, `validFromFrom?`, `validFromTo?`, `licensePlate?`, `cardNumber?`, `page`, `size` | 200, trang thẻ; lọc căn theo cư trú hôm nay |
| GET /parking-cards/{cardId} | MANAGER, ACCOUNTANT hoặc USER cùng hộ | — | 200, chi tiết |
| POST /parking-cards/{cardId}/cancel | USER đứng đơn, còn thuộc hộ | — | 200, thẻ CANCELLED |
| POST /parking-cards/{cardId}/approve | MANAGER | `cardNumber`, `validFrom?`, `reviewReason?` | 200, thẻ ACTIVE |
| POST /parking-cards/{cardId}/reject | MANAGER | `reason` | 200, thẻ REJECTED |
| POST /parking-cards/{cardId}/revoke | MANAGER | `validTo?`, `reason` | 200, thẻ REVOKED |
| POST /households/{householdId}/parking-cards | MANAGER | trường xe như khi gửi đơn, `cardNumber`, `validFrom?` | 201, thẻ ACTIVE cấp tại quầy cho hộ ACTIVE |
| POST /parking-cards/{cardId}/suspend | MANAGER | `reason` | 204, thẻ SUSPENDED |
| POST /parking-cards/{cardId}/resume | ACCOUNTANT | `reason` | 204, thẻ ACTIVE |
| GET /parking-cards/{cardId}/access-history | MANAGER, ACCOUNTANT | `page`, `size` | 200, trang lịch sử mới nhất trước, gồm `changeId`, `suspended`, `actorAccountId`, `recordedAt`, `reason` |

**Ba thao tác trên thẻ đã cấp**

- **Tạm khóa** (`/suspend`) áp dụng khi thẻ đã bắt đầu hiệu lực, hộ còn cư trú đủ điều kiện và có phí gửi xe quá hạn còn nợ. Thẻ chuyển sang `SUSPENDED`, giữ nguyên ngày hiệu lực, biển số, số thẻ và tiếp tục được đếm khi tính phí. Danh sách thẻ hỗ trợ lọc theo `SUSPENDED`.
- **Mở lại** (`/resume`) đưa chính thẻ `SUSPENDED` về `ACTIVE` khi đã hết dư nợ phí gửi xe quá hạn liên quan và hộ còn cư trú đủ điều kiện.
- **Kết thúc hiệu lực** (`/revoke`) chuyển thẻ sang `REVOKED`, kể cả khi thẻ đang tạm khóa. Ngày kết thúc `validTo` là ngày đầu tiên thẻ hết hiệu lực. Nếu xe gửi lại, quản lý cấp bản ghi mới.

Tạm khóa và mở lại đều yêu cầu lý do tối đa 255 ký tự. Mỗi lần thao tác thành công được lưu trong `/access-history`. Bảng dưới đây ghi các lỗi trả về với mã HTTP 409.

| Mã lỗi | Khi nào xảy ra |
|---|---|
| `PARKING_CARD_NO_OVERDUE_FEES` | Tạm khóa khi thẻ không có phí gửi xe quá hạn còn nợ. |
| `PARKING_CARD_OVERDUE_FEES` | Mở lại khi vẫn còn phí gửi xe quá hạn chưa trả đủ. |
| `PARKING_CARD_INVALID_STATUS` | Thẻ chưa bắt đầu hiệu lực hoặc thao tác không phù hợp với trạng thái hiện tại. |

Response gồm `cardId`, `householdId`, `requestedByPersonId`, `requestedByAccountId`, thông tin xe/thẻ (`vehicleType`, `licensePlate`, `vehicleDescription`, `cardNumber`), `status`, `validFrom`, `validTo`, `requestedAt`, `reviewedByAccountId`, `reviewedAt`, `reviewReason`, `revokedByAccountId`, `revokedAt`, `revokeReason` và `version`. Ngày mặc định lấy theo giờ Việt Nam.

Biển số bỏ mọi khoảng trắng, dấu gạch ngang và dấu chấm, rồi chuyển thành chữ hoa trước khi kiểm tra độ dài và lưu. Bộ lọc `licensePlate` khớp một phần biển số sau khi chuẩn hóa cả từ khóa và giá trị lưu, kể cả dữ liệu cũ còn dấu phân cách. Ví dụ `51K-746.25`, `51K 746.25` và `51K74625` cùng thành `51K74625`. Số thẻ chỉ cắt khoảng trắng hai đầu và chuyển thành chữ hoa, giữ dấu phân cách. Khi nâng cấp DB có biển số đã lưu theo định dạng cũ, rà soát các nhóm trùng theo dạng chuẩn và đối chiếu lịch sử thẻ, hóa đơn trước khi chuẩn hóa dữ liệu cũ.

Khi gửi đơn, hộ phải có cư trú chính hiệu lực tại `APARTMENT` hoặc `PENTHOUSE` vào hôm nay. Khi duyệt hoặc cấp tại quầy, điều kiện này áp dụng tại `validFrom` (mặc định hôm nay). Nếu thiếu cư trú phù hợp, trả 409 `PARKING_CARD_RESIDENCE_REQUIRED`. Trả 400 cho định dạng sai, 401/403 cho xác thực/quyền, 404 nếu không có hộ hoặc thẻ trong phạm vi truy cập và 409 cho sai trạng thái, mã trùng hoặc ngày vô hiệu hóa không hợp lệ (`PARKING_CARD_INVALID_END`): thẻ đã bắt đầu (`validFrom <= hôm nay`) chỉ được vô hiệu hóa với `validFrom <= validTo <= hôm nay` (mặc định hôm nay); thẻ chưa tới ngày hiệu lực (`validFrom > hôm nay`) được hủy ngay bằng `validTo = validFrom` (khoảng rỗng, mặc định khi bỏ trống `validTo`).

Mỗi hộ có tối đa 5 đơn `PENDING`; gửi thêm trả 409 `PARKING_CARD_PENDING_LIMIT`. Cấp tại quầy không bị giới hạn này.

Khi gửi đơn hoặc cấp tại quầy, nếu biển số đã có thẻ `ACTIVE`, thẻ `SUSPENDED` hoặc đơn `PENDING`, trả 409 `PARKING_CARD_PLATE_EXISTS`. Khi duyệt hoặc cấp tại quầy, khoảng `[validFrom, +∞)` của thẻ mới không được giao với khoảng hiệu lực của thẻ khác cùng biển số. Vi phạm kiểm tra khoảng hiệu lực trả 409 `PARKING_CARD_PERIOD_OVERLAP`. Thẻ mới có thể bắt đầu đúng ngày `validTo` của thẻ cũ. Thẻ từng bị vô hiệu hóa ngay tại ngày bắt đầu (`validFrom = validTo`) có khoảng rỗng và không cản cấp lại.

`statuses` và `vehicleTypes` nhận danh sách phân cách bằng dấu phẩy. Khi danh sách tương ứng có giá trị, ưu tiên danh sách thay cho tham số đơn. `validFromFrom` và `validFromTo` dùng định dạng `YYYY-MM-DD` và bao gồm hai mốc. Nếu ngày đầu sau ngày cuối, trả 422 `INVALID_DATE_RANGE`. Áp dụng toàn bộ bộ lọc trước phân trang.

`page` và `size` mặc định lần lượt là 0 và 20. Tham số ngoài phạm vi trả 422 `INVALID_PAGE` (tối đa 100 thẻ mỗi trang). Đóng hộ tại `closedOn` bị chặn 409 `HOUSEHOLD_HAS_OPEN_PARKING_CARDS` nếu còn thẻ `ACTIVE` hoặc `SUSPENDED`, đơn `PENDING`, hoặc thẻ `REVOKED` có khoảng hiệu lực khác rỗng kéo dài qua `closedOn` (`validTo > validFrom` và `validTo > closedOn`).

Rời căn hôm nay hoặc lùi ngày yêu cầu xử lý trước mọi thẻ `ACTIVE` hoặc `SUSPENDED` của hộ. Khi lên lịch rời căn tương lai, hệ thống cũng kiểm tra các thẻ còn mở. Hủy lịch nhận căn bị chặn nếu thao tác làm thẻ đã cấp mất cư trú tại ngày bắt đầu. Các trường hợp bị chặn trả 409 `OCCUPANCY_HAS_PARKING_CARDS` kèm số thẻ và biển số.

Khoảng hiệu lực của các thẻ cùng số thẻ vật lý không được chồng lấn, kể cả khi thẻ cũ đã chuyển sang `REVOKED`. Có thể cấp lại số thẻ từ đúng ngày `validTo` của thẻ cũ. Trùng nhau trả 409 `PARKING_CARD_NUMBER_EXISTS`.

`residency.api.ParkingCardLookup.countEffectiveCardsByUnitOn` trả số thẻ xe máy/ô tô theo căn và ngày, dựa trên cả hai khoảng hiệu lực của cư trú chính và thẻ. Danh sách ID rỗng hoặc `null` cho kết quả rỗng. Căn không có thẻ hiệu lực có thể vắng trong map.
