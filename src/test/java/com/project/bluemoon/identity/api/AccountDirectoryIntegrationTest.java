package com.project.bluemoon.identity.api;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.AppRole;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AppRoleRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class AccountDirectoryIntegrationTest {

    @Autowired
    private AccountDirectory accountDirectory;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PersonRepository personRepository;

    @Autowired
    private AppRoleRepository appRoleRepository;

    private AppRole adminRole;
    private AppRole managerRole;
    private AppRole userRole;

    private Person personActiveUser;
    private Person personActiveMultiRole;
    private Person personDisabled;
    private Person personWithoutAccount;

    private UserAccount activeUserAccount;
    private UserAccount activeMultiRoleAccount;
    private UserAccount pendingAccount;
    private UserAccount disabledAccount;

    @BeforeEach
    void setUp() {
        adminRole = ensureRole(RoleCode.ADMIN, "Quản trị viên");
        managerRole = ensureRole(RoleCode.MANAGER, "Ban quản lý");
        userRole = ensureRole(RoleCode.USER, "Cư dân");

        personActiveUser = personRepository.save(new Person("Active Resident"));
        personActiveMultiRole = personRepository.save(new Person("Active Multi Role"));
        personDisabled = personRepository.save(new Person("Disabled User"));
        personWithoutAccount = personRepository.save(new Person("No Account Person"));

        activeUserAccount = new UserAccount("accdir_user", "hashed-pw", AccountStatus.ACTIVE);
        activeUserAccount.setPerson(personActiveUser);
        activeUserAccount.addRole(userRole, null);
        activeUserAccount = accountRepository.saveAndFlush(activeUserAccount);

        activeMultiRoleAccount = new UserAccount("accdir_multi", "hashed-pw", AccountStatus.ACTIVE);
        activeMultiRoleAccount.setPerson(personActiveMultiRole);
        activeMultiRoleAccount.addRole(adminRole, null);
        activeMultiRoleAccount.addRole(managerRole, null);
        activeMultiRoleAccount = accountRepository.saveAndFlush(activeMultiRoleAccount);

        pendingAccount = new UserAccount("accdir_pending", "hashed-pw", AccountStatus.PENDING_VERIFICATION);
        pendingAccount = accountRepository.saveAndFlush(pendingAccount);

        disabledAccount = new UserAccount("accdir_disabled", "hashed-pw", AccountStatus.DISABLED);
        disabledAccount.setPerson(personDisabled);
        disabledAccount.addRole(userRole, null);
        disabledAccount = accountRepository.saveAndFlush(disabledAccount);
    }

    @Test
    @DisplayName("findAllActiveAccountIds chỉ bao gồm tài khoản ACTIVE và loại bỏ PENDING/DISABLED")
    void findAllActiveAccountIds_includesOnlyActive() {
        List<Long> allActive = accountDirectory.findAllActiveAccountIds();

        assertTrue(allActive.contains(activeUserAccount.getId()));
        assertTrue(allActive.contains(activeMultiRoleAccount.getId()));
        assertFalse(allActive.contains(pendingAccount.getId()));
        assertFalse(allActive.contains(disabledAccount.getId()));
    }

    @Test
    @DisplayName("findActiveAccountIdsByRoleCodes lọc đúng role ACTIVE và không trùng khi user có nhiều role")
    void findActiveAccountIdsByRoleCodes_distinctAndActiveOnly() {
        List<Long> staffIds = accountDirectory.findActiveAccountIdsByRoleCodes(
                List.of("ADMIN", "ROLE_manager"));

        assertTrue(staffIds.contains(activeMultiRoleAccount.getId()));
        assertEquals(1L, staffIds.stream().filter(id -> id.equals(activeMultiRoleAccount.getId())).count());
        assertFalse(staffIds.contains(activeUserAccount.getId()));

        List<Long> userIds = accountDirectory.findActiveAccountIdsByRoleCodes(List.of("user"));
        assertTrue(userIds.contains(activeUserAccount.getId()));
        assertFalse(userIds.contains(disabledAccount.getId()));
        assertFalse(userIds.contains(pendingAccount.getId()));
    }

    @Test
    @DisplayName("filterActiveAccountIds lọc chính xác các accountId ACTIVE và bỏ qua id không hợp lệ")
    void filterActiveAccountIds_filtersActiveOnly() {
        Set<Long> filtered = accountDirectory.filterActiveAccountIds(Arrays.asList(
                activeUserAccount.getId(),
                activeMultiRoleAccount.getId(),
                pendingAccount.getId(),
                disabledAccount.getId(),
                999_999_999L,
                null,
                -1L));

        assertEquals(Set.of(activeUserAccount.getId(), activeMultiRoleAccount.getId()), filtered);
    }

    @Test
    @DisplayName("findActiveAccountIdsByPersonIds ánh xạ đúng person có account ACTIVE và bỏ qua DISABLED/chưa có account")
    void findActiveAccountIdsByPersonIds_mapsActiveAccountsOnly() {
        Map<Long, Long> mapping = accountDirectory.findActiveAccountIdsByPersonIds(Arrays.asList(
                personActiveUser.getId(),
                personActiveMultiRole.getId(),
                personDisabled.getId(),
                personWithoutAccount.getId(),
                888_888_888L,
                null));

        assertEquals(2, mapping.size());
        assertEquals(activeUserAccount.getId(), mapping.get(personActiveUser.getId()));
        assertEquals(activeMultiRoleAccount.getId(), mapping.get(personActiveMultiRole.getId()));
        assertNull(mapping.get(personDisabled.getId()));
        assertNull(mapping.get(personWithoutAccount.getId()));
    }

    private AppRole ensureRole(RoleCode code, String name) {
        return appRoleRepository.findByRoleCode(code)
                .orElseGet(() -> appRoleRepository.saveAndFlush(new AppRole(code, name)));
    }
}
