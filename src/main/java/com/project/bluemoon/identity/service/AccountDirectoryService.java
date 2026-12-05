package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository.PersonAccountIdProjection;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Service đọc nội bộ phục vụ contract {@link com.project.bluemoon.identity.api.AccountDirectory}.
 */
@Service
@Transactional(readOnly = true)
public class AccountDirectoryService {

    private final UserAccountRepository accountRepository;

    public AccountDirectoryService(UserAccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    public List<Long> findAllActiveAccountIds() {
        return List.copyOf(accountRepository.findIdsByStatusOrderByIdAsc(AccountStatus.ACTIVE));
    }

    public List<Long> findActiveAccountIdsByRoleCodes(Collection<String> roleCodes) {
        Set<RoleCode> normalizedRoles = normalizeRoleCodes(roleCodes);
        if (normalizedRoles.isEmpty()) {
            return List.of();
        }
        return List.copyOf(accountRepository.findDistinctIdsByStatusAndRoleCodesInOrderByIdAsc(
                AccountStatus.ACTIVE, normalizedRoles));
    }

    public Set<Long> filterActiveAccountIds(Collection<Long> accountIds) {
        Set<Long> normalizedIds = normalizePositiveIds(accountIds);
        if (normalizedIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(accountRepository.findIdsByIdInAndStatus(normalizedIds, AccountStatus.ACTIVE));
    }

    public Map<Long, Long> findActiveAccountIdsByPersonIds(Collection<Long> personIds) {
        Set<Long> normalizedIds = normalizePositiveIds(personIds);
        if (normalizedIds.isEmpty()) {
            return Map.of();
        }
        List<PersonAccountIdProjection> rows = accountRepository.findPersonAccountIdsByPersonIdInAndStatus(
                normalizedIds, AccountStatus.ACTIVE);
        if (rows.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> result = new LinkedHashMap<>();
        for (PersonAccountIdProjection row : rows) {
            if (row.getPersonId() != null && row.getAccountId() != null) {
                result.put(row.getPersonId(), row.getAccountId());
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private static Set<RoleCode> normalizeRoleCodes(Collection<String> roleCodes) {
        if (roleCodes == null || roleCodes.isEmpty()) {
            return Set.of();
        }
        Set<RoleCode> normalized = new LinkedHashSet<>();
        for (String raw : roleCodes) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String token = raw.trim().toUpperCase(Locale.ROOT);
            if (token.startsWith("ROLE_")) {
                token = token.substring("ROLE_".length());
            }
            try {
                normalized.add(RoleCode.valueOf(token));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Unknown role code: " + raw, ex);
            }
        }
        return normalized;
    }

    private static Set<Long> normalizePositiveIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        Set<Long> normalized = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null && id > 0) {
                normalized.add(id);
            }
        }
        return normalized;
    }
}
