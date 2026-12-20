package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RefreshToken;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtTokenProvider tokenProvider;
    private final UserAccountRepository accountRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final Clock clock;

    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider,
                                   UserAccountRepository accountRepository,
                                   RefreshTokenRepository refreshTokenRepository) {
        this(tokenProvider, accountRepository, refreshTokenRepository, Clock.systemUTC());
    }

    @Autowired
    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider,
                                   UserAccountRepository accountRepository,
                                   RefreshTokenRepository refreshTokenRepository,
                                   Clock clock) {
        this.tokenProvider = tokenProvider;
        this.accountRepository = accountRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request);

        if (StringUtils.hasText(token)) {
            Optional<Claims> claimsOpt = tokenProvider.parseValidClaims(token);
            if (claimsOpt.isPresent()) {
                try {
                    Claims claims = claimsOpt.get();
                    Long accountId = tokenProvider.getAccountId(claims);
                    String familyId = tokenProvider.getFamilyId(claims);
                    Long tokenCv = tokenProvider.getCredentialsVersion(claims);

                    if (accountId != null && familyId != null) {
                        Optional<UserAccount> accountOpt = accountRepository.findWithRolesById(accountId);

                        if (accountOpt.isPresent()) {
                            UserAccount account = accountOpt.get();

                            // Account must not be DISABLED
                            boolean isNotDisabled = account.getStatus() != AccountStatus.DISABLED;

                            // Account credentials_version must match token's cv
                            boolean cvMatches = tokenCv != null && tokenCv.equals(account.getCredentialsVersion());

                            // Family must have an open, unexpired refresh token
                            Optional<RefreshToken> openTokenOpt = refreshTokenRepository
                                    .findOpenTokenByAccountAndFamily(accountId, familyId);
                            boolean familyActive = openTokenOpt.isPresent()
                                    && !openTokenOpt.get().isExpired(Instant.now(clock));

                            if (isNotDisabled && cvMatches && familyActive) {
                                UserPrincipal principal = UserPrincipal.create(account);
                                UsernamePasswordAuthenticationToken authentication =
                                        new UsernamePasswordAuthenticationToken(
                                            principal, null,
                                            principal.getAuthorities()
                                        );
                                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                                SecurityContextHolder.getContext().setAuthentication(authentication);
                            } else {
                                log.debug("JWT rejected: isNotDisabled={}, cvMatches={}, familyActive={}",
                                        isNotDisabled, cvMatches, familyActive);
                            }
                        }
                    }
                } catch (IllegalArgumentException | io.jsonwebtoken.JwtException e) {
                    log.debug("Failed to parse JWT claims: {}", e.getMessage());
                }
            }
        }

        filterChain.doFilter(request, response);
    }

    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
