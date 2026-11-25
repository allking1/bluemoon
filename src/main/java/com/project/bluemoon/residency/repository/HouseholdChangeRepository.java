package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.HouseholdChange;
import com.project.bluemoon.residency.entity.HouseholdChangeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HouseholdChangeRepository extends JpaRepository<HouseholdChange, Long> {

    Optional<HouseholdChange> findByHousehold_IdAndTypeAndSourceMembershipIdAndCancelledAtIsNull(
            Long householdId, HouseholdChangeType type, Long sourceMembershipId);

    Page<HouseholdChange> findByHousehold_Id(Long householdId, Pageable pageable);

    Optional<HouseholdChange> findByIdAndHousehold_Id(Long id, Long householdId);

    List<HouseholdChange> findAllByHousehold_CodeIn(Collection<String> codes);

    List<HouseholdChange> findByHousehold_IdIn(Collection<Long> householdIds);
}
