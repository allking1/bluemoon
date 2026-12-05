package com.project.bluemoon.identity.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Contract đọc công khai của module Identity để các module khác tra cứu {@code accountId}
 * đang ở trạng thái {@code ACTIVE} mà không phụ thuộc trực tiếp vào entity/repository nội bộ.
 */
public interface AccountDirectory {

    /**
     * Trả về danh sách bất biến các {@code accountId} đang ở trạng thái {@code ACTIVE}, sắp xếp tăng dần.
     *
     * <p>Chỉ đọc, không khóa dòng DB và không kiểm tra quyền HTTP.
     */
    List<Long> findAllActiveAccountIds();

    /**
     * Trả về danh sách bất biến các {@code accountId} phân biệt đang {@code ACTIVE} và có ít nhất một
     * vai trò thuộc {@code roleCodes} (chấp nhận dạng {@code "USER"} hoặc {@code "ROLE_USER"}, không phân biệt hoa thường).
     *
     * <p>Trả về {@link List#of()} nếu {@code roleCodes} là {@code null}, rỗng hoặc chỉ chứa phần tử trắng/null.
     *
     * @throws IllegalArgumentException nếu có phần tử không rỗng không khớp bất kỳ vai trò hợp lệ nào
     */
    List<Long> findActiveAccountIdsByRoleCodes(Collection<String> roleCodes);

    /**
     * Lọc tập {@code accountIds} đầu vào, chỉ giữ lại các {@code accountId} tồn tại và đang {@code ACTIVE}.
     *
     * <p>Bỏ qua phần tử {@code null} hoặc {@code <= 0}; trả về {@link Set#of()} nếu tập đầu vào rỗng.
     */
    Set<Long> filterActiveAccountIds(Collection<Long> accountIds);

    /**
     * Ánh xạ {@code personId -> accountId} cho các {@code Person} có tài khoản đang {@code ACTIVE}.
     *
     * <p>Bỏ qua {@code Person} chưa có tài khoản hoặc tài khoản đang {@code PENDING_VERIFICATION}/{@code DISABLED}.
     */
    Map<Long, Long> findActiveAccountIdsByPersonIds(Collection<Long> personIds);
}
