package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.api.PersonDirectory;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PersonDirectoryTest {

    @Mock
    private PersonRepository personRepository;

    private PersonDirectory personDirectory;

    @BeforeEach
    void setUp() {
        personDirectory = new PersonDirectoryImpl(personRepository);
    }

    @Test
    @DisplayName("requireExists thành công khi Person tồn tại trong cơ sở dữ liệu")
    void testRequireExists_Success() {
        when(personRepository.existsById(10L)).thenReturn(true);

        assertDoesNotThrow(() -> personDirectory.requireExists(10L));
        verify(personRepository).existsById(10L);
    }

    @Test
    @DisplayName("requireExists ném ResourceNotFoundException khi Person không tồn tại")
    void testRequireExists_NotFound() {
        when(personRepository.existsById(99L)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> personDirectory.requireExists(99L));
    }

    @Test
    @DisplayName("requireExists ném ResourceNotFoundException khi personId là null hoặc âm")
    void testRequireExists_NullOrNegativeId() {
        assertThrows(ResourceNotFoundException.class, () -> personDirectory.requireExists(null));
        assertThrows(ResourceNotFoundException.class, () -> personDirectory.requireExists(0L));
        assertThrows(ResourceNotFoundException.class, () -> personDirectory.requireExists(-5L));

        verify(personRepository, never()).existsById(any());
    }

    @Test
    @DisplayName("existsById trả về true khi Person tồn tại")
    void testExistsById_True() {
        when(personRepository.existsById(15L)).thenReturn(true);

        assertTrue(personDirectory.existsById(15L));
    }

    @Test
    @DisplayName("existsById trả về false khi Person không tồn tại hoặc ID không hợp lệ")
    void testExistsById_False() {
        when(personRepository.existsById(20L)).thenReturn(false);

        assertFalse(personDirectory.existsById(20L));
        assertFalse(personDirectory.existsById(null));
        assertFalse(personDirectory.existsById(0L));
        assertFalse(personDirectory.existsById(-1L));
    }
}
