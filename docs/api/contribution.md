# Contribution API — BM-015 & BM-016

Module Contribution quản lý các đợt đóng góp tự nguyện (BM-015) và cung cấp hợp đồng xác thực đợt + đối tượng hộ hợp lệ tại ngày thực nhận tiền cho module Collection (BM-016). Đóng góp là **tự nguyện**; hộ chưa đóng không phát sinh công nợ (L-12).

**Quy ước chung:**
- **Base path:** `/api/v1`
- **Định dạng JSON:** `camelCase`.
- **Ngày hiệu lực:** `LocalDate` (`YYYY-MM-DD`), khoảng nửa mở **`[startsOn, endsOn)`** (`endsOn = null` là chưa đặt ngày kết thúc). Ngày `startsOn` nằm trong khoảng hiệu lực; `endsOn` (nếu có) là ngày đầu tiên đợt không còn hiệu lực (`endsOn > startsOn`). "Hôm nay" tính theo múi giờ **`Asia/Ho_Chi_Minh`**.
- **Thời điểm ghi nhận:** UTC ISO-8601 (`Instant`, ví dụ `2026-11-30T08:00:00Z`).
- **Phân trang:** sử dụng `PageResponse<T>` dùng chung (`items`, `page`, `size`, `totalElements`, `totalPages`), mặc định `page = 0`, `size = 20`, giới hạn `page >= 0` và `1 <= size <= 100`.
- **Phân quyền HTTP:** Toàn bộ endpoint yêu cầu `Authorization: Bearer <access-token>` của tài khoản ở trạng thái `ACTIVE`. Thao tác ghi (`POST`, `PUT`) yêu cầu role `MANAGER`; thao tác đọc (`GET`) cho phép `MANAGER`, `ACCOUNTANT` (thấy tất cả trạng thái `DRAFT`, `OPEN`, `CLOSED`) và `USER` (chỉ thấy các đợt `OPEN` và `CLOSED`, ẩn hoàn toàn `DRAFT`). Tài khoản chưa đăng nhập trả `401`; thiếu quyền (`ADMIN`, role khác, hoặc `USER`/`ACCOUNTANT` gọi API ghi) hoặc tài khoản chưa `ACTIVE` trả `403`.

---

## Cấu trúc lỗi `ProblemDetail`

Mọi response lỗi được `GlobalExceptionHandler` (hoặc security handlers) dùng chung trả về với `Content-Type: application/problem+json`:

- `status`, `title`, `detail`, `timestamp`: mã HTTP, tiêu đề chuẩn, thông báo lỗi và thời điểm UTC.
  - Các lỗi nghiệp vụ do Contribution ném dùng thông báo bằng tiếng Anh.
  - Các lỗi kỹ thuật / ràng buộc DB chưa phân loại chỉ trả thông điệp chung an toàn, không lộ tên bảng/cột, SQL hay stack trace.
- `errors`: Object `<tên trường>: <thông báo validation>`, chỉ có khi gặp lỗi Bean Validation (`400 VALIDATION_FAILED`).
- `code` và `errorCode`:
  - `400`: `VALIDATION_FAILED`, `INVALID_REQUEST_BODY`, `TYPE_MISMATCH` (`code == errorCode`).
  - `401` / `403`: `UNAUTHORIZED` / `FORBIDDEN` (`code == errorCode`).
  - `404`: `NOT_FOUND` (`code == errorCode`).
  - `422`: `INVALID_PAGE`, `INVALID_CAMPAIGN_DATES`, `INVALID_RECEIVED_DATE` (`code == errorCode`).
  - `409 Conflict`: `errorCode` luôn giữ mã chi tiết; `code` được nhóm theo `GlobalExceptionHandler`:
    - `DUPLICATE_RESOURCE`: `CAMPAIGN_CODE_EXISTS`, hoặc `DUPLICATE_RESOURCE` (ràng buộc DB chưa phân loại).
    - `CONCURRENCY_CONFLICT`: `CAMPAIGN_VERSION_CONFLICT` (hoặc `CONCURRENCY_CONFLICT` từ optimistic lock).
    - `INVALID_STATE`: `CAMPAIGN_STATUS_NOT_DRAFT`, `CAMPAIGN_STATUS_NOT_OPEN`, `CAMPAIGN_ALREADY_ENDED`, `CAMPAIGN_NOT_ELIGIBLE_ON_DATE`, `HOUSEHOLD_NOT_ELIGIBLE_ON_DATE`.
    - `CAMPAIGN_CONSTRAINT`: giữ nguyên `code = errorCode = "CAMPAIGN_CONSTRAINT"`.

