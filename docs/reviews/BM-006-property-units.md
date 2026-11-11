# BM-006 - Nền dữ liệu và API unit

**Branch:** `feat/BM-006-property-units`

**Trạng thái:** Đã hoàn thiện code, tài liệu và chạy PASS toàn bộ 95/95 test (bao gồm cả MySQL integration test & JWT Security HTTP test).

**Cập nhật:** 2026-11-11

## Đọc nhanh

Tài liệu này ghi nhận kết quả triển khai trên nhánh `feat/BM-006-property-units` sau khi đã ghép nhánh `identity` và xử lý các góp ý review (P-1..P-9). `docs/backlog.md` là nơi ghi trạng thái chính thức của BM-006.

BM-007 (sở hữu, đại diện chịu phí, BUILDING_TENANT và chuyển nhượng) được triển khai tách riêng trên nhánh `feat/BM-007-ownership-billing-responsibility` với migration `V5`.

## Những thay đổi đã hoàn thiện trên nhánh BM-006

### 1. Migration & Entity/Repository (`V4__create_property_unit.sql`)

- `src/main/resources/db/migration/V4__create_property_unit.sql` tạo bảng `unit`:
  - `unit_id` làm khóa chính; `unit_code` là mã duy nhất (`uq_unit_code`).
  - `floor_number`, `unit_type` (`APARTMENT`, `PENTHOUSE`, `KIOSK` theo L-01) và `billable_area_m2` (`DECIMAL(10,2)`).
  - `status` gồm `DRAFT` hoặc `ACTIVE`. `DRAFT` cho phép `billable_area_m2` là `NULL`; `ACTIVE` bắt buộc `billable_area_m2 > 0` và có `activated_at`.
  - `created_by_account_id` tham chiếu `user_account(account_id)`; `created_at` và `version` phục vụ truy vết và kiểm soát cập nhật.
- `UnitEntity` hỗ trợ:
  - `replaceDraft(...)`: cập nhật toàn bộ trường khi còn `DRAFT`.
  - `updateActiveLocation(unitCode, floorNumber)`: cho phép `MANAGER` sửa mã căn và tầng khi nhập nhầm sau khi đã `ACTIVE`, giữ bất biến `unitType` và `billableAreaM2` theo L-04.
  - `activate(activatedAt)`: chuyển từ `DRAFT` sang `ACTIVE` khi đã có diện tích dương.
- `UnitRepository` kế thừa `JpaRepository` và `JpaSpecificationExecutor`, kết hợp `UnitSpecifications` và `UnitSearchCriteria` để lọc theo `unitCode` (không phân biệt hoa thường, tự escape ký tự `%`, `_`, `\`), `floorNumber`, `unitType`, `status`, cùng `lockById` (`PESSIMISTIC_WRITE`).

### 2. Service, Controller, Exception & Phân quyền

- Đã xóa `PropertyException` và `PropertyExceptionHandler` riêng của module `property`; chuẩn hóa toàn bộ ngoại lệ về `BusinessException` (`400`), `ResourceNotFoundException` (`404`) và `ConflictException` (`409`) của `shared/exception/GlobalExceptionHandler`.
- `PropertyActor` và `SecurityPropertyActor` tách rõ 2 mức quyền:
  - `requireManagerAccountId()`: yêu cầu tài khoản `ACTIVE` có `ROLE_MANAGER` cho các thao tác ghi (`POST`, `PUT`, `DELETE`, `POST /activate`).
  - `requireUnitViewerAccountId()`: yêu cầu tài khoản `ACTIVE` có `ROLE_MANAGER` hoặc `ROLE_ACCOUNTANT` cho các thao tác đọc (`GET /api/v1/units/{id}`, `GET /api/v1/units`).
- `UnitService` cung cấp thêm hàm nội bộ `findSummary(long id)` trả `UnitSummaryResponse` (không kiểm tra role HTTP bên trong) làm contract công khai cho module `residency` và `billing`.

## Kết quả kiểm chứng

1. **Kiểm chứng phần nền ban đầu (31/10/2026 trên MySQL 8.4):**
   - `mvn.cmd -q clean verify` -> thành công (`V1` và `V4` áp dụng thành công, Hibernate `ddl-auto=validate` khớp schema).
2. **Kiểm chứng toàn bộ Unit Test, MockMvc & MySQL Integration Test sau khi ghép `identity` (11/11/2026):**
   - Lệnh chạy: `.\mvnw.cmd test "-DTEST_DB_PORT=3307" "-DTEST_DB_PASSWORD=toor"`
   - Kết quả: **`Tests run: 95, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`)**, Flyway chạy thành công các migration `V1`, `V3`, `V4`, `V5` và Hibernate `ddl-auto=validate` khớp schema trên MySQL:
     - `UnitServiceTest`: `16/16 PASS`
     - `UnitControllerHttpTest`: `9/9 PASS`
     - `SecurityPropertyActorTest`: `8/8 PASS`
     - `UnitRepositoryMySqlTest`: `5/5 PASS` (kiểm tra round-trip, UNIQUE `uq_unit_code`, CHECK `ck_unit_area`, `ck_unit_activation`, FK `fk_unit_creator` trên MySQL thật)
     - `UnitSpecificationsTest`: `3/3 PASS` (lọc không phân biệt hoa thường, escape `%`/`_`, kết hợp filter tầng/loại/trạng thái trên MySQL thật)
     - `UnitSecurityHttpTest`: `6/6 PASS` (kiểm tra qua JWT/Security filter thật với `ROLE_MANAGER`, `ROLE_ACCOUNTANT`, `ROLE_USER`, `PENDING_VERIFICATION`, `DISABLED`)
     - `UnitOwnershipServiceTest` (BM-007): `8/8 PASS`
     - Toàn bộ bộ test `identity` & `BluemoonApplicationTests`: `40/40 PASS`.
