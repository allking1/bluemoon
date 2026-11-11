package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.request.CreatePersonRequest;
import com.project.bluemoon.identity.dto.request.UpdatePersonRequest;
import com.project.bluemoon.identity.dto.response.PersonResponse;
import com.project.bluemoon.identity.entity.Gender;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PersonServiceTest {

    @Mock
    private PersonRepository personRepository;

    @Mock
    private UserAccountRepository accountRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    private PersonService personService;

    @BeforeEach
    void setUp() {
        personService = new PersonService(personRepository, accountRepository, auditLogRepository);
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

        when(personRepository.save(any(Person.class))).thenReturn(saved);

        PersonResponse response = personService.createPerson(request, 1L);

        assertNotNull(response);
        assertEquals(50L, response.getId());
        assertEquals("Lê Thị C", response.getFullName());
        assertEquals("012345678901", response.getIdentityNumber());
        verify(auditLogRepository).save(any());
    }

    @Test
    @DisplayName("Tạo hồ sơ thất bại khi số giấy tờ định danh đã tồn tại")
    void testCreatePerson_DuplicateIdentityNumber() {
        CreatePersonRequest request = new CreatePersonRequest(
                "Lê Thị C", null, null, "012345678901", null, null
        );
        when(personRepository.existsByIdentityNumber("012345678901")).thenReturn(true);

        assertThrows(ConflictException.class, () -> personService.createPerson(request, 1L));
        verify(personRepository, never()).save(any(Person.class));
    }

    @Test
    @DisplayName("Cập nhật hồ sơ Person thành công")
    void testUpdatePerson_Success() {
        Person person = new Person("Nguyễn Văn D");
        person.setId(60L);
        person.setIdentityNumber("111111111111");
        person.setVersion(0L);

        when(personRepository.findById(60L)).thenReturn(Optional.of(person));
        when(personRepository.save(any(Person.class))).thenReturn(person);

        UpdatePersonRequest request = new UpdatePersonRequest(
                "Nguyễn Văn D Đã Đổi Tên", LocalDate.of(1985, 1, 1), Gender.MALE,
                "111111111111", "0987654321", "d@example.com", 0L
        );

        PersonResponse response = personService.updatePerson(60L, request, 1L);

        assertNotNull(response);
        assertEquals("Nguyễn Văn D Đã Đổi Tên", person.getFullName());
        verify(personRepository).save(person);
        verify(auditLogRepository).save(any());
    }

    @Test
    @DisplayName("Tìm Person không tồn tại ném ResourceNotFoundException")
    void testGetPerson_NotFound() {
        when(personRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> personService.getPerson(999L));
    }
}
