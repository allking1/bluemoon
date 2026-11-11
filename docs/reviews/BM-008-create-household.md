# BM-008 - Tạo hộ với chủ hộ ban đầu

**Trạng thái:** In Progress. Code và test H2 đã được chuyển vào nhánh local `feat/BM-008-household-membership`; chưa kiểm chứng bản tích hợp cuối trên MySQL.

## Phạm vi

- `POST /api/v1/households` theo [contract Residency](../api/residency.md).
- `HouseholdService` kiểm tra account ACTIVE/role MANAGER từ principal, xác nhận Person qua `PersonService`, kiểm tra trùng mã/trùng khoảng thành viên và ghi hộ cùng membership HEAD trong một transaction.
- Dùng constraint UNIQUE của migration V2 để chặn race sau precheck. Lỗi constraint khi ghi được trả `409 HOUSEHOLD_CONSTRAINT`.
- Không đổi schema; dùng V2 của PR nền BM-008. Không có migration mới cho DTO/service/controller.
- BM-006 không cần cho lát cắt này vì chưa gắn hộ với căn.

## Bằng chứng đã có

- Đã merge nhánh `identity` cục bộ vào `feat/BM-008-household-membership`; PR nền #1 đã đóng theo yêu cầu. Phần API tạo hộ đã commit cục bộ trên cùng nhánh, chưa push.
- `bash mvnw -q -DskipTests compile`: thành công.
- `HouseholdControllerIntegrationTest`: 6 test thành công. Kiểm tra 201, 400, 401, 403, 404, 409, số bản ghi sau request và ngày hiệu lực quá khứ/tương lai.
- `bash mvnw -q verify` trên nhánh BM-008 hiện tại: 50 test, 0 failure, 0 error (13 test suite).

## Còn mở

- Test hiện dùng H2 với Hibernate `create-drop`, Flyway bị tắt. Chưa xác nhận migration V1→V2→V3 và generated unique column của V2 trên MySQL bản tích hợp cuối. Docker daemon local hiện không chạy.
- Identity và BM-008 nền vẫn là hai nhánh chưa merge vào `main`. Với version hiện có, thứ tự migration là V1 (main), V2 (BM-008 nền), V3 (Identity), V4 (BM-006). Cần tích hợp V2 trước khi áp dụng V3 trên DB dùng chung, hoặc thống nhất lại version của các migration chưa áp dụng; kiểm tra lại trước merge và chạy MySQL trên bản tích hợp cuối.
- Quy tắc cho phép `validFrom` là ngày quá khứ hoặc tương lai đã được xác nhận ngày 2026-11-11. O-07 vẫn còn mở cho thêm/rời thành viên, đổi chủ hộ, ngày biên và lịch sử cư trú.
