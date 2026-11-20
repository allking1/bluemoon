package com.project.bluemoon.shared.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PageResponseTest {

    @Test
    @DisplayName("Khởi tạo PageResponse thủ công đầy đủ các trường")
    void testManualCreation() {
        List<String> items = List.of("A", "B", "C");
        PageResponse<String> response = new PageResponse<>(items, 1, 10, 25L, 3);

        assertEquals(items, response.items());
        assertEquals(1, response.page());
        assertEquals(10, response.size());
        assertEquals(25L, response.totalElements());
        assertEquals(3, response.totalPages());
    }

    @Test
    @DisplayName("PageResponse.from(Page) chuyển đổi chính xác từ Spring Data Page")
    void testFromPage() {
        List<String> content = List.of("X", "Y");
        Page<String> springPage = new PageImpl<>(content, PageRequest.of(0, 5), 12L);

        PageResponse<String> response = PageResponse.from(springPage);

        assertEquals(content, response.items());
        assertEquals(0, response.page());
        assertEquals(5, response.size());
        assertEquals(12L, response.totalElements());
        assertEquals(3, response.totalPages());
    }

    @Test
    @DisplayName("PageResponse.from(Page, mapper) ánh xạ kiểu phần tử thành công")
    void testFromPageWithMapper() {
        List<Integer> content = List.of(1, 2, 3);
        Page<Integer> springPage = new PageImpl<>(content, PageRequest.of(2, 3), 9L);

        PageResponse<String> response = PageResponse.from(springPage, String::valueOf);

        assertEquals(List.of("1", "2", "3"), response.items());
        assertEquals(2, response.page());
        assertEquals(3, response.size());
        assertEquals(9L, response.totalElements());
        assertEquals(3, response.totalPages());
    }

    @Test
    @DisplayName("PageResponse.from(null) trả về PageResponse rỗng an toàn")
    void testFromNull() {
        PageResponse<String> response1 = PageResponse.from((Page<String>) null);
        assertNotNull(response1.items());
        assertTrue(response1.items().isEmpty());
        assertEquals(0L, response1.totalElements());

        PageResponse<String> response2 = PageResponse.from(null, Object::toString);
        assertNotNull(response2.items());
        assertTrue(response2.items().isEmpty());
        assertEquals(0L, response2.totalElements());
    }
}
