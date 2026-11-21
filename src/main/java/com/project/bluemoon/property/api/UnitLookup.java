package com.project.bluemoon.property.api;

import com.project.bluemoon.shared.exception.ResourceNotFoundException;

public interface UnitLookup {

    /**
     * Đọc thông tin tóm tắt của một căn theo {@code unitId}.
     * Ném {@link ResourceNotFoundException} (404) nếu không tồn tại. Không khóa dòng DB.
     */
    UnitSummary findSummary(long unitId);
}
