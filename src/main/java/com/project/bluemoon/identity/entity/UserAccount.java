package com.project.bluemoon.identity.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * Entity tài khoản người dùng đăng nhập hệ thống.
 * Bảng: user_account
 */
@Entity
@Table(
    name = "user_account",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_account_username", columnNames = {"username"}),
        @UniqueConstraint(name = "uq_account_person", columnNames = {"person_id"})
    }
)
public class UserAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "account_id", nullable = false, updatable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "person_id", unique = true)
    private Person person;

    @Column(name = "username", nullable = false, length = 64)
    private String username;

    @Column(name = "password", nullable = false, length = 255)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private AccountStatus status;

    @Column(name = "failed_login_count", nullable = false)
    private Integer failedLoginCount = 0;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "credentials_version", nullable = false)
    private Long credentialsVersion = 0L;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "account", cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<UserRole> userRoles = new HashSet<>();

    public UserAccount() {}

    public UserAccount(String username, String password, AccountStatus status) {
        this.username = username;
        this.password = password;
        this.status = status;
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.failedLoginCount == null) {
            this.failedLoginCount = 0;
        }
        if (this.credentialsVersion == null) {
            this.credentialsVersion = 0L;
        }
        if (this.version == null) {
            this.version = 0L;
        }
    }

    public void addRole(AppRole role, UserAccount assignedBy) {
        addRole(role, assignedBy, Instant.now());
    }

    public void addRole(AppRole role, UserAccount assignedBy, Instant assignedAt) {
        UserRole userRole = new UserRole(this, role, assignedBy, assignedAt != null ? assignedAt : Instant.now());
        this.userRoles.add(userRole);
    }

    public void removeRole(AppRole role) {
        this.userRoles.removeIf(ur -> ur.getRole() != null && ur.getRole().equals(role));
    }

    public Set<RoleCode> getRoleCodes() {
        Set<RoleCode> codes = new HashSet<>();
        if (userRoles != null) {
            for (UserRole ur : userRoles) {
                if (ur.getRole() != null && ur.getRole().getRoleCode() != null) {
                    codes.add(ur.getRole().getRoleCode());
                }
            }
        }
        return codes;
    }

    public boolean hasRole(RoleCode roleCode) {
        return getRoleCodes().contains(roleCode);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Person getPerson() {
        return person;
    }

    public void setPerson(Person person) {
        this.person = person;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public void setStatus(AccountStatus status) {
        this.status = status;
    }

    public Integer getFailedLoginCount() {
        return failedLoginCount;
    }

    public void setFailedLoginCount(Integer failedLoginCount) {
        this.failedLoginCount = failedLoginCount;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public void setLockedUntil(Instant lockedUntil) {
        this.lockedUntil = lockedUntil;
    }

    public Long getCredentialsVersion() {
        return credentialsVersion;
    }

    public void setCredentialsVersion(Long credentialsVersion) {
        this.credentialsVersion = credentialsVersion;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Set<UserRole> getUserRoles() {
        return userRoles;
    }

    public void setUserRoles(Set<UserRole> userRoles) {
        this.userRoles = userRoles;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        UserAccount that = (UserAccount) o;
        return id != null && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}