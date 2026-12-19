package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class CurrentAccount {

    public record ActiveAccount(long accountId, Long personId, Set<String> roleCodes) {

        public ActiveAccount {
            roleCodes = roleCodes == null ? Set.of() : Set.copyOf(roleCodes);
        }

        public boolean hasRole(String roleCode) {
            if (roleCode == null || roleCode.isBlank()) {
                return false;
            }
            return roleCodes.contains(normalizeRoleCode(roleCode));
        }

        public boolean hasRole(RoleCode roleCode) {
            return roleCode != null && roleCodes.contains(roleCode.name());
        }
    }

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

    /**
     * Yêu cầu phiên đã xác thực với tài khoản không bị vô hiệu hóa (chấp nhận cả ACTIVE và PENDING_VERIFICATION).
     * Dùng cho các endpoint tự phục vụ như /auth/me, /auth/change-password, /auth/logout-all, /verification-requests.
     */
    public long requireAuthenticatedAccountId() {
        UserPrincipal principal = requireAuthenticatedPrincipal();
        if (principal.getStatus() == AccountStatus.DISABLED) {
            throw new DisabledException("Tài khoản đã bị vô hiệu hóa");
        }
        return principal.getId();
    }

    private UserPrincipal requireAuthenticatedPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new AuthenticationCredentialsNotFoundException("Yêu cầu đăng nhập");
        }
        if (!(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new AccessDeniedException("Yêu cầu thông tin tài khoản hợp lệ");
        }
        if (principal.getId() == null || principal.getId() <= 0) {
            throw new AccessDeniedException("Mã tài khoản không hợp lệ");
        }
        return principal;
    }

    private UserPrincipal requireAuthenticatedActivePrincipal() {
        UserPrincipal principal = requireAuthenticatedPrincipal();
        if (principal.getStatus() != AccountStatus.ACTIVE) {
            throw new AccessDeniedException("Tài khoản chưa được kích hoạt");
        }
        return principal;
    }

    public ActiveAccount requireActiveAccount() {
        return requireActiveAccount(new String[0]);
    }

    public ActiveAccount requireActiveAccount(RoleCode... allowedRoles) {
        if (allowedRoles == null || allowedRoles.length == 0) {
            return requireActiveAccount();
        }
        String[] roleNames = Arrays.stream(allowedRoles)
                .map(RoleCode::name)
                .toArray(String[]::new);
        return requireActiveAccount(roleNames);
    }

    public ActiveAccount requireActiveAccount(String... allowedRoles) {
        UserPrincipal principal = requireAuthenticatedActivePrincipal();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Set<String> roleCodes = extractRoleCodes(authentication);

        if (allowedRoles != null && allowedRoles.length > 0) {
            boolean matched = Arrays.stream(allowedRoles)
                    .filter(Objects::nonNull)
                    .map(CurrentAccount::normalizeRoleCode)
                    .anyMatch(roleCodes::contains);
            if (!matched) {
                throw new AccessDeniedException("Không có quyền thực hiện thao tác này");
            }
        }

        return new ActiveAccount(principal.getId(), principal.getPersonId(), roleCodes);
    }

    public long requireActive() {
        return requireActiveAccount().accountId();
    }

    public long requireActive(RoleCode... allowedRoles) {
        return requireActiveAccount(allowedRoles).accountId();
    }

    public long requireActive(String... allowedRoles) {
        return requireActiveAccount(allowedRoles).accountId();
    }

    private static Set<String> extractRoleCodes(Authentication authentication) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return Set.of();
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a != null && !a.isBlank())
                .map(CurrentAccount::normalizeRoleCode)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String normalizeRoleCode(String role) {
        return role.startsWith("ROLE_") ? role.substring(5) : role;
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
