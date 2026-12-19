package com.project.bluemoon.residency.service;

import com.project.bluemoon.residency.entity.HouseholdStatus;
import com.project.bluemoon.residency.repository.HouseholdMembershipRepository;
import com.project.bluemoon.residency.repository.HouseholdOccupancyRepository;
import com.project.bluemoon.residency.repository.HouseholdRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Internal read-only service backing cross-module residency lookup contracts.
 */
@Service
@Transactional(readOnly = true)
public class ResidencyReadService {

    private final HouseholdRepository households;
    private final HouseholdMembershipRepository memberships;
    private final HouseholdOccupancyRepository occupancies;

    public ResidencyReadService(
            HouseholdRepository households,
            HouseholdMembershipRepository memberships,
            HouseholdOccupancyRepository occupancies) {
        this.households = households;
        this.memberships = memberships;
        this.occupancies = occupancies;
    }

    public Set<Long> filterActiveHouseholdIds(Collection<Long> householdIds) {
        Set<Long> normalizedIds = normalizeIds(householdIds);
        if (normalizedIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(households.findIdsByIdInAndStatus(normalizedIds, HouseholdStatus.ACTIVE));
    }

    public Set<Long> findActiveMemberPersonIdsByHouseholdIds(
            Collection<Long> householdIds, LocalDate effectiveOn) {
        requireEffectiveOn(effectiveOn);
        Set<Long> normalizedIds = normalizeIds(householdIds);
        if (normalizedIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(memberships.findDistinctActiveMemberPersonIdsByHouseholdIds(
                normalizedIds, HouseholdStatus.ACTIVE, effectiveOn));
    }

    public Set<Long> findActiveResidentPersonIdsByUnitIds(
            Collection<Long> unitIds, LocalDate effectiveOn) {
        requireEffectiveOn(effectiveOn);
        Set<Long> normalizedIds = normalizeIds(unitIds);
        if (normalizedIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(occupancies.findDistinctActiveResidentPersonIdsByUnitIds(
                normalizedIds, HouseholdStatus.ACTIVE, effectiveOn));
    }

    public Optional<Long> findActiveHouseholdIdByPersonId(long personId, LocalDate effectiveOn) {
        requireEffectiveOn(effectiveOn);
        if (personId <= 0) {
            return Optional.empty();
        }
        return memberships.findActiveHouseholdIdsByPersonId(
                        personId, HouseholdStatus.ACTIVE, effectiveOn)
                .stream()
                .findFirst();
    }

    public Set<Long> findActiveUnitIdsByResidentPersonId(long personId, LocalDate effectiveOn) {
        requireEffectiveOn(effectiveOn);
        return Set.copyOf(occupancies.findDistinctActiveUnitIdsByResidentPersonId(
                personId, HouseholdStatus.ACTIVE, effectiveOn));
    }

    private static void requireEffectiveOn(LocalDate effectiveOn) {
        if (effectiveOn == null) {
            throw new IllegalArgumentException("effectiveOn must not be null");
        }
    }

    private static Set<Long> normalizeIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        Set<Long> normalized = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null) {
                normalized.add(id);
            }
        }
        return normalized.isEmpty() ? Set.of() : normalized;
    }
}
