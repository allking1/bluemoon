# Tài liệu API module Billing (`BM-010`, `BM-011`, `BM-012`, `BM-024`)

## 1. Danh sách REST Endpoints

| Nhóm | Method & Path | Quyền (`ACTIVE`) | Chức năng & Ghi chú hợp đồng |
| --- | --- | --- | --- |
| BM-010 | `POST /api/v1/fee-types` | `MANAGER` | Tạo loại phí mới (`feeCode` chuẩn hóa `trim().toUpperCase`, duy nhất). Hỗ trợ 4 `calculationMethod`: `AREA_RATE`, `QUANTITY_RATE`, `FIXED`, `EXTERNAL_AMOUNT` (`M1`). |
| BM-010 | `GET /api/v1/fee-types` | `MANAGER`, `ACCOUNTANT` | Danh sách loại phí phân trang `PageResponse<FeeTypeResponse>`, lọc `feeCode`, `calculationMethod`, `mandatory`, `active`. |
| BM-010 | `GET /api/v1/fee-types/{feeTypeId}` | `MANAGER`, `ACCOUNTANT` | Chi tiết loại phí. |
| BM-010 | `PUT /api/v1/fee-types/{feeTypeId}` | `MANAGER` | Sửa tên, đơn vị tính, cờ `mandatory`/`active` (`version` lock); cấm đổi `calculationMethod` nếu đã có `fee_rate` hoặc `invoice_line` (`M3`). |
| BM-010 | `POST /api/v1/fee-types/{feeTypeId}/rates` | `MANAGER` | Thêm đơn giá theo `(unitType, validFrom, validTo)` dùng khoảng `[validFrom, validTo)` (cho phép `validFrom` tương lai — `M3`); chặn overlap. |
| BM-010 | `GET /api/v1/fee-types/{feeTypeId}/rates` | `MANAGER`, `ACCOUNTANT` | Liệt kê lịch sử đơn giá theo loại phí, lọc `unitType` và `effectiveOn`. |
| BM-010 | `POST /api/v1/fee-types/{feeTypeId}/rates/{feeRateId}/close` | `MANAGER` | Đóng kỳ đơn giá tại `validTo` (`validFrom < validTo`). |
| BM-011 | `POST /api/v1/invoices` | `ACCOUNTANT` | Tạo 1 hóa đơn `DRAFT` cho 1 căn + `billingMonth` (`YYYY-MM`); lấy snapshot ngày `01` qua `PropertyBillingLookup` (`FOR SHARE`) và họ tên từ `PersonDirectory.getSummary`. |
| BM-011 / BM-024 | `POST /api/v1/invoices/generate-monthly` | `ACCOUNTANT` | Lập hóa đơn hàng loạt cho kỳ `billingMonth` theo các loại phí bắt buộc đang bật với phương pháp `AREA_RATE`, `FIXED` hoặc `QUANTITY_RATE` dùng số xe của hộ. Căn thiếu người chịu phí, thiếu đơn giá áp dụng hoặc đã có bản `CANCELLED` được báo trong `skippedUnits` (`M4`). |
| BM-011 | `PUT /api/v1/invoices/{invoiceId}` | `ACCOUNTANT` | Sửa `dueDate` và toàn bộ danh sách dòng của hóa đơn `DRAFT` (bắt buộc `version`). |
| BM-011 | `DELETE /api/v1/invoices/{invoiceId}` | `ACCOUNTANT` | Xóa cứng hóa đơn đang `DRAFT` (`M7`). |
| BM-011 | `POST /api/v1/invoices/{invoiceId}/issue` | `ACCOUNTANT` | Phát hành hóa đơn `DRAFT -> ISSUED` (khóa `FOR SHARE` unit, kiểm tra đủ dòng phí, ghi `issuedByAccountId`/`issuedAt`). |
| BM-011 | `POST /api/v1/invoices/{invoiceId}/cancel` | `ACCOUNTANT` | Hủy hóa đơn (`DRAFT` hoặc `ISSUED` chưa có dòng nào `paidAmount > 0`) kèm `reason` (`L-08`). |
| BM-011 | `POST /api/v1/invoices/{invoiceId}/replace` | `ACCOUNTANT` | Hủy (nếu chưa `CANCELLED`, khi chưa thu đồng nào) và lập hóa đơn thay thế (`revisionNumber + 1`, `replacesInvoiceId`) ở `DRAFT` hoặc phát hành ngay (`issueImmediately`). |
| BM-012 | `GET /api/v1/invoices` | `MANAGER`, `ACCOUNTANT`, `USER` | Phân trang `PageResponse<InvoiceSummaryResponse>`. `USER` chỉ được lọc/xem hóa đơn của chính `personId` mình và chỉ thấy trạng thái `ISSUED`/`CANCELLED` (`L-07`, `M8`). |
| BM-012 | `GET /api/v1/invoices/{invoiceId}` | `MANAGER`, `ACCOUNTANT`, `USER` | Chi tiết hóa đơn + từng dòng phí + `totalAmount`, `totalPaidAmount`, `remainingAmount`, `paymentStatus` (`UNPAID` / `PARTIALLY_PAID` / `PAID`). `USER` chỉ xem được hóa đơn `ISSUED`/`CANCELLED` có `billedPersonId == personId` của mình (`L-07`). |
| BM-012 | `GET /api/v1/invoices/{invoiceId}/export/excel` | `MANAGER`, `ACCOUNTANT`, `USER` | Xuất phiếu báo phí `.xlsx` theo form `templates/billing/invoice_template.xlsx` (append từng dòng phí, tổng cộng, số tiền bằng chữ + khung chữ ký 3 cột). Áp dụng cùng scope `L-07` cho `USER`. |
| BM-012 | `GET /api/v1/invoices/export/excel` | `MANAGER`, `ACCOUNTANT` | Xuất bảng tổng hợp hóa đơn `.xlsx` theo bộ lọc (`unitId`, `billedPersonId`, `billingMonth`, `status`, `unitCode`, tối đa 5000 bản ghi) dựa trên `templates/billing/invoice_summary_template.xlsx`; dòng `TỔNG CỘNG` không cộng dồn các hóa đơn `CANCELLED` (tránh cộng trùng hóa đơn đã bị thay thế). |

