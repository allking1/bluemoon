package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class CurrentAccount {

    public Optional<UserPrincipal> getPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)
                && auth.getPrincipal() instanceof UserPrincipal principal) {
            return Optional.of(principal);
        }
        return Optional.empty();
    }

    public Optional<Long> getAccountId() {
        return getPrincipal().map(UserPrincipal::getId);
    }

    private UserPrincipal requireAuthenticatedActivePrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new AuthenticationCredentialsNotFoundException("Yêu cầu đăng nhập");
        }
        if (!(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new AccessDeniedException("Yêu cầu thông tin tài khoản hợp lệ");
        }
        if (principal.getStatus() != AccountStatus.ACTIVE) {
            throw new AccessDeniedException("Tài khoản chưa được kích hoạt");
        }
        if (principal.getId() == null || principal.getId() <= 0) {
            throw new AccessDeniedException("Mã tài khoản không hợp lệ");
        }
        return principal;
    }

    public long requireActive() {
        UserPrincipal principal = requireAuthenticatedActivePrincipal();
        return principal.getId();
    }

    public long requireActive(RoleCode... allowedRoles) {
        if (allowedRoles == null || allowedRoles.length == 0) {
            return requireActive();
        }
        String[] roleNames = Arrays.stream(allowedRoles)
                .map(RoleCode::name)
                .toArray(String[]::new);
        return requireActive(roleNames);
    }

    public long requireActive(String... allowedRoles) {
        UserPrincipal principal = requireAuthenticatedActivePrincipal();

        if (allowedRoles != null && allowedRoles.length > 0) {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            Set<String> requiredAuthorities = Arrays.stream(allowedRoles)
                    .map(r -> r.startsWith("ROLE_") ? r : "ROLE_" + r)
                    .collect(Collectors.toSet());
            boolean matched = authentication.getAuthorities().stream()
                    .anyMatch(a -> requiredAuthorities.contains(a.getAuthority()));
            if (!matched) {
                throw new AccessDeniedException("Không có quyền thực hiện thao tác này");
            }
        }

        return principal.getId();
    }

    public long requireActiveManager() {
        return requireActive("MANAGER");
    }

    public long requireActiveViewer() {
        return requireActive("MANAGER", "ACCOUNTANT");
    }

    public long requireActiveManagerOrAccountant() {
        return requireActive("MANAGER", "ACCOUNTANT");
    }
}
