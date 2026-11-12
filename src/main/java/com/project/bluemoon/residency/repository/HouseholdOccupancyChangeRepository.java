package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.HouseholdOccupancyChange;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HouseholdOccupancyChangeRepository extends JpaRepository<HouseholdOccupancyChange, Long> {
    Page<HouseholdOccupancyChange> findByHousehold_Id(Long householdId, Pageable pageable);
    Optional<HouseholdOccupancyChange> findByIdAndHousehold_Id(Long id, Long householdId);
}
