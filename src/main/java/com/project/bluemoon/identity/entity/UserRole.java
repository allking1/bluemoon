package com.project.bluemoon.identity.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Objects;

/**
 * Entity liên kết giữa tài khoản và vai trò kèm thông tin người gán và thời điểm gán.
 * Bảng: user_role
 */
@Entity
@Table(name = "user_role")
public class UserRole {

    @EmbeddedId
    private UserRoleId id = new UserRoleId();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("accountId")
    @JoinColumn(name = "account_id", nullable = false)
    private UserAccount account;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("roleId")
    @JoinColumn(name = "role_id", nullable = false)
    private AppRole role;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_by_account_id")
    private UserAccount assignedBy;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    public UserRole() {
    }

    public UserRole(UserAccount account, AppRole role, UserAccount assignedBy, Instant assignedAt) {
        this.account = account;
        this.role = role;
        this.assignedBy = assignedBy;
        this.assignedAt = assignedAt;
        if (account != null && account.getId() != null && role != null && role.getId() != null) {
            this.id = new UserRoleId(account.getId(), role.getId());
        }
    }

    @PrePersist
    protected void onCreate() {
        if (this.assignedAt == null) {
            this.assignedAt = Instant.now();
        }
        if (this.id == null && account != null && role != null) {
            this.id = new UserRoleId(account.getId(), role.getId());
        }
    }

    public UserRoleId getId() {
        return id;
    }

    public void setId(UserRoleId id) {
        this.id = id;
    }

    public UserAccount getAccount() {
        return account;
    }

    public void setAccount(UserAccount account) {
        this.account = account;
        if (account != null && account.getId() != null) {
            if (this.id == null) {
                this.id = new UserRoleId();
            }
            this.id.setAccountId(account.getId());
        }
    }

    public AppRole getRole() {
        return role;
    }

    public void setRole(AppRole role) {
        this.role = role;
        if (role != null && role.getId() != null) {
            if (this.id == null) {
                this.id = new UserRoleId();
            }
            this.id.setRoleId(role.getId());
        }
    }

    public UserAccount getAssignedBy() {
        return assignedBy;
    }

    public void setAssignedBy(UserAccount assignedBy) {
        this.assignedBy = assignedBy;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public void setAssignedAt(Instant assignedAt) {
        this.assignedAt = assignedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        UserRole userRole = (UserRole) o;
        return Objects.equals(id, userRole.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}