# BM-006 - Nền dữ liệu unit

**Branch:** `feat/BM-006-property-units`

**Trạng thái:** Đề nghị review phần nền; BM-006 chưa hoàn thành.

**Cập nhật:** 2026-10-31

## Đọc nhanh

Đợt review này chỉ gồm migration tạo bảng `unit`, JPA entity/enum và repository. Phần này lưu thông tin cơ bản của tài sản; chưa có API để người dùng tạo, xem hoặc cập nhật unit. `docs/backlog.md` là nơi ghi trạng thái chính thức của BM-006; tài liệu này giải thích phạm vi và bằng chứng cho lần review phần nền.

BM-007 (sở hữu, đại diện chịu phí, BUILDING_TENANT và chuyển nhượng) không nằm trong phạm vi BM-006.

## Vì sao có thể chuẩn bị phần nền trước?

Migration V1 trên `main` đã có bảng `user_account`. Migration Property chỉ tạo FK từ `unit.created_by_account_id` tới `user_account.account_id`. Entity và repository của phần nền không import class Java từ Identity, nên có thể biên dịch độc lập với nhánh Identity.

Tên `V4__create_property_unit.sql` hiện là **version dự kiến**. `main` mới có V1; V2 Household và V3 Identity đang ở nhánh riêng. Có thể push V4 lên nhánh draft để review, nhưng phải kiểm tra lại thứ tự/version và chạy lại migration trước khi merge.

## Nội dung đưa ra review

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

Ngày 31/10/2026, một bản sao sạch từ HEAD `54f405e` được thêm **chỉ năm file code của đợt review này**: migration, ba file entity/enum và repository. Kiểm tra trên Java 25.0.5, Maven 3.9.15 và MySQL 8.4 trong container/database tạm:

```text
mvn.cmd -q clean package -DskipTests  -> thành công
mvn.cmd -q clean verify              -> thành công
BluemoonApplicationTests             -> 1 test, 0 failure, 0 error
Flyway                               -> V1 và V4 thành công; bảng unit được tạo
Hibernate ddl-auto=validate          -> thành công
```

Bằng chứng này xác nhận phần nền biên dịch và mapping khớp schema trên database trống. Nó **chưa** kiểm tra riêng từng UNIQUE/FK/CHECK, nâng cấp từ database đã có V2/V3 và dữ liệu, hoặc quyền/API. Các kiểm tra đó vẫn cần trước khi BM-006 được xem là hoàn thành. Bản sao kiểm tra đã được dọn, không sửa working tree của nhánh BM-006.

## Chưa đưa vào đợt review nền và chưa hoàn tất BM-006

- DTO, service và controller cho tạo DRAFT, xem, phân trang, sửa DRAFT và kích hoạt đang được chuẩn bị ngoài phạm vi PR nền; chưa có demo API tích hợp được kiểm chứng.
- Phần lấy account ID, trạng thái và quyền MANAGER từ principal Identity chưa thể tích hợp trên `main`; chưa có test HTTP đi qua JWT/Security filter thật.
- Các test nghiệp vụ, validation, lỗi HTTP, constraint MySQL và chuyển trạng thái chưa được kiểm chứng trên bản tích hợp cuối.
- Chốt O-01/O-05/O-11: quyền endpoint, giới hạn field/validation/trạng thái, JSON/pagination/mã lỗi. `docs/api/property.md` hiện là contract đề xuất riêng, chưa phải kết quả review phần nền.
- Kiểm tra migration từ version ngay trước Property với dữ liệu giả đại diện và xác nhận version cuối cùng khi các nhánh tiền đề vào `main`.

Những phần chưa làm sẽ tiếp tục trên **cùng nhánh BM-006**; đợt review này không được đánh dấu Done.

## Reviewer cần xác nhận

1. Tên bảng/cột, kiểu dữ liệu và FK `created_by_account_id` có phù hợp với nền Identity không?
2. DRAFT cho phép diện tích `NULL`, còn ACTIVE bắt buộc diện tích dương và thời điểm kích hoạt: mô hình này có phù hợp O-05 không?
3. UNIQUE/CHECK/index hiện tại có bảo vệ đủ dữ liệu nền mà không áp đặt quy tắc nghiệp vụ chưa chốt không?
4. `PESSIMISTIC_WRITE` ở truy vấn `lockById` có phù hợp với use case sửa/kích hoạt dự kiến không?
5. V4 có còn là version hợp lệ khi PR sẵn sàng merge không?

## Trước khi merge

- Cập nhật nhánh từ `main`, kiểm tra các migration đã merge và không trùng version. Chỉ đổi version migration Property khi nó chưa được áp dụng vào database dùng chung; sau đó chạy lại kiểm tra MySQL từ DB trống và đường nâng cấp có dữ liệu.
- Ghi commit/PR, lệnh test và kết quả của revision cuối vào phần bàn giao. Không dùng kết quả trên bản sao phần nền để tuyên bố API hoặc BM-006 đã đạt Definition of Done.
- Cập nhật trạng thái/owner và liên kết bằng chứng tại `docs/backlog.md` theo `CONTRIBUTING.md`; không dùng review doc làm nguồn trạng thái thay thế.