package com.project.bluemoon.identity.api;

import com.project.bluemoon.identity.service.AccountDirectoryService;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
class AccountDirectoryImpl implements AccountDirectory {

    private final AccountDirectoryService accountDirectoryService;

    AccountDirectoryImpl(AccountDirectoryService accountDirectoryService) {
        this.accountDirectoryService = accountDirectoryService;
    }

    @Override
    public List<Long> findAllActiveAccountIds() {
        return accountDirectoryService.findAllActiveAccountIds();
    }

    @Override
    public List<Long> findActiveAccountIdsByRoleCodes(Collection<String> roleCodes) {
        return accountDirectoryService.findActiveAccountIdsByRoleCodes(roleCodes);
    }

    @Override
    public Set<Long> filterActiveAccountIds(Collection<Long> accountIds) {
        return accountDirectoryService.filterActiveAccountIds(accountIds);
    }

    @Override
    public Map<Long, Long> findActiveAccountIdsByPersonIds(Collection<Long> personIds) {
        return accountDirectoryService.findActiveAccountIdsByPersonIds(personIds);
    }
}
