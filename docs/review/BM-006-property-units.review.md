# BM-006 - Nền dữ liệu và API unit

**Branch:** `feat/BM-006-property-units`

**Trạng thái:** Phần nền và API đã push để review nháp; BM-006 chưa hoàn thành.

**Cập nhật:** 2026-11-02

## Đọc nhanh

Tài liệu này ghi nhận hai phần đã push trên nhánh BM-006. Phần nền gồm migration tạo bảng `unit`, JPA entity/enum và repository. Commit `50defd8` bổ sung DTO, service và controller cho API unit cùng actor kiểm tra MANAGER. Kết quả kiểm tra bên dưới **chỉ áp dụng cho phần nền**; API mới chưa có bằng chứng kiểm chứng trên nhánh tích hợp. `docs/backlog.md` là nơi ghi trạng thái chính thức của BM-006.

BM-007 (sở hữu, đại diện chịu phí, BUILDING_TENANT và chuyển nhượng) không nằm trong phạm vi BM-006.

## Vì sao có thể chuẩn bị phần nền trước?

Migration V1 trên `main` đã có bảng `user_account`. Migration Property chỉ tạo FK từ `unit.created_by_account_id` tới `user_account.account_id`. Entity và repository của phần nền không import class Java từ Identity, nên có thể biên dịch độc lập với nhánh Identity.

Tên `V4__create_property_unit.sql` hiện là **version dự kiến**. `main` mới có V1; V2 Household và V3 Identity đang ở nhánh riêng. V4 đã được push trên nhánh BM-006 để review; phải kiểm tra lại thứ tự/version và chạy lại migration trước khi merge.

## Phần nền đã đưa ra review

### Migration

`src/main/resources/db/migration/V4__create_property_unit.sql` tạo bảng `unit` với:

- `unit_id` làm khóa chính; `unit_code` là mã duy nhất.
- `floor_number`, `unit_type` và `billable_area_m2` lưu thông tin cơ bản. Loại unit hiện gồm `APARTMENT`, `PENTHOUSE`, `KIOSK` theo L-01.
- `status` là `DRAFT` hoặc `ACTIVE`. DRAFT có thể chưa có diện tích; ACTIVE phải có diện tích và `activated_at`.
- `created_by_account_id` tham chiếu `user_account`; `created_at` và `version` phục vụ truy vết/cập nhật.
- CHECK cho mã không trắng, loại hợp lệ, diện tích dương nếu có, trạng thái/kích hoạt nhất quán và version không âm; index theo tầng, loại và trạng thái.

Không có seed danh sách căn thật.

### Entity và repository

- `UnitEntity`, `UnitType`, `UnitStatus` mapping bảng và các giá trị ở trên.
- `UnitRepository` có kiểm tra mã đã tồn tại và `lockById` với `PESSIMISTIC_WRITE` để service dùng khi cập nhật/kích hoạt. Hành vi đồng thời của use case chưa được kiểm chứng ở giai đoạn nền.

## Kết quả kiểm tra phần nền

Ngày 31/10/2026, một bản sao sạch từ HEAD `54f405e` được thêm **chỉ năm file code của phần nền**: migration, ba file entity/enum và repository. Kiểm tra trên Java 25.0.5, Maven 3.9.15 và MySQL 8.4 trong container/database tạm:

```text
mvn.cmd -q clean package -DskipTests  -> thành công
mvn.cmd -q clean verify              -> thành công
BluemoonApplicationTests             -> 1 test, 0 failure, 0 error
Flyway                               -> V1 và V4 thành công; bảng unit được tạo
Hibernate ddl-auto=validate          -> thành công
```

Bằng chứng này xác nhận phần nền biên dịch và mapping khớp schema trên database trống. Nó **chưa** kiểm tra riêng từng UNIQUE/FK/CHECK, nâng cấp từ database đã có V2/V3 và dữ liệu, hoặc quyền/API. Các kiểm tra đó vẫn cần trước khi BM-006 được xem là hoàn thành. Bản sao kiểm tra đã được dọn, không sửa working tree của nhánh BM-006.

## API đã push ở dạng nháp và phần còn thiếu

- Commit `50defd8` đã thêm `SaveDraftUnitRequest`, response DTO, `UnitController`, `UnitService`, `PropertyExceptionHandler` và `TimeConfiguration`. Code mô tả năm thao tác: tạo DRAFT, xem, phân trang, thay DRAFT và kích hoạt. Chưa có demo API tích hợp được kiểm chứng.
- `SecurityPropertyActor` đã được viết để lấy account ID/trạng thái từ `UserPrincipal` và kiểm tra `ROLE_MANAGER`. Java code Identity chưa có trên nhánh BM-006, nên phần API hiện chưa biên dịch độc lập; chưa có test HTTP đi qua JWT/Security filter thật.
- Các file test Property hiện chưa nằm trong commit API. Test nghiệp vụ, validation, lỗi HTTP, constraint MySQL và chuyển trạng thái chưa được kiểm chứng trên bản tích hợp cuối. Cần hoàn thiện, commit và chạy test trước khi xin merge.
- Chốt O-01/O-05/O-11: quyền endpoint, giới hạn field/validation/trạng thái, JSON/pagination/mã lỗi. `docs/api/property.md` vẫn ở trạng thái Proposed, chưa phải contract đã được nhóm xác nhận.
- Kiểm tra migration từ version ngay trước Property với dữ liệu giả đại diện và xác nhận version cuối cùng khi các nhánh tiền đề vào `main`.

Những phần chưa làm sẽ tiếp tục trên **cùng nhánh BM-006**; commit API nháp không đồng nghĩa BM-006 đạt Definition of Done.

## Reviewer cần xác nhận

1. Tên bảng/cột, kiểu dữ liệu và FK `created_by_account_id` có phù hợp với nền Identity không?
2. DRAFT cho phép diện tích `NULL`, còn ACTIVE bắt buộc diện tích dương và thời điểm kích hoạt: mô hình này có phù hợp O-05 không?
3. UNIQUE/CHECK/index hiện tại có bảo vệ đủ dữ liệu nền mà không áp đặt quy tắc nghiệp vụ chưa chốt không?
4. `PESSIMISTIC_WRITE` ở truy vấn `lockById` có phù hợp với use case sửa/kích hoạt dự kiến không?
5. V4 có còn là version hợp lệ khi PR sẵn sàng merge không?
6. Quyền MANAGER cho cả năm endpoint và quyền ADMIN đề xuất trong `docs/api/property.md` có phù hợp O-01 không?
7. Giới hạn field/trạng thái và mã lỗi API có phù hợp O-05/O-11 không?

## Trước khi merge

- Cập nhật nhánh từ `main`, kiểm tra các migration đã merge và không trùng version. Chỉ đổi version migration Property khi nó chưa được áp dụng vào database dùng chung; sau đó chạy lại kiểm tra MySQL từ DB trống và đường nâng cấp có dữ liệu.
- Ghép Java code Identity, hoàn thiện test Property, chạy `verify` và kiểm tra HTTP qua Security filter với token/role thật. Ghi commit/PR, lệnh test và kết quả của bản cuối vào phần bàn giao; không dùng kết quả phần nền để chứng minh API hoặc tuyên bố BM-006 đã đạt Definition of Done.
- Cập nhật trạng thái/owner và liên kết bằng chứng tại `docs/backlog.md` theo `CONTRIBUTING.md`; không dùng review doc làm nguồn trạng thái thay thế.
