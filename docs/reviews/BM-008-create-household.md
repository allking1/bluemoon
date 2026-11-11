# BM-008 - Tạo hộ với chủ hộ ban đầu

**Trạng thái:** In Progress. Code, test H2 và kiểm chứng migration trên MySQL 8.4 đã có trên nhánh local `feat/BM-008-household-membership`; nhánh chưa merge vào `main`.

## Phạm vi

- `POST /api/v1/households` theo [contract Residency](../api/residency.md).
- `HouseholdService` kiểm tra account ACTIVE/role MANAGER từ principal, xác nhận Person qua `PersonService`, kiểm tra trùng mã/trùng khoảng thành viên và ghi hộ cùng membership HEAD trong một transaction.
- Dùng constraint UNIQUE của migration V2 để chặn race sau precheck. Lỗi constraint khi ghi được trả `409 HOUSEHOLD_CONSTRAINT`.
- Không đổi schema; dùng V2 của PR nền BM-008. Không có migration mới cho DTO/service/controller.
- BM-006 không cần cho lát cắt này vì chưa gắn hộ với căn.

## Bằng chứng đã có

- Đã merge nhánh `identity` cục bộ vào `feat/BM-008-household-membership`; PR nền #1 đã đóng theo yêu cầu. Phần API tạo hộ đã commit cục bộ trên cùng nhánh, chưa push.
- `HouseholdControllerIntegrationTest`: 6 test thành công. Kiểm tra 201, 400, 401, 403, 404, 409, số bản ghi sau request và ngày hiệu lực quá khứ/tương lai.
- `bash mvnw -q clean verify`: 46 test, 0 failure, 0 error (12 test suite). Con số 50 từ lần `verify` không `clean` trước đó bao gồm test class cũ còn trong `target`; dùng kết quả build sạch này làm bằng chứng.
- MySQL 8.4 trong container tạm không gắn volume: từ DB trống, Flyway áp dụng V1→V2→V3 thành công; Hibernate `ddl-auto=validate` khởi động thành công. JAR sau `clean verify` chỉ chứa ba migration này.
- Đường nâng cấp: dùng Flyway áp dụng riêng V1, thêm 2 Person, 1 account MANAGER và role giả; sau đó V2/V3 áp dụng thành công, dữ liệu V1 còn nguyên và Hibernate validate thành công.
- Trên MySQL, `uq_membership_active_person`, `uq_membership_active_head`, `uq_household_code` và `ck_membership_dates` đều từ chối bản ghi sai. Sau các INSERT bị từ chối vẫn còn đúng 2 hộ và 1 membership hợp lệ.
- Khởi động lại trên DB đã nâng cấp không áp dụng migration lặp: history vẫn có đúng 3 version thành công; dữ liệu giả được giữ nguyên. Container test đã dừng và tự xóa.

## Còn mở

- HTTP/JWT của API tạo hộ đã kiểm tra trên H2; chưa chạy request HTTP trực tiếp trên MySQL. UNIQUE/CHECK V2 đã được kiểm tra trên MySQL bằng fixture SQL trong container tạm.
- Identity và BM-008 vẫn chưa merge vào `main`. Với version hiện có, thứ tự migration là V1 (main), V2 (BM-008), V3 (Identity), V4 (BM-006). Cần giữ thứ tự V2 trước V3 khi áp dụng vào DB dùng chung, hoặc thống nhất lại version của các migration chưa áp dụng trước merge.
- Quy tắc cho phép `validFrom` là ngày quá khứ hoặc tương lai đã được xác nhận ngày 2026-11-11. O-07 vẫn còn mở cho thêm/rời thành viên, đổi chủ hộ, ngày biên và lịch sử cư trú.
