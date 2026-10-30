package com.project.bluemoon.identity.dto.response;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;

import java.util.Set;

public class AuthUserResponse {

    private String username;
    private AccountStatus status;
    private Set<RoleCode> roles;
    private AuthPersonResponse person;

    public AuthUserResponse() {}

    public AuthUserResponse(String username, AccountStatus status, Set<RoleCode> roles, AuthPersonResponse person) {
        this.username = username;
        this.status = status;
        this.roles = roles;
        this.person = person;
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

    public AuthPersonResponse getPerson() {
        return person;
    }

    public void setPerson(AuthPersonResponse person) {
        this.person = person;
    }
}
