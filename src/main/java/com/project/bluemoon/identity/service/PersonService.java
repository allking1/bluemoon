package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.request.CreatePersonRequest;
import com.project.bluemoon.identity.dto.request.UpdatePersonRequest;
import com.project.bluemoon.identity.dto.response.PersonResponse;
import com.project.bluemoon.identity.entity.AuditLog;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import com.project.bluemoon.shared.time.TimeConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

@Service
public class PersonService {

    private static final String[] WRITE_ROLES = {"MANAGER", "ADMIN"};
    private static final String[] READ_ROLES = {"MANAGER", "ADMIN", "ACCOUNTANT"};

    private final PersonRepository personRepository;
    private final UserAccountRepository accountRepository;
    private final AuditLogRepository auditLogRepository;
    private final CurrentAccount currentAccount;
    private final Clock clock;

    @Autowired
    public PersonService(PersonRepository personRepository,
                         UserAccountRepository accountRepository,
                         AuditLogRepository auditLogRepository,
                         CurrentAccount currentAccount,
                         Clock clock) {
        this.personRepository = personRepository;
        this.accountRepository = accountRepository;
        this.auditLogRepository = auditLogRepository;
        this.currentAccount = currentAccount;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Transactional
    public PersonResponse createPerson(CreatePersonRequest request) {
        long actorAccountId = currentAccount.requireActive(WRITE_ROLES);
        validateDateOfBirth(request.getDateOfBirth());

        String identityNumber = StringUtils.hasText(request.getIdentityNumber())
                ? request.getIdentityNumber().trim()
                : null;

        if (identityNumber != null && personRepository.existsByIdentityNumber(identityNumber)) {
            throw new ConflictException("IDENTITY_NUMBER_EXISTS",
                    "Số giấy tờ định danh đã tồn tại");
        }

        Instant now = Instant.now(clock);
        Person person = new Person();
        person.setFullName(request.getFullName().trim());
        person.setDateOfBirth(request.getDateOfBirth());
        person.setGender(request.getGender());
        person.setIdentityNumber(identityNumber);
        person.setPhoneNumber(StringUtils.hasText(request.getPhoneNumber()) ? request.getPhoneNumber().trim() : null);
        person.setEmail(StringUtils.hasText(request.getEmail()) ? request.getEmail().trim() : null);
        person.setCreatedAt(now);

        Person saved;
        try {
            saved = personRepository.saveAndFlush(person);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("IDENTITY_NUMBER_EXISTS",
                    "Số giấy tờ định danh đã tồn tại");
        }

        recordAudit(actorAccountId, "CREATE_PERSON", saved.getId(), "Tạo mới hồ sơ người: " + saved.getFullName(), now);

        return mapToResponse(saved);
    }

    @Transactional
    public PersonResponse updatePerson(Long personId, UpdatePersonRequest request) {
        long actorAccountId = currentAccount.requireActive(WRITE_ROLES);
        validateDateOfBirth(request.getDateOfBirth());

        Person person = personRepository.findById(personId)
                .orElseThrow(() -> new ResourceNotFoundException("Hồ sơ cư dân", "id", personId));

        if (!person.getVersion().equals(request.getVersion())) {
            throw new ConflictException("PERSON_VERSION_CONFLICT",
                    "Dữ liệu đã bị thay đổi bởi người khác. Vui lòng tải lại và thử lại");
        }

        String newIdentityNumber = StringUtils.hasText(request.getIdentityNumber())
                ? request.getIdentityNumber().trim()
                : null;

        if (newIdentityNumber != null && !newIdentityNumber.equals(person.getIdentityNumber())) {
            if (personRepository.existsByIdentityNumber(newIdentityNumber)) {
                throw new ConflictException("IDENTITY_NUMBER_EXISTS",
                        "Số giấy tờ định danh đã tồn tại");
            }
        }

        person.setFullName(request.getFullName().trim());
        person.setDateOfBirth(request.getDateOfBirth());
        person.setGender(request.getGender());
        person.setIdentityNumber(newIdentityNumber);
        person.setPhoneNumber(StringUtils.hasText(request.getPhoneNumber()) ? request.getPhoneNumber().trim() : null);
        person.setEmail(StringUtils.hasText(request.getEmail()) ? request.getEmail().trim() : null);

        Person saved;
        try {
            saved = personRepository.saveAndFlush(person);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("IDENTITY_NUMBER_EXISTS",
                    "Số giấy tờ định danh đã tồn tại");
        }

        recordAudit(actorAccountId, "UPDATE_PERSON", saved.getId(),
                "Cập nhật hồ sơ người: " + saved.getFullName(), Instant.now(clock));

        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public PersonResponse getPerson(Long personId) {
        currentAccount.requireActive(READ_ROLES);
        Person person = personRepository.findById(personId)
                .orElseThrow(() -> new ResourceNotFoundException("Hồ sơ cư dân", "id", personId));
        return mapToResponse(person);
    }

    @Transactional(readOnly = true)
    public PageResponse<PersonResponse> searchPersons(String fullName, String identityNumber, int page, int size) {
        currentAccount.requireActive(READ_ROLES);
        Pageable pageable = IdentityPageRequests.of(page, size, Sort.by(Sort.Direction.ASC, "id"));
        Page<Person> result;
        if (StringUtils.hasText(fullName) && StringUtils.hasText(identityNumber)) {
            result = personRepository.findByFullNameContainingIgnoreCaseAndIdentityNumberContaining(
                    fullName.trim(), identityNumber.trim(), pageable);
        } else if (StringUtils.hasText(fullName)) {
            result = personRepository.findByFullNameContainingIgnoreCase(fullName.trim(), pageable);
        } else if (StringUtils.hasText(identityNumber)) {
            result = personRepository.findByIdentityNumberContaining(identityNumber.trim(), pageable);
        } else {
            result = personRepository.findAll(pageable);
        }
        return PageResponse.from(result, this::mapToResponse);
    }

    public PersonResponse mapToResponse(Person person) {
        return new PersonResponse(
                person.getId(),
                person.getFullName(),
                person.getDateOfBirth(),
                person.getGender(),
                person.getIdentityNumber(),
                person.getPhoneNumber(),
                person.getEmail(),
                person.getVersion(),
                person.getCreatedAt()
        );
    }

    private void validateDateOfBirth(LocalDate dateOfBirth) {
        if (dateOfBirth == null) {
            return;
        }
        LocalDate today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));
        if (dateOfBirth.isAfter(today)) {
            throw new BusinessException("INVALID_DATE_OF_BIRTH", "Ngày sinh không được ở tương lai");
        }
    }

    private void recordAudit(Long actorAccountId, String action, Long entityId, String reason, Instant occurredAt) {
        UserAccount actor = actorAccountId != null
                ? accountRepository.findById(actorAccountId).orElse(null)
                : null;
        AuditLog audit = new AuditLog(actor, action, "PERSON", entityId, reason, occurredAt);
        auditLogRepository.save(audit);
    }
}
