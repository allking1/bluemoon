package com.project.bluemoon.billing.api;

import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.util.List;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * Contract nội bộ giữa {@code billing} và {@code collection} (L-08, L-10, L-11).
 * Mọi hàm ghi bắt buộc chạy trong transaction đang mở của {@code collection} ({@code Propagation.MANDATORY})
 * và khóa {@code FOR UPDATE} theo thứ tự {@code invoice_id ASC} rồi {@code invoice_line_id ASC}.
 * Không kiểm tra role HTTP bên trong.
 */
public interface BillingObligationGateway {

    /**
     * Phân bổ tiền thu vào các dòng hóa đơn đang {@code ISSUED} và tăng {@code paid_amount}.
     *
     * @throws IllegalTransactionStateException nếu gọi ngoài transaction đang mở
     * @throws BusinessException (422) nếu danh sách rỗng, trùng dòng, hoặc số tiền không hợp lệ
     * @throws ResourceNotFoundException (404) nếu không tồn tại dòng hóa đơn
     * @throws ConflictException (409) nếu hóa đơn không phải {@code ISSUED} hoặc số thu vượt dư nợ còn lại
     */
    List<FeeReceiptAllocation> allocateFeeReceipts(List<FeeAllocationCommand> commands);

    /**
     * Đảo ngược phần đã phân bổ khi {@code collection} thực hiện {@code VOID} khoản thanh toán nhập nhầm.
     *
     * @throws IllegalTransactionStateException nếu gọi ngoài transaction đang mở
     * @throws ResourceNotFoundException (404) nếu không tồn tại dòng hóa đơn
     * @throws ConflictException (409) nếu trạng thái hóa đơn hoặc số dư {@code paid_amount} không hợp lệ
     */
    void reverseFeeReceipts(List<FeeAllocationCommand> commands);

    /**
     * Trả về {@code billedPersonId} của hóa đơn (chỉ đọc).
     *
     * @throws ResourceNotFoundException (404) nếu không tồn tại hóa đơn
     */
    long getInvoiceBilledPersonId(long invoiceId);

    /**
     * Đọc các dòng hóa đơn {@code ISSUED} còn dư nợ của {@code invoiceId} (chỉ đọc).
     * Nếu {@code requiredBilledPersonId != null}, kiểm tra quyền sở hữu hóa đơn theo L-07.
     *
     * @throws ResourceNotFoundException (404) nếu không tồn tại hóa đơn
     * @throws org.springframework.security.access.AccessDeniedException (403) nếu không đứng tên {@code requiredBilledPersonId}
     * @throws ConflictException (409) nếu hóa đơn không phải {@code ISSUED}
     */
    List<BillableFeeLineSnapshot> findUnpaidFeeLinesForInvoice(
            long invoiceId, Long requiredBilledPersonId);
}