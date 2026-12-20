package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);
    private static final int MIN_SECRET_BYTES = 32;

    private final String issuer;
    private final String audience;
    private final long expirationMinutes;
    private final SecretKey key;
    private final Clock clock;

    public JwtTokenProvider(
            String secret,
            String issuer,
            String audience,
            long expirationMinutes) {
        this(secret, issuer, audience, expirationMinutes, Clock.systemUTC());
    }

    @Autowired
    public JwtTokenProvider(
            @Value("${bluemoon.jwt.secret}") String secret,
            @Value("${bluemoon.jwt.issuer:bluemoon-backend}") String issuer,
            @Value("${bluemoon.jwt.audience:bluemoon-api}") String audience,
            @Value("${bluemoon.jwt.expiration-minutes:15}") long expirationMinutes,
            Clock clock) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("bluemoon.jwt.secret must be configured and non-blank");
        }
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("bluemoon.jwt.secret must be at least 32 bytes (256 bits)");
        }
        if (expirationMinutes <= 0) {
            throw new IllegalArgumentException("bluemoon.jwt.expiration-minutes must be positive");
        }
        this.issuer = issuer;
        this.audience = audience;
        this.expirationMinutes = expirationMinutes;
        this.key = Keys.hmacShaKeyFor(secretBytes);
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public String generateAccessToken(UserAccount account, String familyId) {
        Instant now = Instant.now(clock);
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
                .clock(() -> Date.from(Instant.now(clock)))
                .requireIssuer(issuer)
                .requireAudience(audience)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public Optional<Claims> parseValidClaims(String token) {
        try {
            Claims claims = parseClaims(token);
            if (claims.getAudience() == null || !claims.getAudience().contains(audience)) {
                log.warn("Invalid JWT audience");
                return Optional.empty();
            }
            return Optional.of(claims);
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Invalid JWT token: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public boolean validateToken(String token) {
        return parseValidClaims(token).isPresent();
    }

    public Long getAccountId(Claims claims) {
        String subject = claims.getSubject();
        if (subject == null) {
            return null;
        }
        try {
            return Long.parseLong(subject);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public String getFamilyId(Claims claims) {
        return claims.get("fid", String.class);
    }

    public Long getCredentialsVersion(Claims claims) {
        Object cv = claims.get("cv");
        if (cv instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    public Long getAccountIdFromToken(String token) {
        return getAccountId(parseClaims(token));
    }

    public String getFamilyIdFromToken(String token) {
        return getFamilyId(parseClaims(token));
    }

    public Long getCredentialsVersionFromToken(String token) {
        return getCredentialsVersion(parseClaims(token));
    }

    public long getExpirationMinutes() {
        return expirationMinutes;
    }

    public long getExpirationSeconds() {
        return expirationMinutes * 60;
    }
}