Frontend nên đọc `const errorKey = err.errorCode ?? err.code;`.

---

## BM-015 — Quản lý đợt đóng góp tự nguyện

### Ma trận phân quyền BM-015

| Endpoint | Method | Quyền yêu cầu | Mô tả |
|---|---|---|---|
| `/api/v1/contribution-campaigns` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Tạo mới đợt đóng góp ở trạng thái `DRAFT` |
| `/api/v1/contribution-campaigns/{campaignId}` | `PUT` | Account `ACTIVE` + `ROLE_MANAGER` | Cập nhật thông tin đợt khi đang `DRAFT` |
| `/api/v1/contribution-campaigns` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER`, `ROLE_ACCOUNTANT` hoặc `ROLE_USER`) | Tìm kiếm/lọc danh sách đợt có phân trang (`USER` chỉ thấy `OPEN` và `CLOSED`, ẩn `DRAFT`) |
| `/api/v1/contribution-campaigns/{campaignId}` | `GET` | Account `ACTIVE` + (`ROLE_MANAGER`, `ROLE_ACCOUNTANT` hoặc `ROLE_USER`) | Xem chi tiết đợt đóng góp (`USER` chỉ thấy `OPEN` và `CLOSED`; đợt `DRAFT` trả `404`) |
| `/api/v1/contribution-campaigns/{campaignId}/open` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Mở đợt (`DRAFT → OPEN`) |
| `/api/v1/contribution-campaigns/{campaignId}/close` | `POST` | Account `ACTIVE` + `ROLE_MANAGER` | Đóng đợt (`OPEN → CLOSED`) |

### Vòng đời trạng thái

`DRAFT` → `OPEN` → `CLOSED` (một chiều, không mở lại sau khi `CLOSED`):
- **`DRAFT`:** Trạng thái khởi tạo; được phép sửa toàn bộ thông tin qua `PUT`. Không thể đóng trực tiếp từ `DRAFT`.
- **`OPEN`:** Cho phép mở **trước, đúng hoặc sau ngày `startsOn`** (bao gồm mở muộn), miễn đợt chưa hết hạn tại hôm nay theo `Asia/Ho_Chi_Minh` (`endsOn == null || endsOn > today`). Khi đã `OPEN`, khóa sửa thông tin và chỉ có thể chuyển sang `CLOSED`. Việc ghi nhận tiền ở BM-016 vẫn giữ `[startsOn, endsOn)` làm biên kiểm tra ngày thực nhận `receivedOn`.
- **`CLOSED`:** Đóng thủ công bất kỳ lúc nào từ `OPEN`; không cho phép sửa hoặc mở lại.

---

### 1. Tạo đợt đóng góp nháp (`POST /api/v1/contribution-campaigns`)

- **Method / Path:** `POST /api/v1/contribution-campaigns`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER` (actor lấy từ JWT, không nhận từ request).
- **Request (`CreateContributionCampaignRequest`):**

```json
{
  "campaignCode": "TET-2027",
  "campaignName": "Quỹ Tết cho người nghèo 2027",
  "description": "Đợt vận động tự nguyện dịp Tết Nguyên Đán",
  "startsOn": "2026-12-01",
  "endsOn": "2027-01-15"
}
```

| Trường | Kiểu | Bắt buộc | Ràng buộc |
|---|---|---|---|
| `campaignCode` | `String` | Có | DTO tự `trim()` hai đầu **trước** khi kiểm tra `@NotBlank` và `@Size(max = 40)`: chuỗi 40 ký tự kèm khoảng trắng hai đầu được chấp nhận và lưu đúng 40 ký tự; chuỗi rỗng/chỉ khoảng trắng hoặc `> 40` ký tự sau `trim()` trả `400 VALIDATION_FAILED`. Duy nhất không phân biệt hoa thường (`uq_campaign_code`). |
| `campaignName` | `String` | Có | `@NotBlank`, `@Size(max = 200)`. Tự `trim()` trước khi lưu. |
| `description` | `String` | Không | `@Size(max = 500)`. Chuỗi rỗng/chỉ khoảng trắng được chuẩn hóa thành `null`. |
| `startsOn` | `LocalDate` | Có | `@NotNull`, định dạng `YYYY-MM-DD`. Cho phép ở quá khứ, hiện tại hoặc tương lai. |
| `endsOn` | `LocalDate` | Không | `YYYY-MM-DD`; nếu có thì phải sau `startsOn` (`endsOn > startsOn`). |

