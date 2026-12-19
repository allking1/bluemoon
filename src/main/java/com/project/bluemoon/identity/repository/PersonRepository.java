package com.project.bluemoon.identity.repository;

import com.project.bluemoon.identity.entity.Person;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PersonRepository extends JpaRepository<Person, Long> {

    Optional<Person> findByIdentityNumber(String identityNumber);

    Page<Person> findByIdentityNumber(String identityNumber, Pageable pageable);

    Page<Person> findByIdentityNumberContaining(String identityNumber, Pageable pageable);

    boolean existsByIdentityNumber(String identityNumber);

    Page<Person> findByFullNameContainingIgnoreCase(String fullName, Pageable pageable);

    Page<Person> findByFullNameContainingIgnoreCaseAndIdentityNumberContaining(
            String fullName, String identityNumber, Pageable pageable);
}
