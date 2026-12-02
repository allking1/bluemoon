> [!WARNING]
> **Trạng thái phụ thuộc tạm (`[BLOCKED-BY-@Phuc]`):**
> - **B1 (`PersonDirectory.getSummary` / `findSummariesByIds`):** Hiện `BillingPersonLookup` tạm gọi `PersonDirectory.requireExists` / `existsById` và lưu `billedPersonNameSnapshot = "PERSON-" + personId`. Bắt buộc đổi sang họ tên thật từ `identity.api` trước khi chốt Done / merge `main`.
> - **B2 (`CurrentAccount.requireActiveAccount`):** Hiện `BillingActorAccess` cho phép `MANAGER` và `ACCOUNTANT` chạy đầy đủ mọi endpoint; riêng role `USER` gọi `GET /api/v1/invoices` hoặc `GET /api/v1/invoices/{invoiceId}` tạm trả `403 Forbidden` cho tới khi `security` cung cấp `personId` qua `requireActiveAccount`.
| Nhóm | Method & Path | Quyền (`ACTIVE`) | Chức năng & Ghi chú hợp đồng |
| --- | --- | --- | --- |
| BM-010 | `POST /api/v1/fee-types` | `MANAGER` | Tạo loại phí mới (`feeCode` chuẩn hóa `trim().toUpperCase`, duy nhất). |
| BM-010 | `GET /api/v1/fee-types` | `MANAGER`, `ACCOUNTANT` | Danh sách loại phí phân trang `PageResponse<FeeTypeResponse>`, lọc `feeCode`, `calculationMethod`, `mandatory`, `active`. |
| BM-010 | `GET /api/v1/fee-types/{feeTypeId}` | `MANAGER`, `ACCOUNTANT` | Chi tiết loại phí. |
| BM-010 | `PUT /api/v1/fee-types/{feeTypeId}` | `MANAGER` | Sửa tên, đơn vị tính, cờ `mandatory`/`active` (`version` lock); cấm đổi `calculationMethod` nếu đã có `fee_rate` hoặc `invoice_line` (`M3` CONFIRMED). |
| BM-010 | `POST /api/v1/fee-types/{feeTypeId}/rates` | `MANAGER` | Thêm đơn giá theo `(unitType, validFrom, validTo)` dùng khoảng `[validFrom, validTo)` (cho phép `validFrom` tương lai — `M3` CONFIRMED); chặn overlap. |
| BM-010 | `GET /api/v1/fee-types/{feeTypeId}/rates` | `MANAGER`, `ACCOUNTANT` | Liệt kê lịch sử đơn giá theo loại phí, lọc `unitType` và `effectiveOn`. |
| BM-010 | `POST /api/v1/fee-types/{feeTypeId}/rates/{feeRateId}/close` | `MANAGER` | Đóng kỳ đơn giá tại `validTo` (`validFrom < validTo`). |
| BM-011 | `POST /api/v1/invoices` | `ACCOUNTANT` | Tạo 1 hóa đơn `DRAFT` cho 1 căn + `billingMonth` (`YYYY-MM`); lấy snapshot ngày `01` qua `PropertyBillingLookup` (`FOR SHARE`). [Tạm bọc `B1` trong `BillingPersonLookup` -> `billedPersonNameSnapshot = "PERSON-" + personId` đến khi `Phuc` bổ sung `PersonDirectory.getSummary`.] |
| BM-011 | `POST /api/v1/invoices/generate-monthly` | `ACCOUNTANT` | Lập hóa đơn hàng loạt cho kỳ `billingMonth` theo các loại phí bắt buộc `AREA_RATE`/`FIXED`; căn thiếu người chịu phí/đơn giá được báo trong `skippedUnits` (`M4`). |
| BM-011 | `PUT /api/v1/invoices/{invoiceId}` | `ACCOUNTANT` | Sửa `dueDate` và toàn bộ danh sách dòng của hóa đơn `DRAFT` (bắt buộc `version`). |
| BM-011 | `DELETE /api/v1/invoices/{invoiceId}` | `ACCOUNTANT` | Xóa cứng hóa đơn đang `DRAFT` (`M7`). |
| BM-011 | `POST /api/v1/invoices/{invoiceId}/issue` | `ACCOUNTANT` | Phát hành hóa đơn `DRAFT -> ISSUED` (khóa `FOR SHARE` unit, kiểm tra đủ dòng phí, ghi `issuedByAccountId`/`issuedAt`). |
| BM-011 | `POST /api/v1/invoices/{invoiceId}/cancel` | `ACCOUNTANT` | Hủy hóa đơn (`DRAFT` hoặc `ISSUED` chưa có dòng nào `paidAmount > 0`) kèm `reason` (`L-08`). |
| BM-011 | `POST /api/v1/invoices/{invoiceId}/replace` | `ACCOUNTANT` | Hủy (nếu chưa `CANCELLED`, khi chưa thu đồng nào) và lập hóa đơn thay thế (`revisionNumber + 1`, `replacesInvoiceId`) ở `DRAFT` hoặc phát hành ngay (`issueImmediately`). |
| BM-012 | `GET /api/v1/invoices` | `MANAGER`, `ACCOUNTANT`, `USER` | Phân trang `PageResponse<InvoiceSummaryResponse>`. [Tạm chặn `B2`: khi chưa có `CurrentAccount.requireActiveAccount`, `USER` nhận `403`; khi `Phuc` mở `B2`, `USER` tự lọc `billedPersonId == personId` và chỉ thấy `ISSUED`/`CANCELLED` (`L-07`, `M8`).] |
| BM-012 | `GET /api/v1/invoices/{invoiceId}` | `MANAGER`, `ACCOUNTANT`, `USER` | Chi tiết hóa đơn + từng dòng phí + `totalAmount`, `paidAmount`, `remainingAmount`, `paymentStatus`. [Tạm chặn `B2` đối với role `USER` như trên.] |