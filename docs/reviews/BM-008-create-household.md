# BM-008 - Tạo hộ với chủ hộ ban đầu

**Trạng thái:** In Progress. Code và test H2 đã được chuyển vào nhánh local `feat/BM-008-household-membership`; chưa kiểm chứng bản tích hợp cuối trên MySQL.

## Phạm vi

- `POST /api/v1/households` theo [contract Residency](../api/residency.md).
- `HouseholdService` kiểm tra account ACTIVE/role MANAGER từ principal, xác nhận Person qua `PersonService`, kiểm tra trùng mã/trùng khoảng thành viên và ghi hộ cùng membership HEAD trong một transaction.
- Dùng constraint UNIQUE của migration V2 để chặn race sau precheck. Lỗi constraint khi ghi được trả `409 HOUSEHOLD_CONSTRAINT`.
- Không đổi schema; dùng V2 của PR nền BM-008. Không có migration mới cho DTO/service/controller.
- BM-006 không cần cho lát cắt này vì chưa gắn hộ với căn.

## Bằng chứng đã có

- Đã merge nhánh `identity` cục bộ vào `feat/BM-008-household-membership`; PR nền #1 đã đóng theo yêu cầu. Phần API tạo hộ hiện ở cùng nhánh, chưa commit hoặc push.
- `bash mvnw -q -DskipTests compile`: thành công.
- `bash mvnw -q -Dtest=HouseholdControllerIntegrationTest test`: 5 test thành công. Kiểm tra 201, 400, 401, 403, 404, 409 và số bản ghi sau request.
- `bash mvnw -q verify` trên nhánh BM-008 hiện tại: 49 test, 0 failure, 0 error (13 test suite).

## Còn mở

- Test hiện dùng H2 với Hibernate `create-drop`, Flyway bị tắt. Chưa xác nhận migration V1→V2→V3 và generated unique column của V2 trên MySQL bản tích hợp cuối. Docker daemon local hiện không chạy.
- Identity và BM-008 nền vẫn là hai nhánh chưa merge vào `main`. Với version hiện có, thứ tự migration là V1 (main), V2 (BM-008 nền), V3 (Identity), V4 (BM-006). Cần tích hợp V2 trước khi áp dụng V3 trên DB dùng chung, hoặc thống nhất lại version của các migration chưa áp dụng; kiểm tra lại trước merge và chạy MySQL trên bản tích hợp cuối.
- O-07 chưa chốt giới hạn ngày quá khứ/tương lai, thêm/rời thành viên và đổi chủ hộ. API hiện chỉ nhận `validFrom` và lưu membership đang mở.
