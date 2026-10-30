package com.project.bluemoon.identity.dto.response;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;

import java.time.Instant;
import java.util.Set;

public class UserProfileResponse {

    private Long accountId;
    private String username;
    private AccountStatus status;
    private Set<RoleCode> roles;
    private PersonSummaryResponse person;
    private Instant createdAt;

    public UserProfileResponse() {}

    public UserProfileResponse(Long accountId, String username, AccountStatus status,
                               Set<RoleCode> roles, PersonSummaryResponse person, Instant createdAt) {
        this.accountId = accountId;
        this.username = username;
        this.status = status;
        this.roles = roles;
        this.person = person;
        this.createdAt = createdAt;
    }

    public Long getAccountId() {
        return accountId;
    }

    public void setAccountId(Long accountId) {
        this.accountId = accountId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public void setStatus(AccountStatus status) {
        this.status = status;
    }

    public Set<RoleCode> getRoles() {
        return roles;
    }

    public void setRoles(Set<RoleCode> roles) {
        this.roles = roles;
    }

    public PersonSummaryResponse getPerson() {
        return person;
    }

    public void setPerson(PersonSummaryResponse person) {
        this.person = person;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
