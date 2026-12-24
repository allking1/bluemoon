package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.response.UserProfileResponse;
import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.AppRole;
import com.project.bluemoon.identity.entity.AuditLog;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AppRoleRepository;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountAdminServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-19T05:00:00Z");

    @Mock
    private UserAccountRepository accountRepository;

    @Mock
    private AppRoleRepository appRoleRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private AuthService authService;

    @Mock
    private CurrentAccount currentAccount;

    private AccountAdminService accountAdminService;

    @BeforeEach
    void setUp() {
        lenient().when(currentAccount.requireActive("ADMIN")).thenReturn(1L);
        accountAdminService = new AccountAdminService(
                accountRepository,
                appRoleRepository,
                refreshTokenRepository,
                auditLogRepository,
                authService,
                currentAccount,
                new LoginAttemptGuard(Clock.fixed(FIXED_NOW, ZoneOffset.UTC)),
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    @DisplayName("ADMIN gán role cho nhân viên: tăng credentials_version và thu hồi phiên cũ")
    void testAssignRole_Success() {
        UserAccount target = new UserAccount("staff1", "pass", AccountStatus.ACTIVE);
        target.setId(10L);
        target.setCredentialsVersion(1L);

        UserAccount admin = new UserAccount("admin", "pass", AccountStatus.ACTIVE);
        admin.setId(1L);

        AppRole managerRole = new AppRole(RoleCode.MANAGER, "Ban quản lý");

        when(accountRepository.findWithRolesById(10L)).thenReturn(Optional.of(target));
        when(accountRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(appRoleRepository.findByRoleCode(RoleCode.MANAGER)).thenReturn(Optional.of(managerRole));
        when(accountRepository.save(any(UserAccount.class))).thenReturn(target);

        accountAdminService.assignRole(10L, RoleCode.MANAGER);

        assertTrue(target.hasRole(RoleCode.MANAGER));
        assertEquals(2L, target.getCredentialsVersion());
        verify(currentAccount).requireActive("ADMIN");
        verify(refreshTokenRepository).revokeAllByAccountId(10L, "ROLE_ASSIGNED", FIXED_NOW);
        verify(auditLogRepository).save(any());
    }

    @Test
    @DisplayName("Chặn ADMIN tự gán role hoặc tự sửa quyền của chính mình")
    void testAssignRole_SelfModificationBlocked() {
        assertThrows(BusinessException.class, () ->
                accountAdminService.assignRole(1L, RoleCode.MANAGER));
    }

    @Test
    @DisplayName("Chặn gán vai trò cho tài khoản chưa ở trạng thái ACTIVE (PENDING_VERIFICATION)")
    void testAssignRole_TargetAccountNotActive_ThrowsConflictException() {
        UserAccount pendingTarget = new UserAccount("pending_staff", "pass", AccountStatus.PENDING_VERIFICATION);
        pendingTarget.setId(15L);

        when(accountRepository.findWithRolesById(15L)).thenReturn(Optional.of(pendingTarget));

        ConflictException ex = assertThrows(ConflictException.class, () ->
                accountAdminService.assignRole(15L, RoleCode.MANAGER));
        assertEquals("ACCOUNT_NOT_ACTIVE", ex.getCode());
        verify(accountRepository, never()).save(any());
    }

    @Test
    @DisplayName("Vô hiệu hóa tài khoản: đặt DISABLED, tăng credentials_version, thu hồi token và cắt gọn audit reason <= 255")
    void testDisableAccount_SuccessAndTruncatesLongAuditReason() {
        UserAccount target = new UserAccount("user2", "pass", AccountStatus.ACTIVE);
        target.setId(20L);
        target.setCredentialsVersion(0L);

        UserAccount admin = new UserAccount("admin", "pass", AccountStatus.ACTIVE);
        admin.setId(1L);

        when(accountRepository.findByIdWithLock(20L)).thenReturn(Optional.of(target));
        when(accountRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(accountRepository.save(any(UserAccount.class))).thenReturn(target);

        String veryLongReason = "A".repeat(300);
        accountAdminService.disableAccount(20L, veryLongReason);

        assertEquals(AccountStatus.DISABLED, target.getStatus());
        assertEquals(1L, target.getCredentialsVersion());
        verify(refreshTokenRepository).revokeAllByAccountId(20L, "ACCOUNT_DISABLED", FIXED_NOW);

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(auditCaptor.capture());
        assertTrue(auditCaptor.getValue().getReason().length() <= 255);
    }

    @Test
    @DisplayName("Liệt kê tài khoản trả về PageResponse giữ đúng thứ tự ID và lọc theo tham số")
    void testListAccounts_Success() {
        UserAccount acc1 = new UserAccount("alpha", "pass", AccountStatus.ACTIVE);
        acc1.setId(2L);
        UserAccount acc2 = new UserAccount("beta", "pass", AccountStatus.PENDING_VERIFICATION);
        acc2.setId(5L);

        PageRequest pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "id"));
        when(accountRepository.searchIds("%al%", AccountStatus.ACTIVE, RoleCode.USER, pageable))
                .thenReturn(new PageImpl<>(List.of(2L, 5L), pageable, 2));
        when(accountRepository.findAllWithRolesByIdIn(List.of(2L, 5L)))
                .thenReturn(List.of(acc2, acc1));

        UserProfileResponse p1 = new UserProfileResponse(2L, "alpha", AccountStatus.ACTIVE, Set.of(RoleCode.USER), null, FIXED_NOW);
        UserProfileResponse p2 = new UserProfileResponse(5L, "beta", AccountStatus.PENDING_VERIFICATION, Set.of(), null, FIXED_NOW);
        when(authService.mapToProfile(acc1)).thenReturn(p1);
        when(authService.mapToProfile(acc2)).thenReturn(p2);

        PageResponse<UserProfileResponse> result = accountAdminService.listAccounts(" al ", AccountStatus.ACTIVE, RoleCode.USER, 0, 20);

        assertEquals(2, result.items().size());
        assertEquals(2L, result.items().get(0).getAccountId());
        assertEquals(5L, result.items().get(1).getAccountId());
        assertEquals(0, result.page());
        assertEquals(20, result.size());
        assertEquals(2L, result.totalElements());
    }

    @Test
    @DisplayName("Xem chi tiết tài khoản không tồn tại ném ResourceNotFoundException")
    void testGetAccount_NotFound() {
        when(accountRepository.findWithRolesById(999L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> accountAdminService.getAccount(999L));
    }

    @Test
    @DisplayName("Liệt kê tài khoản với page/size không hợp lệ ném BusinessException INVALID_PAGE")
    void testListAccounts_InvalidPage() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> accountAdminService.listAccounts(null, null, null, -1, 20));
        assertEquals("INVALID_PAGE", ex.getCode());
    }
}
