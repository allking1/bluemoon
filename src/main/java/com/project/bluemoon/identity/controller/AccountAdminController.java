package com.project.bluemoon.identity.controller;

import com.project.bluemoon.identity.dto.request.AssignRoleRequest;
import com.project.bluemoon.identity.dto.request.DisableAccountRequest;
import com.project.bluemoon.identity.dto.response.UserProfileResponse;
import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.service.AccountAdminService;
import com.project.bluemoon.shared.api.PageResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/accounts")
public class AccountAdminController {

    private final AccountAdminService accountAdminService;

    public AccountAdminController(AccountAdminService accountAdminService) {
        this.accountAdminService = accountAdminService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<UserProfileResponse>> listAccounts(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(required = false) RoleCode role,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(accountAdminService.listAccounts(username, status, role, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserProfileResponse> getAccount(@PathVariable Long id) {
        return ResponseEntity.ok(accountAdminService.getAccount(id));
    }

    @PostMapping("/{id}/roles")
    public ResponseEntity<UserProfileResponse> assignRole(
            @PathVariable Long id,
            @Valid @RequestBody AssignRoleRequest request) {
        UserProfileResponse response = accountAdminService.assignRole(id, request.getRoleCode());
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}/roles/{roleCode}")
    public ResponseEntity<UserProfileResponse> removeRole(
            @PathVariable Long id,
            @PathVariable RoleCode roleCode) {
        UserProfileResponse response = accountAdminService.removeRole(id, roleCode);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/disable")
    public ResponseEntity<UserProfileResponse> disableAccount(
            @PathVariable Long id,
            @RequestParam(required = false) String reason,
            @Valid @RequestBody(required = false) DisableAccountRequest body) {
        String effectiveReason = (body != null && StringUtils.hasText(body.reason()))
                ? body.reason()
                : reason;
        UserProfileResponse response = accountAdminService.disableAccount(id, effectiveReason);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/enable")
    public ResponseEntity<UserProfileResponse> enableAccount(@PathVariable Long id) {
        UserProfileResponse response = accountAdminService.enableAccount(id);
        return ResponseEntity.ok(response);
    }
}
