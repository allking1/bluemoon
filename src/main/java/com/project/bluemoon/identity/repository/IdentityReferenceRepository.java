package com.project.bluemoon.identity.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class IdentityReferenceRepository {

    private final JdbcTemplate jdbcTemplate;

    public IdentityReferenceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean personExists(Long personId) {
        return exists("SELECT EXISTS(SELECT 1 FROM person WHERE person_id = ?)", personId);
    }

    public boolean accountExists(Long accountId) {
        return exists("SELECT EXISTS(SELECT 1 FROM user_account WHERE account_id = ?)", accountId);
    }

    private boolean exists(String sql, Long id) {
        Boolean result = jdbcTemplate.queryForObject(sql, Boolean.class, id);
        return Boolean.TRUE.equals(result);
    }
}
