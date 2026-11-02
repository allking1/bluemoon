package com.project.bluemoon.property.service;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.security.UserPrincipal;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public final class SecurityPropertyActor implements PropertyActor {

    @Override
    public long requireManagerAccountId() {
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new AuthenticationCredentialsNotFoundException(
                    "Authentication required");
        }

        if (!(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new AccessDeniedException("Account principal required");
        }
        if (principal.getStatus() != AccountStatus.ACTIVE) {
            throw new AccessDeniedException("Active account required");
        }
        boolean manager = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_MANAGER".equals(authority.getAuthority()));
        if (!manager || principal.getId() == null || principal.getId() <= 0) {
            throw new AccessDeniedException("Manager account required");
        }
        return principal.getId();
    }
}