package com.project.bluemoon.identity.api;

import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.service.PersonDirectoryService;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PersonDirectoryTest {

    @Mock
    private PersonRepository personRepository;

    private PersonDirectory personDirectory;

    @BeforeEach
    void setUp() {
        PersonDirectoryService service = new PersonDirectoryService(personRepository);
        personDirectory = new PersonDirectoryImpl(service);
    }

    @Test
    @DisplayName("existsById trả về true/false đúng và bỏ qua ID null/không dương")
    void testExistsById() {
        when(personRepository.existsById(15L)).thenReturn(true);
        when(personRepository.existsById(20L)).thenReturn(false);

        assertTrue(personDirectory.existsById(15L));
        assertFalse(personDirectory.existsById(20L));
        assertFalse(personDirectory.existsById(null));
        assertFalse(personDirectory.existsById(0L));
        assertFalse(personDirectory.existsById(-1L));

        verify(personRepository, times(2)).existsById(any());
    }

    @Test
    @DisplayName("requireExists thành công khi tồn tại và ném ResourceNotFoundException khi không tồn tại hoặc ID <= 0")
    void testRequireExists() {
        when(personRepository.existsById(10L)).thenReturn(true);
        when(personRepository.existsById(99L)).thenReturn(false);

        assertDoesNotThrow(() -> personDirectory.requireExists(10L));
        assertThrows(ResourceNotFoundException.class, () -> personDirectory.requireExists(99L));
        assertThrows(ResourceNotFoundException.class, () -> personDirectory.requireExists(null));
        assertThrows(ResourceNotFoundException.class, () -> personDirectory.requireExists(0L));
    }

    @Test
    @DisplayName("getSummary trả về PersonSummary khi tồn tại và ném 404 khi không tồn tại")
    void testGetSummary() {
        Person person = new Person("Nguyễn Văn A");
        person.setId(10L);
        when(personRepository.findById(10L)).thenReturn(Optional.of(person));
        when(personRepository.findById(99L)).thenReturn(Optional.empty());

        PersonSummary summary = personDirectory.getSummary(10L);
        assertEquals(new PersonSummary(10L, "Nguyễn Văn A"), summary);

        assertThrows(ResourceNotFoundException.class, () -> personDirectory.getSummary(99L));
        assertThrows(ResourceNotFoundException.class, () -> personDirectory.getSummary(0L));
    }

    @Test
    @DisplayName("findSummariesByIds lọc ID hợp lệ và trả về map theo các ID tìm thấy")
    void testFindSummariesByIds() {
        Person p1 = new Person("Nguyễn Văn A");
        p1.setId(1L);
        Person p2 = new Person("Trần Thị B");
        p2.setId(2L);
        when(personRepository.findAllById(any())).thenReturn(List.of(p1, p2));

        Map<Long, PersonSummary> result = personDirectory.findSummariesByIds(
                Arrays.asList(1L, 2L, 999L, null, 0L, -3L, 1L));

        assertEquals(2, result.size());
        assertEquals(new PersonSummary(1L, "Nguyễn Văn A"), result.get(1L));
        assertEquals(new PersonSummary(2L, "Trần Thị B"), result.get(2L));
        assertFalse(result.containsKey(999L));

        assertTrue(personDirectory.findSummariesByIds(null).isEmpty());
        assertTrue(personDirectory.findSummariesByIds(List.of()).isEmpty());
        assertTrue(personDirectory.findSummariesByIds(Arrays.asList(null, 0L, -10L)).isEmpty());
    }
}