- **Response `201 Created` (`ContributionCampaignResponse`):**
  - Header: `Location: /api/v1/contribution-campaigns/{campaignId}`

```json
{
  "campaignId": 1,
  "campaignCode": "TET-2027",
  "campaignName": "Quỹ Tết cho người nghèo 2027",
  "description": "Đợt vận động tự nguyện dịp Tết Nguyên Đán",
  "startsOn": "2026-12-01",
  "endsOn": "2027-01-15",
  "status": "DRAFT",
  "createdByAccountId": 2,
  "createdAt": "2026-11-30T08:00:00Z",
  "openedByAccountId": null,
  "openedAt": null,
  "closedByAccountId": null,
  "closedAt": null,
  "version": 0
}
```

- **Lỗi:**
  - `400 VALIDATION_FAILED`, `400 INVALID_REQUEST_BODY`
  - `401` / `403`
  - `422 INVALID_CAMPAIGN_DATES` khi `endsOn != null` và `!endsOn.isAfter(startsOn)`.
  - `409 CAMPAIGN_CODE_EXISTS` (`code: "DUPLICATE_RESOURCE"`) khi `campaignCode` đã tồn tại.
  - `409 CAMPAIGN_CONSTRAINT` khi vi phạm ràng buộc toàn vẹn khác lúc ghi DB.

---

### 2. Sửa đợt nháp (`PUT /api/v1/contribution-campaigns/{campaignId}`)

Chỉ cho phép sửa khi đợt ở trạng thái `DRAFT`, sử dụng Optimistic Locking qua `version`.

- **Method / Path:** `PUT /api/v1/contribution-campaigns/{campaignId}`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request (`UpdateContributionCampaignRequest`):**

```json
{
  "campaignCode": "TET-2027",
  "campaignName": "Quỹ Tết cho người nghèo 2027 (Cập nhật)",
  "description": null,
  "startsOn": "2026-12-05",
  "endsOn": "2027-01-20",
  "version": 0
}
```

| Trường | Kiểu | Bắt buộc | Ràng buộc |
|---|---|---|---|
| `campaignCode` | `String` | Có | DTO tự `trim()` hai đầu **trước** khi kiểm tra `@NotBlank` và `@Size(max = 40)` (chấp nhận đúng 40 ký tự sau `trim()`, từ chối `> 40` ký tự sau `trim()` bằng `400 VALIDATION_FAILED`); duy nhất trừ chính bản ghi hiện tại. |
| `campaignName` | `String` | Có | `@NotBlank`, `@Size(max = 200)`, tự `trim()`. |
| `description` | `String` | Không | `@Size(max = 500)`, blank chuẩn hóa thành `null`. |
| `startsOn` | `LocalDate` | Có | `@NotNull` |
| `endsOn` | `LocalDate` | Không | Nếu có thì phải `> startsOn`. |
| `version` | `Long` | Có | `@NotNull @Min(0)` |

- **Response `200 OK`:** `ContributionCampaignResponse` với `version` tăng lên `1`.
- **Lỗi:**
  - `400 TYPE_MISMATCH`, `400 VALIDATION_FAILED`, `400 INVALID_REQUEST_BODY`
  - `401` / `403`
  - `404 NOT_FOUND` khi không tìm thấy đợt.
  - `409 CAMPAIGN_STATUS_NOT_DRAFT` (`code: "INVALID_STATE"`) khi đợt đang `OPEN` hoặc `CLOSED`.
  - `409 CAMPAIGN_VERSION_CONFLICT` (`code: "CONCURRENCY_CONFLICT"`) khi `version` không khớp.
  - `422 INVALID_CAMPAIGN_DATES` khi `endsOn <= startsOn`.
  - `409 CAMPAIGN_CODE_EXISTS` (`code: "DUPLICATE_RESOURCE"`) khi trùng mã đợt khác.
  - `409 CAMPAIGN_CONSTRAINT` khi vi phạm ràng buộc toàn vẹn lúc lưu.

---

### 3. Xem danh sách đợt đóng góp có phân trang (`GET /api/v1/contribution-campaigns`)

