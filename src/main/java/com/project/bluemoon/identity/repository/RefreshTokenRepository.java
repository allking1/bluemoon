package com.project.bluemoon.identity.repository;

import com.project.bluemoon.identity.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(byte[] tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefreshToken r WHERE r.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashWithLock(@Param("tokenHash") byte[] tokenHash);

    List<RefreshToken> findByFamilyId(String familyId);

    @Query("SELECT r FROM RefreshToken r WHERE r.account.id = :accountId AND r.familyId = :familyId AND r.usedAt IS NULL AND r.revokedAt IS NULL")
    Optional<RefreshToken> findOpenTokenByAccountAndFamily(@Param("accountId") Long accountId, @Param("familyId") String familyId);

    @Modifying
    @Query("UPDATE RefreshToken r SET r.revokedAt = :revokedAt, r.revokeReason = :reason WHERE r.familyId = :familyId AND r.revokedAt IS NULL")
    void revokeFamily(@Param("familyId") String familyId, @Param("reason") String reason, @Param("revokedAt") Instant revokedAt);

    @Modifying
    @Query("UPDATE RefreshToken r SET r.revokedAt = :revokedAt, r.revokeReason = :reason WHERE r.account.id = :accountId AND r.revokedAt IS NULL")
    void revokeAllByAccountId(@Param("accountId") Long accountId, @Param("reason") String reason, @Param("revokedAt") Instant revokedAt);
}
