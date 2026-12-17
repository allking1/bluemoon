package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.VerificationApprovedEvent;
import com.project.bluemoon.identity.api.VerificationSubmittedEvent;
import com.project.bluemoon.identity.dto.request.VerificationReviewRequest;
import com.project.bluemoon.identity.dto.request.VerificationSubmitRequest;
import com.project.bluemoon.identity.dto.response.PersonSummaryResponse;
import com.project.bluemoon.identity.dto.response.VerificationRequestResponse;
import com.project.bluemoon.identity.entity.*;
import com.project.bluemoon.identity.repository.*;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class VerificationService {

    private final AccountVerificationRequestRepository verificationRepository;
    private final UserAccountRepository accountRepository;
    private final PersonRepository personRepository;
    private final AppRoleRepository appRoleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditLogRepository auditLogRepository;
    private final ApplicationEventPublisher eventPublisher;

    public VerificationService(AccountVerificationRequestRepository verificationRepository,
                               UserAccountRepository accountRepository,
                               PersonRepository personRepository,
                               AppRoleRepository appRoleRepository,
                               RefreshTokenRepository refreshTokenRepository,
                               AuditLogRepository auditLogRepository) {
        this(verificationRepository, accountRepository, personRepository, appRoleRepository,
                refreshTokenRepository, auditLogRepository, null);
    }

    @Autowired
    public VerificationService(AccountVerificationRequestRepository verificationRepository,
                               UserAccountRepository accountRepository,
                               PersonRepository personRepository,
                               AppRoleRepository appRoleRepository,
                               RefreshTokenRepository refreshTokenRepository,
                               AuditLogRepository auditLogRepository,
                               ApplicationEventPublisher eventPublisher) {
        this.verificationRepository = verificationRepository;
        this.accountRepository = accountRepository;
        this.personRepository = personRepository;
        this.appRoleRepository = appRoleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.auditLogRepository = auditLogRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public VerificationRequestResponse submitRequest(Long accountId, VerificationSubmitRequest request) {
        UserAccount account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản", "id", accountId));

        if (account.getStatus() != AccountStatus.PENDING_VERIFICATION) {
            throw new ConflictException("ACCOUNT_NOT_ELIGIBLE",
                    "Chỉ tài khoản ở trạng thái chờ xác minh mới có thể gửi yêu cầu xác minh");
        }

        if (verificationRepository.existsByAccountIdAndStatus(accountId, VerificationStatus.PENDING)) {
            throw new ConflictException("PENDING_REQUEST_EXISTS", "Tài khoản đã có một yêu cầu xác minh đang chờ duyệt");
        }

        String unitCode = StringUtils.hasText(request.getClaimedUnitCode())
                ? request.getClaimedUnitCode().trim()
                : null;

        AccountVerificationRequest verificationRequest = new AccountVerificationRequest(
                account,
                request.getClaimedFullName().trim(),
                unitCode
        );
        verificationRequest.setSubmittedAt(Instant.now());

        AccountVerificationRequest saved;
        try {
            saved = verificationRepository.saveAndFlush(verificationRequest);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("PENDING_REQUEST_EXISTS", "Tài khoản đã có một yêu cầu xác minh đang chờ duyệt");
        }

        AuditLog audit = new AuditLog(account, "SUBMIT_VERIFICATION", "ACCOUNT_VERIFICATION_REQUEST",
                saved.getId(), "Gửi yêu cầu xác minh tài khoản", saved.getSubmittedAt());
        auditLogRepository.save(audit);

        if (eventPublisher != null) {
            eventPublisher.publishEvent(new VerificationSubmittedEvent(
                    saved.getId(), account.getId(), saved.getClaimedFullName()));
        }

        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<VerificationRequestResponse> getMyRequests(Long accountId) {
        return verificationRepository.findByAccountIdOrderBySubmittedAtDesc(accountId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PageResponse<VerificationRequestResponse> getPendingRequests(int page, int size) {
        Pageable pageable = IdentityPageRequests.of(page, size);
        return PageResponse.from(
                verificationRepository.findByStatusOrderBySubmittedAtAsc(VerificationStatus.PENDING, pageable),
                this::mapToResponse
        );
    }

    @Transactional
    public VerificationRequestResponse approve(Long requestId, VerificationReviewRequest reviewRequest, Long adminAccountId) {
        if (reviewRequest.getMatchedPersonId() == null) {
            throw new BusinessException("MISSING_MATCHED_PERSON", "Hồ sơ người được đối chiếu (matchedPersonId) là bắt buộc khi duyệt");
        }
        if (!StringUtils.hasText(reviewRequest.getEvidenceRef())) {
            throw new BusinessException("MISSING_EVIDENCE", "Tham chiếu bằng chứng (evidenceRef) là bắt buộc khi duyệt");
        }
        if (!StringUtils.hasText(reviewRequest.getReviewReason())) {
            throw new BusinessException("MISSING_REASON", "Lý do xét duyệt (reviewReason) là bắt buộc");
        }

        AccountVerificationRequest request = verificationRepository.findByIdWithLock(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Yêu cầu xác minh", "id", requestId));

        if (request.getStatus() != VerificationStatus.PENDING) {
            throw new BusinessException("INVALID_STATUS", "Yêu cầu không ở trạng thái chờ duyệt");
        }

        UserAccount userAccount = request.getAccount();
        if (userAccount.getStatus() != AccountStatus.PENDING_VERIFICATION || userAccount.getPerson() != null) {
            throw new ConflictException("ACCOUNT_NOT_ELIGIBLE",
                    "Tài khoản không ở trạng thái chờ xác minh hoặc đã được liên kết với hồ sơ người");
        }

        UserAccount adminAccount = accountRepository.findById(adminAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản quản trị", "id", adminAccountId));

        Person matchedPerson = personRepository.findById(reviewRequest.getMatchedPersonId())
                .orElseThrow(() -> new ResourceNotFoundException("Hồ sơ cư dân", "id", reviewRequest.getMatchedPersonId()));

        // Check uniqueness: one Person can only be linked to at most one account
        Optional<UserAccount> existingAccount = accountRepository.findByPersonId(matchedPerson.getId());
        if (existingAccount.isPresent() && !existingAccount.get().getId().equals(request.getAccount().getId())) {
            throw new ConflictException("PERSON_ALREADY_LINKED",
                    "Hồ sơ người này đã được liên kết với một tài khoản khác");
        }

        AppRole userRole = appRoleRepository.findByRoleCode(RoleCode.USER)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.USER, "Cư dân")));

        Instant now = Instant.now();

        // 1. Update verification request to APPROVED
        request.setStatus(VerificationStatus.APPROVED);
        request.setMatchedPerson(matchedPerson);
        request.setEvidenceRef(reviewRequest.getEvidenceRef().trim());
        request.setReviewReason(reviewRequest.getReviewReason().trim());
        request.setReviewedAt(now);
        request.setReviewedBy(adminAccount);
        AccountVerificationRequest savedRequest = verificationRepository.save(request);

        // 2. Link person, activate account, assign USER role, increase credentials_version
        userAccount.setPerson(matchedPerson);
        userAccount.setStatus(AccountStatus.ACTIVE);
        userAccount.setCredentialsVersion(userAccount.getCredentialsVersion() + 1);
        userAccount.addRole(userRole, adminAccount);
        try {
            accountRepository.saveAndFlush(userAccount);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("PERSON_ALREADY_LINKED",
                    "Hồ sơ người này đã được liên kết với một tài khoản khác");
        }

        // 3. Revoke any pending tokens so user must re-login under verified context
        refreshTokenRepository.revokeAllByAccountId(userAccount.getId(), "ACCOUNT_APPROVED", now);

        // 4. Record audit log
        AuditLog audit = new AuditLog(adminAccount, "VERIFICATION_APPROVED", "ACCOUNT_VERIFICATION_REQUEST",
                requestId, "Duyệt xác minh tài khoản " + userAccount.getUsername() + " liên kết Person " + matchedPerson.getId(), now);
        auditLogRepository.save(audit);

        if (eventPublisher != null) {
            eventPublisher.publishEvent(new VerificationApprovedEvent(
                    savedRequest.getId(), userAccount.getId()));
        }

        return mapToResponse(savedRequest);
    }

    @Transactional
    public VerificationRequestResponse reject(Long requestId, VerificationReviewRequest reviewRequest, Long adminAccountId) {
        if (!StringUtils.hasText(reviewRequest.getReviewReason())) {
            throw new BusinessException("MISSING_REASON", "Lý do từ chối (reviewReason) là bắt buộc");
        }

        AccountVerificationRequest request = verificationRepository.findByIdWithLock(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Yêu cầu xác minh", "id", requestId));

        if (request.getStatus() != VerificationStatus.PENDING) {
            throw new BusinessException("INVALID_STATUS", "Yêu cầu không ở trạng thái chờ duyệt");
        }

        UserAccount adminAccount = accountRepository.findById(adminAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản quản trị", "id", adminAccountId));

        Instant now = Instant.now();

        request.setStatus(VerificationStatus.REJECTED);
        request.setReviewReason(reviewRequest.getReviewReason().trim());
        if (StringUtils.hasText(reviewRequest.getEvidenceRef())) {
            request.setEvidenceRef(reviewRequest.getEvidenceRef().trim());
        }
        request.setReviewedAt(now);
        request.setReviewedBy(adminAccount);
        AccountVerificationRequest savedRequest = verificationRepository.save(request);

        AuditLog audit = new AuditLog(adminAccount, "VERIFICATION_REJECTED", "ACCOUNT_VERIFICATION_REQUEST",
                requestId, "Từ chối xác minh tài khoản: " + reviewRequest.getReviewReason(), now);
        auditLogRepository.save(audit);

        return mapToResponse(savedRequest);
    }

    private VerificationRequestResponse mapToResponse(AccountVerificationRequest request) {
        PersonSummaryResponse matchedSummary = null;
        if (request.getMatchedPerson() != null) {
            Person p = request.getMatchedPerson();
            matchedSummary = new PersonSummaryResponse(
                    p.getId(),
                    p.getFullName(),
                    p.getIdentityNumber(),
                    p.getPhoneNumber(),
                    p.getEmail()
            );
        }

        Long reviewerId = request.getReviewedBy() != null ? request.getReviewedBy().getId() : null;

        return new VerificationRequestResponse(
                request.getId(),
                request.getAccount().getId(),
                request.getAccount().getUsername(),
                request.getClaimedFullName(),
                request.getClaimedUnitCode(),
                request.getStatus(),
                matchedSummary,
                request.getEvidenceRef(),
                request.getReviewReason(),
                request.getSubmittedAt(),
                request.getReviewedAt(),
                reviewerId
        );
    }
}
