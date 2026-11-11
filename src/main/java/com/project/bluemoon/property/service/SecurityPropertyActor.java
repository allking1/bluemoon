package com.project.bluemoon.property.service;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import java.util.Set;

@Component
public final class SecurityPropertyActor implements PropertyActor {
    private static final Set<String> MANAGER_AUTHORITIES = Set.of("ROLE_MANAGER");
    private static final Set<String> VIEWER_AUTHORITIES = Set.of("ROLE_MANAGER", "ROLE_ACCOUNTANT");

    @Override
    public long requireManagerAccountId() {
        return requireActiveWithAnyAuthority(MANAGER_AUTHORITIES, "Manager account required");
    }

    @Override
    public long requireUnitViewerAccountId() {
        return requireActiveWithAnyAuthority(
                VIEWER_AUTHORITIES, "Manager or accountant account required");
    }

    private long requireActiveWithAnyAuthority(Set<String> allowedAuthorities, String deniedMessage) {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new AuthenticationCredentialsNotFoundException("Authentication required");
        }
        if (!(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new AccessDeniedException("Account principal required");
        }
        if (principal.getStatus() != AccountStatus.ACTIVE) {
            throw new AccessDeniedException("Active account required");
        }
        boolean matchedRole = authentication.getAuthorities().stream()
                .anyMatch(a -> allowedAuthorities.contains(a.getAuthority()));
        if (!matchedRole || principal.getId() == null || principal.getId() <= 0) {
            throw new AccessDeniedException(deniedMessage);
        }
        return principal.getId();
    }
}