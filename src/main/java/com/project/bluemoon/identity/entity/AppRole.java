package com.project.bluemoon.identity.entity;

import jakarta.persistence.*;

/**
 * Danh mục nhóm quyền trong hệ thống.
 * Bảng: app_role
 */
@Entity
@Table(
    name = "app_role",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_role_code", columnNames = {"role_code"})
    }
)
public class AppRole {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "role_id", nullable = false, updatable = false)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "role_code", nullable = false, length = 24)
    private RoleCode roleCode;

    @Column(name = "role_name", nullable = false, length = 100)
    private String roleName;

    public AppRole() {
}

    public AppRole(RoleCode roleCode, String roleName) {
        this.roleCode = roleCode;
        this.roleName = roleName;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public RoleCode getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(RoleCode roleCode) {
        this.roleCode = roleCode;
    }

    public String getRoleName() {
        return roleName;
    }

    public void setRoleName(String roleName) {
        this.roleName = roleName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AppRole appRole = (AppRole) o;
        return roleCode != null && roleCode == appRole.roleCode;
    }

    @Override
    public int hashCode() {
        return roleCode != null ? roleCode.hashCode() : getClass().hashCode();
    }
}