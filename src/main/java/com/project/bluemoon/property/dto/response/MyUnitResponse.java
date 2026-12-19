package com.project.bluemoon.property.dto.response;

import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Thông tin căn hộ dành cho cư dân (USER).
 * Trường {@code owners} chỉ khác {@code null} khi {@code canViewOwners == true} (người xem là chủ sở hữu hiện hành).
 * Không bao giờ trả {@code responsiblePersonId} / tên người chịu phí để tránh rò rỉ gián tiếp chủ sở hữu qua L-03.
 */
public record MyUnitResponse(
        Long id,
        String unitCode,
        Short floorNumber,
        UnitType unitType,
        BigDecimal billableAreaM2,
        UnitStatus status,
        Instant activatedAt,
        List<String> relations,
        boolean isBillingResponsible,
        boolean canViewOwners,
        List<MyUnitOwnerView> owners) {}
