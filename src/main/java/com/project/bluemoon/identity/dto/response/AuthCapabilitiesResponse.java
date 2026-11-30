package com.project.bluemoon.identity.dto.response;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;

import java.util.List;
import java.util.Set;

/**
 * Danh sách view và quyền truy cập giao diện tương ứng với tài khoản của JWT hiện tại.
 */
public class AuthCapabilitiesResponse {

    private Long accountId;
    private String username;
    private AccountStatus status;
    private Set<RoleCode> roles;
    private String defaultView;
    private List<String> views;
    private List<ViewCapability> viewCapabilities;

    public AuthCapabilitiesResponse() {}

    public AuthCapabilitiesResponse(Long accountId, String username, AccountStatus status,
                                    Set<RoleCode> roles, String defaultView,
                                    List<String> views, List<ViewCapability> viewCapabilities) {
        this.accountId = accountId;
        this.username = username;
        this.status = status;
        this.roles = roles;
        this.defaultView = defaultView;
        this.views = views;
        this.viewCapabilities = viewCapabilities;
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

    public String getDefaultView() {
        return defaultView;
    }

    public void setDefaultView(String defaultView) {
        this.defaultView = defaultView;
    }

    public List<String> getViews() {
        return views;
    }

    public void setViews(List<String> views) {
        this.views = views;
    }

    public List<ViewCapability> getViewCapabilities() {
        return viewCapabilities;
    }

    public void setViewCapabilities(List<ViewCapability> viewCapabilities) {
        this.viewCapabilities = viewCapabilities;
    }
}
