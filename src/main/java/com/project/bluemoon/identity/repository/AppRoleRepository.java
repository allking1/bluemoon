package com.project.bluemoon.identity.repository;

import com.project.bluemoon.identity.entity.AppRole;
import com.project.bluemoon.identity.entity.RoleCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AppRoleRepository extends JpaRepository<AppRole, Long> {

    Optional<AppRole> findByRoleCode(RoleCode roleCode);
}
