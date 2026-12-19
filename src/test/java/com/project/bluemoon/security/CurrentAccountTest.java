package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrentAccountTest {

    private final CurrentAccount currentAccount = new CurrentAccount();

    @BeforeEach
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(Long id, String username, Long personId, AccountStatus status, String... roles) {
        List<SimpleGrantedAuthority> authorities = java.util.Arrays.stream(roles)
                .map(SimpleGrantedAuthority::new)
                .toList();
        UserPrincipal principal = new UserPrincipal(id, username, "encoded_pass", personId, status, 0L, authorities);
        var auth = new UsernamePasswordAuthenticationToken(principal, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private void authenticate(Long id, String username, AccountStatus status, String... roles) {
        authenticate(id, username, 100L, status, roles);
    }

    @Test
    @DisplayName("Chưa đăng nhập bị từ chối AuthenticationCredentialsNotFoundException")
    void testRequireActive_NoAuthentication() {
        assertThrows(AuthenticationCredentialsNotFoundException.class,
                () -> currentAccount.requireActive(RoleCode.MANAGER));
    }

    @Test
    @DisplayName("Anonymous bị từ chối AuthenticationCredentialsNotFoundException")
    void testRequireActive_Anonymous() {
        var anonymous = new AnonymousAuthenticationToken(
                "key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS")));
        SecurityContextHolder.getContext().setAuthentication(anonymous);

        assertThrows(AuthenticationCredentialsNotFoundException.class,
                () -> currentAccount.requireActive(RoleCode.MANAGER));
    }

    @Test
    @DisplayName("Account ACTIVE có role hợp lệ trả về account ID")
    void testRequireActive_Success() {
        authenticate(42L, "manager01", AccountStatus.ACTIVE, "ROLE_MANAGER");

        long id = currentAccount.requireActive(RoleCode.MANAGER);
        assertEquals(42L, id);
    }

    @Test
    @DisplayName("Account ACTIVE không cần chỉ định role khi requireActive() không truyền role")
    void testRequireActive_NoRoleSpecified() {
        authenticate(42L, "user01", AccountStatus.ACTIVE, "ROLE_USER");

        long id = currentAccount.requireActive();
        assertEquals(42L, id);
    }

    @Test
    @DisplayName("Account ACTIVE nhưng thiếu role yêu cầu bị từ chối AccessDeniedException")
    void testRequireActive_MissingRole() {
        authenticate(42L, "user01", AccountStatus.ACTIVE, "ROLE_USER");

        assertThrows(AccessDeniedException.class,
                () -> currentAccount.requireActive(RoleCode.MANAGER));
    }

    @Test
    @DisplayName("Account PENDING_VERIFICATION có role vẫn bị từ chối AccessDeniedException")
    void testRequireActive_PendingAccountRejected() {
        authenticate(42L, "pending_mgr", AccountStatus.PENDING_VERIFICATION, "ROLE_MANAGER");

        assertThrows(AccessDeniedException.class,
                () -> currentAccount.requireActive(RoleCode.MANAGER));
    }

    @Test
    @DisplayName("Account DISABLED bị từ chối AccessDeniedException")
    void testRequireActive_DisabledAccountRejected() {
        authenticate(42L, "disabled_mgr", AccountStatus.DISABLED, "ROLE_MANAGER");

        assertThrows(AccessDeniedException.class,
                () -> currentAccount.requireActive(RoleCode.MANAGER));
    }

    @Test
    @DisplayName("Kiểm tra role qua chuỗi String không cần RoleCode thành công")
    void testRequireActiveStringRoles_Success() {
        authenticate(88L, "manager02", AccountStatus.ACTIVE, "ROLE_MANAGER");

        long id = currentAccount.requireActive("MANAGER");
        assertEquals(88L, id);

        long idWithRolePrefix = currentAccount.requireActive("ROLE_MANAGER");
        assertEquals(88L, idWithRolePrefix);
    }

    @Test
    @DisplayName("Kiểm tra role qua chuỗi String thiếu role bị từ chối AccessDeniedException")
    void testRequireActiveStringRoles_MissingRole() {
        authenticate(88L, "user02", AccountStatus.ACTIVE, "ROLE_USER");

        assertThrows(AccessDeniedException.class,
                () -> currentAccount.requireActive("MANAGER"));
    }

    @Test
    @DisplayName("requireActiveManager thành công với role MANAGER")
    void testRequireActiveManager_Success() {
        authenticate(99L, "manager03", AccountStatus.ACTIVE, "ROLE_MANAGER");

        assertEquals(99L, currentAccount.requireActiveManager());
    }

    @Test
    @DisplayName("requireActiveViewer thành công với cả MANAGER và ACCOUNTANT")
    void testRequireActiveViewer_Success() {
        authenticate(101L, "mgr", AccountStatus.ACTIVE, "ROLE_MANAGER");
        assertEquals(101L, currentAccount.requireActiveViewer());
        assertEquals(101L, currentAccount.requireActiveManagerOrAccountant());

        authenticate(102L, "acc", AccountStatus.ACTIVE, "ROLE_ACCOUNTANT");
        assertEquals(102L, currentAccount.requireActiveViewer());
        assertEquals(102L, currentAccount.requireActiveManagerOrAccountant());
    }

    @Test
    @DisplayName("requireActiveViewer từ chối account chỉ có role USER")
    void testRequireActiveViewer_RejectedForUser() {
        authenticate(103L, "user", AccountStatus.ACTIVE, "ROLE_USER");

        assertThrows(AccessDeniedException.class, () -> currentAccount.requireActiveViewer());
        assertThrows(AccessDeniedException.class, () -> currentAccount.requireActiveManagerOrAccountant());
    }

    @Test
    @DisplayName("requireActiveAccount trả về accountId, personId và roleCodes đã chuẩn hóa")
    void testRequireActiveAccount_SuccessWithPersonIdAndRoles() {
        authenticate(55L, "resident01", 777L, AccountStatus.ACTIVE, "ROLE_USER");

        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER");

        assertEquals(55L, actor.accountId());
        assertEquals(777L, actor.personId());
        assertEquals(Set.of("USER"), actor.roleCodes());
        assertTrue(actor.hasRole("USER"));
        assertTrue(actor.hasRole("ROLE_USER"));
        assertTrue(actor.hasRole(RoleCode.USER));
        assertFalse(actor.hasRole("MANAGER"));
    }

    @Test
    @DisplayName("requireActiveAccount cho phép personId null đối với tài khoản nội bộ chưa gắn Person")
    void testRequireActiveAccount_NullPersonIdAllowed() {
        authenticate(1L, "admin01", null, AccountStatus.ACTIVE, "ROLE_ADMIN");

        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount(RoleCode.ADMIN);

        assertEquals(1L, actor.accountId());
        assertNull(actor.personId());
        assertEquals(Set.of("ADMIN"), actor.roleCodes());
        assertTrue(actor.hasRole("ADMIN"));
    }

    @Test
    @DisplayName("requireActiveAccount từ chối nếu thiếu role hoặc account không ACTIVE")
    void testRequireActiveAccount_ForbiddenWhenMissingRoleOrNotActive() {
        authenticate(60L, "user01", 800L, AccountStatus.ACTIVE, "ROLE_USER");
        assertThrows(AccessDeniedException.class,
                () -> currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT"));

        authenticate(61L, "pending01", null, AccountStatus.PENDING_VERIFICATION, "ROLE_USER");
        assertThrows(AccessDeniedException.class,
                () -> currentAccount.requireActiveAccount("USER"));
    }

    @Test
    @DisplayName("requireActiveAccount() không tham số trả về thông tin actor khi ACTIVE")
    void testRequireActiveAccount_NoArgs() {
        authenticate(70L, "acc01", 900L, AccountStatus.ACTIVE, "ROLE_ACCOUNTANT", "ROLE_USER");

        CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount();

        assertEquals(70L, actor.accountId());
        assertEquals(900L, actor.personId());
        assertEquals(Set.of("ACCOUNTANT", "USER"), actor.roleCodes());
    }

    @Test
    @DisplayName("requireAuthenticatedAccountId chấp nhận ACTIVE và PENDING_VERIFICATION, từ chối anonymous và DISABLED")
    void testRequireAuthenticatedAccountId() {
        assertThrows(AuthenticationCredentialsNotFoundException.class,
                () -> currentAccount.requireAuthenticatedAccountId());

        authenticate(11L, "pending01", null, AccountStatus.PENDING_VERIFICATION);
        assertEquals(11L, currentAccount.requireAuthenticatedAccountId());

        authenticate(12L, "active01", 200L, AccountStatus.ACTIVE, "ROLE_USER");
        assertEquals(12L, currentAccount.requireAuthenticatedAccountId());

        authenticate(13L, "disabled01", 201L, AccountStatus.DISABLED, "ROLE_USER");
        assertThrows(DisabledException.class,
                () -> currentAccount.requireAuthenticatedAccountId());
    }
}
