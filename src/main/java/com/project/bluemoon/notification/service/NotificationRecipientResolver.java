package com.project.bluemoon.notification.service;

import com.project.bluemoon.identity.api.AccountDirectory;
import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.entity.NotificationUnitAudience;
import com.project.bluemoon.property.api.UnitLookup;
import com.project.bluemoon.residency.api.ResidencyLookup;
import com.project.bluemoon.shared.time.TimeConstants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Giải quyết tập {@code accountId} đang {@code ACTIVE} theo tiêu chí gửi thông báo thông qua contract {@code *.api}.
 */
@Service
@Transactional(readOnly = true)
public class NotificationRecipientResolver {

    private final AccountDirectory accountDirectory;
    private final UnitLookup unitLookup;
    private final ResidencyLookup residencyLookup;
    private final Clock clock;

    public NotificationRecipientResolver(
            AccountDirectory accountDirectory,
            UnitLookup unitLookup,
            ResidencyLookup residencyLookup,
            Clock clock) {
        this.accountDirectory = accountDirectory;
        this.unitLookup = unitLookup;
        this.residencyLookup = residencyLookup;
        this.clock = clock;
    }

    public Set<Long> resolveRecipientAccountIds(
            NotificationTargetType targetType,
            NotificationUnitAudience unitAudience,
            List<String> targetValues) {
        LocalDate today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));

        return switch (targetType) {
            case ALL_ACTIVE_ACCOUNTS -> Set.copyOf(accountDirectory.findAllActiveAccountIds());
            case BY_ROLE -> Set.copyOf(accountDirectory.findActiveAccountIdsByRoleCodes(targetValues));
            case BY_FLOOR -> {
                List<Integer> floors = targetValues.stream().map(Integer::parseInt).toList();
                List<Long> unitIds = unitLookup.findActiveUnitIdsByFloors(floors);
                if (unitIds == null || unitIds.isEmpty()) {
                    yield Set.of();
                }
                yield resolveForActiveUnits(unitIds, unitAudience, today);
            }
            case BY_UNIT -> {
                List<Long> candidateUnitIds = targetValues.stream().map(Long::parseLong).toList();
                Set<Long> activeUnitIds = unitLookup.filterActiveUnitIds(candidateUnitIds);
                if (activeUnitIds == null || activeUnitIds.isEmpty()) {
                    yield Set.of();
                }
                yield resolveForActiveUnits(activeUnitIds, unitAudience, today);
            }
            case BY_HOUSEHOLD -> {
                List<Long> candidateHouseholdIds = targetValues.stream().map(Long::parseLong).toList();
                Set<Long> activeHouseholdIds = residencyLookup.filterActiveHouseholdIds(candidateHouseholdIds);
                if (activeHouseholdIds == null || activeHouseholdIds.isEmpty()) {
                    yield Set.of();
                }
                Set<Long> personIds = residencyLookup.findActiveMemberPersonIdsByHouseholdIds(
                        activeHouseholdIds, today);
                yield mapPersonsToActiveAccounts(personIds);
            }
            case SPECIFIC_ACCOUNTS -> {
                List<Long> candidateAccountIds = targetValues.stream().map(Long::parseLong).toList();
                yield Set.copyOf(accountDirectory.filterActiveAccountIds(candidateAccountIds));
            }
        };
    }

    private Set<Long> resolveForActiveUnits(
            Collection<Long> activeUnitIds,
            NotificationUnitAudience unitAudience,
            LocalDate effectiveDate) {
        NotificationUnitAudience audience = unitAudience != null
                ? unitAudience
                : NotificationUnitAudience.ALL_RELATED;

        Set<Long> personIds = new LinkedHashSet<>();
        if (audience == NotificationUnitAudience.RESIDENTS_ONLY
                || audience == NotificationUnitAudience.ALL_RELATED) {
            Set<Long> residentIds = residencyLookup.findActiveResidentPersonIdsByUnitIds(
                    activeUnitIds, effectiveDate);
            if (residentIds != null) {
                personIds.addAll(residentIds);
            }
        }
        if (audience == NotificationUnitAudience.OWNERS_AND_BILLING
                || audience == NotificationUnitAudience.ALL_RELATED) {
            Set<Long> ownerAndBillingIds = unitLookup.findActiveOwnerAndBillingPersonIdsByUnitIds(
                    activeUnitIds, effectiveDate);
            if (ownerAndBillingIds != null) {
                personIds.addAll(ownerAndBillingIds);
            }
        }
        return mapPersonsToActiveAccounts(personIds);
    }

    private Set<Long> mapPersonsToActiveAccounts(Set<Long> personIds) {
        if (personIds == null || personIds.isEmpty()) {
            return Set.of();
        }
        Map<Long, Long> personToAccount = accountDirectory.findActiveAccountIdsByPersonIds(personIds);
        if (personToAccount == null || personToAccount.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(personToAccount.values());
    }
}
