package com.project.bluemoon.identity.repository;

import com.project.bluemoon.identity.entity.Person;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PersonRepository extends JpaRepository<Person, Long> {

    Optional<Person> findByIdentityNumber(String identityNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Person p where p.id = :id")
    Optional<Person> findByIdForMembershipUpdate(@Param("id") Long id);

    boolean existsByIdentityNumber(String identityNumber);

    Page<Person> findByFullNameContainingIgnoreCase(String fullName, Pageable pageable);

    Page<Person> findByFullNameContainingIgnoreCaseAndIdentityNumberContaining(
            String fullName, String identityNumber, Pageable pageable);
}
