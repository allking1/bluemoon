package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.request.CreatePersonRequest;
import com.project.bluemoon.identity.dto.request.UpdatePersonRequest;
import com.project.bluemoon.identity.dto.response.PersonResponse;
import com.project.bluemoon.identity.entity.Gender;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.api.PageResponse;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PersonServiceTest {

    // 2026-12-19 12:00:00 +07:00
    private static final Instant FIXED_NOW = Instant.parse("2026-12-19T05:00:00Z");

    @Mock
    private PersonRepository personRepository;

    @Mock
    private UserAccountRepository accountRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private CurrentAccount currentAccount;

    private PersonService personService;

    @BeforeEach
    void setUp() {
        lenient().when(currentAccount.requireActive("MANAGER", "ADMIN")).thenReturn(1L);
        lenient().when(currentAccount.requireActive("MANAGER", "ADMIN", "ACCOUNTANT")).thenReturn(1L);
        personService = new PersonService(
                personRepository,
                accountRepository,
                auditLogRepository,
                currentAccount,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    @DisplayName("Tạo hồ sơ Person mới thành công")
    void testCreatePerson_Success() {
        CreatePersonRequest request = new CreatePersonRequest(
                "Lê Thị C", LocalDate.of(1990, 5, 12), Gender.FEMALE,
                "012345678901", "0901234567", "lethic@example.com"
        );

        when(personRepository.existsByIdentityNumber("012345678901")).thenReturn(false);

        Person saved = new Person("Lê Thị C");
        saved.setId(50L);
        saved.setDateOfBirth(request.getDateOfBirth());
        saved.setGender(request.getGender());
        saved.setIdentityNumber("012345678901");
        saved.setPhoneNumber("0901234567");
        saved.setEmail("lethic@example.com");

        when(personRepository.saveAndFlush(any(Person.class))).thenReturn(saved);

        PersonResponse response = personService.createPerson(request);

        assertNotNull(response);
        assertEquals(50L, response.getId());
        assertEquals("Lê Thị C", response.getFullName());
        assertEquals("012345678901", response.getIdentityNumber());
        verify(currentAccount).requireActive("MANAGER", "ADMIN");
        verify(auditLogRepository).save(any());
    }

    @Test
    @DisplayName("Tạo và cập nhật Person thất bại khi dateOfBirth ở tương lai theo Asia/Ho_Chi_Minh")
    void testDateOfBirthInFuture_ThrowsBusinessException() {
        LocalDate tomorrow = LocalDate.of(2026, 12, 20);
        CreatePersonRequest createReq = new CreatePersonRequest(
                "Em Bé Tương Lai", tomorrow, Gender.MALE, null, null, null
        );
        BusinessException createEx = assertThrows(BusinessException.class,
                () -> personService.createPerson(createReq));
        assertEquals("INVALID_DATE_OF_BIRTH", createEx.getCode());

        UpdatePersonRequest updateReq = new UpdatePersonRequest(
                "Em Bé Tương Lai", tomorrow, Gender.MALE, null, null, null, 0L
        );
        BusinessException updateEx = assertThrows(BusinessException.class,
                () -> personService.updatePerson(60L, updateReq));
        assertEquals("INVALID_DATE_OF_BIRTH", updateEx.getCode());
    }

    @Test
    @DisplayName("Tạo hồ sơ thất bại khi số giấy tờ định danh đã tồn tại")
    void testCreatePerson_DuplicateIdentityNumber() {
        CreatePersonRequest request = new CreatePersonRequest(
                "Lê Thị C", null, null, "012345678901", null, null
        );
        when(personRepository.existsByIdentityNumber("012345678901")).thenReturn(true);

        assertThrows(ConflictException.class, () -> personService.createPerson(request));
        verify(personRepository, never()).save(any(Person.class));
    }

    @Test
    @DisplayName("Tạo hồ sơ thất bại khi race condition gây DataIntegrityViolationException")
    void testCreatePerson_ConcurrentDuplicateIdentityNumber_ThrowsConflictException() {
        CreatePersonRequest request = new CreatePersonRequest(
                "Lê Thị C", LocalDate.of(1990, 5, 12), Gender.FEMALE,
                "012345678901", "0901234567", "lethic@example.com"
        );

        when(personRepository.existsByIdentityNumber("012345678901")).thenReturn(false);
        when(personRepository.saveAndFlush(any(Person.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'uq_person_identity'"));

        ConflictException ex = assertThrows(ConflictException.class, () -> personService.createPerson(request));
        assertEquals("IDENTITY_NUMBER_EXISTS", ex.getCode());
    }

    @Test
    @DisplayName("Cập nhật hồ sơ Person thành công")
    void testUpdatePerson_Success() {
        Person person = new Person("Nguyễn Văn D");
        person.setId(60L);
        person.setIdentityNumber("111111111111");
        person.setVersion(0L);

        when(personRepository.findById(60L)).thenReturn(Optional.of(person));
        when(personRepository.saveAndFlush(any(Person.class))).thenReturn(person);

        UpdatePersonRequest request = new UpdatePersonRequest(
                "Nguyễn Văn D Đã Đổi Tên", LocalDate.of(1985, 1, 1), Gender.MALE,
                "111111111111", "0987654321", "d@example.com", 0L
        );

        PersonResponse response = personService.updatePerson(60L, request);

        assertNotNull(response);
        assertEquals("Nguyễn Văn D Đã Đổi Tên", person.getFullName());
        verify(personRepository).saveAndFlush(person);
        verify(auditLogRepository).save(any());
    }

    @Test
    @DisplayName("Cập nhật hồ sơ thất bại khi version không khớp (PERSON_VERSION_CONFLICT)")
    void testUpdatePerson_VersionConflict_ThrowsConflictException() {
        Person person = new Person("Nguyễn Văn D");
        person.setId(60L);
        person.setVersion(2L);

        when(personRepository.findById(60L)).thenReturn(Optional.of(person));

        UpdatePersonRequest request = new UpdatePersonRequest(
                "Nguyễn Văn D Đã Đổi Tên", LocalDate.of(1985, 1, 1), Gender.MALE,
                "111111111111", "0987654321", "d@example.com", 1L
        );

        ConflictException ex = assertThrows(ConflictException.class, () -> personService.updatePerson(60L, request));
        assertEquals("PERSON_VERSION_CONFLICT", ex.getCode());
        verify(personRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Cập nhật hồ sơ thất bại khi race condition gây DataIntegrityViolationException")
    void testUpdatePerson_ConcurrentDuplicateIdentityNumber_ThrowsConflictException() {
        Person person = new Person("Nguyễn Văn D");
        person.setId(60L);
        person.setIdentityNumber("111111111111");

        when(personRepository.findById(60L)).thenReturn(Optional.of(person));
        when(personRepository.existsByIdentityNumber("222222222222")).thenReturn(false);
        when(personRepository.saveAndFlush(any(Person.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry for key 'uq_person_identity'"));

        UpdatePersonRequest request = new UpdatePersonRequest(
                "Nguyễn Văn D", null, null, "222222222222", null, null, 0L
        );

        ConflictException ex = assertThrows(ConflictException.class, () -> personService.updatePerson(60L, request));
        assertEquals("IDENTITY_NUMBER_EXISTS", ex.getCode());
    }

    @Test
    @DisplayName("Tìm Person không tồn tại ném ResourceNotFoundException")
    void testGetPerson_NotFound() {
        when(personRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> personService.getPerson(999L));
        verify(currentAccount).requireActive("MANAGER", "ADMIN", "ACCOUNTANT");
    }

    @Test
    @DisplayName("Tra cứu Person theo cả fullName và identityNumber")
    void testSearchPersons_BothFullNameAndIdentityNumber() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "id"));
        Person person = new Person("Nguyễn Văn A");
        person.setId(1L);
        person.setIdentityNumber("079195000123");
        when(personRepository.findByFullNameContainingIgnoreCaseAndIdentityNumberContaining("Nguyễn", "079", pageable))
                .thenReturn(new PageImpl<>(List.of(person), pageable, 1));

        PageResponse<PersonResponse> result = personService.searchPersons(" Nguyễn ", " 079 ", 0, 10);

        assertNotNull(result);
        assertEquals(1, result.totalElements());
        assertEquals("Nguyễn Văn A", result.items().get(0).getFullName());
        verify(personRepository).findByFullNameContainingIgnoreCaseAndIdentityNumberContaining("Nguyễn", "079", pageable);
    }

    @Test
    @DisplayName("Tra cứu Person chỉ theo fullName")
    void testSearchPersons_FullNameOnly() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "id"));
        Person person = new Person("Trần Thị B");
        person.setId(2L);
        when(personRepository.findByFullNameContainingIgnoreCase("Trần", pageable))
                .thenReturn(new PageImpl<>(List.of(person), pageable, 1));

        PageResponse<PersonResponse> result = personService.searchPersons(" Trần ", null, 0, 10);

        assertNotNull(result);
        assertEquals(1, result.totalElements());
        assertEquals("Trần Thị B", result.items().get(0).getFullName());
        verify(personRepository).findByFullNameContainingIgnoreCase("Trần", pageable);
    }

    @Test
    @DisplayName("Tra cứu Person chỉ theo identityNumber hỗ trợ khớp chứa chuỗi (prefix/substring)")
    void testSearchPersons_IdentityNumberOnly() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "id"));
        Person person = new Person("Lê Văn C");
        person.setId(3L);
        person.setIdentityNumber("079195000999");
        when(personRepository.findByIdentityNumberContaining("079195", pageable))
                .thenReturn(new PageImpl<>(List.of(person), pageable, 1));

        PageResponse<PersonResponse> result = personService.searchPersons(null, " 079195 ", 0, 10);

        assertNotNull(result);
        assertEquals(1, result.totalElements());
        assertEquals("079195000999", result.items().get(0).getIdentityNumber());
        verify(personRepository).findByIdentityNumberContaining("079195", pageable);
        verify(personRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    @DisplayName("Tra cứu Person không truyền tham số trả về tất cả")
    void testSearchPersons_NeitherProvided_ReturnsAll() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "id"));
        Person person = new Person("Phạm Văn D");
        person.setId(4L);
        when(personRepository.findAll(pageable))
                .thenReturn(new PageImpl<>(List.of(person), pageable, 1));

        PageResponse<PersonResponse> result = personService.searchPersons(null, "   ", 0, 10);

        assertNotNull(result);
        assertEquals(1, result.totalElements());
        verify(personRepository).findAll(pageable);
    }

    @Test
    @DisplayName("Tra cứu Person với tham số phân trang không hợp lệ ném BusinessException INVALID_PAGE")
    void testSearchPersons_InvalidPagination_ThrowsBusinessException() {
        BusinessException exNeg = assertThrows(BusinessException.class,
                () -> personService.searchPersons(null, null, -1, 20));
        assertEquals("INVALID_PAGE", exNeg.getCode());

        BusinessException exSize = assertThrows(BusinessException.class,
                () -> personService.searchPersons(null, null, 0, 101));
        assertEquals("INVALID_PAGE", exSize.getCode());
    }
}
