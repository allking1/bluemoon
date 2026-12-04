> [!WARNING]
> **Trạng thái phụ thuộc tạm (`[BLOCKED-BY-@Phuc]` & điểm mở `BM-016`):**
> - **B1 (`PersonDirectory.getSummary`):** Hiện `CollectionPersonLookup` tạm gọi `PersonDirectory.requireExists` và lưu `payerNameSnapshot = "PERSON-" + personId` khi truyền `payerPersonId` (trường hợp nhập vãng lai `payerName` lưu tên thật). Bắt buộc đổi sang `PersonDirectory.getSummary(personId).fullName()` trước khi chốt Done / merge `main`.
> - **B6 (`L-12` / `O-01`):** Tạm giữ quyền xem `GET /api/v1/payments/**` cho `ACCOUNTANT` và `MANAGER`; chưa mở cho `USER` xem đóng góp theo hộ.

| Method & Path | Quyền (`ACTIVE`) | Header / Query | Chức năng & Quy tắc |
| --- | --- | --- | --- |
| `POST /api/v1/payments` | `ACCOUNTANT` | Header `Idempotency-Key` (`1..64` ký tự ASCII không khoảng trắng) | Ghi nhận thanh toán thực nhận (`CASH` / `BANK_TRANSFER`) kèm danh sách `receipts` (`FEE` và/hoặc `CONTRIBUTION`). Trùng `(recordedByAccountId, idempotencyKey)` + cùng payload trả lại giao dịch cũ; khác payload trả `409 IDEMPOTENCY_KEY_CONFLICT`. [Tạm bọc `B1` trong `CollectionPersonLookup`: nếu truyền `payerPersonId`, `payerNameSnapshot` tạm lưu `"PERSON-" + id` cho tới khi `Phuc` bổ sung `PersonDirectory.getSummary`.] |
| `POST /api/v1/payments/{paymentId}/void` | `ACCOUNTANT` | — | Đánh dấu `VOIDED` do nhập nhầm (bắt buộc `reason`); giữ nguyên bản ghi (L-11), không hard-delete, không hoàn tiền; hoàn đảo `paid_amount` trên `invoice_line` cùng transaction. |
| `GET /api/v1/payments` | `ACCOUNTANT`, `MANAGER` | `status`, `paymentMethod`, `payerPersonId`, `receivedFrom`, `receivedTo`, `paymentNumber`, `page`, `size` | Danh sách thanh toán phân trang `PageResponse<PaymentSummaryResponse>`. (Chưa mở cho `USER` trước khi chốt `L-12` — B6/M13). |
| `GET /api/v1/payments/{paymentId}` | `ACCOUNTANT`, `MANAGER` | — | Chi tiết thanh toán kèm toàn bộ `receipts`. |