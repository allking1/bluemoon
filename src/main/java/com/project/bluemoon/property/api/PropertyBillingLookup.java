package com.project.bluemoon.property.api;

import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * Contract đọc thông tin căn và người chịu phí theo tháng dành cho module billing.
 * Không kiểm tra role HTTP bên trong.
 */
public interface PropertyBillingLookup {

    /**
     * Lấy danh sách tất cả căn hộ đang {@code ACTIVE}, sắp xếp theo {@code unitId} tăng dần.
     */
    List<UnitSummary> findAllActiveUnits();

    /**
     * Tra cứu người chịu phí tại ngày 01 của {@code billingMonth} (không khóa dòng DB).
     * Trả {@link Optional#empty()} nếu căn ở trạng thái {@code DRAFT} hoặc chưa gán người chịu phí ngày 01.
     *
     * @throws ResourceNotFoundException (404) nếu {@code unitId} không tồn tại
     * @throws BusinessException với mã {@code INVALID_BILLING_MONTH} nếu {@code billingMonth == null}
     */
    Optional<BillingRecipient> findBillingRecipientForMonth(long unitId, YearMonth billingMonth);

    /**
     * Tra cứu người chịu phí tại ngày 01 của {@code billingMonth} và giữ khóa chia sẻ
     * ({@code PESSIMISTIC_READ} / {@code FOR SHARE}) trên dòng {@code unit} trong transaction
     * đang mở của {@code billing} ({@code Propagation.MANDATORY}), giúp tuần tự hóa với
     * thao tác chuyển nhượng/đóng kỳ chịu phí ({@code FOR UPDATE} trên {@code unit}).
     *
     * @throws IllegalTransactionStateException nếu gọi ngoài transaction đang mở
     */
    Optional<BillingRecipient> findBillingRecipientForMonthForShare(long unitId, YearMonth billingMonth);

    /**
     * Tra cứu hàng loạt người chịu phí tại ngày 01 của {@code billingMonth} cho các {@code unitIds} đang {@code ACTIVE}
     * để phục vụ lập hóa đơn theo lô (tránh N+1 query). Không khóa dòng DB.
     */
    Map<Long, BillingRecipient> findBillingRecipientsForMonth(
            Collection<Long> unitIds, YearMonth billingMonth);
}