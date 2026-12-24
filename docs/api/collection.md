# Tài liệu API module Collection (`BM-013`, `BM-014`, `BM-016`, VietQR Payment Requests)

> [!NOTE]
> **Phạm vi quyền xem (`L-12` / `B6`):** Hiện `GET /api/v1/payments/**` mở cho `ACCOUNTANT` và `MANAGER` (`ACTIVE`); chưa mở cho `USER` xem đóng góp theo hộ (dự kiến ở bước sau nếu chốt `O-01` và `residency.api` cung cấp tra cứu hộ theo `personId`).

## 1. Danh sách REST Endpoints

| Method & Path | Quyền (`ACTIVE`) | Header / Query | Chức năng & Ghi chú hợp đồng |
| --- | --- | --- | --- |
| `POST /api/v1/payments` | `ACCOUNTANT` | Header `Idempotency-Key` (`1..64` ký tự ASCII không khoảng trắng) | Ghi nhận thanh toán thực nhận (`CASH` / `BANK_TRANSFER`) kèm danh sách `receipts` (`FEE` và/hoặc `CONTRIBUTION`). Trùng `(recordedByAccountId, idempotencyKey)` + cùng SHA-256 `requestHash` trả `200 OK` bản cũ; khác payload trả `409 IDEMPOTENCY_KEY_CONFLICT`. Nếu truyền `payerPersonId`, tự lấy họ tên thật qua `PersonDirectory.getSummary`; nếu nộp hộ vãng lai, dùng `payerName`. |
| `POST /api/v1/payments/{paymentId}/void` | `ACCOUNTANT` | — | Đánh dấu `VOIDED` do nhập nhầm (bắt buộc `reason`); giữ nguyên bản ghi (`L-11`), không hard-delete, không hoàn tiền; hoàn đảo `paid_amount` trên `invoice_line` cùng transaction. |
| `GET /api/v1/payments` | `ACCOUNTANT`, `MANAGER` | `status`, `paymentMethod`, `payerPersonId`, `receivedFrom`, `receivedTo`, `paymentNumber`, `page`, `size` | Danh sách thanh toán phân trang `PageResponse<PaymentSummaryResponse>`. |
| `GET /api/v1/payments/{paymentId}` | `ACCOUNTANT`, `MANAGER` | — | Chi tiết thanh toán kèm toàn bộ `receipts`. |
| `GET /api/v1/payment-requests` | `ACCOUNTANT`, `MANAGER` | `status`, `referenceCode`, `payerPersonId`, `campaignId`, `page`, `size` | Danh sách yêu cầu QR. `campaignId` tìm các yêu cầu có ít nhất một dòng thuộc đợt. Kết hợp với `status` để lấy số yêu cầu theo trạng thái qua `totalElements`. Response kèm `approvedPaymentStatus` (`POSTED` / `VOIDED` / `null`, truy vấn theo lô) để hiển thị rõ khi phiếu thu liên kết đã bị `VOID` mà vẫn giữ lịch sử `APPROVED`. |
| `GET /api/v1/payment-requests/my` | `USER` | `campaignId`, `status`, `page` (mặc định 0), `size` (mặc định 20) | `200 PageResponse<PaymentRequestResponse>`. Lấy `personId` từ phiên hiện tại và chỉ trả QR của người gọi, kể cả QR của đợt đã đóng. Trả 401 nếu chưa xác thực, 403 nếu sai quyền và 422 `INVALID_PAGE` nếu tham số phân trang không hợp lệ. |
| `GET /api/v1/payment-requests/by-invoice/{invoiceId}` | `MANAGER`, `ACCOUNTANT`, `USER` (chủ hóa đơn) | — | Lấy yêu cầu QR mới nhất của hóa đơn (hoặc `null`/`200` rỗng). Trả `403` nếu `USER` không đứng tên hóa đơn. |
| `POST /api/v1/payment-requests/by-invoice/{invoiceId}` | `MANAGER`, `ACCOUNTANT`, `USER` (chủ hóa đơn) | — | Lấy yêu cầu QR mở hiện có hoặc tạo mới cho dư nợ còn lại của hóa đơn (`lockOpenByInvoiceId`). Hủy `PENDING` cũ nếu số tiền thay đổi. |
| `POST /api/v1/payment-requests/by-campaign/{campaignId}` | `USER` | Body `amount` (`> 0`, `@Digits(18, 0)`) | Tạo yêu cầu VietQR đóng góp tự nguyện cho hộ đang cư trú của người gọi. Mỗi người có tối đa 10 yêu cầu còn mở (`PENDING`/`SUBMITTED`, chưa hết hạn) trong một đợt; vượt quá trả `409 PAYMENT_REQUEST_LIMIT`. |
| `GET /api/v1/payment-requests/{requestId}` | `MANAGER`, `ACCOUNTANT`, `USER` (chủ yêu cầu) | — | Xem chi tiết yêu cầu QR (`404` nếu `USER` không phải chủ yêu cầu). |
| `POST /api/v1/payment-requests/{requestId}/submit` | `USER` (chủ yêu cầu) | Body `bankReference?`, `note?` | Báo đã chuyển khoản sau khi quét QR. |
| `POST /api/v1/payment-requests/{requestId}/cancel` | `ACCOUNTANT`, `USER` (chủ yêu cầu khi `PENDING`/`SUBMITTED`) | — | Hủy yêu cầu QR chưa duyệt. |
| `POST /api/v1/payment-requests/{requestId}/approve` | `ACCOUNTANT` | Body `bankReference` (**bắt buộc**), `receivedAt?`, `note?` | Đối soát sao kê, tạo `payment`/`receipt` và chuyển `APPROVED` trong 1 TX `READ_COMMITTED`. |
| `POST /api/v1/payment-requests/{requestId}/reject` | `ACCOUNTANT` | Body `reason` | Từ chối yêu cầu `PENDING`/`SUBMITTED`. |

