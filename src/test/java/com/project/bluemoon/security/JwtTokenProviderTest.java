package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.AppRole;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenProviderTest {

    private JwtTokenProvider tokenProvider;
    private static final String SECRET = "bluemoon-super-secret-key-that-is-at-least-256-bits-long-for-hmac-sha-256";
    private static final String ISSUER = "bluemoon-backend";
    private static final String AUDIENCE = "bluemoon-api";

    @BeforeEach
    void setUp() {
        tokenProvider = new JwtTokenProvider(SECRET, ISSUER, AUDIENCE, 15);
    }

    @Test
    @DisplayName("Từ chối khởi tạo khi JWT secret rỗng hoặc ngắn hơn 32 bytes")
    void testRejectBlankOrShortSecret() {
        assertThrows(IllegalArgumentException.class,
                () -> new JwtTokenProvider(null, ISSUER, AUDIENCE, 15));
        assertThrows(IllegalArgumentException.class,
                () -> new JwtTokenProvider("   ", ISSUER, AUDIENCE, 15));
        assertThrows(IllegalArgumentException.class,
                () -> new JwtTokenProvider("too-short-secret-key", ISSUER, AUDIENCE, 15));
    }

    @Test
    @DisplayName("parseValidClaims dùng Clock xác định và từ chối token hết hạn")
    void testParseValidClaims_RespectsClockAndExpiry() {
        Instant t0 = Instant.parse("2026-12-19T05:00:00Z");
        JwtTokenProvider issuerAtT0 = new JwtTokenProvider(
                SECRET, ISSUER, AUDIENCE, 15, Clock.fixed(t0, ZoneOffset.UTC));

        UserAccount account = new UserAccount("clockuser", "hashedpass", AccountStatus.ACTIVE);
        account.setId(42L);
        account.setCredentialsVersion(3L);
        String familyId = UUID.randomUUID().toString();

        String token = issuerAtT0.generateAccessToken(account, familyId);

        Optional<Claims> validClaims = issuerAtT0.parseValidClaims(token);
        assertTrue(validClaims.isPresent());
        assertEquals(42L, issuerAtT0.getAccountId(validClaims.get()));
        assertEquals(familyId, issuerAtT0.getFamilyId(validClaims.get()));
        assertEquals(3L, issuerAtT0.getCredentialsVersion(validClaims.get()));

        JwtTokenProvider validatorAfterExpiry = new JwtTokenProvider(
                SECRET, ISSUER, AUDIENCE, 15,
                Clock.fixed(t0.plusSeconds(16 * 60), ZoneOffset.UTC));
        assertTrue(validatorAfterExpiry.parseValidClaims(token).isEmpty());
        assertFalse(validatorAfterExpiry.validateToken(token));
    }

    @Test
    @DisplayName("Tạo JWT token và xác thực thành công các claims: sub, cv, fid, roles")
    void testGenerateAndValidateToken() {
        UserAccount account = new UserAccount("testuser", "hashedpass", AccountStatus.ACTIVE);
        account.setId(100L);
        account.setCredentialsVersion(2L);
        account.addRole(new AppRole(RoleCode.USER, "Cư dân"), null);

        String familyId = UUID.randomUUID().toString();
        String token = tokenProvider.generateAccessToken(account, familyId);

        assertNotNull(token);
        assertTrue(tokenProvider.validateToken(token));

        Claims claims = tokenProvider.parseClaims(token);
        assertEquals("100", claims.getSubject());
        assertEquals(ISSUER, claims.getIssuer());
        assertTrue(claims.getAudience().contains(AUDIENCE));
        assertEquals(100L, tokenProvider.getAccountIdFromToken(token));
        assertEquals(familyId, tokenProvider.getFamilyIdFromToken(token));
        assertEquals(2L, tokenProvider.getCredentialsVersionFromToken(token));
    }

    @Test
    @DisplayName("Token giả mạo hoặc sai chữ ký bị từ chối")
    void testInvalidTokenRejected() {
        assertFalse(tokenProvider.validateToken("invalid.jwt.token"));

        JwtTokenProvider anotherProvider = new JwtTokenProvider(
                "another-secret-key-that-is-at-least-256-bits-long-for-hmac-sha-256",
                ISSUER, AUDIENCE, 15
        );
        UserAccount account = new UserAccount("testuser", "hashedpass", AccountStatus.ACTIVE);
        account.setId(100L);
        String tokenFromAnother = anotherProvider.generateAccessToken(account, UUID.randomUUID().toString());

        assertFalse(tokenProvider.validateToken(tokenFromAnother));
    }
}
