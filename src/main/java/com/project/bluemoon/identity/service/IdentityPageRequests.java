package com.project.bluemoon.identity.service;

import com.project.bluemoon.shared.exception.BusinessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Helper tạo Pageable chuẩn cho module identity, chặn sớm tham số phân trang ngoài biên 1..100
 * thay vì để PageRequest.of ném IllegalArgumentException thành lỗi 500.
 */
final class IdentityPageRequests {

    private static final int MAX_PAGE_SIZE = 100;

    private IdentityPageRequests() {
    }

    static Pageable of(int page, int size) {
        validate(page, size);
        return PageRequest.of(page, size);
    }

    static Pageable of(int page, int size, Sort sort) {
        validate(page, size);
        return PageRequest.of(page, size, sort);
    }

    private static void validate(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("INVALID_PAGE", "Tham số phân trang không hợp lệ");
        }
    }
}
