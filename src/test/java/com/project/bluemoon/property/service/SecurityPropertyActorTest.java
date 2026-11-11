package com.project.bluemoon.property.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.security.UserPrincipal;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class SecurityPropertyActorTest {
    private final SecurityPropertyActor actor = new SecurityPropertyActor();

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void noAuthenticationIsRejected() {
        SecurityContextHolder.clearContext();
        assertThrows(AuthenticationCredentialsNotFoundException.class,
                actor::requireManagerAccountId);
    }

    @Test
    void anonymousAuthenticationIsRejected() {
        var anonymous = new AnonymousAuthenticationToken(
                "test-key", "anonymousUser",
                List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS")));
        SecurityContextHolder.getContext().setAuthentication(anonymous);
        assertThrows(AuthenticationCredentialsNotFoundException.class,
                actor::requireManagerAccountId);
    }

    @Test
    void activeUserWithoutManagerRoleIsRejected() {
        authenticate(42L, "user01", AccountStatus.ACTIVE, "ROLE_USER");
        assertThrows(AccessDeniedException.class,
                actor::requireManagerAccountId);
    }

    @Test
    void pendingManagerIsRejected() {
        authenticate(42L, "manager01", AccountStatus.PENDING_VERIFICATION,
                "ROLE_MANAGER");
        assertThrows(AccessDeniedException.class,
                actor::requireManagerAccountId);
    }

    @Test
    void disabledManagerIsRejected() {
        authenticate(42L, "manager01", AccountStatus.DISABLED, "ROLE_MANAGER");
        assertThrows(AccessDeniedException.class,
                actor::requireManagerAccountId);
    }

    @Test
    void activeManagerUsesAccountIdNotUsername() {
        authenticate(42L, "manager01", AccountStatus.ACTIVE, "ROLE_MANAGER");
        assertEquals(42L, actor.requireManagerAccountId());
    }

    @Test
    void textPrincipalIsNotAcceptedAsIdentityAccount() {
        var fake = new UsernamePasswordAuthenticationToken(
                "42", null, List.of(new SimpleGrantedAuthority("ROLE_MANAGER")));
        SecurityContextHolder.getContext().setAuthentication(fake);
        assertThrows(AccessDeniedException.class,
                actor::requireManagerAccountId);
    }

    @Test
    void invalidAccountIdIsRejected() {
        authenticate(0L, "manager01", AccountStatus.ACTIVE, "ROLE_MANAGER");
        assertThrows(AccessDeniedException.class,
                actor::requireManagerAccountId);
    }

    private static void authenticate(
            Long id, String username, AccountStatus status, String authority) {
        var authorities = List.of(new SimpleGrantedAuthority(authority));
        var principal = new UserPrincipal(
                id, username, "unused-test-hash", 91L, status, 0L, authorities);
        var authentication = new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}