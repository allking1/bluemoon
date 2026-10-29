package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.Household;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HouseholdRepository extends JpaRepository<Household, Long> {

    boolean existsByCodeIgnoreCase(String code);
}
