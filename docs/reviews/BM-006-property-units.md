> [!NOTE]
> **LƯU TRỮ (ARCHIVED):** Tài liệu review/bàn giao lịch sử trước khi merge vào `main`. Trạng thái chính thức hiện tại xem tại [docs/backlog.md](../backlog.md) và [ADR-001](../decisions/ADR-001-full-audit-and-refactor.md).

# BM-006 - Nền dữ liệu và API unit

**Nhánh tích hợp:** `residency` *(nhánh tổng hợp Đợt 1 `fix/property`)*

**Trạng thái:** Đã hoàn thiện phần sửa review Đợt 1 cho BM-006, BM-007 và `property.api` trên nhánh `fix/property` chờ merge vào `residency`.

**Cập nhật:** 2026-11-19

## Đọc nhanh

Tài liệu này ghi nhận kết quả triển khai nền dữ liệu và API của module `property` (`BM-006`, `BM-007` và `property.api`). `docs/backlog.md` là nơi ghi trạng thái chính thức của từng item.

## Tóm tắt kỹ thuật đã triển khai

### 1. Migration & Entity/Repository (`V4`, `V5`, `V8`)

- `src/main/resources/db/migration/V4__create_property_unit.sql` tạo bảng `unit`:
  - `unit_id` làm khóa chính; `unit_code` là mã duy nhất (`uq_unit_code`).
  - `floor_number` (validation `-5..200`), `unit_type` (`APARTMENT`, `PENTHOUSE`, `KIOSK` theo L-01) và `billable_area_m2` (`DECIMAL(12,2)`).
  - `status` gồm `DRAFT` hoặc `ACTIVE`. `DRAFT` cho phép `billable_area_m2` là `NULL`; `ACTIVE` bắt buộc `billable_area_m2 > 0` và có `activated_at`.
  - `created_by_account_id` tham chiếu `user_account(account_id)`; `created_at` và `version` phục vụ truy vết và kiểm soát cập nhật đồng thời.
- `V5__create_unit_ownership_and_billing_responsibility.sql` tạo `unit_ownership` và `billing_responsibility`.
- `V8__add_closure_audit_to_ownership_and_responsibility.sql` bổ sung `closed_by_account_id` và `closed_at` phục vụ truy vết đóng kỳ/chuyển nhượng.
- `UnitEntity` hỗ trợ:
  - `replaceDraft(...)`: cập nhật toàn bộ trường khi còn `DRAFT`.
  - `updateActiveLocation(unitCode, floorNumber)`: cho phép `MANAGER` sửa mã căn và tầng khi nhập nhầm sau khi đã `ACTIVE`, giữ bất biến `unitType` và `billableAreaM2` theo L-04.
  - `activate(activatedAt)`: chuyển từ `DRAFT` sang `ACTIVE` khi đã có diện tích dương.
