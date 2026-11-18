package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.request.RegisterRequest;
import com.project.bluemoon.identity.dto.response.AuthUserResponse;
import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.AccountVerificationRequest;
import com.project.bluemoon.identity.entity.AuditLog;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AccountVerificationRequestRepository;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.shared.exception.ConflictException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;

@Service
public class RegistrationService {

    private final UserAccountRepository accountRepository;
    private final AccountVerificationRequestRepository verificationRequestRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;

    public RegistrationService(UserAccountRepository accountRepository,
                               AccountVerificationRequestRepository verificationRequestRepository,
                               AuditLogRepository auditLogRepository,
                               PasswordEncoder passwordEncoder,
                               AuthService authService) {
        this.accountRepository = accountRepository;
        this.verificationRequestRepository = verificationRequestRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
    }

    @Transactional
    public AuthUserResponse register(RegisterRequest request) {
        String trimmedUsername = request.getUsername().trim();

        if (accountRepository.existsByUsername(trimmedUsername)) {
            throw new ConflictException("USERNAME_EXISTS", "Tên đăng nhập đã tồn tại trong hệ thống");
        }

        Instant now = Instant.now();

        // 1. Create account with PENDING_VERIFICATION status
        UserAccount account = new UserAccount();
        account.setUsername(trimmedUsername);
        account.setPassword(passwordEncoder.encode(request.getPassword()));
        account.setStatus(AccountStatus.PENDING_VERIFICATION);
        account.setCredentialsVersion(0L);
        account.setFailedLoginCount(0);
        account.setCreatedAt(now);

        UserAccount savedAccount;
        try {
            savedAccount = accountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("USERNAME_EXISTS", "Tên đăng nhập đã tồn tại trong hệ thống");
        }

        // 2. Create initial verification request
        String claimedUnitCode = StringUtils.hasText(request.getClaimedUnitCode())
                ? request.getClaimedUnitCode().trim()
                : null;

        AccountVerificationRequest verificationRequest = new AccountVerificationRequest(
                savedAccount,
                request.getClaimedFullName().trim(),
                claimedUnitCode
        );
        verificationRequest.setSubmittedAt(now);
        verificationRequestRepository.save(verificationRequest);

        // 3. Record audit
        AuditLog audit = new AuditLog(
                savedAccount,
                "REGISTER_PENDING",
                "USER_ACCOUNT",
                savedAccount.getId(),
                "Người dùng tự đăng ký tài khoản, gửi đơn xác minh",
                now
        );
        auditLogRepository.save(audit);

        return authService.mapToAuthUser(savedAccount);
    }
}
