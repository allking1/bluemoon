package com.project.bluemoon.identity.repository;

import com.project.bluemoon.identity.entity.UserAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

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
    @Query("SELECT u FROM UserAccount u WHERE u.username = :username")
    Optional<UserAccount> findByUsernameWithLock(@Param("username") String username);

    boolean existsByUsername(String username);

    boolean existsByPersonId(Long personId);

    Optional<UserAccount> findByPersonId(Long personId);
}
