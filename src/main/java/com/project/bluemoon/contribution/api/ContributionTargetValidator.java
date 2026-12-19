package com.project.bluemoon.contribution.api;

import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * Cross-module validation contract for voluntary contribution collections (BM-016).
 */
public interface ContributionTargetValidator {

    /**
     * Xác nhận đợt đóng góp và hộ gia đình hợp lệ tại ngày thực nhận tiền {@code receivedOn}
     * để module Collection ghi nhận khoản đóng góp tự nguyện.
     *
     * <p>Bắt buộc tham gia transaction đang mở của bên gọi ({@code Propagation.MANDATORY}) để
     * khóa chia sẻ ({@code PESSIMISTIC_READ} / {@code FOR SHARE}) trên cả
     * {@code contribution_campaign} và {@code household} (qua
     * {@code HouseholdLookup.findEligibilityOnForShare}) được giữ cho tới khi Collection ghi xong
     * {@code payment}/{@code receipt} và commit:
     * <ul>
     *   <li>Nếu gọi ngoài transaction đang hoạt động, Spring sẽ ném
     *       {@link IllegalTransactionStateException} thay vì tự mở và nhả khóa sớm.</li>
     *   <li>Nếu giao dịch ghi thu lấy khóa trước, thao tác đóng đợt hoặc đóng hộ ({@code FOR UPDATE})
     *       phải chờ cho tới khi transaction của Collection hoàn tất.</li>
     *   <li>Nếu thao tác đóng hộ lấy khóa {@code FOR UPDATE} trước, {@code validateForCollection}
     *       sẽ chờ và đọc được {@code closedOn} mới nhất sau khi giao dịch đóng hộ commit.</li>
     * </ul>
     *
     * @param campaignId  target contribution campaign ID
     * @param householdId target household ID
     * @param receivedOn  actual receipt date in {@code Asia/Ho_Chi_Minh}
     * @return validated campaign and household snapshot on {@code receivedOn}
     * @throws IllegalTransactionStateException if invoked without an active enclosing transaction
     * @throws BusinessException                with {@code INVALID_RECEIVED_DATE} (422) if {@code receivedOn} is {@code null}
     * @throws ResourceNotFoundException        (404) if the campaign or household does not exist
     * @throws ConflictException                (409) if the campaign is not {@code OPEN}, outside {@code [startsOn, endsOn)},
     *                                          or the household is not eligible on {@code receivedOn}
     */
    ContributionTarget validateForCollection(long campaignId, long householdId, LocalDate receivedOn);

    /**
     * Validates settlement of an existing QR request in the caller's transaction, with the same locks
     * as direct collection. A closed campaign allows only requests created before closure
     * whose actual receipt time is at or before closure.
     */
    ContributionTarget validateForSettlement(
            long campaignId, long householdId, Instant requestCreatedAt, Instant receivedAt);
}
