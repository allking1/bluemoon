package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);

    private final String secret;
    private final String issuer;
    private final String audience;
    private final long expirationMinutes;
    private final SecretKey key;

    public JwtTokenProvider(
            @Value("${bluemoon.jwt.secret:bluemoon-secret-key-must-be-at-least-256-bits-long-for-hmac-sha-256-security}") String secret,
            @Value("${bluemoon.jwt.issuer:bluemoon-backend}") String issuer,
            @Value("${bluemoon.jwt.audience:bluemoon-api}") String audience,
            @Value("${bluemoon.jwt.expiration-minutes:15}") long expirationMinutes) {
        this.secret = secret;
        this.issuer = issuer;
        this.audience = audience;
        this.expirationMinutes = expirationMinutes;
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateAccessToken(UserAccount account, String familyId) {
        Instant now = Instant.now();
        Instant expiry = now.plus(expirationMinutes, ChronoUnit.MINUTES);

        List<String> roleCodes = account.getRoleCodes().stream()
                .map(RoleCode::name)
                .collect(Collectors.toList());

        return Jwts.builder()
                .subject(String.valueOf(account.getId()))
                .issuer(issuer)
                .audience().add(audience).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .id(UUID.randomUUID().toString())
                .claim("username", account.getUsername())
                .claim("roles", roleCodes)
                .claim("cv", account.getCredentialsVersion())
                .claim("fid", familyId)
                .signWith(key)
                .compact();
    }

    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .requireIssuer(issuer)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean validateToken(String token) {
        try {
            Claims claims = parseClaims(token);
            if (claims.getAudience() == null || !claims.getAudience().contains(audience)) {
                log.warn("Invalid JWT audience");
                return false;
            }
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Invalid JWT token: {}", e.getMessage());
            return false;
        }
    }

    public Long getAccountIdFromToken(String token) {
        Claims claims = parseClaims(token);
        return Long.parseLong(claims.getSubject());
    }

    public String getFamilyIdFromToken(String token) {
        Claims claims = parseClaims(token);
        return claims.get("fid", String.class);
    }

    public Long getCredentialsVersionFromToken(String token) {
        Claims claims = parseClaims(token);
        Object cv = claims.get("cv");
        if (cv instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    public long getExpirationMinutes() {
        return expirationMinutes;
    }

    public long getExpirationSeconds() {
        return expirationMinutes * 60;
    }
}
