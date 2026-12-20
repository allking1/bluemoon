package com.project.bluemoon.residency.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Thông tin chủ sở hữu hiện hành của căn hộ, chỉ trả về khi chính người xem là chủ sở hữu hiện hành.
 */
public record MyUnitOwnerView(
        Long ownerPersonId,
        String ownerFullName,
        BigDecimal sharePercentage,
        LocalDate validFrom,
        LocalDate validTo) {}
