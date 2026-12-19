package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.VerificationApprovedEvent;
import com.project.bluemoon.identity.api.VerificationSubmittedEvent;
import com.project.bluemoon.identity.dto.request.VerificationReviewRequest;
import com.project.bluemoon.identity.dto.request.VerificationSubmitRequest;
import com.project.bluemoon.identity.dto.response.VerificationRequestResponse;
import com.project.bluemoon.identity.entity.*;
import com.project.bluemoon.identity.repository.*;
import com.project.bluemoon.security.CurrentAccount;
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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VerificationServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-19T05:00:00Z");

    @Mock
    private AccountVerificationRequestRepository verificationRepository;

    @Mock
    private UserAccountRepository accountRepository;

    @Mock
    private PersonRepository personRepository;

    @Mock
    private AppRoleRepository appRoleRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private CurrentAccount currentAccount;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private VerificationService verificationService;

    @BeforeEach
    void setUp() {
        lenient().when(currentAccount.requireAuthenticatedAccountId()).thenReturn(5L);
        lenient().when(currentAccount.requireActive("ADMIN")).thenReturn(1L);
        verificationService = new VerificationService(
                verificationRepository,
                accountRepository,
                personRepository,
                appRoleRepository,
                refreshTokenRepository,
                auditLogRepository,
                currentAccount,
                eventPublisher,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    @DisplayName("Gửi yêu cầu xác minh thành công")
    void testSubmitRequest_Success() {
        UserAccount account = new UserAccount("user1", "pass", AccountStatus.PENDING_VERIFICATION);
        account.setId(5L);

        when(accountRepository.findById(5L)).thenReturn(Optional.of(account));
        when(verificationRepository.existsByAccountIdAndStatus(5L, VerificationStatus.PENDING)).thenReturn(false);

        AccountVerificationRequest saved = new AccountVerificationRequest(account, "Trần Văn B", "B-0502");
        saved.setId(101L);
        when(verificationRepository.saveAndFlush(any(AccountVerificationRequest.class))).thenReturn(saved);

        VerificationRequestResponse response = verificationService.submitRequest(
                new VerificationSubmitRequest("Trần Văn B", "B-0502"));

        assertNotNull(response);
        assertEquals(101L, response.getRequestId());
        assertEquals("Trần Văn B", response.getClaimedFullName());
        verify(currentAccount).requireAuthenticatedAccountId();
        verify(verificationRepository).saveAndFlush(any(AccountVerificationRequest.class));
        verify(auditLogRepository).save(any(AuditLog.class));
        verify(eventPublisher).publishEvent(any(VerificationSubmittedEvent.class));
    }

    @Test
    @DisplayName("Gửi yêu cầu xác minh thất bại khi race condition gây DataIntegrityViolationException")
    void testSubmitRequest_ConcurrentPendingRequest_ThrowsConflictException() {
        UserAccount account = new UserAccount("user1", "pass", AccountStatus.PENDING_VERIFICATION);
        account.setId(5L);

        when(accountRepository.findById(5L)).thenReturn(Optional.of(account));
        when(verificationRepository.existsByAccountIdAndStatus(5L, VerificationStatus.PENDING)).thenReturn(false);
        when(verificationRepository.saveAndFlush(any(AccountVerificationRequest.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'uq_verification_pending'"));

        ConflictException ex = assertThrows(ConflictException.class, () ->
                verificationService.submitRequest(new VerificationSubmitRequest("Trần Văn B", "B-0502")));
        assertEquals("PENDING_REQUEST_EXISTS", ex.getCode());
    }

    @Test
    @DisplayName("Chặn gửi yêu cầu xác minh khi đang có một đơn PENDING")
    void testSubmitRequest_PendingAlreadyExists() {
        UserAccount account = new UserAccount("user1", "pass", AccountStatus.PENDING_VERIFICATION);
        account.setId(5L);

        when(accountRepository.findById(5L)).thenReturn(Optional.of(account));
        when(verificationRepository.existsByAccountIdAndStatus(5L, VerificationStatus.PENDING)).thenReturn(true);

        assertThrows(ConflictException.class, () ->
                verificationService.submitRequest(new VerificationSubmitRequest("Trần Văn B", "B-0502")));
    }

    @Test
    @DisplayName("Chặn gửi yêu cầu xác minh khi tài khoản đã ở trạng thái ACTIVE")
    void testSubmitRequest_ActiveAccount_ThrowsConflictException() {
        UserAccount account = new UserAccount("active_user", "pass", AccountStatus.ACTIVE);
        account.setId(5L);

        when(accountRepository.findById(5L)).thenReturn(Optional.of(account));

        ConflictException ex = assertThrows(ConflictException.class, () ->
                verificationService.submitRequest(new VerificationSubmitRequest("Trần Văn B", "B-0502")));
        assertEquals("ACCOUNT_NOT_ELIGIBLE", ex.getCode());
        verify(verificationRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("ADMIN duyệt đơn: liên kết Person, kích hoạt ACTIVE, gán USER role, vô hiệu hóa token cũ")
    void testApprove_Success() {
        UserAccount targetAccount = new UserAccount("user1", "pass", AccountStatus.PENDING_VERIFICATION);
        targetAccount.setId(5L);
        targetAccount.setCredentialsVersion(0L);

        UserAccount adminAccount = new UserAccount("admin", "pass", AccountStatus.ACTIVE);
        adminAccount.setId(1L);

        Person person = new Person("Trần Văn B");
        person.setId(20L);

        AccountVerificationRequest request = new AccountVerificationRequest(targetAccount, "Trần Văn B", "B-0502");
        request.setId(101L);

        when(verificationRepository.findByIdWithLock(101L)).thenReturn(Optional.of(request));
        when(accountRepository.findById(1L)).thenReturn(Optional.of(adminAccount));
        when(personRepository.findById(20L)).thenReturn(Optional.of(person));
        when(accountRepository.findByPersonId(20L)).thenReturn(Optional.empty());
        when(appRoleRepository.findByRoleCode(RoleCode.USER))
                .thenReturn(Optional.of(new AppRole(RoleCode.USER, "Cư dân")));
        when(verificationRepository.save(any(AccountVerificationRequest.class))).thenReturn(request);

        VerificationReviewRequest review = new VerificationReviewRequest(20L, "DOC-1234", "Đã đối chiếu CCCD và hợp đồng");
        VerificationRequestResponse response = verificationService.approve(101L, review);

        assertNotNull(response);
        assertEquals(VerificationStatus.APPROVED, request.getStatus());
        assertEquals(person, request.getMatchedPerson());
        assertEquals(adminAccount, request.getReviewedBy());
        assertEquals(FIXED_NOW, request.getReviewedAt());

        assertEquals(AccountStatus.ACTIVE, targetAccount.getStatus());
        assertEquals(person, targetAccount.getPerson());
        assertEquals(1L, targetAccount.getCredentialsVersion());
        assertTrue(targetAccount.hasRole(RoleCode.USER));

        verify(currentAccount).requireActive("ADMIN");
        verify(refreshTokenRepository).revokeAllByAccountId(5L, "ACCOUNT_APPROVED", FIXED_NOW);
        verify(auditLogRepository).save(any(AuditLog.class));
        verify(eventPublisher).publishEvent(any(VerificationApprovedEvent.class));
    }

    @Test
    @DisplayName("Duyệt đơn thất bại khi tài khoản không ở trạng thái PENDING_VERIFICATION (đã ACTIVE hoặc DISABLED)")
    void testApprove_AccountNotPending_ThrowsConflictException() {
        UserAccount targetAccount = new UserAccount("user1", "pass", AccountStatus.DISABLED);
        targetAccount.setId(5L);

        AccountVerificationRequest request = new AccountVerificationRequest(targetAccount, "Trần Văn B", "B-0502");
        request.setId(101L);

        when(verificationRepository.findByIdWithLock(101L)).thenReturn(Optional.of(request));

        VerificationReviewRequest review = new VerificationReviewRequest(20L, "DOC-1234", "Đã đối chiếu");
        ConflictException ex = assertThrows(ConflictException.class, () -> verificationService.approve(101L, review));
        assertEquals("ACCOUNT_NOT_ELIGIBLE", ex.getCode());
        verify(accountRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Duyệt đơn thất bại khi tài khoản đã liên kết với một Person khác từ trước")
    void testApprove_AccountAlreadyHasPerson_ThrowsConflictException() {
        UserAccount targetAccount = new UserAccount("user1", "pass", AccountStatus.PENDING_VERIFICATION);
        targetAccount.setId(5L);
        targetAccount.setPerson(new Person("Existing Person"));

        AccountVerificationRequest request = new AccountVerificationRequest(targetAccount, "Trần Văn B", "B-0502");
        request.setId(101L);

        when(verificationRepository.findByIdWithLock(101L)).thenReturn(Optional.of(request));

        VerificationReviewRequest review = new VerificationReviewRequest(20L, "DOC-1234", "Đã đối chiếu");
        ConflictException ex = assertThrows(ConflictException.class, () -> verificationService.approve(101L, review));
        assertEquals("ACCOUNT_NOT_ELIGIBLE", ex.getCode());
        verify(accountRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Duyệt đơn thất bại khi Person đã liên kết với tài khoản khác")
    void testApprove_PersonAlreadyLinked() {
        UserAccount targetAccount = new UserAccount("user1", "pass", AccountStatus.PENDING_VERIFICATION);
        targetAccount.setId(5L);

        UserAccount otherAccount = new UserAccount("other_user", "pass", AccountStatus.ACTIVE);
        otherAccount.setId(99L);

        UserAccount adminAccount = new UserAccount("admin", "pass", AccountStatus.ACTIVE);
        adminAccount.setId(1L);

        Person person = new Person("Trần Văn B");
        person.setId(20L);

        AccountVerificationRequest request = new AccountVerificationRequest(targetAccount, "Trần Văn B", "B-0502");
        request.setId(101L);

        when(verificationRepository.findByIdWithLock(101L)).thenReturn(Optional.of(request));
        when(accountRepository.findById(1L)).thenReturn(Optional.of(adminAccount));
        when(personRepository.findById(20L)).thenReturn(Optional.of(person));
        when(accountRepository.findByPersonId(20L)).thenReturn(Optional.of(otherAccount));

        VerificationReviewRequest review = new VerificationReviewRequest(20L, "DOC-1234", "Đã đối chiếu");
        assertThrows(ConflictException.class, () -> verificationService.approve(101L, review));

        verify(refreshTokenRepository, never()).revokeAllByAccountId(anyLong(), anyString(), any(Instant.class));
    }

    @Test
    @DisplayName("ADMIN duyệt đơn thất bại khi race condition liên kết Person gây DataIntegrityViolationException")
    void testApprove_ConcurrentPersonLink_ThrowsConflictException() {
        UserAccount targetAccount = new UserAccount("user1", "pass", AccountStatus.PENDING_VERIFICATION);
        targetAccount.setId(5L);
        targetAccount.setCredentialsVersion(0L);

        UserAccount adminAccount = new UserAccount("admin", "pass", AccountStatus.ACTIVE);
        adminAccount.setId(1L);

        Person person = new Person("Trần Văn B");
        person.setId(20L);

        AccountVerificationRequest request = new AccountVerificationRequest(targetAccount, "Trần Văn B", "B-0502");
        request.setId(101L);

        when(verificationRepository.findByIdWithLock(101L)).thenReturn(Optional.of(request));
        when(accountRepository.findById(1L)).thenReturn(Optional.of(adminAccount));
        when(personRepository.findById(20L)).thenReturn(Optional.of(person));
        when(accountRepository.findByPersonId(20L)).thenReturn(Optional.empty());
        when(appRoleRepository.findByRoleCode(RoleCode.USER))
                .thenReturn(Optional.of(new AppRole(RoleCode.USER, "Cư dân")));
        when(verificationRepository.save(any(AccountVerificationRequest.class))).thenReturn(request);
        when(accountRepository.saveAndFlush(any(UserAccount.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'uq_account_person'"));

        VerificationReviewRequest review = new VerificationReviewRequest(20L, "DOC-1234", "Đã đối chiếu CCCD và hợp đồng");
        ConflictException ex = assertThrows(ConflictException.class, () -> verificationService.approve(101L, review));
        assertEquals("PERSON_ALREADY_LINKED", ex.getCode());
    }

    @Test
    @DisplayName("ADMIN từ chối đơn với lý do tối đa 255 ký tự vẫn cắt gọn AuditLog an toàn <= 255")
    void testReject_SuccessAndLongReasonTruncatedInAuditLog() {
        UserAccount targetAccount = new UserAccount("user1", "pass", AccountStatus.PENDING_VERIFICATION);
        targetAccount.setId(5L);

        UserAccount adminAccount = new UserAccount("admin", "pass", AccountStatus.ACTIVE);
        adminAccount.setId(1L);

        AccountVerificationRequest request = new AccountVerificationRequest(targetAccount, "Trần Văn B", "B-0502");
        request.setId(101L);

        when(verificationRepository.findByIdWithLock(101L)).thenReturn(Optional.of(request));
        when(accountRepository.findById(1L)).thenReturn(Optional.of(adminAccount));
        when(verificationRepository.save(any(AccountVerificationRequest.class))).thenReturn(request);

        String maxReason = "R".repeat(255);
        VerificationReviewRequest review = new VerificationReviewRequest(null, null, maxReason);
        VerificationRequestResponse response = verificationService.reject(101L, review);

        assertNotNull(response);
        assertEquals(VerificationStatus.REJECTED, request.getStatus());
        assertEquals(maxReason, request.getReviewReason());
        assertNull(request.getMatchedPerson());

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(auditCaptor.capture());
        assertTrue(auditCaptor.getValue().getReason().length() <= 255);
    }
}