QR đóng góp tạo qua `POST /api/v1/payment-requests/by-campaign/{campaignId}` có `expiresAt` bằng mốc sớm hơn giữa hạn QR mặc định và 00:00 ngày `endsOn` theo `Asia/Ho_Chi_Minh` nếu đợt có ngày kết thúc. Nếu mốc hết hạn không còn ở tương lai, trả 409 `CAMPAIGN_NOT_ELIGIBLE_ON_DATE`. Cư dân vẫn có thể báo đã chuyển với QR còn hạn được tạo trước khi đóng đợt thủ công để kế toán đối soát tiền nhận trước giờ đóng.

`expiresAt` chỉ làm yêu cầu `PENDING` chuyển sang trạng thái hiển thị `EXPIRED`. Yêu cầu `SUBMITTED` tiếp tục chờ đối soát sau mốc này và cư dân vẫn có thể cập nhật thông tin đã báo. Cả hai API danh sách lọc `PENDING` chỉ lấy yêu cầu còn hạn. Lọc `EXPIRED` lấy yêu cầu đã lưu với trạng thái đó và yêu cầu `PENDING` đã qua hạn. Các trạng thái khác dùng đúng trạng thái lưu.

Khi duyệt yêu cầu QR (`POST /api/v1/payment-requests/{requestId}/approve`), toàn bộ bước khóa `payment_request FOR UPDATE`, ghi `payment`/`receipt` và chuyển trạng thái `APPROVED` chạy trong **một transaction `READ_COMMITTED` duy nhất**, đảm bảo mỗi yêu cầu QR chỉ sinh đúng 1 phiếu thu kể cả khi nhiều kế toán duyệt đồng thời. Thời điểm thực nhận `receivedAt` không được trước phút tạo QR (`createdAt` cắt theo phút, khớp độ chính xác `datetime-local`; vi phạm trả `422 INVALID_RECEIVED_AT`). Với QR đóng góp, đợt đã đóng vẫn xử lý được yêu cầu tạo trước lúc đóng nếu tiền được nhận chậm nhất tại thời điểm đóng; tạo QR mới và ghi thu trực tiếp vẫn yêu cầu đợt đang `OPEN`. [Hợp đồng Contribution](contribution.md#chữ-ký-và-kiểu-dữ-liệu-trong-comprojectbluemooncontributionapi)

Kế toán có thể duyệt yêu cầu `PENDING`, `SUBMITTED` hoặc `EXPIRED`. Khi QR chưa được báo chuyển và đã hết hạn, bắt buộc truyền `receivedAt` từ sao kê và thời điểm này phải không sau `expiresAt`. Thiếu thời điểm hoặc nhận tiền sau hạn trả 409 `PAYMENT_REQUEST_EXPIRED`. Với `SUBMITTED`, vẫn áp dụng quy tắc hiện hành về thời điểm tạo QR và kỳ hiệu lực của đợt đóng góp, không áp dụng giới hạn `expiresAt` ở bước duyệt.

Khi duyệt *(cập nhật theo [ADR-001](../decisions/ADR-001-full-audit-and-refactor.md))*, **`bankReference` bắt buộc phải được kế toán truyền từ sao kê ngân hàng**; backend không còn tự fallback sang `residentBankRef` khi bỏ trống. Giao diện kế toán vẫn điền sẵn gợi ý từ mã cư dân khai kèm nhắc đối chiếu. Thiếu hoặc trống `bankReference` trả `422 INVALID_BANK_REFERENCE`. Mã QR nội bộ `referenceCode` chỉ dùng để đối soát yêu cầu.

## 2. Mã lỗi nghiệp vụ (`CollectionErrors`)

| Mã lỗi | HTTP Status | Ý nghĩa |
| --- | --- | --- |
| `INVALID_PAGE`, `INVALID_IDEMPOTENCY_KEY`, `INVALID_PAYER_INFO`, `INVALID_PAYMENT_AMOUNT`, `PAYMENT_AMOUNT_MISMATCH`, `INVALID_BANK_REFERENCE`, `INVALID_RECEIVED_AT`, `INVALID_DATE_RANGE`, `INVALID_RECEIPT_TARGET` | `422` (`BusinessException`) | Dữ liệu thu tiền, `Idempotency-Key`, `bankReference` hoặc phân bổ không hợp lệ. `INVALID_DATE_RANGE` cũng trả khi mốc lọc nằm ngoài năm 1000–9999 |
| `IDEMPOTENCY_KEY_CONFLICT`, `DUPLICATE_RECEIPT_TARGET`, `PAYMENT_ALREADY_VOIDED`, `PAYMENT_CONSTRAINT`, `PAYMENT_REQUEST_STATUS_INVALID`, `PAYMENT_REQUEST_CONFLICT`, `PAYMENT_REQUEST_EXPIRED`, `PAYMENT_REQUEST_LIMIT` *(cùng các mã `409` chuyển tiếp từ `billing.api` / `contribution.api` như `PAYMENT_EXCEEDS_REMAINING_DEBT`, `CAMPAIGN_STATUS_NOT_OPEN`)* | `409` (`ConflictException`) | Trùng `Idempotency-Key` khác payload, vượt dư nợ, đã `VOID`, sai trạng thái/xung đột/hết hạn yêu cầu QR, hoặc đợt/hộ không hợp lệ |
| `BANK_REFERENCE_EXISTS` | `409` (`ConflictException`) | Ghi thu tay hoặc duyệt QR dùng mã giao dịch đã tồn tại trên phiếu `POSTED` qua `BANK_TRANSFER`. So sánh sau khi cắt khoảng trắng hai đầu và chuyển chữ hoa. Một giao dịch trả nhiều khoản dùng chung một phiếu thu. Sau khi `VOID` phiếu nhập sai có thể dùng lại mã giao dịch. |

### Nâng cấp V16 lên V17

Trước khi áp dụng V17 cho DB đã có phiếu thu, kiểm tra các nhóm `UPPER(TRIM(bank_reference))` trùng nhau trong các dòng `POSTED` qua `BANK_TRANSFER`. Đối chiếu từng nhóm với sao kê và chỉ `VOID` các phiếu xác định nhập sai qua luồng Collection. Nếu còn trùng, MySQL từ chối áp dụng ràng buộc và V17 không tự sửa phiếu thu. Sau khi đối chiếu xong, kiểm tra trạng thái schema và xử lý lần migrate thất bại theo quy trình Flyway trước khi chạy lại.

```sql
SELECT UPPER(TRIM(bank_reference)) AS matched_reference, COUNT(*) AS posted_count
FROM payment
WHERE status = 'POSTED' AND payment_method = 'BANK_TRANSFER'
GROUP BY UPPER(TRIM(bank_reference))
HAVING COUNT(*) > 1;
```
