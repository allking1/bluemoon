package com.project.bluemoon.notification.service;

import com.project.bluemoon.shared.exception.BusinessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

final class NotificationPageRequests {

    static final int MAX_PAGE_SIZE = 100;

    private NotificationPageRequests() {}

    static Pageable of(int page, int size, Sort sort) {
        if (page < 0 || (long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException(NotificationErrors.INVALID_PAGE, "Page index must not be negative");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(NotificationErrors.INVALID_PAGE,
                    "Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
        return PageRequest.of(page, size, sort);
    }
}
