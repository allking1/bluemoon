package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.request.ChangePasswordRequest;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.dto.response.*;
import com.project.bluemoon.identity.entity.*;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.security.JwtTokenProvider;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final int MAX_FAILED_LOGINS = 5;
    private static final int LOCKOUT_MINUTES = 15;
    private static final int REFRESH_TOKEN_DAYS = 7;
    public static final String REFRESH_COOKIE_NAME = "refresh_token";

    private final UserAccountRepository accountRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(UserAccountRepository accountRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       AuditLogRepository auditLogRepository,
                       PasswordEncoder passwordEncoder,
                       JwtTokenProvider tokenProvider) {
        this.accountRepository = accountRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthResponse login(LoginRequest request, HttpServletResponse response) {
        UserAccount account = accountRepository.findWithRolesByUsername(request.getUsername())
                .orElseThrow(() -> new BadCredentialsException("Tên đăng nhập hoặc mật khẩu không chính xác"));

        Instant now = Instant.now();

        // Check if disabled
        if (account.getStatus() == AccountStatus.DISABLED) {
            throw new DisabledException("Tài khoản đã bị vô hiệu hóa");
        }

        // Check if locked
        if (account.getLockedUntil() != null && account.getLockedUntil().isAfter(now)) {
            throw new LockedException("Tài khoản tạm thời bị khóa do đăng nhập sai nhiều lần");
        }

        // Verify password
        if (!passwordEncoder.matches(request.getPassword(), account.getPassword())) {
            int failed = account.getFailedLoginCount() != null ? account.getFailedLoginCount() + 1 : 1;
            account.setFailedLoginCount(failed);
            if (failed >= MAX_FAILED_LOGINS) {
                account.setLockedUntil(now.plus(LOCKOUT_MINUTES, ChronoUnit.MINUTES));
                log.warn("Account {} locked until {} due to {} failed attempts",
                        account.getUsername(), account.getLockedUntil(), failed);
            }
            accountRepository.save(account);
            throw new BadCredentialsException("Tên đăng nhập hoặc mật khẩu không chính xác");
        }

        // Reset failed login count if previously failed
        if (account.getFailedLoginCount() != null && account.getFailedLoginCount() > 0) {
            account.setFailedLoginCount(0);
            account.setLockedUntil(null);
            accountRepository.save(account);
        }

        // Issue new login family and refresh token
        String familyId = UUID.randomUUID().toString();
        String refreshTokenSecret = generateSecureToken();
        byte[] tokenHash = sha256(refreshTokenSecret);

        Instant expiresAt = now.plus(REFRESH_TOKEN_DAYS, ChronoUnit.DAYS);
        RefreshToken refreshToken = new RefreshToken(
            account,
            familyId,
            tokenHash,
            account.getCredentialsVersion(),
            now,
            expiresAt
        );
        refreshTokenRepository.save(refreshToken);

        // Generate access JWT
        String accessToken = tokenProvider.generateAccessToken(account, familyId);

        // Set HttpOnly Cookie if response is provided
        if (response != null) {
            setRefreshCookie(response, refreshTokenSecret, (int) Duration.ofDays(REFRESH_TOKEN_DAYS).toSeconds());
        }

        // Audit log
        AuditLog audit = new AuditLog(account, "LOGIN_SUCCESS", "USER_ACCOUNT", account.getId(), "Đăng nhập thành công", now);
        auditLogRepository.save(audit);

        AuthUserResponse authUser = mapToAuthUser(account);
        return new AuthResponse(accessToken, tokenProvider.getExpirationSeconds(), refreshTokenSecret, authUser);
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthResponse refresh(String refreshTokenSecret, HttpServletResponse response) {
        if (!StringUtils.hasText(refreshTokenSecret)) {
            throw new BadCredentialsException("Refresh token không được để trống");
        }

        byte[] tokenHash = sha256(refreshTokenSecret);
        RefreshToken oldToken = refreshTokenRepository.findByTokenHashWithLock(tokenHash)
                .orElseThrow(() -> new BadCredentialsException("Refresh token không hợp lệ"));

        Instant now = Instant.now();

        // Check reuse detection
        if (oldToken.isUsed()) {
            log.warn("REUSE DETECTED for familyId={}. Revoking family.", oldToken.getFamilyId());
            refreshTokenRepository.revokeFamily(oldToken.getFamilyId(), "REUSE_DETECTED", now);

            AuditLog audit = new AuditLog(oldToken.getAccount(), "REFRESH_REUSE_DETECTED", "REFRESH_TOKEN",
                    oldToken.getId(), "Phát hiện sử dụng lại refresh token cũ, đã thu hồi toàn bộ phiên", now);
            auditLogRepository.save(audit);

            if (response != null) {
                clearRefreshCookie(response);
            }
            throw new BadCredentialsException("Phát hiện refresh token đã qua sử dụng. Phiên đăng nhập đã bị thu hồi.");
        }

        // Check if revoked
        if (oldToken.isRevoked()) {
            throw new BadCredentialsException("Refresh token đã bị thu hồi");
        }

        // Check if expired
        if (oldToken.isExpired(now)) {
            throw new BadCredentialsException("Refresh token đã hết hạn");
        }

        UserAccount account = oldToken.getAccount();
        if (account.getStatus() == AccountStatus.DISABLED) {
            throw new DisabledException("Tài khoản đã bị vô hiệu hóa");
        }

        if (!account.getCredentialsVersion().equals(oldToken.getCredentialsVersion())) {
            throw new BadCredentialsException("Thông tin bảo mật của tài khoản đã thay đổi, vui lòng đăng nhập lại");
        }

        // Mark old token as used
        oldToken.setUsedAt(now);
        refreshTokenRepository.saveAndFlush(oldToken);

        // Issue new token in same family with same absolute expiresAt
        String newSecret = generateSecureToken();
        byte[] newTokenHash = sha256(newSecret);

        RefreshToken newToken = new RefreshToken(
                account,
                oldToken.getFamilyId(),
                newTokenHash,
                account.getCredentialsVersion(),
                now,
                oldToken.getExpiresAt()
        );
        refreshTokenRepository.save(newToken);

        // Generate new access JWT
        String accessToken = tokenProvider.generateAccessToken(account, oldToken.getFamilyId());

        long remainingSeconds = Math.max(0, Duration.between(now, oldToken.getExpiresAt()).toSeconds());
        if (response != null) {
            setRefreshCookie(response, newSecret, (int) remainingSeconds);
        }

        AuthUserResponse authUser = mapToAuthUser(account);
        return new AuthResponse(accessToken, tokenProvider.getExpirationSeconds(), newSecret, authUser);
    }

    @Transactional
    public MessageResponse logout(String refreshTokenSecret, HttpServletResponse response) {
        if (StringUtils.hasText(refreshTokenSecret)) {
            byte[] tokenHash = sha256(refreshTokenSecret);
            refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
                Instant now = Instant.now();
                refreshTokenRepository.revokeFamily(token.getFamilyId(), "LOGOUT", now);
                AuditLog audit = new AuditLog(token.getAccount(), "LOGOUT", "USER_ACCOUNT",
                        token.getAccount().getId(), "Đăng xuất phiên hiện tại", now);
                auditLogRepository.save(audit);
            });
        }

        if (response != null) {
            clearRefreshCookie(response);
        }
        return new MessageResponse("Đăng xuất thành công");
    }

    @Transactional
    public MessageResponse logoutAll(Long accountId, HttpServletResponse response) {
        UserAccount account = accountRepository.findByIdWithLock(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", accountId));

        Instant now = Instant.now();
        account.setCredentialsVersion(account.getCredentialsVersion() + 1);
        accountRepository.save(account);

        refreshTokenRepository.revokeAllByAccountId(accountId, "LOGOUT_ALL", now);

        AuditLog audit = new AuditLog(account, "LOGOUT_ALL", "USER_ACCOUNT", accountId,
                "Đăng xuất khỏi tất cả các thiết bị", now);
        auditLogRepository.save(audit);

        if (response != null) clearRefreshCookie(response);
        
        return new MessageResponse("Đã đăng xuất khỏi tất cả thiết bị");
    }

    @Transactional
    public MessageResponse changePassword(Long accountId, ChangePasswordRequest request, HttpServletResponse response) {
        UserAccount account = accountRepository.findByIdWithLock(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", accountId));

        if (!passwordEncoder.matches(request.getCurrentPassword(), account.getPassword())) {
            throw new BadCredentialsException("Mật khẩu hiện tại không chính xác");
        }

        Instant now = Instant.now();
        account.setPassword(passwordEncoder.encode(request.getNewPassword()));
        account.setCredentialsVersion(account.getCredentialsVersion() + 1);
        accountRepository.save(account);

        refreshTokenRepository.revokeAllByAccountId(accountId, "PASSWORD_CHANGED", now);

        AuditLog audit = new AuditLog(account, "CHANGE_PASSWORD", "USER_ACCOUNT", accountId,
                "Đổi mật khẩu thành công", now);
        auditLogRepository.save(audit);

        if (response != null) {
            clearRefreshCookie(response);
        }
        return new MessageResponse("Đổi mật khẩu thành công. Vui lòng đăng nhập lại");
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUser(Long accountId) {
        UserAccount account = accountRepository.findWithRolesById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", accountId));
        return mapToProfile(account);
    }

    /**
     * Trả về danh sách view và quyền đọc/ghi của tài khoản hiện tại để frontend điều hướng và ẩn/chặn thao tác.
     */
    @Transactional(readOnly = true)
    public AuthCapabilitiesResponse getCurrentUserCapabilities(Long accountId) {
        UserAccount account = accountRepository.findWithRolesById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", accountId));

        if (account.getStatus() == AccountStatus.DISABLED) {
            throw new DisabledException("Tài khoản đã bị vô hiệu hóa");
        }

        Set<RoleCode> roles = account.getRoleCodes();
        String defaultView = account.getStatus() == AccountStatus.PENDING_VERIFICATION
                ? "PENDING_VERIFICATION"
                : "HOME";
        List<ViewCapability> viewCapabilities = resolveViewCapabilities(account.getStatus(), roles);
        List<String> views = viewCapabilities.stream().map(ViewCapability::view).toList();

        return new AuthCapabilitiesResponse(
                account.getId(),
                account.getUsername(),
                account.getStatus(),
                roles,
                defaultView,
                views,
                viewCapabilities
        );
    }

    private static List<ViewCapability> resolveViewCapabilities(AccountStatus status, Set<RoleCode> roles) {
        if (status == AccountStatus.PENDING_VERIFICATION) {
            return List.of(new ViewCapability("PENDING_VERIFICATION", "/pending", true, true));
        }
        if (status != AccountStatus.ACTIVE) {
            return List.of();
        }

        boolean isManager = roles.contains(RoleCode.MANAGER);
        boolean isAdmin = roles.contains(RoleCode.ADMIN);
        boolean isAccountant = roles.contains(RoleCode.ACCOUNTANT);

        List<ViewCapability> capabilities = new ArrayList<>();
        capabilities.add(new ViewCapability("HOME", "/", true, false));
        capabilities.add(new ViewCapability("PROFILE", "/profile", true, true));

        if (isManager || isAccountant) {
            capabilities.add(new ViewCapability("UNITS", "/units", true, isManager));
            capabilities.add(new ViewCapability("HOUSEHOLDS", "/households", true, isManager));
        }
        if (isManager || isAdmin || isAccountant) {
            capabilities.add(new ViewCapability("PERSONS", "/persons", true, isManager || isAdmin));
        }
        if (isAdmin) {
            capabilities.add(new ViewCapability("VERIFICATIONS", "/verifications", true, true));
            capabilities.add(new ViewCapability("ACCOUNTS", "/accounts", true, true));
        }
        return List.copyOf(capabilities);
    }

    public AuthUserResponse mapToAuthUser(UserAccount account) {
        AuthPersonResponse personSummary = null;
        if (account.getPerson() != null) {
            Person p = account.getPerson();
            personSummary = new AuthPersonResponse(
                    p.getFullName(),
                    p.getIdentityNumber(),
                    p.getPhoneNumber(),
                    p.getEmail()
            );
        }

        return new AuthUserResponse(
                account.getUsername(),
                account.getStatus(),
                account.getRoleCodes(),
                personSummary
        );
    }

    public UserProfileResponse mapToProfile(UserAccount account) {
        PersonSummaryResponse personSummary = null;
        if (account.getPerson() != null) {
            Person p = account.getPerson();
            personSummary = new PersonSummaryResponse(
                    p.getId(),
                    p.getFullName(),
                    p.getIdentityNumber(),
                    p.getPhoneNumber(),
                    p.getEmail()
            );
        }

        return new UserProfileResponse(
                account.getId(),
                account.getUsername(),
                account.getStatus(),
                account.getRoleCodes(),
                personSummary,
                account.getCreatedAt()
        );
    }

    private void setRefreshCookie(HttpServletResponse response, String refreshToken, int maxAgeSeconds) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, refreshToken)
                .httpOnly(true)
                .secure(false) // local test friendly
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAgeSeconds)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(false)
                .sameSite("Lax")
                .path("/")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String generateSecureToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private byte[] sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(input.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
