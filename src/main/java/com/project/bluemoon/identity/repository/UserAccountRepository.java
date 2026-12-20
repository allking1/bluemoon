package com.project.bluemoon.identity.repository;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    Optional<UserAccount> findByUsername(String username);

    @EntityGraph(attributePaths = {"userRoles.role", "person"})
    @Query("SELECT u FROM UserAccount u WHERE u.username = :username")
    Optional<UserAccount> findWithRolesByUsername(@Param("username") String username);

    @EntityGraph(attributePaths = {"userRoles.role", "person"})
    @Query("SELECT u FROM UserAccount u WHERE u.id = :id")
    Optional<UserAccount> findWithRolesById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserAccount u WHERE u.id = :id")
    Optional<UserAccount> findByIdWithLock(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT DISTINCT u FROM UserAccount u
            JOIN u.userRoles ur
            JOIN ur.role r
            WHERE u.status = :status
              AND r.roleCode = :roleCode
            ORDER BY u.id ASC
            """)
    List<UserAccount> findActiveByRoleCodeWithLock(
            @Param("status") AccountStatus status,
            @Param("roleCode") RoleCode roleCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserAccount u WHERE u.username = :username")
    Optional<UserAccount> findByUsernameWithLock(@Param("username") String username);

    boolean existsByUsername(String username);

    boolean existsByPersonId(Long personId);

    Optional<UserAccount> findByPersonId(Long personId);

    @Query("""
            SELECT u.id FROM UserAccount u
            WHERE (:usernamePattern IS NULL OR LOWER(u.username) LIKE :usernamePattern ESCAPE '\\')
              AND (:status IS NULL OR u.status = :status)
              AND (:roleCode IS NULL OR EXISTS (
                  SELECT 1 FROM UserRole ur
                  WHERE ur.account = u AND ur.role.roleCode = :roleCode
              ))
            """)
    Page<Long> searchIds(
            @Param("usernamePattern") String usernamePattern,
            @Param("status") AccountStatus status,
            @Param("roleCode") RoleCode roleCode,
            Pageable pageable);

    @EntityGraph(attributePaths = {"userRoles.role", "person"})
    @Query("SELECT u FROM UserAccount u WHERE u.id IN :ids")
    List<UserAccount> findAllWithRolesByIdIn(@Param("ids") Collection<Long> ids);

    @Query("SELECT u.id FROM UserAccount u WHERE u.status = :status ORDER BY u.id ASC")
    List<Long> findIdsByStatusOrderByIdAsc(@Param("status") AccountStatus status);

    @Query("""
            SELECT DISTINCT u.id FROM UserAccount u
            JOIN u.userRoles ur
            JOIN ur.role r
            WHERE u.status = :status
              AND r.roleCode IN :roleCodes
            ORDER BY u.id ASC
            """)
    List<Long> findDistinctIdsByStatusAndRoleCodesInOrderByIdAsc(
            @Param("status") AccountStatus status,
            @Param("roleCodes") Collection<RoleCode> roleCodes);

    @Query("SELECT u.id FROM UserAccount u WHERE u.id IN :ids AND u.status = :status")
    List<Long> findIdsByIdInAndStatus(
            @Param("ids") Collection<Long> ids,
            @Param("status") AccountStatus status);

    @Query("""
            SELECT u.person.id AS personId, u.id AS accountId
            FROM UserAccount u
            WHERE u.person.id IN :personIds
              AND u.status = :status
            """)
    List<PersonAccountIdProjection> findPersonAccountIdsByPersonIdInAndStatus(
            @Param("personIds") Collection<Long> personIds,
            @Param("status") AccountStatus status);

    interface PersonAccountIdProjection {
        Long getPersonId();

        Long getAccountId();
    }
}
