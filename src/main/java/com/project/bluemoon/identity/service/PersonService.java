package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.PersonSummary;
import com.project.bluemoon.identity.dto.request.CreatePersonRequest;
import com.project.bluemoon.identity.dto.request.UpdatePersonRequest;
import com.project.bluemoon.identity.dto.response.PersonResponse;
import com.project.bluemoon.identity.entity.AuditLog;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

@Service
public class PersonService {

    private final PersonRepository personRepository;
    private final UserAccountRepository accountRepository;
    private final AuditLogRepository auditLogRepository;

    public PersonService(PersonRepository personRepository,
                         UserAccountRepository accountRepository,
                         AuditLogRepository auditLogRepository) {
        this.personRepository = personRepository;
        this.accountRepository = accountRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public PersonResponse createPerson(CreatePersonRequest request, Long actorAccountId) {
        String identityNumber = StringUtils.hasText(request.getIdentityNumber())
                ? request.getIdentityNumber().trim()
                : null;

        if (identityNumber != null && personRepository.existsByIdentityNumber(identityNumber)) {
            throw new ConflictException("IDENTITY_NUMBER_EXISTS",
                    "Số giấy tờ định danh đã tồn tại");
        }

        Person person = new Person();
        person.setFullName(request.getFullName().trim());
        person.setDateOfBirth(request.getDateOfBirth());
        person.setGender(request.getGender());
        person.setIdentityNumber(identityNumber);
        person.setPhoneNumber(StringUtils.hasText(request.getPhoneNumber()) ? request.getPhoneNumber().trim() : null);
        person.setEmail(StringUtils.hasText(request.getEmail()) ? request.getEmail().trim() : null);
        person.setCreatedAt(Instant.now());

        Person saved;
        try {
            saved = personRepository.saveAndFlush(person);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("IDENTITY_NUMBER_EXISTS",
                    "Số giấy tờ định danh đã tồn tại");
        }

        recordAudit(actorAccountId, "CREATE_PERSON", saved.getId(), "Tạo mới hồ sơ người: " + saved.getFullName());

        return mapToResponse(saved);
    }

    @Transactional
    public PersonResponse updatePerson(Long personId, UpdatePersonRequest request, Long actorAccountId) {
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

        recordAudit(actorAccountId, "UPDATE_PERSON", saved.getId(), "Cập nhật hồ sơ người: " + saved.getFullName());

        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public boolean existsById(Long personId) {
        if (personId == null || personId <= 0) {
            return false;
        }
        return personRepository.existsById(personId);
    }

    @Transactional(readOnly = true)
    public void requireExists(Long personId) {
        if (!existsById(personId)) {
            throw new ResourceNotFoundException("Hồ sơ cư dân", "id", personId);
        }
    }

    @Transactional(readOnly = true)
    public PersonSummary getSummary(long personId) {
        if (personId <= 0) {
            throw new ResourceNotFoundException("Hồ sơ cư dân", "id", personId);
        }
        Person person = personRepository.findById(personId)
                .orElseThrow(() -> new ResourceNotFoundException("Hồ sơ cư dân", "id", personId));
        return new PersonSummary(person.getId(), person.getFullName());
    }

    @Transactional(readOnly = true)
    public Map<Long, PersonSummary> findSummariesByIds(Collection<Long> personIds) {
        if (personIds == null || personIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> normalizedIds = new LinkedHashSet<>();
        for (Long id : personIds) {
            if (id != null && id > 0) {
                normalizedIds.add(id);
            }
        }
        if (normalizedIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, PersonSummary> summaries = new LinkedHashMap<>();
        for (Person person : personRepository.findAllById(normalizedIds)) {
            summaries.put(person.getId(), new PersonSummary(person.getId(), person.getFullName()));
        }
        return Map.copyOf(summaries);
    }

    @Transactional(readOnly = true)
    public PersonResponse getPerson(Long personId) {
        Person person = personRepository.findById(personId)
                .orElseThrow(() -> new ResourceNotFoundException("Hồ sơ cư dân", "id", personId));
        return mapToResponse(person);
    }

    @Transactional(readOnly = true)
    public PageResponse<PersonResponse> searchPersons(String fullName, String identityNumber, int page, int size) {
        Pageable pageable = IdentityPageRequests.of(page, size, Sort.by(Sort.Direction.ASC, "id"));
        Page<Person> result;
        if (StringUtils.hasText(fullName) && StringUtils.hasText(identityNumber)) {
            result = personRepository.findByFullNameContainingIgnoreCaseAndIdentityNumberContaining(
                    fullName.trim(), identityNumber.trim(), pageable);
        } else if (StringUtils.hasText(fullName)) {
            result = personRepository.findByFullNameContainingIgnoreCase(fullName.trim(), pageable);
        } else if (StringUtils.hasText(identityNumber)) {
            result = personRepository.findByIdentityNumber(identityNumber.trim(), pageable);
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

    private void recordAudit(Long actorAccountId, String action, Long entityId, String reason) {
        UserAccount actor = actorAccountId != null
                ? accountRepository.findById(actorAccountId).orElse(null)
                : null;
        AuditLog audit = new AuditLog(actor, action, "PERSON", entityId, reason);
        auditLogRepository.save(audit);
    }
}