- **Method / Path:** `GET /api/v1/contribution-campaigns?campaignCode=&campaignName=&status=&effectiveOn=&page=0&size=20`
- **Quyền:** Account `ACTIVE` + (`ROLE_MANAGER`, `ROLE_ACCOUNTANT` hoặc `ROLE_USER`).
  - `MANAGER` / `ACCOUNTANT` (kể cả tài khoản kiêm `USER`): xem đủ `DRAFT`, `OPEN`, `CLOSED`.
  - Tài khoản chỉ có `USER`: hệ thống tự động chỉ trả các đợt `OPEN` và `CLOSED` (ẩn hoàn toàn `DRAFT`; nếu lọc `status=DRAFT` trả `200 OK` với danh sách rỗng).
  - `ADMIN` (không kèm `MANAGER`/`ACCOUNTANT`/`USER`): trả `403`.
- **Query Parameters:**

| Tham số | Kiểu | Bắt buộc | Mặc định | Mô tả |
|---|---|---|---|---|
| `campaignCode` | `String` | Không | — | Lọc chứa chuỗi không phân biệt hoa thường (tự `trim()` và escape `%`, `_`, `\`). |
| `campaignName` | `String` | Không | — | Lọc chứa chuỗi không phân biệt hoa thường theo tên đợt. |
| `status` | `Enum` | Không | — | `DRAFT`, `OPEN`, `CLOSED`. |
| `effectiveOn` | `LocalDate` | Không | — | Lọc các đợt có hiệu lực tại ngày này: `startsOn <= effectiveOn` và `(endsOn == null || endsOn > effectiveOn)`. |
| `page` | `Integer` | Không | `0` | Số trang từ `0`. |
| `size` | `Integer` | Không | `20` | Kích thước trang từ `1` đến `100`. |

- **Thứ tự sắp xếp:** `campaignId` tăng dần.
- **Response `200 OK`:** `PageResponse<ContributionCampaignResponse>`.
- **Lỗi:**
  - `400 TYPE_MISMATCH` (`status`, `effectiveOn`, `page`, `size` sai kiểu/định dạng).
  - `401` / `403`
  - `422 INVALID_PAGE` (`page < 0` hoặc `size < 1` hoặc `size > 100`).

---

### 4. Xem chi tiết đợt đóng góp (`GET /api/v1/contribution-campaigns/{campaignId}`)

- **Method / Path:** `GET /api/v1/contribution-campaigns/{campaignId}`
- **Quyền:** Account `ACTIVE` + (`ROLE_MANAGER`, `ROLE_ACCOUNTANT` hoặc `ROLE_USER`).
  - Tài khoản chỉ có `USER`: chỉ xem được đợt đang `OPEN` hoặc `CLOSED`; gọi tới đợt `DRAFT` trả `404 NOT_FOUND` để không lộ sự tồn tại của bản nháp.
- **Response `200 OK`:** `ContributionCampaignResponse`.
- **Lỗi:** `400 TYPE_MISMATCH`, `401` / `403`, `404 NOT_FOUND`.

---

### 5. Mở đợt đóng góp (`POST /api/v1/contribution-campaigns/{campaignId}/open`)

- **Method / Path:** `POST /api/v1/contribution-campaigns/{campaignId}/open`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body:** Không có.
- **Quy tắc nghiệp vụ:**
  - Chỉ mở khi đợt đang ở trạng thái `DRAFT`.
  - Cho phép mở **trước, đúng hoặc sau ngày `startsOn`** (bao gồm mở muộn), miễn đợt chưa hết hạn tại hôm nay theo `Asia/Ho_Chi_Minh`: bắt buộc `endsOn == null || endsOn.isAfter(today)`. Nếu `endsOn <= today`, từ chối `409 CAMPAIGN_ALREADY_ENDED` vì khoảng hiệu lực `[startsOn, endsOn)` đã kết thúc.
  - Mở muộn không làm thay đổi biên `[startsOn, endsOn)` dùng để kiểm tra `receivedOn` khi ghi thu (BM-016).
  - Ghi nhận `status = OPEN`, `openedByAccountId`, `openedAt` (UTC `Instant`).
  - **Thông báo In-App tự động (`AFTER_COMMIT`):** Sau khi transaction mở đợt commit thành công (khi `bluemoon.notification.events.enabled=true`, mặc định bật), hệ thống gửi thông báo `SYSTEM` qua `notification.api.NotificationPublisher` tới toàn bộ tài khoản đang `ACTIVE` (`identity.api.AccountDirectory.findAllActiveAccountIds()`) với `category = CONTRIBUTION`, `priority = NORMAL`, `referenceType = CONTRIBUTION_CAMPAIGN`, `referenceId = campaignId`, `dedupKey = CONTRIB_CAMPAIGN_OPENED:<campaignId>`. Nội dung ghi rõ đợt đóng góp là tự nguyện (không phát sinh công nợ bắt buộc) và diễn đạt đúng khoảng nửa mở `[startsOn, endsOn)` (khi có `endsOn`, ngày nhận cuối là `endsOn - 1`). Nếu phát thông báo lỗi, chỉ ghi log cảnh báo và không rollback thao tác mở đợt.
- **Response `200 OK`:** `ContributionCampaignResponse` với `status = OPEN`, `openedByAccountId`, `openedAt` và `version` tăng.
- **Lỗi:**
  - `400 TYPE_MISMATCH`
  - `401` / `403`
  - `404 NOT_FOUND`
  - `409 CAMPAIGN_STATUS_NOT_DRAFT` (`code: "INVALID_STATE"`) khi đợt không ở trạng thái `DRAFT`.
  - `409 CAMPAIGN_ALREADY_ENDED` (`code: "INVALID_STATE"`) khi `endsOn != null && !endsOn.isAfter(today)`.

---

### 6. Đóng đợt đóng góp (`POST /api/v1/contribution-campaigns/{campaignId}/close`)

- **Method / Path:** `POST /api/v1/contribution-campaigns/{campaignId}/close`
- **Quyền:** Account `ACTIVE` + `ROLE_MANAGER`
- **Request Body:** Không có.
- **Quy tắc nghiệp vụ:**
  - Chỉ đóng khi đợt đang ở trạng thái `OPEN`.
  - `MANAGER` được quyền đóng thủ công bất kỳ lúc nào (trước `startsOn`, trong khoảng hiệu lực, hoặc sau `endsOn`).
  - Sau khi `CLOSED`, không thể mở lại hoặc sửa thông tin.
  - Ghi nhận `status = CLOSED`, `closedByAccountId`, `closedAt` (UTC `Instant`).
- **Response `200 OK`:** `ContributionCampaignResponse` với `status = CLOSED`, `closedByAccountId`, `closedAt` và `version` tăng.
- **Lỗi:**
  - `400 TYPE_MISMATCH`
  - `401` / `403`
  - `404 NOT_FOUND`
  - `409 CAMPAIGN_STATUS_NOT_OPEN` (`code: "INVALID_STATE"`) khi đợt không ở trạng thái `OPEN`.

---

## BM-016 — Hợp đồng liên module `contribution.api` cho Collection

### Phân chia trách nhiệm giữa `contribution` và `collection`

- **`contribution` chịu trách nhiệm:**
  - Lưu trữ và quản lý vòng đời `contribution_campaign`.
  - Cung cấp bean công khai `ContributionTargetValidator` tại package `com.project.bluemoon.contribution.api` để kiểm tra tính hợp lệ của cặp `(campaignId, householdId)` tại ngày thực nhận tiền `receivedOn` (suy từ `receivedAt` theo `Asia/Ho_Chi_Minh`).
  - Ủy quyền kiểm tra hiệu lực hộ cho `residency.api.HouseholdLookup` (chỉ kiểm tra khoảng `[startedOn, closedOn)` của hộ, không bắt buộc hộ đang ở một căn).
- **`collection` chịu trách nhiệm:**
  - Ghi nhận `payment` và `receipt` (`purpose_type = CONTRIBUTION`, `campaign_id`, `household_id`, `amount`).
  - Chống ghi trùng / double-submit (`idempotency_key`, `request_hash`, `(payment_id, campaign_id, household_id)`).
  - Xử lý `VOID` chứng từ đóng góp nhập nhầm và tổng hợp số thực thu đối chiếu về nguồn.
  - Bảo toàn tính tự nguyện: hộ chưa đóng không phát sinh công nợ hay hóa đơn.

### Chữ ký và kiểu dữ liệu trong `com.project.bluemoon.contribution.api`

`validateForSettlement(long campaignId, long householdId, Instant requestCreatedAt, Instant receivedAt)` dùng khi kế toán đối soát yêu cầu QR có sẵn. Hàm tham gia transaction của Collection (`MANDATORY`) và khóa chia sẻ đợt rồi hộ như `validateForCollection`. Thiếu một trong hai thời điểm trả 422 `INVALID_RECEIVED_DATE`. Đợt `DRAFT` hoặc yêu cầu tạo từ lúc đóng đợt trở đi trả 409 `CAMPAIGN_STATUS_NOT_OPEN`. Tiền nhận sau `closedAt` trả 409 `CAMPAIGN_CLOSED_BEFORE_RECEIPT`. Ngày thực nhận theo giờ Việt Nam vẫn phải nằm trong khoảng hiệu lực của đợt và hộ.

Package `com.project.bluemoon.contribution.api` gồm:
1. `ContributionCampaignStatus` (`enum`: `DRAFT`, `OPEN`, `CLOSED`)
2. `ContributionTarget` (`record`):
   ```java
   public record ContributionTarget(
           long campaignId,
           String campaignCode,
           String campaignName,
           LocalDate campaignStartsOn,
           LocalDate campaignEndsOn,
           ContributionCampaignStatus campaignStatus,
           long householdId,
           String householdCode,
           LocalDate householdStartedOn,
           LocalDate householdClosedOn,
           LocalDate validatedOn
   ) {}
   ```
3. `ContributionTargetValidator` (`public interface`, triển khai bởi class package-private `ContributionTargetValidatorImpl` ủy quyền vào `ContributionCampaignService`):
   ```java
   public interface ContributionTargetValidator {

       /**
        * Xác nhận đợt đóng góp và hộ gia đình hợp lệ tại ngày thực nhận tiền {@code receivedOn}
        * để module Collection ghi nhận khoản đóng góp tự nguyện.
        *
        * <p>Bắt buộc tham gia transaction đang mở của bên gọi ({@code Propagation.MANDATORY}) để
        * khóa chia sẻ ({@code PESSIMISTIC_READ} / {@code FOR SHARE}) trên cả
        * {@code contribution_campaign} và {@code household} (qua
        * {@code HouseholdLookup.findEligibilityOnForShare}) được giữ cho tới khi Collection ghi xong
        * {@code payment}/{@code receipt} và commit:
        * <ul>
        *   <li>Nếu gọi ngoài transaction đang hoạt động, Spring sẽ ném
        *       {@link IllegalTransactionStateException} thay vì tự mở và nhả khóa sớm.</li>
        *   <li>Nếu giao dịch ghi thu lấy khóa trước, thao tác đóng đợt hoặc đóng hộ ({@code FOR UPDATE})
        *       phải chờ cho tới khi transaction của Collection hoàn tất.</li>
        *   <li>Nếu thao tác đóng hộ lấy khóa {@code FOR UPDATE} trước, {@code validateForCollection}
        *       sẽ chờ và đọc được {@code closedOn} mới nhất sau khi giao dịch đóng hộ commit.</li>
        * </ul>
        */
       ContributionTarget validateForCollection(long campaignId, long householdId, LocalDate receivedOn);

       /**
        * Xác nhận đối soát yêu cầu QR đóng góp trong cùng transaction ({@code Propagation.MANDATORY}, khóa {@code FOR SHARE}).
        * Cho phép đợt đã {@code CLOSED} khi QR được tạo trước {@code closedAt} và {@code receivedAt <= closedAt}.
        * Từ chối {@code 422 INVALID_RECEIVED_DATE} nếu {@code receivedAt} trước phút tạo QR ({@code requestCreatedAt} cắt theo phút),
        * và {@code 409 CAMPAIGN_CLOSED_BEFORE_RECEIPT} nếu tiền về sau {@code closedAt}.
        */
       ContributionTarget validateForSettlement(
               long campaignId, long householdId, Instant requestCreatedAt, Instant receivedAt);
   }
   ```

### Lưu ý tích hợp giao dịch cho Collection

- **Kiểm tra quyền HTTP:** `validateForCollection(...)` là hợp đồng nội bộ liên module nên **không** tự gọi `CurrentAccount`. Controller/service của `collection` tự kiểm tra quyền (`ACCOUNTANT` `ACTIVE`) trước khi gọi.
- **Transaction bắt buộc (`Propagation.MANDATORY`) và khóa đồng thời:** Collection **bắt buộc** phải gọi `validateForCollection(...)` bên trong `@Transactional` của thao tác ghi `payment`/`receipt` (với `receivedOn = LocalDate.ofInstant(receivedAt, TimeConstants.BUSINESS_ZONE)`).
  - Hàm dùng `@Transactional(propagation = Propagation.MANDATORY)` (cùng `HouseholdLookup.findEligibilityOnForShare` cũng dùng `Propagation.MANDATORY`); gọi ngoài transaction đang hoạt động sẽ ném `IllegalTransactionStateException` để không xảy ra tình huống tự mở/đóng transaction và nhả khóa sớm trước khi ghi tiền.
  - Hàm lấy khóa `PESSIMISTIC_READ` (`FOR SHARE`) theo thứ tự cố định: `contribution_campaign` trước, `household` sau, giữ hiệu lực của cả đợt và hộ cho tới khi transaction ghi `payment`/`receipt` kết thúc.
  - Tuần tự hóa 2 chiều với thao tác đóng hộ (`POST /api/v1/households/{id}/close`, vốn khóa `FOR UPDATE` trên `household`):
    1. Nếu giao dịch ghi thu lấy `FOR SHARE` trước: đóng hộ (`FOR UPDATE`) phải chờ tới khi transaction ghi thu commit/rollback.
    2. Nếu giao dịch đóng hộ lấy `FOR UPDATE` trước: `validateForCollection` chờ tới khi đóng hộ commit và đọc được `closedOn` mới nhất (nếu `closedOn <= receivedOn`, ném `409 HOUSEHOLD_NOT_ELIGIBLE_ON_DATE`).
- **Thứ tự kiểm tra và lỗi ném ra:**
  0. Gọi ngoài transaction đang mở → `IllegalTransactionStateException`.
  1. `receivedOn == null` → `BusinessException("INVALID_RECEIVED_DATE", ...)` (`422`).
  2. Không tìm thấy `campaignId` → `ResourceNotFoundException` (`404 NOT_FOUND`).
  3. Đợt chưa `OPEN` (`DRAFT` hoặc `CLOSED`) → `ConflictException("CAMPAIGN_STATUS_NOT_OPEN", ...)` (`409`, `code = "INVALID_STATE"`).
  4. `receivedOn` nằm ngoài `[startsOn, endsOn)` (`receivedOn < startsOn` hoặc `endsOn != null && receivedOn >= endsOn`) → `ConflictException("CAMPAIGN_NOT_ELIGIBLE_ON_DATE", ...)` (`409`, `code = "INVALID_STATE"`).
  5. Gọi `HouseholdLookup.findEligibilityOnForShare(householdId, receivedOn)`:
     - Không tìm thấy `householdId` → `ResourceNotFoundException` (`404 NOT_FOUND`).
     - Hộ chưa có hiệu lực hoặc đã đóng tại `receivedOn` (`!eligible`) → `ConflictException("HOUSEHOLD_NOT_ELIGIBLE_ON_DATE", ...)` (`409`, `code = "INVALID_STATE"`).
  6. Hợp lệ → trả `ContributionTarget`.

### Đóng hộ lùi ngày sau khi ghi thu (CONFIRMED)

Cho phép đóng hộ lùi ngày theo quy tắc của `residency`, kể cả khi đã có khoản đóng góp tại ngày `receivedOn >= closedOn`. Giữ nguyên biên nhận đã ghi nhận trong khoản thu `POSTED` để đối chiếu lịch sử. Kế toán chỉ thực hiện `VOID` trong `collection` khi xác định chứng từ nhập sai.

Khoản thu mới có `receivedOn >= closedOn` bị từ chối với 409 `HOUSEHOLD_NOT_ELIGIBLE_ON_DATE`. Collection tiếp tục kiểm tra qua `ContributionTargetValidator` và `HouseholdLookup`. Thao tác đóng hộ do Residency xử lý độc lập với Collection.

### Ma trận kiểm thử BM-016

| Nhóm kiểm thử | Kịch bản bắt buộc | Kỳ vọng | Trạng thái |
|---|---|---|---|
| `residency.api.HouseholdLookup` | Ngày `< startedOn`, `== startedOn`, giữa khoảng khi `ACTIVE`, hộ chưa gắn căn (`occupancy`), sau `HEAD_TRANSFER`, hộ `CLOSED` tại `closedOn - 1`, `== closedOn`, `> closedOn`, hộ chưa có `HEAD`, `householdId` không tồn tại, `effectiveOn == null`; kiểm thử 2 chiều `findEligibilityOnForShare` (`FOR SHARE`) vs `close` (`FOR UPDATE`) trên MySQL | Đúng boolean `eligible`, đúng `404`/`422`, tuần tự hóa đúng cả 2 chiều và đọc được `closedOn` mới nhất | Đã kiểm thử trong `residency` |
| `contribution.api.ContributionTargetValidator` | Đợt `DRAFT`/`CLOSED`; ngày nhận `< startsOn`, `== startsOn`, `== endsOn - 1`, `== endsOn`, `endsOn == null`; hộ `< startedOn`, `== startedOn`, `== closedOn - 1` khi đã đóng hộ, `== closedOn`, hộ không có căn; `campaignId`/`householdId` không tồn tại; `receivedOn == null`; đồng thời `FOR SHARE` vs `campaign.close` (`FOR UPDATE`) và 2 chiều `FOR SHARE` vs `household.close` (`FOR UPDATE`) trên MySQL | Trả `ContributionTarget` khi hợp lệ; đúng `404`/`409`/`422` khi vi phạm; đóng hộ chờ khi ghi thu giữ khóa trước và validator đọc `closedOn` mới khi đóng hộ giữ khóa trước | Đã kiểm thử trong `contribution` |
| Tích hợp ghi thu trong `collection` | Tạo `payment` + `receipt(purpose_type = CONTRIBUTION)`, chống ghi trùng (`idempotency_key`), `VOID` khoản đóng góp, xác nhận không phát sinh công nợ. Đóng hộ lùi ngày giữ nguyên chứng từ đã ghi và từ chối khoản thu mới tại hoặc sau ngày đóng | BM-013/BM-014/BM-016 | Đã tích hợp |

---

## Bảng tra cứu mã lỗi Contribution

| `errorCode` | `code` | HTTP Status | Điều kiện kích hoạt |
|---|---|---|---|
| `VALIDATION_FAILED` | `VALIDATION_FAILED` | `400` | Vi phạm annotation validation trên DTO request |
| `INVALID_REQUEST_BODY` | `INVALID_REQUEST_BODY` | `400` | JSON hỏng cú pháp, sai kiểu dữ liệu hoặc định dạng ngày |
| `TYPE_MISMATCH` | `TYPE_MISMATCH` | `400` | Path variable hoặc query param sai kiểu/enum/ngày |
| `UNAUTHORIZED` | `UNAUTHORIZED` | `401` | Chưa xác thực hoặc token không hợp lệ |
| `FORBIDDEN` | `FORBIDDEN` | `403` | Tài khoản chưa `ACTIVE` hoặc không có role phù hợp |
| `NOT_FOUND` | `NOT_FOUND` | `404` | Không tìm thấy `contribution_campaign` hoặc `household` |
| `INVALID_PAGE` | `INVALID_PAGE` | `422` | `page < 0` hoặc `size` ngoài `1..100` |
| `INVALID_CAMPAIGN_DATES` | `INVALID_CAMPAIGN_DATES` | `422` | `endsOn != null` và `endsOn <= startsOn` |
| `INVALID_RECEIVED_DATE` | `INVALID_RECEIVED_DATE` | `422` | `receivedOn == null`, thiếu `requestCreatedAt`/`receivedAt`, hoặc `receivedAt` trước phút tạo QR trong `validateForSettlement` |
| `CAMPAIGN_CODE_EXISTS` | `DUPLICATE_RESOURCE` | `409` | Mã `campaignCode` đã tồn tại (không phân biệt hoa thường) |
| `CAMPAIGN_VERSION_CONFLICT` | `CONCURRENCY_CONFLICT` | `409` | `version` không khớp khi `PUT` cập nhật nháp |
| `CAMPAIGN_STATUS_NOT_DRAFT` | `INVALID_STATE` | `409` | Gọi `PUT` hoặc `POST /open` khi đợt không ở trạng thái `DRAFT` |
| `CAMPAIGN_STATUS_NOT_OPEN` | `INVALID_STATE` | `409` | Gọi `POST /close`, `validateForCollection`, hoặc `validateForSettlement` khi đợt `DRAFT` / đóng trước khi tạo QR |
| `CAMPAIGN_CLOSED_BEFORE_RECEIPT` | `INVALID_STATE` | `409` | Gọi `validateForSettlement` khi đợt đã `CLOSED` và `receivedAt > closedAt` |
| `CAMPAIGN_ALREADY_ENDED` | `INVALID_STATE` | `409` | Gọi `POST /open` khi `endsOn != null` và `endsOn <= today` (`Asia/Ho_Chi_Minh`) |
| `CAMPAIGN_NOT_ELIGIBLE_ON_DATE` | `INVALID_STATE` | `409` | `receivedOn` nằm ngoài khoảng `[startsOn, endsOn)` của đợt |
| `HOUSEHOLD_NOT_ELIGIBLE_ON_DATE` | `INVALID_STATE` | `409` | Hộ chưa bắt đầu hoặc đã đóng tại `receivedOn` |
| `CAMPAIGN_CONSTRAINT` | `CAMPAIGN_CONSTRAINT` | `409` | Vi phạm ràng buộc toàn vẹn khác ở tầng DB khi lưu đợt |
| `DUPLICATE_RESOURCE` | `DUPLICATE_RESOURCE` | `409` | Lỗi ràng buộc DB chưa phân loại qua handler dùng chung |
