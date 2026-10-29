# BM-008 - Báo cáo triển khai hộ và thành viên

**Trạng thái:** Draft để review  
**Ngày cập nhật:** 2026-10-29  
**Branch:** `feat/BM-008-household-membership`  
**Backlog:** BM-008 - Quản lý hộ, thành viên và chủ hộ

## 1. Mục tiêu của lát cắt này

Lát cắt đầu tiên tạo nền dữ liệu và nghiệp vụ để lập một hộ với một chủ hộ ban đầu. Một hộ và bản ghi chủ hộ được tạo trong cùng transaction để không tồn tại hộ mới mà thiếu chủ hộ khi một bước ghi thất bại.

Phạm vi hiện tại chưa mở HTTP endpoint vì Identity/Security chưa cung cấp account hiện tại cho controller. Service đã sẵn sàng để controller gọi sau khi contract đó được bổ sung.

## 2. Nội dung đã triển khai

### Database

Migration [`V2__create_household_membership.sql`](../../src/main/resources/db/migration/V2__create_household_membership.sql) tạo:

- `household`: mã hộ, trạng thái, người tạo, thời điểm tạo và version.
- `household_membership`: thành viên, vai trò, khoảng ngày hiệu lực và người ghi nhận.
- Khóa ngoại tới `person` và `user_account` của migration Identity V1.
- UNIQUE chặn một người có hai quan hệ đang mở và một hộ có hai chủ hộ đang mở.
- CHECK cho trạng thái hộ, vai trò thành viên và khoảng ngày hợp lệ.

Checkpoint migration đã commit:

```text
3913f9b feat(residency): add household membership schema
```

### Java

- Entity: `Household`, `HouseholdMembership`.
- Enum: `HouseholdStatus`, `MemberRole`.
- DTO: `CreateHouseholdRequest`, `HouseholdResponse`.
- Repository kiểm tra mã hộ và quan hệ thành viên chồng lấn.
- `HouseholdService#createHousehold` tạo hộ và chủ hộ ban đầu trong một transaction.
- `IdentityReferenceService` là contract đọc tối thiểu để Residency kiểm tra `Person` và account tồn tại mà không nhân bản entity Identity.
- `Clock` UTC được inject để thời gian ghi nhận có thể kiểm thử.

## 3. Hành vi createHousehold hiện tại

Input nghiệp vụ:

```text
householdCode
headPersonId
validFrom
actorAccountId (lấy từ backend/security, không phải trường client tự gửi)
```

Trình tự xử lý:

1. Chuẩn hóa mã hộ bằng cách bỏ khoảng trắng đầu/cuối.
2. Kiểm tra account thực hiện và Person chủ hộ tồn tại.
3. Từ chối mã hộ đã tồn tại.
4. Từ chối nếu Person có quan hệ hộ chồng lấn với khoảng mới.
5. Tạo hộ `ACTIVE`.
6. Tạo membership `HEAD` cho Person đã chọn.
7. Trả DTO; lỗi ở bước ghi membership làm rollback cả hộ.

## 4. Quy tắc đang đề xuất để review

Các quy tắc này là phương án implementation hiện tại, chưa tự coi là quyết định nghiệp vụ cuối cùng:

- Khoảng hiệu lực dùng dạng `[validFrom, validTo)`. `validTo = null` nghĩa là còn hiệu lực.
- Một người chỉ thuộc tối đa một hộ chính tại cùng thời điểm.
- Một hộ có tối đa một chủ hộ đang có hiệu lực.
- Chủ hộ là thành viên của hộ và có `relationshipToHead = null`.
- Quan hệ lịch sử không bị xóa hoặc ghi đè.
- Chủ hộ và thành viên tham chiếu `Person` của Identity; Residency không tạo bản sao Person.

Database bảo vệ trường hợp nhiều quan hệ đang mở. Các khoảng lịch sử đã kết thúc vẫn cần service kiểm tra overlap; UNIQUE đơn lẻ không thể bảo vệ toàn bộ quy tắc thời gian.

## 5. Kiểm chứng đã chạy

Môi trường kiểm tra:

```text
Java 25.0.1
Maven Wrapper 3.9.15
MySQL 8.4 container tạm
```

Lệnh kiểm tra dùng datasource test qua biến môi trường:

```bash
SPRING_DATASOURCE_URL='jdbc:mysql://localhost:13306/bluemoon?useSSL=false&allowPublicKeyRetrieval=true' \
SPRING_DATASOURCE_USERNAME=root \
SPRING_DATASOURCE_PASSWORD='<test-password>' \
./mvnw test
```

Kết quả:

```text
Flyway V1 -> V2: thành công
Hibernate ddl-auto=validate: thành công
Tests run: 5
Failures: 0
Errors: 0
Skipped: 0
BUILD SUCCESS
```

Test service bao phủ:

- Tạo hộ và chủ hộ thành công.
- Person chủ hộ không tồn tại.
- Mã hộ bị trùng.
- Person có membership chồng lấn.

Flyway hiện cảnh báo MySQL 8.4 mới hơn version MySQL 8.1 mà phiên bản Flyway này đã xác minh chính thức; migration vẫn chạy thành công trong lần kiểm tra trên.

## 6. Điểm cần reviewer xác nhận

- V2 có còn là version migration kế tiếp tại thời điểm merge không.
- Tên bảng/cột và hai generated column phục vụ UNIQUE có phù hợp không.
- Quy ước `[validFrom, validTo)` và chính sách một người chỉ thuộc một hộ chính.
- Contract `IdentityReferenceService` có phù hợp với hướng triển khai Identity đang làm không.
- `actorAccountId` sẽ được lấy từ contract Security nào khi thêm controller.
- Quy tắc nhập lịch sử hồi tố và xử lý correction có cần đưa vào BM-008 hay tách story riêng.

## 7. Chưa nằm trong phạm vi

- Controller và HTTP error mapping.
- Thêm thành viên thường, thành viên rời hộ và đổi chủ hộ.
- Đóng hoặc mở lại hộ.
- `household_occupancy` và `residency_event`.
- Chuyển căn, rời căn, tạm trú và tạm vắng.
- Dữ liệu `unit` của Property.
- Kiểm tra quyền `MANAGER` tại HTTP boundary.

Các chức năng liên quan tới nơi ở chỉ triển khai sau khi Property có migration/contract cho `unit`.

## 8. Lưu ý khi merge

- Không đưa thay đổi mode của `mvnw` vào commit BM-008 nếu nhóm không chủ đích thay quyền file.
- Kiểm tra lại `origin/main` và version migration ngay trước merge.
- Nếu main đã có migration V2 khác, đổi version migration Residency khi nó vẫn chưa merge/chưa áp dụng vào database dùng chung, sau đó chạy lại chuỗi migration trên database test mới.