- `UnitRepository` kế thừa `JpaRepository` và `JpaSpecificationExecutor`, kết hợp `UnitSpecifications` và `UnitSearchCriteria` để lọc theo `unitCode` (chuẩn hóa uppercase, tự escape ký tự `%`, `_`, `\`), `floorNumber`, `unitType`, `status`, cùng `lockById` (`PESSIMISTIC_WRITE`).

### 2. Service, Controller, Exception, Phân quyền & Contract công khai

- Đã xóa `PropertyException` và `PropertyExceptionHandler` riêng của module `property`; tập trung hằng mã lỗi BM-006 & BM-007 tại `PropertyErrors` cùng `GlobalExceptionHandler` (`BusinessException`, `ResourceNotFoundException` -> `404`, `ConflictException` -> `409`). *(Lưu ý: trên nền hiện tại `BusinessException` đang map sang `422` kèm khóa `errorCode`, sẽ chuẩn hóa về `400` kèm khóa `code` trong PR dùng chung `S-2`).*
- `PUT /api/v1/units/{id}` dùng `UpdateUnitRequest` bắt buộc `version >= 0` (lệch trả `409 UNIT_VERSION_CONFLICT`); `DELETE` nháp đang có tham chiếu khóa ngoại trả `409 UNIT_IN_USE`; `unitCode` siết chuẩn `[A-Z0-9_-]{1,40}` và `floorNumber` trong `[-5..200]`.
- Bổ sung đóng kỳ sở hữu/người chịu phí (`POST .../close`), `GET` chi tiết theo id, chặn chuyển nhượng lùi ngày đè kỳ chịu phí bắt đầu `>= transferDate`, và tính tổng `sharePercentage` theo từng mốc biên giao nhau.
- `PropertyActor` và `SecurityPropertyActor` tách rõ 2 mức quyền:
  - `requireManagerAccountId()`: yêu cầu tài khoản `ACTIVE` có `ROLE_MANAGER` cho các thao tác ghi (`POST`, `PUT`, `DELETE`, `POST /activate`, ownership/responsibility).
  - `requireUnitViewerAccountId()`: yêu cầu tài khoản `ACTIVE` có `ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT` cho các thao tác đọc (`GET`).
- Cung cấp contract công khai `com.project.bluemoon.property.api.UnitLookup` (`findSummary(long)` -> `UnitSummary`); `UnitService.findSummary(long)` được gắn `@Deprecated(forRemoval = true)` làm cầu nối tạm trong lúc `residency` chuyển đổi.

## Kết quả kiểm chứng

Thiết lập biến môi trường `TEST_DB_URL` (hoặc `TEST_DB_PORT`), `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` (không commit mật khẩu vào Git hoặc tài liệu), sau đó chạy test với MySQL 8.4:

- **Kiểm chứng toàn repo trên nhánh `fix/property` (19/11/2026 trên MySQL 8.4.13, Flyway `V1, V3..V8`, `ddl-auto=validate`):**
  - Phạm vi chạy: toàn bộ test suite (`BluemoonApplicationTests`, `identity`, `property`, `residency`, `security`) trỏ DB test qua `TEST_DB_PORT`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD`
  - Kết quả: **`Tests run: 151, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`)**, trong đó module **`property` đạt `78/78 PASS`**:
    - `UnitServiceTest`: `19/19 PASS`
    - `UnitOwnershipServiceTest`: `14/14 PASS`
    - `UnitControllerHttpTest`: `10/10 PASS`
    - `UnitOwnershipMySqlIntegrationTest`: `8/8 PASS` (ngày biên, `I-1`, `V5`/`V8`, đồng sở hữu, `BUILDING_TENANT`, đóng kỳ trên MySQL thật)
    - `SecurityPropertyActorTest`: `8/8 PASS`
    - `UnitSecurityHttpTest`: `6/6 PASS` (JWT/Security filter thật)
    - `UnitRepositoryMySqlTest`: `5/5 PASS` (round-trip, `uq_unit_code`, `ck_unit_area`, `ck_unit_activation`, `fk_unit_creator` trên MySQL thật)
    - `UnitSpecificationsTest`: `3/3 PASS` (lọc `unitCode`, escape `%`/`_`, kết hợp filter trên MySQL thật)
    - `UnitLookupTest`: `2/2 PASS` (`property.api.UnitLookup`)
    - `UnitOwnershipSecurityAndConcurrencyHttpTest`: `2/2 PASS` (ma trận HTTP 9 endpoint & concurrency 2 thread trên MySQL thật)
    - `UnitLifecycleMySqlIntegrationTest`: `1/1 PASS` (full lifecycle -> `UNIT_VERSION_CONFLICT` -> `activate` -> immutable `billableAreaM2` -> `ONLY_DRAFT_UNIT_CAN_BE_DELETED` -> `delete` 204 -> `get` 404 trên MySQL thật)
  - Các module còn lại trong cùng lần chạy: `identity` `37/37 PASS`, `residency` `33/33 PASS`, `security` `2/2 PASS`, `BluemoonApplicationTests` `1/1 PASS`.
