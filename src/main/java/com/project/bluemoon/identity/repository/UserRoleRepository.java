package com.project.bluemoon.identity.repository;

import com.project.bluemoon.identity.entity.UserRole;
import com.project.bluemoon.identity.entity.UserRoleId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UserRoleRepository extends JpaRepository<UserRole, UserRoleId> {

    List<UserRole> findByAccountId(Long accountId);
}
