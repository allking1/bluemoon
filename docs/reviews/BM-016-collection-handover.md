> [!NOTE]
> **LƯU TRỮ (ARCHIVED):** Tài liệu review/bàn giao lịch sử trước khi merge vào `main`. Trạng thái chính thức hiện tại xem tại [docs/backlog.md](../backlog.md) và [ADR-001](../decisions/ADR-001-full-audit-and-refactor.md).

# Bàn giao hợp đồng BM-016 cho module Collection

- **Phạm vi:** Tài liệu bàn giao tích hợp từ `contribution` và `residency` (`hunganh`) sang `collection` cho BM-016 (ghi nhận đóng góp tự nguyện theo đợt và hộ).
- **Trạng thái hiện tại:** `BM-015` đang ở `In Review`; `BM-016` đang ở `In Progress` (đã xong `residency.api` và `contribution.api`, chờ tích hợp phía `collection`).
- **Chi tiết tham chiếu:** [Contract Contribution](../api/contribution.md#bm-016--hợp-đồng-liên-module-contributionapi-cho-collection) · [Contract Residency](../api/residency.md#hợp-đồng-liên-module-residencyapi-bm-016)

---

## 1. Hợp đồng validator & cách gọi

- **Spring Bean công khai:** `com.project.bluemoon.contribution.api.ContributionTargetValidator`
- **Chữ ký:**
  ```java
  ContributionTarget validateForCollection(long campaignId, long householdId, LocalDate receivedOn);
  ```
- **Dữ liệu trả về (`ContributionTarget`):** `campaignId`, `campaignCode`, `campaignName`, `campaignStartsOn`, `campaignEndsOn`, `campaignStatus`, `householdId`, `householdCode`, `householdStartedOn`, `householdClosedOn`, `validatedOn`.
- **Cách tính `receivedOn` theo giờ Việt Nam:**
  ```java
  LocalDate receivedOn = LocalDate.ofInstant(receivedAt, TimeConstants.BUSINESS_ZONE); // Asia/Ho_Chi_Minh
  ```
  Không dùng `LocalDate.now()` theo múi giờ máy; luôn quy đổi từ `receivedAt` (`Instant` UTC) sang `TimeConstants.BUSINESS_ZONE`.

---

## 2. Yêu cầu transaction và thứ tự khóa

- **Phân quyền:** `validateForCollection` là API nội bộ liên module nên **không** gọi `CurrentAccount`. Service của `collection` tự kiểm tra quyền (`ACCOUNTANT` `ACTIVE`) trước khi thực hiện.
- **Transaction bắt buộc (`Propagation.MANDATORY`):**
  - Service của `collection` phải mở sẵn `@Transactional` ở use case ghi thu, rồi gọi `validateForCollection(...)` **và** ghi `payment` + `receipt` **trong cùng một transaction** đó.
  - Nếu gọi `validateForCollection(...)` ngoài transaction đang mở, Spring ném `org.springframework.transaction.IllegalTransactionStateException` (không tự mở transaction ngắn để tránh nhả khóa trước khi ghi `payment`/`receipt`).
- **Thứ tự khóa (`PESSIMISTIC_READ` / `FOR SHARE`):**
  1. Khóa chia sẻ dòng `contribution_campaign` (`findByIdForShare`) — kiểm tra `status == OPEN` và `receivedOn ∈ [startsOn, endsOn)`.
  2. Khóa chia sẻ dòng `household` qua `residency.api.HouseholdLookup.findEligibilityOnForShare` — kiểm tra `receivedOn ∈ [startedOn, closedOn)` (không bắt buộc có `household_occupancy`).
  - Khóa `FOR SHARE` được giữ tới khi transaction của `collection` commit/rollback:
    - Nếu giao dịch ghi thu lấy khóa trước → thao tác đóng đợt hoặc đóng hộ (`FOR UPDATE`) phải chờ.
    - Nếu thao tác đóng đợt/đóng hộ lấy khóa `FOR UPDATE` trước → `validateForCollection` chờ và đọc được trạng thái/`closedOn` mới nhất đã commit.

---

## 3. Lỗi trả về từ `validateForCollection`

| Tình huống | Exception | HTTP / Mã lỗi |
|---|---|---|
| Gọi ngoài transaction đang mở | `IllegalTransactionStateException` | Lỗi hợp đồng lập trình (500 nếu không bọc) |
| `receivedOn == null` | `BusinessException` | `422` `INVALID_RECEIVED_DATE` |
| Không thấy `campaignId` hoặc `householdId` | `ResourceNotFoundException` | `404` `NOT_FOUND` |
| Đợt đang `DRAFT` hoặc `CLOSED` | `ConflictException` | `409` `CAMPAIGN_STATUS_NOT_OPEN` (`code: INVALID_STATE`) |
| `receivedOn` ngoài `[startsOn, endsOn)` | `ConflictException` | `409` `CAMPAIGN_NOT_ELIGIBLE_ON_DATE` (`code: INVALID_STATE`) |
| Hộ chưa có hiệu lực hoặc đã đóng tại `receivedOn` | `ConflictException` | `409` `HOUSEHOLD_NOT_ELIGIBLE_ON_DATE` (`code: INVALID_STATE`) |

---

## 4. Phần `collection` còn phải thực hiện cho BM-016

1. **Ghi nhận tiền & biên nhận:** tạo `payment` và `receipt` (`purpose_type = CONTRIBUTION`, `campaign_id`, `household_id`, `amount`) trong cùng transaction sau khi `validateForCollection` thành công; giữ nguyên tắc đóng góp tự nguyện, hộ chưa đóng không phát sinh công nợ (L-12).
2. **Chống ghi trùng / double submit:** khóa `idempotency_key`, `request_hash` và ràng buộc duy nhất theo cặp `(payment_id, campaign_id, household_id)` (L-10).
3. **Nghiệp vụ `VOID`:** cho phép hủy nhập nhầm có dấu vết (`voided_by_account_id`, `voided_at`, `void_reason`), không hard-delete và không triển khai refund/prepayment ở V1 (L-11).
4. **Đối chiếu tổng thu:** tổng `receipt` phải bằng `payment`, loại trừ các giao dịch đã `VOID`, không cộng trùng payment và receipt hai lần (L-10).

---

## 5. Điểm mở cần chốt: Đóng hộ lùi ngày sau khi khoản thu đã commit

- **Tình huống:** Sau khi một khoản đóng góp tại ngày `receivedOn` đã **commit** vào `payment`/`receipt`, nếu `MANAGER` gọi đóng hộ lùi ngày với `closedOn <= receivedOn` thì xử lý thế nào?
- **Phương án đề xuất (Trạng thái: OPEN — chờ `hunganh` và người phụ trách `collection` thống nhất):**
  - Cho phép đóng hộ lùi ngày theo quy tắc hiện hành của `residency` (không kiểm tra ngược sang bảng `receipt` của `collection` để giữ đúng phân tầng một chiều).
  - Giữ nguyên biên nhận đóng góp đã ghi hợp lệ như chứng từ lịch sử đã thu thực tế tại thời điểm đó; nếu phát hiện thu nhầm đối tượng/ngày thì dùng thao tác `VOID` ở `collection`.
  - Quyết định này giữ ở trạng thái **OPEN** cho tới khi hai bên xác nhận đồng ý (và chỉ ghi `CONFIRMED` vào `docs/domain.md` sau khi chốt).
