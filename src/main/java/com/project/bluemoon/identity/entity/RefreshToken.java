package com.project.bluemoon.identity.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Arrays;

/**
 * Entity lưu trữ vòng đời và hash của refresh token.
 * Bảng: refresh_token
 */
@Entity
@Table(
    name = "refresh_token",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_refresh_hash", columnNames = {"token_hash"}),
        @UniqueConstraint(name = "uq_refresh_open_family", columnNames = {"open_family_id"})
    },
    indexes = {
        @Index(name = "ix_refresh_account_family", columnList = "account_id, family_id, created_at"),
        @Index(name = "ix_refresh_expiry", columnList = "expires_at")
    }
)
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "refresh_token_id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false, updatable = false)
    private UserAccount account;

    @Column(name = "family_id", nullable = false, length = 36, updatable = false)
    private String familyId;

    @Column(name = "token_hash", nullable = false, columnDefinition = "BINARY(32)", updatable = false)
    private byte[] tokenHash;

    @Column(name = "credentials_version", nullable = false, updatable = false)
    private Long credentialsVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoke_reason", length = 64)
    private String revokeReason;

    @Column(name = "open_family_id", insertable = false, updatable = false)
    private String openFamilyId;

    public RefreshToken() {}

    public RefreshToken(UserAccount account, String familyId, byte[] tokenHash, Long credentialsVersion,
                        Instant createdAt, Instant expiresAt) {
        this.account = account;
        this.familyId = familyId;
        this.tokenHash = tokenHash != null ? Arrays.copyOf(tokenHash, tokenHash.length) : null;
        this.credentialsVersion = credentialsVersion;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public UserAccount getAccount() {
        return account;
    }

    public void setAccount(UserAccount account) {
        this.account = account;
    }

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public byte[] getTokenHash() {
        return tokenHash != null ? Arrays.copyOf(tokenHash, tokenHash.length) : null;
    }

    public void setTokenHash(byte[] tokenHash) {
        this.tokenHash = tokenHash != null ? Arrays.copyOf(tokenHash, tokenHash.length) : null;
    }

    public Long getCredentialsVersion() {
        return credentialsVersion;
    }

    public void setCredentialsVersion(Long credentialsVersion) {
        this.credentialsVersion = credentialsVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public void setUsedAt(Instant usedAt) {
        this.usedAt = usedAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }

    public String getRevokeReason() {
        return revokeReason;
    }

    public void setRevokeReason(String revokeReason) {
        this.revokeReason = revokeReason;
    }

    public String getOpenFamilyId() {
        return openFamilyId;
    }

    public boolean isExpired(Instant now) {
        return now.isAfter(expiresAt) || now.equals(expiresAt);
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RefreshToken that = (RefreshToken) o;
        return id != null && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
