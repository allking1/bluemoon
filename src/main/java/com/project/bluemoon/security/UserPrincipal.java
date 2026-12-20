package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

public class UserPrincipal implements UserDetails {

    private final Long id;
    private final String username;
    private final String password;
    private final Long personId;
    private final AccountStatus status;
    private final Long credentialsVersion;
    private final Collection<? extends GrantedAuthority> authorities;

    public UserPrincipal(Long id, String username, String password, Long personId,
                         AccountStatus status, Long credentialsVersion,
                         Collection<? extends GrantedAuthority> authorities) {
        this.id = id;
        this.username = username;
        this.password = password;
        this.personId = personId;
        this.status = status;
        this.credentialsVersion = credentialsVersion;
        this.authorities = authorities == null ? Set.of() : Set.copyOf(authorities);
    }

    public static UserPrincipal create(UserAccount account) {
        Set<GrantedAuthority> authorities = new HashSet<>();
        if (account.getUserRoles() != null) {
            for (RoleCode rc : account.getRoleCodes()) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + rc.name()));
            }
        }

        Long personId = account.getPerson() != null ? account.getPerson().getId() : null;

        return new UserPrincipal(
                account.getId(),
                account.getUsername(),
                null,
                personId,
                account.getStatus(),
                account.getCredentialsVersion(),
                authorities
        );
    }

    public Long getId() {
        return id;
    }

    public Long getPersonId() {
        return personId;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public Long getCredentialsVersion() {
        return credentialsVersion;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return status != AccountStatus.DISABLED;
    }
}
