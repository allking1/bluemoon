package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.VerificationSubmittedEvent;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RegistrationServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-19T05:00:00Z");

    @Mock
    private UserAccountRepository accountRepository;

    @Mock
    private AccountVerificationRequestRepository verificationRequestRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthService authService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private RegistrationService registrationService;

    @BeforeEach
    void setUp() {
        registrationService = new RegistrationService(
                accountRepository,
                verificationRequestRepository,
                auditLogRepository,
                passwordEncoder,
                authService,
                eventPublisher,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    @DisplayName("Đăng ký tài khoản mới: tạo account PENDING_VERIFICATION, đơn xác minh PENDING và phát VerificationSubmittedEvent")
    void testRegister_Success() {
        RegisterRequest request = new RegisterRequest("newuser", "plainpassword", "Nguyễn Văn A", "A-1201");

        when(accountRepository.existsByUsername("newuser")).thenReturn(false);
        when(passwordEncoder.encode("plainpassword")).thenReturn("encoded-pass");

        UserAccount savedAccount = new UserAccount("newuser", "encoded-pass", AccountStatus.PENDING_VERIFICATION);
        savedAccount.setId(10L);
        when(accountRepository.saveAndFlush(any(UserAccount.class))).thenReturn(savedAccount);

        AccountVerificationRequest savedReq = new AccountVerificationRequest(savedAccount, "Nguyễn Văn A", "A-1201");
        savedReq.setId(55L);
        when(verificationRequestRepository.saveAndFlush(any(AccountVerificationRequest.class))).thenReturn(savedReq);

        AuthUserResponse mockResponse = new AuthUserResponse(
                "newuser", AccountStatus.PENDING_VERIFICATION, Collections.emptySet(), null);
        when(authService.mapToAuthUser(savedAccount)).thenReturn(mockResponse);

        AuthUserResponse response = registrationService.register(request);

        assertNotNull(response);
        assertEquals("newuser", response.getUsername());
        assertEquals(AccountStatus.PENDING_VERIFICATION, response.getStatus());

        ArgumentCaptor<UserAccount> accountCaptor = ArgumentCaptor.forClass(UserAccount.class);
        verify(accountRepository).saveAndFlush(accountCaptor.capture());
        assertEquals("newuser", accountCaptor.getValue().getUsername());
        assertEquals("encoded-pass", accountCaptor.getValue().getPassword());
        assertEquals(AccountStatus.PENDING_VERIFICATION, accountCaptor.getValue().getStatus());
        assertEquals(FIXED_NOW, accountCaptor.getValue().getCreatedAt());

        ArgumentCaptor<AccountVerificationRequest> reqCaptor = ArgumentCaptor.forClass(AccountVerificationRequest.class);
        verify(verificationRequestRepository).saveAndFlush(reqCaptor.capture());
        assertEquals("Nguyễn Văn A", reqCaptor.getValue().getClaimedFullName());
        assertEquals("A-1201", reqCaptor.getValue().getClaimedUnitCode());

        verify(auditLogRepository).save(any(AuditLog.class));

        ArgumentCaptor<VerificationSubmittedEvent> eventCaptor = ArgumentCaptor.forClass(VerificationSubmittedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertEquals(55L, eventCaptor.getValue().requestId());
        assertEquals(10L, eventCaptor.getValue().accountId());
        assertEquals("Nguyễn Văn A", eventCaptor.getValue().claimedFullName());
    }

    @Test
    @DisplayName("Đăng ký tài khoản thất bại khi username đã tồn tại")
    void testRegister_DuplicateUsername() {
        RegisterRequest request = new RegisterRequest("existinguser", "pass", "Nguyễn Văn A", null);
        when(accountRepository.existsByUsername("existinguser")).thenReturn(true);

        assertThrows(ConflictException.class, () -> registrationService.register(request));
        verify(accountRepository, never()).save(any(UserAccount.class));
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("Đăng ký tài khoản thất bại khi race condition gây DataIntegrityViolationException")
    void testRegister_ConcurrentDuplicateUsername_ThrowsConflictException() {
        RegisterRequest request = new RegisterRequest("concurrentuser", "plainpassword", "Nguyễn Văn A", "A-1201");

        when(accountRepository.existsByUsername("concurrentuser")).thenReturn(false);
        when(passwordEncoder.encode("plainpassword")).thenReturn("encoded-pass");
        when(accountRepository.saveAndFlush(any(UserAccount.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry 'concurrentuser' for key 'uq_account_username'"));

        ConflictException ex = assertThrows(ConflictException.class, () -> registrationService.register(request));
        assertEquals("USERNAME_EXISTS", ex.getCode());
    }
}
