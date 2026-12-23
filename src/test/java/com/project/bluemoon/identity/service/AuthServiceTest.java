package com.project.bluemoon.identity.service;

import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.identity.dto.request.ChangePasswordRequest;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.dto.response.AuthCapabilitiesResponse;
import com.project.bluemoon.identity.dto.response.MessageResponse;
import com.project.bluemoon.identity.dto.response.ViewCapability;
import com.project.bluemoon.identity.entity.*;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-19T05:00:00Z");

    @Mock
    private UserAccountRepository accountRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider tokenProvider;

    @Mock
    private CurrentAccount currentAccount;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                accountRepository,
                refreshTokenRepository,
                auditLogRepository,
                passwordEncoder,
                tokenProvider,
                currentAccount,
                new LoginAttemptGuard(Clock.fixed(FIXED_NOW, ZoneOffset.UTC)),
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    @DisplayName("Đăng nhập thành công dùng khóa bi quan findByUsernameWithLock và trả AuthSessionResult")
    void testLogin_Success() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setCredentialsVersion(0L);
        Person person = new Person("Admin Name");
        person.setId(99L);
        person.setEmail("admin@bluemoon.vn");
        account.setPerson(person);

        when(accountRepository.findByUsernameWithLock("admin")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("secret", "encoded-pass")).thenReturn(true);
        when(tokenProvider.generateAccessToken(eq(account), anyString())).thenReturn("mock-access-token");
        when(tokenProvider.getExpirationSeconds()).thenReturn(900L);

        AuthSessionResult result = authService.login(new LoginRequest("admin", "secret"));

        assertNotNull(result);
        assertEquals("mock-access-token", result.response().getAccessToken());
        assertNotNull(result.refreshToken());
        assertEquals(7L * 24 * 3600, result.refreshCookieMaxAgeSeconds());
        assertEquals("admin", result.response().getUser().getUsername());
        assertNotNull(result.response().getUser().getPerson());
        assertEquals("Admin Name", result.response().getUser().getPerson().getFullName());
        assertEquals("admin@bluemoon.vn", result.response().getUser().getPerson().getEmail());

        verify(accountRepository).findByUsernameWithLock("admin");
        verify(refreshTokenRepository).save(any(RefreshToken.class));
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("Đăng nhập thất bại do sai mật khẩu - tăng bộ đếm sai")
    void testLogin_BadCredentials() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setFailedLoginCount(0);

        when(accountRepository.findByUsernameWithLock("admin")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong", "encoded-pass")).thenReturn(false);

        assertThrows(BadCredentialsException.class, () ->
                authService.login(new LoginRequest("admin", "wrong")));

        assertEquals(1, account.getFailedLoginCount());
        verify(accountRepository).save(account);
    }

    @Test
    @DisplayName("Đăng nhập sai 50 lần từ nhiều nơi - khóa tạm toàn tài khoản 15 phút")
    void testLogin_LockoutAfterMaxFailures() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setFailedLoginCount(49);

        when(accountRepository.findByUsernameWithLock("admin")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong", "encoded-pass")).thenReturn(false);

        assertThrows(BadCredentialsException.class, () ->
                authService.login(new LoginRequest("admin", "wrong")));

        assertEquals(50, account.getFailedLoginCount());
        assertEquals(FIXED_NOW.plus(15, ChronoUnit.MINUTES), account.getLockedUntil());
        verify(accountRepository).save(account);
    }

    @Test
    @DisplayName("Sau khi hết thời gian khóa tạm, nhập sai lần đầu reset bộ đếm về 1 và không khóa ngay lập tức")
    void testLogin_ExpiredLockoutResetsFailedCount() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setFailedLoginCount(5);
        account.setLockedUntil(FIXED_NOW.minus(1, ChronoUnit.MINUTES));

        when(accountRepository.findByUsernameWithLock("admin")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong", "encoded-pass")).thenReturn(false);

        assertThrows(BadCredentialsException.class, () ->
                authService.login(new LoginRequest("admin", "wrong")));

        assertEquals(1, account.getFailedLoginCount());
        assertNull(account.getLockedUntil());
        verify(accountRepository).save(account);
    }

    @Test
    @DisplayName("Tài khoản đang trong thời gian khóa bị từ chối")
    void testLogin_LockedAccount() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setLockedUntil(FIXED_NOW.plus(10, ChronoUnit.MINUTES));

        when(accountRepository.findByUsernameWithLock("admin")).thenReturn(Optional.of(account));

        assertThrows(LockedException.class, () ->
                authService.login(new LoginRequest("admin", "secret")));
    }

    @Test
    @DisplayName("Tài khoản DISABLED bị từ chối")
    void testLogin_DisabledAccount() {
        UserAccount account = new UserAccount("disabled_user", "encoded-pass", AccountStatus.DISABLED);
        account.setId(1L);

        when(accountRepository.findByUsernameWithLock("disabled_user")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("secret", "encoded-pass")).thenReturn(true);

        assertThrows(DisabledException.class, () ->
                authService.login(new LoginRequest("disabled_user", "secret")));
        // Sai mật khẩu thì không được biết tài khoản đang bị vô hiệu hóa.
        assertThrows(BadCredentialsException.class, () ->
                authService.login(new LoginRequest("disabled_user", "wrong")));
    }

    @Test
    @DisplayName("Sai 5 lần từ một IP chỉ khóa IP đó, chủ tài khoản ở IP khác vẫn đăng nhập được")
    void testLogin_LockoutIsScopedToClientIp() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setCredentialsVersion(0L);
        when(accountRepository.findByUsernameWithLock("admin")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong", "encoded-pass")).thenReturn(false);
        when(passwordEncoder.matches("secret", "encoded-pass")).thenReturn(true);

        for (int i = 0; i < 5; i++) {
            assertThrows(BadCredentialsException.class, () ->
                    authService.login(new LoginRequest("admin", "wrong"), "10.0.0.1"));
        }

        assertThrows(LockedException.class, () ->
                authService.login(new LoginRequest("admin", "secret"), "10.0.0.1"));
        assertNotNull(authService.login(new LoginRequest("admin", "secret"), "10.0.0.2"));
    }

    @Test
    @DisplayName("Username không tồn tại cũng bị khóa sau 5 lần sai để không lộ tài khoản nào có thật")
    void testLogin_UnknownUsernameLocksLikeARealOne() {
        when(accountRepository.findByUsernameWithLock("ghost")).thenReturn(Optional.empty());

        for (int i = 0; i < 5; i++) {
            assertThrows(BadCredentialsException.class, () ->
                    authService.login(new LoginRequest("ghost", "wrong"), "10.0.0.1"));
        }

        assertThrows(LockedException.class, () ->
                authService.login(new LoginRequest("ghost", "wrong"), "10.0.0.1"));
    }

    @Test
    @DisplayName("Đổi mật khẩu: sai mật khẩu hiện tại 10 lần thì tạm chặn")
    void testChangePassword_BlocksAfterTooManyWrongCurrentPasswords() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        when(currentAccount.requireAuthenticatedAccountId()).thenReturn(1L);
        when(accountRepository.findByIdWithLock(1L)).thenReturn(Optional.of(account));

        for (int i = 0; i < 10; i++) {
            assertThrows(BadCredentialsException.class, () ->
                    authService.changePassword(new ChangePasswordRequest("wrong", "NewPass123")));
        }

        ConflictException blocked = assertThrows(ConflictException.class, () ->
                authService.changePassword(new ChangePasswordRequest("wrong", "NewPass123")));
        assertEquals("AUTH_RATE_LIMIT_EXCEEDED", blocked.getCode());
    }

    @Test
    @DisplayName("Refresh rotation thành công: token cũ đánh dấu used, token mới cùng family")
    void testRefresh_Success() {
        UserAccount account = new UserAccount("user", "pass", AccountStatus.ACTIVE);
        account.setId(2L);
        account.setCredentialsVersion(1L);

        String familyId = UUID.randomUUID().toString();
        Instant expiresAt = FIXED_NOW.plus(7, ChronoUnit.DAYS);

        RefreshToken oldToken = new RefreshToken(
                account,
                familyId,
                new byte[32],
                1L,
                FIXED_NOW.minus(1, ChronoUnit.HOURS),
                expiresAt
        );

        when(refreshTokenRepository.findByTokenHashWithLock(any(byte[].class)))
                .thenReturn(Optional.of(oldToken));
        when(tokenProvider.generateAccessToken(eq(account), eq(familyId))).thenReturn("new-access-token");
        when(tokenProvider.getExpirationSeconds()).thenReturn(900L);

        AuthSessionResult result = authService.refresh("valid-refresh-token");

        assertNotNull(result);
        assertEquals("new-access-token", result.response().getAccessToken());
        assertNotNull(result.refreshToken());
        assertEquals(FIXED_NOW, oldToken.getUsedAt());

        verify(refreshTokenRepository).saveAndFlush(oldToken);
        ArgumentCaptor<RefreshToken> tokenCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(tokenCaptor.capture());

        RefreshToken newToken = tokenCaptor.getValue();
        assertEquals(familyId, newToken.getFamilyId());
        assertEquals(expiresAt, newToken.getExpiresAt());
    }

    @Test
    @DisplayName("Phát hiện reuse refresh token cũ: thu hồi toàn bộ family và ném RefreshTokenReuseException")
    void testRefresh_ReuseDetected() {
        UserAccount account = new UserAccount("user", "pass", AccountStatus.ACTIVE);
        account.setId(2L);
        String familyId = UUID.randomUUID().toString();

        RefreshToken usedToken = new RefreshToken(
                account,
                familyId,
                new byte[32],
                1L,
                FIXED_NOW.minus(2, ChronoUnit.HOURS),
                FIXED_NOW.plus(7, ChronoUnit.DAYS)
        );
        usedToken.setUsedAt(FIXED_NOW.minus(1, ChronoUnit.HOURS));

        when(refreshTokenRepository.findByTokenHashWithLock(any(byte[].class)))
                .thenReturn(Optional.of(usedToken));

        assertThrows(RefreshTokenReuseException.class, () ->
                authService.refresh("reused-token"));

        verify(refreshTokenRepository).revokeFamily(eq(familyId), eq("REUSE_DETECTED"), eq(FIXED_NOW));
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("Đổi mật khẩu: kiểm tra mật khẩu cũ, tăng credentials_version, thu hồi toàn bộ token")
    void testChangePassword_Success() {
        UserAccount account = new UserAccount("user", "old-encoded-pass", AccountStatus.ACTIVE);
        account.setId(3L);
        account.setCredentialsVersion(0L);

        when(currentAccount.requireAuthenticatedAccountId()).thenReturn(3L);
        when(accountRepository.findByIdWithLock(3L)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("oldPass", "old-encoded-pass")).thenReturn(true);
        when(passwordEncoder.encode("newPass")).thenReturn("new-encoded-pass");

        MessageResponse result = authService.changePassword(new ChangePasswordRequest("oldPass", "newPass"));

        assertNotNull(result);
        assertEquals("new-encoded-pass", account.getPassword());
        assertEquals(1L, account.getCredentialsVersion());
        verify(refreshTokenRepository).revokeAllByAccountId(3L, "PASSWORD_CHANGED", FIXED_NOW);
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("Đăng xuất tất cả thiết bị: tăng credentials_version và thu hồi toàn bộ token")
    void testLogoutAll_Success() {
        UserAccount account = new UserAccount("user", "pass", AccountStatus.ACTIVE);
        account.setId(4L);
        account.setCredentialsVersion(1L);

        when(currentAccount.requireAuthenticatedAccountId()).thenReturn(4L);
        when(accountRepository.findByIdWithLock(4L)).thenReturn(Optional.of(account));

        MessageResponse result = authService.logoutAll();

        assertNotNull(result);
        assertEquals(2L, account.getCredentialsVersion());
        verify(refreshTokenRepository).revokeAllByAccountId(4L, "LOGOUT_ALL", FIXED_NOW);
    }

    @Test
    @DisplayName("getCurrentUserCapabilities: PENDING_VERIFICATION chỉ vào được view PENDING_VERIFICATION")
    void testGetCurrentUserCapabilities_PendingVerification() {
        UserAccount pending = new UserAccount("pending_u", "pass", AccountStatus.PENDING_VERIFICATION);
        pending.setId(10L);

        when(currentAccount.requireAuthenticatedAccountId()).thenReturn(10L);
        when(accountRepository.findWithRolesById(10L)).thenReturn(Optional.of(pending));

        AuthCapabilitiesResponse caps = authService.getCurrentUserCapabilities();

        assertEquals(AccountStatus.PENDING_VERIFICATION, caps.getStatus());
        assertEquals("PENDING_VERIFICATION", caps.getDefaultView());
        assertEquals(List.of("PENDING_VERIFICATION"), caps.getViews());
        assertEquals(1, caps.getViewCapabilities().size());
        assertEquals("/pending", caps.getViewCapabilities().get(0).path());
    }

    @Test
    @DisplayName("getCurrentUserCapabilities: ACCOUNTANT xem được UNITS, HOUSEHOLDS, PERSONS ở chế độ read-only")
    void testGetCurrentUserCapabilities_AccountantReadOnly() {
        UserAccount accountant = new UserAccount("acc", "pass", AccountStatus.ACTIVE);
        accountant.setId(11L);
        accountant.addRole(new AppRole(RoleCode.ACCOUNTANT, "Kế toán"), null);

        when(currentAccount.requireAuthenticatedAccountId()).thenReturn(11L);
        when(accountRepository.findWithRolesById(11L)).thenReturn(Optional.of(accountant));

        AuthCapabilitiesResponse caps = authService.getCurrentUserCapabilities();

        assertEquals("HOME", caps.getDefaultView());
        assertEquals(List.of("HOME", "PROFILE", "UNITS", "HOUSEHOLDS", "PERSONS"), caps.getViews());
        ViewCapability units = caps.getViewCapabilities().stream()
                .filter(v -> "UNITS".equals(v.view())).findFirst().orElseThrow();
        assertTrue(units.read());
        assertFalse(units.write());
        ViewCapability persons = caps.getViewCapabilities().stream()
                .filter(v -> "PERSONS".equals(v.view())).findFirst().orElseThrow();
        assertTrue(persons.read());
        assertFalse(persons.write());
    }

    @Test
    @DisplayName("getCurrentUserCapabilities: tài khoản nhiều role (ADMIN + MANAGER) gộp view không trùng lặp")
    void testGetCurrentUserCapabilities_AdminAndManager() {
        UserAccount multi = new UserAccount("boss", "pass", AccountStatus.ACTIVE);
        multi.setId(12L);
        AppRole adminRole = new AppRole(RoleCode.ADMIN, "Admin");
        adminRole.setId(1L);
        AppRole managerRole = new AppRole(RoleCode.MANAGER, "Manager");
        managerRole.setId(2L);
        multi.addRole(adminRole, null);
        multi.addRole(managerRole, null);

        when(currentAccount.requireAuthenticatedAccountId()).thenReturn(12L);
        when(accountRepository.findWithRolesById(12L)).thenReturn(Optional.of(multi));

        AuthCapabilitiesResponse caps = authService.getCurrentUserCapabilities();

        assertEquals(
                List.of("HOME", "PROFILE", "UNITS", "HOUSEHOLDS", "PERSONS", "VERIFICATIONS", "ACCOUNTS"),
                caps.getViews()
        );
        ViewCapability persons = caps.getViewCapabilities().stream()
                .filter(v -> "PERSONS".equals(v.view())).findFirst().orElseThrow();
        assertTrue(persons.write());
    }

    @Test
    @DisplayName("getCurrentUserCapabilities: tài khoản DISABLED ném DisabledException")
    void testGetCurrentUserCapabilities_Disabled() {
        UserAccount disabled = new UserAccount("disabled", "pass", AccountStatus.DISABLED);
        disabled.setId(13L);

        when(currentAccount.requireAuthenticatedAccountId()).thenReturn(13L);
        when(accountRepository.findWithRolesById(13L)).thenReturn(Optional.of(disabled));

        assertThrows(DisabledException.class, () -> authService.getCurrentUserCapabilities());
    }
}
