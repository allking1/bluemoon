package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.response.UserProfileResponse;
import com.project.bluemoon.identity.entity.*;
import com.project.bluemoon.identity.repository.AppRoleRepository;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AccountAdminService {

    private final UserAccountRepository accountRepository;
    private final AppRoleRepository appRoleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditLogRepository auditLogRepository;
    private final AuthService authService;
    private final CurrentAccount currentAccount;
    private final LoginAttemptGuard attemptGuard;
    private final Clock clock;

    @Autowired
    public AccountAdminService(UserAccountRepository accountRepository,
                               AppRoleRepository appRoleRepository,
                               RefreshTokenRepository refreshTokenRepository,
                               AuditLogRepository auditLogRepository,
                               AuthService authService,
                               CurrentAccount currentAccount,
                               LoginAttemptGuard attemptGuard,
                               Clock clock) {
        this.accountRepository = accountRepository;
        this.appRoleRepository = appRoleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditLogRepository = auditLogRepository;
        this.authService = authService;
        this.currentAccount = currentAccount;
        this.attemptGuard = attemptGuard;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Liệt kê và lọc danh sách tài khoản theo phân trang.
     * Tách 2 bước truy vấn ID rồi fetch EntityGraph theo batch để tránh HHH90003004 và N+1 khi join roles.
     */
    @Transactional(readOnly = true)
    public PageResponse<UserProfileResponse> listAccounts(
            String username, AccountStatus status, RoleCode role, int page, int size) {
        currentAccount.requireActive("ADMIN");
        Pageable pageable = IdentityPageRequests.of(page, size, Sort.by(Sort.Direction.ASC, "id"));
        String usernamePattern = toContainsLikePattern(username);
        Page<Long> idPage = accountRepository.searchIds(usernamePattern, status, role, pageable);
        if (idPage.isEmpty()) {
            return new PageResponse<>(
                    List.of(),
                    idPage.getNumber(),
                    idPage.getSize(),
                    idPage.getTotalElements(),
                    idPage.getTotalPages());
        }
        Map<Long, UserAccount> accountsById = accountRepository.findAllWithRolesByIdIn(idPage.getContent()).stream()
                .collect(Collectors.toMap(UserAccount::getId, Function.identity()));
        List<UserProfileResponse> items = idPage.getContent().stream()
                .map(accountsById::get)
                .map(authService::mapToProfile)
                .toList();
        return new PageResponse<>(
                items,
                idPage.getNumber(),
                idPage.getSize(),
                idPage.getTotalElements(),
                idPage.getTotalPages());
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getAccount(Long targetAccountId) {
        currentAccount.requireActive("ADMIN");
        UserAccount account = accountRepository.findWithRolesById(targetAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", targetAccountId));
        return authService.mapToProfile(account);
    }

    private static String toContainsLikePattern(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String escaped = raw.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    @Transactional
    public UserProfileResponse assignRole(Long targetAccountId, RoleCode roleCode) {
        long adminAccountId = currentAccount.requireActive("ADMIN");
        if (targetAccountId.equals(adminAccountId)) {
            throw new BusinessException("SELF_MODIFICATION_BLOCKED", "Không được phép tự gán/sửa vai trò cho chính mình");
        }

        UserAccount targetAccount = accountRepository.findWithRolesById(targetAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", targetAccountId));

        if (targetAccount.getStatus() != AccountStatus.ACTIVE) {
            throw new ConflictException("ACCOUNT_NOT_ACTIVE",
                    "Chỉ có thể gán vai trò cho tài khoản đang ở trạng thái ACTIVE");
        }

        UserAccount adminAccount = accountRepository.findById(adminAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản quản trị", "id", adminAccountId));

        if (targetAccount.hasRole(roleCode)) {
            throw new ConflictException("ROLE_ALREADY_ASSIGNED", "Tài khoản đã có vai trò " + roleCode);
        }

        AppRole role = appRoleRepository.findByRoleCode(roleCode)
                .orElseGet(() -> appRoleRepository.save(new AppRole(roleCode, roleCode.name())));

        Instant now = Instant.now(clock);
        targetAccount.addRole(role, adminAccount, now);
        targetAccount.setCredentialsVersion(targetAccount.getCredentialsVersion() + 1);
        UserAccount saved = accountRepository.save(targetAccount);

        refreshTokenRepository.revokeAllByAccountId(targetAccountId, "ROLE_ASSIGNED", now);

        AuditLog audit = new AuditLog(adminAccount, "ASSIGN_ROLE", "USER_ACCOUNT", targetAccountId,
                "Gán vai trò " + roleCode.name() + " cho tài khoản " + targetAccount.getUsername(), now);
        auditLogRepository.save(audit);

        return authService.mapToProfile(saved);
    }

    @Transactional
    public UserProfileResponse removeRole(Long targetAccountId, RoleCode roleCode) {
        long adminAccountId = currentAccount.requireActive("ADMIN");
        if (targetAccountId.equals(adminAccountId)) {
            throw new BusinessException("SELF_MODIFICATION_BLOCKED", "Không được phép tự thu hồi vai trò của chính mình");
        }

        // Khóa trước danh sách ADMIN ACTIVE theo thứ tự ID tăng dần để chống race mất ADMIN cuối cùng và deadlock.
        List<UserAccount> activeAdmins = roleCode == RoleCode.ADMIN
                ? accountRepository.findActiveByRoleCodeWithLock(AccountStatus.ACTIVE, RoleCode.ADMIN)
                : List.of();

        UserAccount targetAccount = accountRepository.findWithRolesById(targetAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", targetAccountId));

        UserAccount adminAccount = accountRepository.findById(adminAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản quản trị", "id", adminAccountId));

        if (!targetAccount.hasRole(roleCode)) {
            throw new BusinessException("ROLE_NOT_FOUND", "Tài khoản không có vai trò " + roleCode);
        }

        if (roleCode == RoleCode.ADMIN
                && targetAccount.getStatus() == AccountStatus.ACTIVE
                && activeAdmins.size() <= 1) {
            throw new BusinessException("LAST_ADMIN_BLOCKED", "Không thể thu hồi vai trò của quản trị viên hoạt động cuối cùng");
        }

        AppRole role = appRoleRepository.findByRoleCode(roleCode)
                .orElseThrow(() -> new ResourceNotFoundException("Vai trò", "code", roleCode));

        Instant now = Instant.now(clock);
        targetAccount.removeRole(role);
        targetAccount.setCredentialsVersion(targetAccount.getCredentialsVersion() + 1);
        UserAccount saved = accountRepository.save(targetAccount);

        refreshTokenRepository.revokeAllByAccountId(targetAccountId, "ROLE_REMOVED", now);

        AuditLog audit = new AuditLog(adminAccount, "REMOVE_ROLE", "USER_ACCOUNT", targetAccountId,
                "Thu hồi vai trò " + roleCode.name() + " của tài khoản " + targetAccount.getUsername(), now);
        auditLogRepository.save(audit);

        return authService.mapToProfile(saved);
    }

    @Transactional
    public UserProfileResponse disableAccount(Long targetAccountId, String reason) {
        long adminAccountId = currentAccount.requireActive("ADMIN");
        if (targetAccountId.equals(adminAccountId)) {
            throw new BusinessException("SELF_MODIFICATION_BLOCKED", "Không thể tự vô hiệu hóa tài khoản của chính mình");
        }

        // Khóa danh sách ADMIN ACTIVE theo thứ tự ID tăng dần trước khi khóa target để tránh mất ADMIN cuối cùng.
        List<UserAccount> activeAdmins = accountRepository.findActiveByRoleCodeWithLock(
                AccountStatus.ACTIVE, RoleCode.ADMIN);

        UserAccount targetAccount = accountRepository.findByIdWithLock(targetAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", targetAccountId));

        if (targetAccount.getStatus() == AccountStatus.ACTIVE
                && targetAccount.hasRole(RoleCode.ADMIN)
                && activeAdmins.size() <= 1) {
            throw new BusinessException("LAST_ADMIN_BLOCKED", "Không thể vô hiệu hóa quản trị viên hoạt động cuối cùng");
        }

        UserAccount adminAccount = accountRepository.findById(adminAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản quản trị", "id", adminAccountId));

        Instant now = Instant.now(clock);
        targetAccount.setStatus(AccountStatus.DISABLED);
        targetAccount.setCredentialsVersion(targetAccount.getCredentialsVersion() + 1);
        UserAccount saved = accountRepository.save(targetAccount);

        refreshTokenRepository.revokeAllByAccountId(targetAccountId, "ACCOUNT_DISABLED", now);

        String normalizedReason = StringUtils.hasText(reason) ? reason.trim() : "Không nêu lý do";
        AuditLog audit = new AuditLog(adminAccount, "DISABLE_ACCOUNT", "USER_ACCOUNT", targetAccountId,
                "Vô hiệu hóa tài khoản: " + normalizedReason, now);
        auditLogRepository.save(audit);

        return authService.mapToProfile(saved);
    }

    @Transactional
    public UserProfileResponse enableAccount(Long targetAccountId) {
        long adminAccountId = currentAccount.requireActive("ADMIN");
        // Khóa danh sách ADMIN ACTIVE theo thứ tự ID tăng dần trước khi khóa target để tránh mất ADMIN cuối cùng.
        List<UserAccount> activeAdmins = accountRepository.findActiveByRoleCodeWithLock(
                AccountStatus.ACTIVE, RoleCode.ADMIN);

        UserAccount targetAccount = accountRepository.findByIdWithLock(targetAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", targetAccountId));

        if (targetAccount.getStatus() == AccountStatus.ACTIVE
                && targetAccount.hasRole(RoleCode.ADMIN)
                && activeAdmins.size() <= 1) {
            throw new BusinessException("LAST_ADMIN_BLOCKED", "Không thể vô hiệu hóa quản trị viên hoạt động cuối cùng");
        }

        UserAccount adminAccount = accountRepository.findById(adminAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản quản trị", "id", adminAccountId));

        Instant now = Instant.now(clock);
        if (targetAccount.getPerson() != null) {
            targetAccount.setStatus(AccountStatus.ACTIVE);
        } else {
            targetAccount.setStatus(AccountStatus.PENDING_VERIFICATION);
        }
        targetAccount.setCredentialsVersion(targetAccount.getCredentialsVersion() + 1);
        targetAccount.setFailedLoginCount(0);
        targetAccount.setLockedUntil(null);
        attemptGuard.clearByPrefix(AuthService.loginAttemptPrefix(targetAccountId));
        UserAccount saved = accountRepository.save(targetAccount);

        AuditLog audit = new AuditLog(adminAccount, "ENABLE_ACCOUNT", "USER_ACCOUNT", targetAccountId,
                "Kích hoạt lại tài khoản " + targetAccount.getUsername(), now);
        auditLogRepository.save(audit);

        return authService.mapToProfile(saved);
    }
}
