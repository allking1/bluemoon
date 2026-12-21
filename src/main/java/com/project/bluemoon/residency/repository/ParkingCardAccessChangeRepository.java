package com.project.bluemoon.residency.repository;

import com.project.bluemoon.residency.entity.ParkingCardAccessChange;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParkingCardAccessChangeRepository extends JpaRepository<ParkingCardAccessChange, Long> {
    Page<ParkingCardAccessChange> findByCardId(long cardId, Pageable pageable);
}
