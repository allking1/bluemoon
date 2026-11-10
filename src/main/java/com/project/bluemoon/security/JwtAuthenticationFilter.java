package com.project.bluemoon.security;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.RefreshToken;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Optional;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtTokenProvider tokenProvider;
    private final UserAccountRepository accountRepository;
    private final RefreshTokenRepository refreshTokenRepository;

    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider,
                                   UserAccountRepository accountRepository,
                                   RefreshTokenRepository refreshTokenRepository) {
        this.tokenProvider = tokenProvider;
        this.accountRepository = accountRepository;
        this.refreshTokenRepository = refreshTokenRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request);

        if (StringUtils.hasText(token) && tokenProvider.validateToken(token)) {
            try {
                Long accountId = tokenProvider.getAccountIdFromToken(token);
                String familyId = tokenProvider.getFamilyIdFromToken(token);
                Long tokenCv = tokenProvider.getCredentialsVersionFromToken(token);

                if (accountId != null && familyId != null) {
                    Optional<UserAccount> accountOpt = accountRepository.findWithRolesById(accountId);

                    if (accountOpt.isPresent()) {
                        UserAccount account = accountOpt.get();

                        // Account must not be DISABLED
                        boolean isNotDisabled = account.getStatus() != AccountStatus.DISABLED;

                        // Account credentials_version must match token's cv
                        boolean cvMatches = tokenCv != null && tokenCv.equals(account.getCredentialsVersion());

                        // Family must have an authentified refresh token
                        Optional<RefreshToken> openTokenOpt = refreshTokenRepository
                                .findOpenTokenByAccountAndFamily(accountId, familyId);
                        boolean familyActive = openTokenOpt.isPresent()
                                && !openTokenOpt.get().isExpired(Instant.now());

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
            } catch (Exception e) {
                log.debug("Failed to set user authentication: {}", e.getMessage());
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
