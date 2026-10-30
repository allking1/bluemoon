package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.AppRole;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
