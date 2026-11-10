package com.project.bluemoon.identity.repository;

import com.project.bluemoon.identity.entity.AccountVerificationRequest;
import com.project.bluemoon.identity.entity.VerificationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AccountVerificationRequestRepository extends JpaRepository<AccountVerificationRequest, Long> {

    Optional<AccountVerificationRequest> findByAccountIdAndStatus(Long accountId, VerificationStatus status);

    boolean existsByAccountIdAndStatus(Long accountId, VerificationStatus status);

    @EntityGraph(attributePaths = {"account", "matchedPerson", "reviewedBy"})
    Page<AccountVerificationRequest> findByStatusOrderBySubmittedAtAsc(VerificationStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"account", "matchedPerson", "reviewedBy"})
    List<AccountVerificationRequest> findByAccountIdOrderBySubmittedAtDesc(Long accountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM AccountVerificationRequest r WHERE r.id = :id")
    Optional<AccountVerificationRequest> findByIdWithLock(@Param("id") Long id);
}
