# BM-006 - Nền dữ liệu và API unit

**Nhánh tích hợp:** `residency` *(bổ sung hardening BM-006 trên `fix/property-bm006-hardening`)*

**Trạng thái:** Đang xử lý các góp ý review ngày 14/11/2026 qua các PR `fix/property-*` vào nhánh `residency`.

**Cập nhật:** 2026-11-18

## Đọc nhanh

Tài liệu này ghi nhận kết quả triển khai nền dữ liệu và API của module `property` trên nhánh tích hợp `residency`. `docs/backlog.md` là nơi ghi trạng thái chính thức của từng item.

BM-007 (`V5`) đã có trên `residency`; các phần tách ở PR song song gồm `property.api.UnitLookup` (PR 1) và migration `V8` đóng kỳ BM-007 (PR 2) đang chờ merge vào `residency`.

## Tóm tắt kỹ thuật đã triển khai

### 1. Migration & Entity/Repository (`V4__create_property_unit.sql`)

- `src/main/resources/db/migration/V4__create_property_unit.sql` tạo bảng `unit`:
  - `unit_id` làm khóa chính; `unit_code` là mã duy nhất (`uq_unit_code`).
  - `floor_number` (validation `-5..200`), `unit_type` (`APARTMENT`, `PENTHOUSE`, `KIOSK` theo L-01) và `billable_area_m2` (`DECIMAL(12,2)`).
  - `status` gồm `DRAFT` hoặc `ACTIVE`. `DRAFT` cho phép `billable_area_m2` là `NULL`; `ACTIVE` bắt buộc `billable_area_m2 > 0` và có `activated_at`.
  - `created_by_account_id` tham chiếu `user_account(account_id)`; `created_at` và `version` phục vụ truy vết và kiểm soát cập nhật đồng thời.
- `UnitEntity` hỗ trợ:
  - `replaceDraft(...)`: cập nhật toàn bộ trường khi còn `DRAFT`.
  - `updateActiveLocation(unitCode, floorNumber)`: cho phép `MANAGER` sửa mã căn và tầng khi nhập nhầm sau khi đã `ACTIVE`, giữ bất biến `unitType` và `billableAreaM2` theo L-04.
  - `activate(activatedAt)`: chuyển từ `DRAFT` sang `ACTIVE` khi đã có diện tích dương.
- `UnitRepository` kế thừa `JpaRepository` và `JpaSpecificationExecutor`, kết hợp `UnitSpecifications` và `UnitSearchCriteria` để lọc theo `unitCode` (chuẩn hóa uppercase, tự escape ký tự `%`, `_`, `\`), `floorNumber`, `unitType`, `status`, cùng `lockById` (`PESSIMISTIC_WRITE`).

### 2. Service, Controller, Exception & Phân quyền

- Đã xóa `PropertyException` và `PropertyExceptionHandler` riêng của module `property`; tập trung hằng mã lỗi BM-006 tại `PropertyErrors` cùng `GlobalExceptionHandler` (`BusinessException`, `ResourceNotFoundException` -> `404`, `ConflictException` -> `409`). *(Lưu ý: trên nền hiện tại `BusinessException` đang map sang `422` kèm khóa `errorCode`, sẽ chuẩn hóa về `400` kèm khóa `code` trong PR dùng chung `S-2`).*
- `PUT /api/v1/units/{id}` dùng `UpdateUnitRequest` bắt buộc `version >= 0` (lệch trả `409 UNIT_VERSION_CONFLICT`); `DELETE` nháp đang có tham chiếu khóa ngoại trả `409 UNIT_IN_USE`; `unitCode` siết chuẩn `[A-Z0-9_-]{1,40}` và `floorNumber` trong `[-5..200]`.
- `PropertyActor` và `SecurityPropertyActor` tách rõ 2 mức quyền:
  - `requireManagerAccountId()`: yêu cầu tài khoản `ACTIVE` có `ROLE_MANAGER` cho các thao tác ghi (`POST`, `PUT`, `DELETE`, `POST /activate`).
  - `requireUnitViewerAccountId()`: yêu cầu tài khoản `ACTIVE` có `ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT` cho các thao tác đọc (`GET /api/v1/units/{id}`, `GET /api/v1/units`).
- `UnitService` tạm giữ `findSummary(long id)` trả `UnitSummaryResponse` trong lúc chờ merge contract công khai `property.api.UnitLookup` (PR 1).

## Kết quả kiểm chứng

Thiết lập biến môi trường `TEST_DB_URL` (hoặc `TEST_DB_PORT`), `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` (không commit mật khẩu vào Git hoặc tài liệu), sau đó chạy test với MySQL 8.4:

- **Kiểm chứng toàn bộ module `property` trên `fix/property-bm006-hardening` (18/11/2026 trên MySQL 8.4.13, Flyway `V1, V3..V7`, `ddl-auto=validate`):**
  - Phạm vi chạy: toàn bộ `com.project.bluemoon.property.**` (gắn `TEST_DB_PORT`, `TEST_DB_USERNAME`, `TEST_DB_PASSWORD` trỏ MySQL 8.4 test)
  - Kết quả: **`Tests run: 60, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`)**:
    - `UnitServiceTest`: `19/19 PASS`
    - `UnitControllerHttpTest`: `10/10 PASS`
    - `SecurityPropertyActorTest`: `8/8 PASS`
    - `UnitOwnershipServiceTest`: `8/8 PASS`
    - `UnitSecurityHttpTest`: `6/6 PASS` (JWT/Security filter thật với `ROLE_MANAGER`, `ROLE_ACCOUNTANT`, `ROLE_USER`, `PENDING_VERIFICATION`, `DISABLED`)
    - `UnitRepositoryMySqlTest`: `5/5 PASS` (round-trip, `uq_unit_code`, `ck_unit_area`, `ck_unit_activation`, `fk_unit_creator` trên MySQL thật)
    - `UnitSpecificationsTest`: `3/3 PASS` (lọc `unitCode`, escape `%`/`_`, kết hợp filter tầng/loại/trạng thái trên MySQL thật)
    - `UnitLifecycleMySqlIntegrationTest`: `1/1 PASS` (luồng CRUD -> `UNIT_VERSION_CONFLICT` -> `activate` -> immutable `billableAreaM2` -> `ONLY_DRAFT_UNIT_CAN_BE_DELETED` -> `delete` 204 -> `get` 404 trên MySQL thật)
