package com.project.bluemoon.identity.api;

import com.project.bluemoon.shared.exception.ResourceNotFoundException;

import java.util.Collection;
import java.util.Map;

public interface PersonDirectory {

    void requireExists(Long personId);

    boolean existsById(Long personId);

    /**
     * Đọc thông tin tóm tắt của một hồ sơ cư dân theo {@code personId}.
     * Ném {@link ResourceNotFoundException} (404) nếu không tồn tại.
     */
    PersonSummary getSummary(long personId);

    /**
     * Tra cứu hàng loạt thông tin tóm tắt hồ sơ cư dân theo danh sách {@code personIds}.
     * Trả về map theo ID tìm thấy (bỏ qua ID null, không dương hoặc không tồn tại).
     */
    Map<Long, PersonSummary> findSummariesByIds(Collection<Long> personIds);
}
