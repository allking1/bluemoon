package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.request.ChangePasswordRequest;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.dto.response.AuthResponse;
import com.project.bluemoon.identity.dto.response.MessageResponse;
import com.project.bluemoon.identity.entity.*;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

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

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                accountRepository,
                refreshTokenRepository,
                auditLogRepository,
                passwordEncoder,
                tokenProvider
        );
    }

    @Test
    @DisplayName("Đăng nhập thành công với credential hợp lệ")
    void testLogin_Success() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setCredentialsVersion(0L);
        Person person = new Person("Admin Name");
        person.setId(99L);
        person.setEmail("admin@bluemoon.vn");
        account.setPerson(person);

        when(accountRepository.findWithRolesByUsername("admin")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("secret", "encoded-pass")).thenReturn(true);
        when(tokenProvider.generateAccessToken(eq(account), anyString())).thenReturn("mock-access-token");
        when(tokenProvider.getExpirationSeconds()).thenReturn(900L);

        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthResponse result = authService.login(new LoginRequest("admin", "secret"), response);

        assertNotNull(result);
        assertEquals("mock-access-token", result.getAccessToken());
        assertNotNull(result.getRefreshToken());
        assertEquals("admin", result.getUser().getUsername());
        assertNotNull(result.getUser().getPerson());
        assertEquals("Admin Name", result.getUser().getPerson().getFullName());
        assertEquals("admin@bluemoon.vn", result.getUser().getPerson().getEmail());

        verify(refreshTokenRepository).save(any(RefreshToken.class));
        verify(auditLogRepository).save(any(AuditLog.class));
        assertNotNull(response.getHeader("Set-Cookie"));
    }

    @Test
    @DisplayName("Đăng nhập thất bại do sai mật khẩu - tăng bộ đếm sai")
    void testLogin_BadCredentials() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setFailedLoginCount(0);

        when(accountRepository.findWithRolesByUsername("admin")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong", "encoded-pass")).thenReturn(false);

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThrows(BadCredentialsException.class, () ->
                authService.login(new LoginRequest("admin", "wrong"), response));

        assertEquals(1, account.getFailedLoginCount());
        verify(accountRepository).save(account);
    }

    @Test
    @DisplayName("Đăng nhập thất bại 5 lần liên tiếp - tài khoản bị khóa tạm")
    void testLogin_LockoutAfterMaxFailures() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setFailedLoginCount(4);

        when(accountRepository.findWithRolesByUsername("admin")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong", "encoded-pass")).thenReturn(false);

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThrows(BadCredentialsException.class, () ->
                authService.login(new LoginRequest("admin", "wrong"), response));

        assertEquals(5, account.getFailedLoginCount());
        assertNotNull(account.getLockedUntil());
        assertTrue(account.getLockedUntil().isAfter(Instant.now()));
        verify(accountRepository).save(account);
    }

    @Test
    @DisplayName("Tài khoản đang trong thời gian khóa bị từ chối")
    void testLogin_LockedAccount() {
        UserAccount account = new UserAccount("admin", "encoded-pass", AccountStatus.ACTIVE);
        account.setId(1L);
        account.setLockedUntil(Instant.now().plus(10, ChronoUnit.MINUTES));

        when(accountRepository.findWithRolesByUsername("admin")).thenReturn(Optional.of(account));

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThrows(LockedException.class, () ->
                authService.login(new LoginRequest("admin", "secret"), response));
    }

    @Test
    @DisplayName("Tài khoản DISABLED bị từ chối")
    void testLogin_DisabledAccount() {
        UserAccount account = new UserAccount("disabled_user", "encoded-pass", AccountStatus.DISABLED);
        account.setId(1L);

        when(accountRepository.findWithRolesByUsername("disabled_user")).thenReturn(Optional.of(account));

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThrows(DisabledException.class, () ->
                authService.login(new LoginRequest("disabled_user", "secret"), response));
    }

    @Test
    @DisplayName("Refresh rotation thành công: token cũ đánh dấu used, token mới cùng family")
    void testRefresh_Success() {
        UserAccount account = new UserAccount("user", "pass", AccountStatus.ACTIVE);
        account.setId(2L);
        account.setCredentialsVersion(1L);

        String familyId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Instant expiresAt = now.plus(7, ChronoUnit.DAYS);

        RefreshToken oldToken = new RefreshToken(
                account,
                familyId,
                new byte[32],
                1L,
                now.minus(1, ChronoUnit.HOURS),
                expiresAt
        );

        when(refreshTokenRepository.findByTokenHashWithLock(any(byte[].class)))
                .thenReturn(Optional.of(oldToken));
        when(tokenProvider.generateAccessToken(eq(account), eq(familyId))).thenReturn("new-access-token");
        when(tokenProvider.getExpirationSeconds()).thenReturn(900L);

        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthResponse result = authService.refresh("valid-refresh-token", response);

        assertNotNull(result);
        assertEquals("new-access-token", result.getAccessToken());
        assertNotNull(oldToken.getUsedAt()); // old token marked as used

        verify(refreshTokenRepository).saveAndFlush(oldToken);
        ArgumentCaptor<RefreshToken> tokenCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(tokenCaptor.capture());

        RefreshToken newToken = tokenCaptor.getValue();
        assertEquals(familyId, newToken.getFamilyId());
        assertEquals(expiresAt, newToken.getExpiresAt());
    }

    @Test
    @DisplayName("Phát hiện reuse refresh token cũ: thu hồi toàn bộ family và trả 401")
    void testRefresh_ReuseDetected() {
        UserAccount account = new UserAccount("user", "pass", AccountStatus.ACTIVE);
        account.setId(2L);
        String familyId = UUID.randomUUID().toString();

        RefreshToken usedToken = new RefreshToken(
                account,
                familyId,
                new byte[32],
                1L,
                Instant.now().minus(2, ChronoUnit.HOURS),
                Instant.now().plus(7, ChronoUnit.DAYS)
        );
        usedToken.setUsedAt(Instant.now().minus(1, ChronoUnit.HOURS)); // already used!

        when(refreshTokenRepository.findByTokenHashWithLock(any(byte[].class)))
                .thenReturn(Optional.of(usedToken));

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThrows(BadCredentialsException.class, () ->
                authService.refresh("reused-token", response));

        verify(refreshTokenRepository).revokeFamily(eq(familyId), eq("REUSE_DETECTED"), any(Instant.class));
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("Đổi mật khẩu: kiểm tra mật khẩu cũ, tăng credentials_version, thu hồi toàn bộ token")
    void testChangePassword_Success() {
        UserAccount account = new UserAccount("user", "old-encoded-pass", AccountStatus.ACTIVE);
        account.setId(3L);
        account.setCredentialsVersion(0L);

        when(accountRepository.findByIdWithLock(3L)).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("oldPass", "old-encoded-pass")).thenReturn(true);
        when(passwordEncoder.encode("newPass")).thenReturn("new-encoded-pass");

        MockHttpServletResponse response = new MockHttpServletResponse();
        MessageResponse result = authService.changePassword(3L, new ChangePasswordRequest("oldPass", "newPass"), response);

        assertNotNull(result);
        assertEquals("new-encoded-pass", account.getPassword());
        assertEquals(1L, account.getCredentialsVersion()); // version bumped
        verify(refreshTokenRepository).revokeAllByAccountId(eq(3L), eq("PASSWORD_CHANGED"), any(Instant.class));
        verify(auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("Đăng xuất tất cả thiết bị: tăng credentials_version và thu hồi toàn bộ token")
    void testLogoutAll_Success() {
        UserAccount account = new UserAccount("user", "pass", AccountStatus.ACTIVE);
        account.setId(4L);
        account.setCredentialsVersion(1L);

        when(accountRepository.findByIdWithLock(4L)).thenReturn(Optional.of(account));

        MockHttpServletResponse response = new MockHttpServletResponse();
        MessageResponse result = authService.logoutAll(4L, response);

        assertNotNull(result);
        assertEquals(2L, account.getCredentialsVersion());
        verify(refreshTokenRepository).revokeAllByAccountId(eq(4L), eq("LOGOUT_ALL"), any(Instant.class));
    }
}
