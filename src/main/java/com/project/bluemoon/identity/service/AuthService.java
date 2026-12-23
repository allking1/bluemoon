package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.request.ChangePasswordRequest;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.dto.response.*;
import com.project.bluemoon.identity.entity.*;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.security.JwtTokenProvider;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final int MAX_FAILED_LOGINS_PER_IP = 5;
    // Chốt chặn dò mật khẩu từ nhiều IP; đủ cao để một người lạ khó khóa được tài khoản của người khác.
    private static final int MAX_FAILED_LOGINS_PER_ACCOUNT = 50;
    private static final int MAX_FAILED_PASSWORD_CHANGES = 10;
    private static final int LOCKOUT_MINUTES = 15;
    private static final int REFRESH_TOKEN_DAYS = 7;
    public static final String REFRESH_COOKIE_NAME = "refresh_token";

    private final UserAccountRepository accountRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final CurrentAccount currentAccount;
    private final LoginAttemptGuard attemptGuard;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();
    // Dùng để cân bằng thời gian xử lý BCrypt khi username không tồn tại (giảm timing side-channel).
    private final String dummyPasswordHash;

    @Autowired
    public AuthService(UserAccountRepository accountRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       AuditLogRepository auditLogRepository,
                       PasswordEncoder passwordEncoder,
                       JwtTokenProvider tokenProvider,
                       CurrentAccount currentAccount,
                       LoginAttemptGuard attemptGuard,
                       Clock clock) {
        this.accountRepository = accountRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
        this.currentAccount = currentAccount;
        this.attemptGuard = attemptGuard;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.dummyPasswordHash = passwordEncoder.encode("bluemoon-dummy-timing-guard");
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthSessionResult login(LoginRequest request) {
        return login(request, null);
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthSessionResult login(LoginRequest request, String clientIp) {
        // Khóa dòng user_account để chống race condition khi đếm failed_login_count / lockout đồng thời
        UserAccount account = accountRepository.findByUsernameWithLock(request.getUsername()).orElse(null);
        // Username không tồn tại cũng bị đếm và khóa như thật, để phản hồi không tiết lộ tài khoản nào có thật.
        String attemptKey = (account != null
                ? loginAttemptPrefix(account.getId())
                : "login:name:" + request.getUsername().trim().toLowerCase(Locale.ROOT) + "|") + clientIp;
        if (attemptGuard.isLocked(attemptKey, MAX_FAILED_LOGINS_PER_IP)) {
            throw new LockedException("Tài khoản tạm thời bị khóa do đăng nhập sai nhiều lần");
        }
        if (account == null) {
            passwordEncoder.matches(request.getPassword(), dummyPasswordHash);
            attemptGuard.recordFailure(attemptKey);
            throw new BadCredentialsException("Tên đăng nhập hoặc mật khẩu không chính xác");
        }

        Instant now = Instant.now(clock);

        if (account.getLockedUntil() != null) {
            if (account.getLockedUntil().isAfter(now)) {
                throw new LockedException("Tài khoản tạm thời bị khóa do đăng nhập sai nhiều lần");
            }
            // Hết thời gian khóa tạm -> đặt lại bộ đếm trước khi kiểm tra mật khẩu
            account.setFailedLoginCount(0);
            account.setLockedUntil(null);
        }

        if (!passwordEncoder.matches(request.getPassword(), account.getPassword())) {
            attemptGuard.recordFailure(attemptKey);
            int failed = account.getFailedLoginCount() != null ? account.getFailedLoginCount() + 1 : 1;
            account.setFailedLoginCount(failed);
            if (failed >= MAX_FAILED_LOGINS_PER_ACCOUNT) {
                account.setLockedUntil(now.plus(LOCKOUT_MINUTES, ChronoUnit.MINUTES));
                log.warn("Account {} locked until {} due to {} failed attempts",
                        account.getUsername(), account.getLockedUntil(), failed);
            }
            accountRepository.save(account);
            throw new BadCredentialsException("Tên đăng nhập hoặc mật khẩu không chính xác");
        }

        // Chỉ báo tài khoản bị vô hiệu hóa cho người biết đúng mật khẩu.
        if (account.getStatus() == AccountStatus.DISABLED) {
            throw new DisabledException("Tài khoản đã bị vô hiệu hóa");
        }

        attemptGuard.clear(attemptKey);
        if ((account.getFailedLoginCount() != null && account.getFailedLoginCount() > 0)
                || account.getLockedUntil() != null) {
            account.setFailedLoginCount(0);
            account.setLockedUntil(null);
            accountRepository.save(account);
        }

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

        String accessToken = tokenProvider.generateAccessToken(account, familyId);

        AuditLog audit = new AuditLog(account, "LOGIN_SUCCESS", "USER_ACCOUNT", account.getId(),
                "Đăng nhập thành công", now);
        auditLogRepository.save(audit);

        AuthUserResponse authUser = mapToAuthUser(account);
        AuthResponse response = new AuthResponse(accessToken, tokenProvider.getExpirationSeconds(), authUser);
        return new AuthSessionResult(response, refreshTokenSecret, Duration.ofDays(REFRESH_TOKEN_DAYS).toSeconds());
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthSessionResult refresh(String refreshTokenSecret) {
        if (!StringUtils.hasText(refreshTokenSecret)) {
            throw new BadCredentialsException("Refresh token không được để trống");
        }

        byte[] tokenHash = sha256(refreshTokenSecret);
        RefreshToken oldToken = refreshTokenRepository.findByTokenHashWithLock(tokenHash)
                .orElseThrow(() -> new BadCredentialsException("Refresh token không hợp lệ"));

        Instant now = Instant.now(clock);

        if (oldToken.isUsed()) {
            log.warn("REUSE DETECTED for familyId={}. Revoking family.", oldToken.getFamilyId());
            refreshTokenRepository.revokeFamily(oldToken.getFamilyId(), "REUSE_DETECTED", now);

            AuditLog audit = new AuditLog(oldToken.getAccount(), "REFRESH_REUSE_DETECTED", "REFRESH_TOKEN",
                    oldToken.getId(), "Phát hiện sử dụng lại refresh token cũ, đã thu hồi toàn bộ phiên", now);
            auditLogRepository.save(audit);

            throw new RefreshTokenReuseException(
                    "Phát hiện refresh token đã qua sử dụng. Phiên đăng nhập đã bị thu hồi.");
        }

        if (oldToken.isRevoked()) {
            throw new BadCredentialsException("Refresh token đã bị thu hồi");
        }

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

        oldToken.setUsedAt(now);
        refreshTokenRepository.saveAndFlush(oldToken);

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

        String accessToken = tokenProvider.generateAccessToken(account, oldToken.getFamilyId());

        long remainingSeconds = Math.max(0, Duration.between(now, oldToken.getExpiresAt()).toSeconds());
        AuthUserResponse authUser = mapToAuthUser(account);
        AuthResponse response = new AuthResponse(accessToken, tokenProvider.getExpirationSeconds(), authUser);
        return new AuthSessionResult(response, newSecret, remainingSeconds);
    }

    @Transactional
    public MessageResponse logout(String refreshTokenSecret) {
        if (StringUtils.hasText(refreshTokenSecret)) {
            byte[] tokenHash = sha256(refreshTokenSecret);
            refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
                Instant now = Instant.now(clock);
                refreshTokenRepository.revokeFamily(token.getFamilyId(), "LOGOUT", now);
                AuditLog audit = new AuditLog(token.getAccount(), "LOGOUT", "USER_ACCOUNT",
                        token.getAccount().getId(), "Đăng xuất phiên hiện tại", now);
                auditLogRepository.save(audit);
            });
        }
        return new MessageResponse("Đăng xuất thành công", Instant.now(clock));
    }

    @Transactional
    public MessageResponse logoutAll() {
        long accountId = currentAccount.requireAuthenticatedAccountId();
        UserAccount account = accountRepository.findByIdWithLock(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", accountId));

        Instant now = Instant.now(clock);
        account.setCredentialsVersion(account.getCredentialsVersion() + 1);
        accountRepository.save(account);

        refreshTokenRepository.revokeAllByAccountId(accountId, "LOGOUT_ALL", now);

        AuditLog audit = new AuditLog(account, "LOGOUT_ALL", "USER_ACCOUNT", accountId,
                "Đăng xuất khỏi tất cả các thiết bị", now);
        auditLogRepository.save(audit);

        return new MessageResponse("Đã đăng xuất khỏi tất cả thiết bị", now);
    }

    @Transactional
    public MessageResponse changePassword(ChangePasswordRequest request) {
        long accountId = currentAccount.requireAuthenticatedAccountId();
        UserAccount account = accountRepository.findByIdWithLock(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", accountId));

        String attemptKey = "change-password:" + accountId;
        if (attemptGuard.isLocked(attemptKey, MAX_FAILED_PASSWORD_CHANGES)) {
            throw new ConflictException("AUTH_RATE_LIMIT_EXCEEDED",
                    "Too many wrong current passwords. Please try again later.");
        }
        if (!passwordEncoder.matches(request.getCurrentPassword(), account.getPassword())) {
            attemptGuard.recordFailure(attemptKey);
            throw new BadCredentialsException("Mật khẩu hiện tại không chính xác");
        }

        attemptGuard.clear(attemptKey);
        Instant now = Instant.now(clock);
        account.setPassword(passwordEncoder.encode(request.getNewPassword()));
        account.setCredentialsVersion(account.getCredentialsVersion() + 1);
        accountRepository.save(account);

        refreshTokenRepository.revokeAllByAccountId(accountId, "PASSWORD_CHANGED", now);

        AuditLog audit = new AuditLog(account, "CHANGE_PASSWORD", "USER_ACCOUNT", accountId,
                "Đổi mật khẩu thành công", now);
        auditLogRepository.save(audit);

        return new MessageResponse("Đổi mật khẩu thành công. Vui lòng đăng nhập lại", now);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUser() {
        long accountId = currentAccount.requireAuthenticatedAccountId();
        UserAccount account = accountRepository.findWithRolesById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", accountId));
        return mapToProfile(account);
    }

    /**
     * Trả về danh sách view và quyền đọc/ghi của tài khoản hiện tại để frontend điều hướng và ẩn/chặn thao tác.
     */
    @Transactional(readOnly = true)
    public AuthCapabilitiesResponse getCurrentUserCapabilities() {
        long accountId = currentAccount.requireAuthenticatedAccountId();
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

    static String loginAttemptPrefix(Long accountId) {
        return "login:id:" + accountId + "|";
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
