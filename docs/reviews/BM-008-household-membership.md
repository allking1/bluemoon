# BM-008 - Nền dữ liệu hộ và thành viên

**Branch:** `feat/BM-008-household-membership`

**Trạng thái:** Đang chờ review

**Cập nhật:** 2026-10-29

## Đọc nhanh

Branch này mới chuẩn bị phần nền cho Residency:

- Tạo bảng hộ và thành viên hộ.
- Tạo JPA entity tương ứng.
- Tạo repository để truy cập hai bảng.

Branch chưa triển khai API hoặc nghiệp vụ tạo hộ vì Identity/Security chưa có Java service cung cấp Person và account đang đăng nhập.

## Vì sao phần này có thể làm trước?

Migration Identity V1 đã tạo sẵn hai bảng:

```text
person
user_account
```

Migration Residency chỉ tạo khóa ngoại tới hai bảng đã có. Phần hiện tại không gọi class hoặc service Java của Identity.

Khi Identity/Security hoàn thành contract Java, Residency mới làm tiếp service và controller.

## Nội dung đã làm

### 1. Migration V2

[V2__create_household_membership.sql](../../src/main/resources/db/migration/V2__create_household_membership.sql) tạo hai bảng:

| Bảng | Ý nghĩa |
|---|---|
| `household` | Lưu mã hộ, trạng thái, người tạo và thời điểm tạo |
| `household_membership` | Lưu Person thuộc hộ nào, vai trò và thời gian hiệu lực |

Các ràng buộc chính:

- Mã hộ không được trùng.
- `person_id` phải tồn tại trong bảng `person`.
- Account ghi nhận phải tồn tại trong `user_account`.
- Vai trò chỉ nhận `HEAD` hoặc `MEMBER`.
- `validTo` phải lớn hơn `validFrom` nếu có giá trị.
- Một Person chỉ có tối đa một membership đang mở.
- Một hộ chỉ có tối đa một chủ hộ đang mở.

Commit migration:

```text
3913f9b feat(residency): add household membership schema
```

### 2. Entity

- `Household`: mapping bảng `household`.
- `HouseholdMembership`: mapping bảng `household_membership`.
- `HouseholdStatus`: `ACTIVE`, `CLOSED`.
- `MemberRole`: `HEAD`, `MEMBER`.

Residency chỉ giữ `personId` và `accountId`, không tạo bản sao entity Identity.

### 3. Repository

- `HouseholdRepository`: thao tác với hộ và kiểm tra mã hộ.
- `HouseholdMembershipRepository`: thao tác với thành viên và kiểm tra khoảng thành viên bị chồng lấn.

## Quy tắc đang đề xuất để review

Schema hiện thể hiện các quy tắc sau:

1. Một người chỉ thuộc tối đa một hộ chính tại cùng thời điểm.
2. Một hộ có tối đa một chủ hộ tại cùng thời điểm.
3. Chủ hộ cũng được lưu như một thành viên với vai trò `HEAD`.
4. Khoảng thời gian dùng dạng `[validFrom, validTo)`.
5. `validTo = null` nghĩa là quan hệ hiện vẫn còn hiệu lực.
6. Lịch sử thành viên được giữ lại, không xóa bản ghi cũ.

Ví dụ:

```text
validFrom = 01/01
validTo   = 01/06
```

Quan hệ có hiệu lực từ ngày `01/01` đến hết ngày `31/05`. Ngày `01/06` có thể bắt đầu quan hệ mới.

## Kết quả kiểm tra

Đã chạy trên Java 25.0.1, Maven Wrapper 3.9.15 và MySQL 8.4 bằng Docker.

Kết quả:

```text
Flyway V1 -> V2: thành công
Hibernate ddl-auto=validate: thành công
Spring context test: thành công
Tests run: 1
Failures: 0
Errors: 0
BUILD SUCCESS
```

Lần kiểm tra này xác nhận migration chạy được từ database trống và entity khớp schema. Chưa có test nghiệp vụ vì service chưa được triển khai.

Flyway có cảnh báo phiên bản thư viện hiện tại mới xác minh chính thức tới MySQL 8.1, trong khi test dùng MySQL 8.4. Migration vẫn chạy thành công trong lần kiểm tra này.

## Chưa làm

- DTO request/response.
- Service tạo hộ hoặc quản lý thành viên.
- Controller và HTTP endpoint.
- Lấy account hiện tại từ Security.
- Kiểm tra quyền `MANAGER`.
- Thêm thành viên, rời hộ và đổi chủ hộ.
- Đóng hoặc mở lại hộ.
- Ghi nhận hộ ở căn nào.
- Chuyển căn, tạm trú và tạm vắng.

## Phụ thuộc cần chờ

### Identity/Security

Cần contract Java để:

- Kiểm tra hoặc đọc Person theo `personId`.
- Lấy account đang đăng nhập.
- Kiểm tra role/quyền thao tác.

### Property

Cần bảng và contract `unit` trước khi làm `household_occupancy` và các chức năng chuyển/rời căn.

## Reviewer cần xác nhận

1. Một người chỉ thuộc một hộ chính tại cùng thời điểm có đúng không?
2. Một hộ chỉ có một chủ hộ tại cùng thời điểm có đúng không?
3. Quy ước ngày `[validFrom, validTo)` có được chấp nhận không?
4. Tên bảng, cột và enum có phù hợp không?
5. Hai generated column dùng để chặn quan hệ đang mở có phù hợp không?
6. V2 có còn là version migration kế tiếp tại thời điểm merge không?

## Lưu ý trước khi merge

- Kiểm tra `main` chưa có migration khác dùng version V2.
- Nếu V2 đã bị dùng, đổi version migration Residency và test lại từ database trống.
- Không đưa thay đổi mode của `mvnw` vào BM-008 nếu nhóm không chủ đích thay quyền file.
- Migration V2 mới chỉ được chạy trên database test tạm.
