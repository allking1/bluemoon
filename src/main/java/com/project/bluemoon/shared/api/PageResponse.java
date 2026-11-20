package com.project.bluemoon.shared.api;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

public record PageResponse<T>(
    List<T> items,
    int page,
    int size,
    long totalElements,
    int totalPages
) {

    public static <T> PageResponse<T> from(Page<T> page) {
        if (page == null) {
            return new PageResponse<>(Collections.emptyList(), 0, 0, 0L, 0);
        }
        return new PageResponse<>(
            page.getContent(),
            page.getNumber(),
            page.getSize(),
            page.getTotalElements(),
            page.getTotalPages()
        );
    }

    public static <E, T> PageResponse<T> from(Page<E> page, Function<E, T> mapper) {
        if (page == null) {
            return new PageResponse<>(Collections.emptyList(), 0, 0, 0L, 0);
        }
        List<T> mapped = page.getContent().stream().map(mapper).toList();
        return new PageResponse<>(
            mapped,
            page.getNumber(),
            page.getSize(),
            page.getTotalElements(),
            page.getTotalPages()
        );
    }
}