## 2. Internal Module API (`com.project.bluemoon.billing.api`)

- **`BillingObligationGateway`** (bắt buộc gọi trong transaction đang mở `Propagation.MANDATORY` từ `collection`, khóa `FOR UPDATE` theo thứ tự `invoice_id ASC` rồi `invoice_line_id ASC`):
  - `List<FeeReceiptAllocation> allocateFeeReceipts(List<FeeAllocationCommand> commands)`: kiểm tra hóa đơn phải `ISSUED` và `amount <= line.getRemainingAmount()`, cộng dồn `paid_amount` trên `invoice_line`.
  - `void reverseFeeReceipts(List<FeeAllocationCommand> commands)`: hoàn đảo `paid_amount` khi `collection` thực hiện `VOID` thanh toán nhập nhầm (`L-11`).

## 3. Mã lỗi nghiệp vụ (`BillingErrors`)

| Mã lỗi | HTTP Status | Ý nghĩa |
| --- | --- | --- |
| `INVALID_PAGE`, `INVALID_EFFECTIVE_PERIOD`, `INVALID_BILLING_MONTH`, `INVALID_DUE_DATE`, `FEE_CODE_INVALID`, `FEE_TYPE_METHOD_MISMATCH`, `INVALID_QUANTITY_SOURCE`, `DUPLICATE_FEE_TYPE_IN_INVOICE`, `INVOICE_LINE_INVALID_INPUT`, `EXTERNAL_AMOUNT_WHOLE_VND_REQUIRED`, `DUPLICATE_INVOICE_LINE_ALLOCATION`, `INVALID_ALLOCATION_AMOUNT` | `422` (`BusinessException`) | Dữ liệu đầu vào hoặc tham số nghiệp vụ không hợp lệ |
| `FEE_CODE_EXISTS`, `QUANTITY_SOURCE_ALREADY_EXISTS`, `FEE_TYPE_VERSION_CONFLICT`, `FEE_TYPE_IN_USE`, `FEE_TYPE_NOT_ACTIVE`, `FEE_RATE_OVERLAP`, `FEE_RATE_ALREADY_CLOSED`, `FEE_RATE_NOT_FOUND_FOR_UNIT_TYPE`, `UNIT_NO_BILLING_RESPONSIBILITY`, `INVOICE_ALREADY_EXISTS_FOR_MONTH`, `INVOICE_MONTH_REQUIRES_REPLACEMENT`, `INVOICE_VERSION_CONFLICT`, `INVOICE_NOT_DRAFT`, `INVOICE_ALREADY_CANCELLED`, `INVOICE_NOT_REPLACEABLE_STATE`, `INVOICE_ALREADY_REPLACED`, `INVOICE_HAS_PAYMENTS`, `INVOICE_EMPTY_LINES`, `INVOICE_NOT_PAYABLE`, `PAYMENT_EXCEEDS_REMAINING_DEBT`, `PAYMENT_REVERSAL_EXCEEDS_PAID`, `BILLING_CONSTRAINT` | `409` (`ConflictException`) | Xung đột trạng thái, version, trùng kỳ hoặc vượt dư nợ |

