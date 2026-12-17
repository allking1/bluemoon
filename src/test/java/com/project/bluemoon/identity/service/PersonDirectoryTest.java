package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.api.PersonSummary;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PersonDirectoryTest {

    @Mock
    private PersonService personService;

    private PersonDirectory personDirectory;

    @BeforeEach
    void setUp() {
        personDirectory = new PersonDirectoryImpl(personService);
    }

    @Test
    @DisplayName("requireExists ủy quyền tới PersonService thành công")
    void testRequireExists_Success() {
        doNothing().when(personService).requireExists(10L);

        assertDoesNotThrow(() -> personDirectory.requireExists(10L));
        verify(personService).requireExists(10L);
    }

    @Test
    @DisplayName("requireExists ném ResourceNotFoundException khi PersonService ném ngoại lệ")
    void testRequireExists_NotFound() {
        doThrow(new ResourceNotFoundException("Hồ sơ cư dân", "id", 99L))
                .when(personService).requireExists(99L);

        assertThrows(ResourceNotFoundException.class, () -> personDirectory.requireExists(99L));
        verify(personService).requireExists(99L);
    }

    @Test
    @DisplayName("existsById ủy quyền tới PersonService và trả về kết quả")
    void testExistsById_DelegatesToPersonService() {
        when(personService.existsById(15L)).thenReturn(true);
        when(personService.existsById(20L)).thenReturn(false);

        assertTrue(personDirectory.existsById(15L));
        assertFalse(personDirectory.existsById(20L));

        verify(personService).existsById(15L);
        verify(personService).existsById(20L);
    }

    @Test
    @DisplayName("getSummary ủy quyền tới PersonService và trả về PersonSummary")
    void testGetSummary_DelegatesToPersonService() {
        PersonSummary summary = new PersonSummary(10L, "Nguyễn Văn A");
        when(personService.getSummary(10L)).thenReturn(summary);

        PersonSummary result = personDirectory.getSummary(10L);

        assertEquals(summary, result);
        verify(personService).getSummary(10L);
    }

    @Test
    @DisplayName("findSummariesByIds ủy quyền tới PersonService và trả về map theo ID")
    void testFindSummariesByIds_DelegatesToPersonService() {
        List<Long> ids = List.of(10L, 20L);
        Map<Long, PersonSummary> expected = Map.of(10L, new PersonSummary(10L, "Nguyễn Văn A"));
        when(personService.findSummariesByIds(ids)).thenReturn(expected);

        Map<Long, PersonSummary> result = personDirectory.findSummariesByIds(ids);

        assertEquals(expected, result);
        verify(personService).findSummariesByIds(ids);
    }
}
