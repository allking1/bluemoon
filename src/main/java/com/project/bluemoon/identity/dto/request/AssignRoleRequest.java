package com.project.bluemoon.identity.dto.request;

import com.project.bluemoon.identity.entity.RoleCode;
import jakarta.validation.constraints.NotNull;

public class AssignRoleRequest {

    @NotNull(message = "Mã vai trò không được để trống")
    private RoleCode roleCode;

    public AssignRoleRequest() {}

    public AssignRoleRequest(RoleCode roleCode) {
        this.roleCode = roleCode;
    }

    public RoleCode getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(RoleCode roleCode) {
        this.roleCode = roleCode;
    }
}