## 4. Phí gửi xe tự động (BM-024)

**Kiểm tra công nợ khi tạm khóa hoặc mở lại thẻ**

- Chỉ xét dòng phí gửi xe tự động của đúng loại xe trên hóa đơn đã phát hành. Dòng phí chỉ là nợ quá hạn khi **còn tiền chưa trả và hôm nay đã qua hạn thanh toán**.
- Đối chiếu theo ngày 01 của kỳ. Thẻ phải còn trong kỳ hiệu lực vào ngày đó, tại căn mà hộ cư trú chính. Thẻ đang tạm khóa vẫn được đếm để lập phí tháng.
- Sau khi ghi thu, kế toán chọn **Mở lại** trên màn hình thẻ. BlueMoon kiểm tra lại dư nợ trước khi mở. Áp dụng cùng cách khi thu qua VietQR. [Hợp đồng thao tác thẻ](residency.md#bm-024--thẻ-gửi-xe-theo-hộ)

Tạo, sửa và đọc loại phí hỗ trợ `quantitySource` (`MANUAL`, `HOUSEHOLD_MOTORBIKE`, `HOUSEHOLD_CAR`). Tạo mới mặc định `MANUAL`. Cập nhật bỏ qua trường này sẽ giữ nguồn hiện tại và giữ tương thích với client cũ. Nguồn tự động chỉ dùng với `QUANTITY_RATE` (422 `INVALID_QUANTITY_SOURCE`). Mỗi nguồn tự động có tối đa một loại phí đang bật (409 `QUANTITY_SOURCE_ALREADY_EXISTS`). Khi đã phát sinh dòng hóa đơn, nguồn số lượng bị khóa (409 `FEE_TYPE_IN_USE`).

`generate-monthly` lấy số thẻ theo căn vào ngày 01. Bỏ dòng gửi xe có số lượng 0, kể cả khi thiếu đơn giá tương ứng. Khi số lượng dương mà thiếu đơn giá, trả căn trong `skippedUnits` với `SKIPPED_MISSING_FEE_RATE`. Nếu căn không có dòng phí nào áp dụng trong kỳ, trả căn trong `skippedUnits` với `SKIPPED_NO_APPLICABLE_FEE_LINES`. Tổng `createdCount` và `skippedCount` bằng `totalActiveUnits`. Dòng phí đã lên hóa đơn DRAFT vẫn dùng API chỉnh tay số lượng hiện có.
