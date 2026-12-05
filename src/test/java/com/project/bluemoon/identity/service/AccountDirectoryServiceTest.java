package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository.PersonAccountIdProjection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountDirectoryServiceTest {

    @Mock
    private UserAccountRepository accountRepository;

    private AccountDirectoryService accountDirectoryService;

    @BeforeEach
    void setUp() {
        accountDirectoryService = new AccountDirectoryService(accountRepository);
    }

    @Test
    @DisplayName("findAllActiveAccountIds trả về danh sách bất biến từ repository")
    void findAllActiveAccountIds_returnsImmutableList() {
        when(accountRepository.findIdsByStatusOrderByIdAsc(AccountStatus.ACTIVE))
                .thenReturn(List.of(1L, 3L, 5L));

        List<Long> result = accountDirectoryService.findAllActiveAccountIds();

        assertEquals(List.of(1L, 3L, 5L), result);
        assertThrows(UnsupportedOperationException.class, () -> result.add(9L));
        verify(accountRepository).findIdsByStatusOrderByIdAsc(AccountStatus.ACTIVE);
    }

    @Test
    @DisplayName("findActiveAccountIdsByRoleCodes chuẩn hóa chữ hoa/thường và tiền tố ROLE_")
    void findActiveAccountIdsByRoleCodes_normalizesAndQueries() {
        when(accountRepository.findDistinctIdsByStatusAndRoleCodesInOrderByIdAsc(
                AccountStatus.ACTIVE, Set.of(RoleCode.MANAGER, RoleCode.USER)))
                .thenReturn(List.of(2L, 4L));

        List<Long> result = accountDirectoryService.findActiveAccountIdsByRoleCodes(
                Arrays.asList(" manager ", null, "   ", "ROLE_user", "USER"));

        assertEquals(List.of(2L, 4L), result);
        assertThrows(UnsupportedOperationException.class, () -> result.add(8L));
    }

    @Test
    @DisplayName("findActiveAccountIdsByRoleCodes trả về rỗng khi input null hoặc toàn khoảng trắng")
    void findActiveAccountIdsByRoleCodes_emptyOrNull_returnsEmptyWithoutQuery() {
        assertEquals(List.of(), accountDirectoryService.findActiveAccountIdsByRoleCodes(null));
        assertEquals(List.of(), accountDirectoryService.findActiveAccountIdsByRoleCodes(List.of()));
        assertEquals(List.of(), accountDirectoryService.findActiveAccountIdsByRoleCodes(Arrays.asList(null, "  ")));

        verifyNoInteractions(accountRepository);
    }

    @Test
    @DisplayName("findActiveAccountIdsByRoleCodes ném IllegalArgumentException khi gặp role không hợp lệ")
    void findActiveAccountIdsByRoleCodes_invalidRole_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> accountDirectoryService.findActiveAccountIdsByRoleCodes(List.of("MANAGER", "SUPER_ADMIN")));

        verifyNoInteractions(accountRepository);
    }

    @Test
    @DisplayName("filterActiveAccountIds bỏ qua null/id <= 0 và lọc qua repository")
    void filterActiveAccountIds_filtersInvalidAndQueries() {
        when(accountRepository.findIdsByIdInAndStatus(Set.of(10L, 20L), AccountStatus.ACTIVE))
                .thenReturn(List.of(10L));

        Set<Long> result = accountDirectoryService.filterActiveAccountIds(
                Arrays.asList(null, 0L, -5L, 10L, 20L, 10L));

        assertEquals(Set.of(10L), result);
        assertThrows(UnsupportedOperationException.class, () -> result.add(30L));
    }

    @Test
    @DisplayName("filterActiveAccountIds trả về tập rỗng khi không có id dương hợp lệ")
    void filterActiveAccountIds_noPositiveIds_returnsEmptyWithoutQuery() {
        assertEquals(Set.of(), accountDirectoryService.filterActiveAccountIds(null));
        assertEquals(Set.of(), accountDirectoryService.filterActiveAccountIds(Arrays.asList(null, 0L, -1L)));

        verifyNoInteractions(accountRepository);
    }

    @Test
    @DisplayName("findActiveAccountIdsByPersonIds ánh xạ personId -> accountId bất biến")
    void findActiveAccountIdsByPersonIds_mapsProjectionToImmutableMap() {
        PersonAccountIdProjection p1 = projection(100L, 1000L);
        PersonAccountIdProjection p2 = projection(200L, 2000L);
        when(accountRepository.findPersonAccountIdsByPersonIdInAndStatus(
                Set.of(100L, 200L, 300L), AccountStatus.ACTIVE))
                .thenReturn(List.of(p1, p2));

        Map<Long, Long> result = accountDirectoryService.findActiveAccountIdsByPersonIds(
                Arrays.asList(null, -2L, 100L, 200L, 300L, 100L));

        assertEquals(Map.of(100L, 1000L, 200L, 2000L), result);
        assertThrows(UnsupportedOperationException.class, () -> result.put(300L, 3000L));
    }

    @Test
    @DisplayName("findActiveAccountIdsByPersonIds trả về map rỗng khi không có personId hợp lệ")
    void findActiveAccountIdsByPersonIds_empty_returnsEmptyWithoutQuery() {
        assertEquals(Map.of(), accountDirectoryService.findActiveAccountIdsByPersonIds(null));
        assertEquals(Map.of(), accountDirectoryService.findActiveAccountIdsByPersonIds(List.of()));

        verifyNoInteractions(accountRepository);
    }

    private static PersonAccountIdProjection projection(Long personId, Long accountId) {
        return new PersonAccountIdProjection() {
            @Override
            public Long getPersonId() {
                return personId;
            }

            @Override
            public Long getAccountId() {
                return accountId;
            }
        };
    }
}
